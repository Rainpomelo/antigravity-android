package com.antigravity.mobile.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedInputStream
import java.io.EOFException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.Collections
import kotlin.math.sqrt

/**
 * Localhost loopback bridge implementing agy-bin's `JETSKI-AUDIO/1` dual-TCP protocol.
 *
 * Lifecycle is cleanly split so a warm standby PTY can stay pointed at `ANTIGRAVITY_MIC`
 * with ZERO audio hardware opened while idle:
 * - [bindServer]: binds `ServerSocket(0, 8, 127.0.0.1)` and accepts connections (no mic/speaker/focus).
 * - [activateAudio]: acquires AudioFocus, sets `MODE_IN_COMMUNICATION`, opens `AudioRecord` + AEC/NS
 *   and low-latency `AudioTrack` on the shared `audioSessionId`.
 * - [deactivateAudio]: immediately closes client TCP streams, stops/releases audio hardware,
 *   and restores `AudioManager` mode/focus/routing while keeping `ServerSocket` bound for reuse.
 * - [shutdownAll]: calls [deactivateAudio] and closes the `ServerSocket`.
 */
class LiveVoiceAudioBridge(
    context: Context,
    initialSpeakerOn: Boolean = true,
    private val onMicConnected: () -> Unit = {},
    private val onSpeakerConnected: () -> Unit = {},
    private val onAiAudioChunk: (bytes: Int) -> Unit = {},
    private val onBargeInClear: () -> Unit = {},
    private val onAudioFocusLost: () -> Unit = {},
    private val onError: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile
    private var serverRunning = false
    @Volatile
    private var audioActive = false
    @Volatile
    private var muted = false
    @Volatile
    private var speakerOn = initialSpeakerOn
    @Volatile
    private var fullDuplex = true
    @Volatile
    private var usingBuiltInSpeaker = initialSpeakerOn
    @Volatile
    private var aiPlaybackUntilMs: Long = 0L
    @Volatile
    private var aiEnvelopeRms: Float = 0f

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val clientSockets = Collections.synchronizedSet(HashSet<Socket>())
    private val workerThreads = Collections.synchronizedSet(HashSet<Thread>())

    private val recordLock = Any()
    private val trackLock = Any()
    private val lifecycleLock = Any()

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var audioTrackRate: Int = 0
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null
    private var focusRequest: AudioFocusRequest? = null

    private var prevAudioMode: Int = AudioManager.MODE_NORMAL
    private var prevSpeakerphoneOn: Boolean = false
    private var audioStateCaptured = false
    private var audioSessionId: Int = 0

    @Volatile
    var port: Int = 0
        private set

    private val _userAmplitude = MutableStateFlow(0f)
    val userAmplitude: StateFlow<Float> = _userAmplitude.asStateFlow()

    private val _aiAmplitude = MutableStateFlow(0f)
    val aiAmplitude: StateFlow<Float> = _aiAmplitude.asStateFlow()

    private val silenceChunk = ByteArray(MIC_CHUNK_BYTES)

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS && audioActive) {
            Log.i(TAG, "Audio focus permanently lost during live voice")
            onAudioFocusLost()
        }
    }

    /** Binds the loopback TCP server without opening mic/speaker or requesting audio focus. */
    fun bindServer(): Result<Int> = synchronized(lifecycleLock) {
        if (serverRunning && port > 0 && serverSocket?.isClosed == false) {
            return Result.success(port)
        }
        return runCatching {
            val ss = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
            serverSocket = ss
            port = ss.localPort
            serverRunning = true

            acceptThread = Thread({
                while (serverRunning) {
                    val sock = runCatching { ss.accept() }.getOrNull() ?: break
                    if (!serverRunning || !audioActive) {
                        runCatching { sock.close() }
                        continue
                    }
                    runCatching { sock.tcpNoDelay = true }
                    clientSockets.add(sock)
                    val t = Thread({
                        try {
                            handleClient(sock)
                        } finally {
                            clientSockets.remove(sock)
                            runCatching { sock.close() }
                        }
                    }, "LiveVoiceTcp").apply {
                        isDaemon = true
                        start()
                    }
                    workerThreads.add(t)
                    synchronized(workerThreads) {
                        workerThreads.removeAll { !it.isAlive }
                    }
                }
            }, "LiveVoiceAccept").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "Bound JETSKI-AUDIO/1 standby server on 127.0.0.1:$port")
            port
        }.onFailure { e ->
            Log.e(TAG, "Failed to bind LiveVoiceAudioBridge server: ${e.message}")
            shutdownAll()
        }
    }

    /** Opens mic/speaker hardware with AEC and enables streaming over existing loopback server. */
    @SuppressLint("MissingPermission")
    fun activateAudio(
        speakerOn: Boolean = this.speakerOn,
        muted: Boolean = false,
        fullDuplex: Boolean = this.fullDuplex
    ): Result<Unit> = synchronized(lifecycleLock) {
        this.speakerOn = speakerOn
        this.muted = muted
        this.fullDuplex = fullDuplex
        if (!serverRunning) {
            return Result.failure(IllegalStateException("Audio bridge server is not bound"))
        }
        if (audioActive) {
            applyAudioRoute(speakerOn)
            return Result.success(Unit)
        }
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.failure(SecurityException(AppI18n.tr("未授予麦克风权限", "Microphone permission not granted")))
        }

        return runCatching {
            prevAudioMode = audioManager.mode
            @Suppress("DEPRECATION")
            prevSpeakerphoneOn = audioManager.isSpeakerphoneOn
            audioStateCaptured = true

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            runCatching { audioManager.requestAudioFocus(req) }

            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            applyAudioRoute(speakerOn)

            val minInBuf = AudioRecord.getMinBufferSize(
                MIC_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minInBuf <= 0) {
                error(AppI18n.tr("设备不支持 16kHz 单声道通话录音", "Device does not support 16kHz mono voice recording"))
            }
            val inBufSize = maxOf(minInBuf * 2, MIC_CHUNK_BYTES * 4)
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MIC_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                inBufSize
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { rec.release() }
                error(AppI18n.tr("通话录音器初始化失败", "Failed to initialize voice AudioRecord"))
            }
            synchronized(recordLock) { audioRecord = rec }
            audioSessionId = rec.audioSessionId

            attachAudioEffects(audioSessionId)

            rec.startRecording()
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                error(AppI18n.tr("无法启动通话录音（麦克风被占用）", "Unable to start voice recording (mic busy)"))
            }

            ensureAudioTrack(DEFAULT_SPEAKER_RATE)
            audioActive = true
            Log.i(TAG, "Activated live voice audio (port=$port, sessionId=$audioSessionId, aec=${aec?.enabled}, ns=${ns?.enabled}, builtInSpeaker=$usingBuiltInSpeaker, fullDuplex=$fullDuplex)")
            Unit
        }.onFailure { e ->
            Log.e(TAG, "Failed to activate audio: ${e.message}")
            deactivateAudio()
        }
    }

    /** Convenience wrapper for cold one-shot calls. */
    fun start(): Result<Int> {
        bindServer().onFailure { return Result.failure(it) }
        activateAudio(speakerOn = speakerOn, muted = muted).onFailure {
            shutdownAll()
            return Result.failure(it)
        }
        return Result.success(port)
    }

    private fun attachAudioEffects(sessionId: Int) {
        if (sessionId <= 0) return
        if (AcousticEchoCanceler.isAvailable()) {
            aec = runCatching {
                AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            ns = runCatching {
                NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        // Intentionally leave AutomaticGainControl disabled so quiet speakerphone bleed is never amplified.
        agc = null
    }

    fun setFullDuplex(value: Boolean) {
        fullDuplex = value
    }

    fun setMuted(value: Boolean) {
        muted = value
        if (value) _userAmplitude.value = 0f
    }

    fun setSpeakerOn(value: Boolean) {
        speakerOn = value
        if (audioActive) {
            applyAudioRoute(value)
        }
    }

    private fun applyAudioRoute(wantSpeaker: Boolean) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val btOrHeadset = devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                } ?: devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                val preferred = btOrHeadset ?: if (wantSpeaker) {
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                } else {
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                }
                if (preferred != null) {
                    usingBuiltInSpeaker = preferred.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    audioManager.setCommunicationDevice(preferred)
                    return@runCatching
                }
            }
            usingBuiltInSpeaker = wantSpeaker
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = wantSpeaker
        }.onFailure { e ->
            Log.w(TAG, "applyAudioRoute($wantSpeaker) failed: ${e.message}")
        }
    }

    private fun ensureAudioTrack(sampleRate: Int): AudioTrack {
        val safeRate = sampleRate.coerceIn(8_000, 48_000)
        synchronized(trackLock) {
            val existing = audioTrack
            if (existing != null && audioTrackRate == safeRate && existing.state == AudioTrack.STATE_INITIALIZED) {
                if (existing.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    runCatching { existing.play() }
                }
                return existing
            }
            releaseAudioTrackLocked()
            val minOutBuf = AudioTrack.getMinBufferSize(
                safeRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(safeRate * 2 * 40 / 1000)
            val targetBuf = maxOf(minOutBuf, safeRate * 2 * 80 / 1000)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(safeRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build()
            // Avoid PERFORMANCE_MODE_LOW_LATENCY and capture sessionId reuse so AudioFlinger routes
            // onto hardware VOIP_RX with an active AEC echo reference path.
            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(targetBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                runCatching { track.release() }
                error("Failed to initialize AudioTrack ($safeRate Hz)")
            }
            track.play()
            audioTrack = track
            audioTrackRate = safeRate
            return track
        }
    }

    private fun releaseAudioTrackLocked() {
        val t = audioTrack ?: return
        audioTrack = null
        audioTrackRate = 0
        runCatching { t.pause() }
        runCatching { t.flush() }
        runCatching { t.stop() }
        runCatching { t.release() }
    }

    private fun handleClient(sock: Socket) {
        val rawIn = sock.getInputStream()
        val peekBuf = ByteArray(256)
        val peekLen = try {
            sock.soTimeout = HANDSHAKE_PEEK_MS
            rawIn.read(peekBuf)
        } catch (_: SocketTimeoutException) {
            -2
        } catch (_: Exception) {
            return
        }

        if (peekLen == -1 || !audioActive) return

        if (peekLen > 0) {
            val preview = String(peekBuf, 0, peekLen, StandardCharsets.UTF_8)
            if (preview.startsWith("JETSKI-AUDIO/1")) {
                handleSpeakerClient(sock, rawIn, peekBuf, peekLen)
                return
            }
            Log.w(TAG, "Ignoring unrecognized loopback handshake: ${preview.take(48)}")
            return
        }

        handleMicClient(sock)
    }

    private fun handleMicClient(sock: Socket) {
        Log.i(TAG, "JETSKI-AUDIO/1 mic uplink connected")
        onMicConnected()
        val out = sock.getOutputStream()
        val buf = ByteArray(MIC_CHUNK_BYTES)
        var consecutiveLoudFrames = 0
        var bargeInHoldFrames = 0
        try {
            while (serverRunning && audioActive && !sock.isClosed) {
                val rec = synchronized(recordLock) { audioRecord } ?: break
                val read = runCatching { rec.read(buf, 0, buf.size) }.getOrDefault(-1)
                if (read > 0) {
                    val now = System.currentTimeMillis()
                    val inActiveTail = now <= aiPlaybackUntilMs
                    if (!inActiveTail && aiEnvelopeRms > 0f) {
                        aiEnvelopeRms = (aiEnvelopeRms * 0.65f).let { if (it < 0.01f) 0f else it }
                    }
                    val aiAcousticallyActive = usingBuiltInSpeaker && (inActiveTail || aiEnvelopeRms > 0.015f)

                    if (muted) {
                        consecutiveLoudFrames = 0
                        bargeInHoldFrames = 0
                        _userAmplitude.value = 0f
                        out.write(silenceChunk, 0, read)
                    } else if (!aiAcousticallyActive) {
                        consecutiveLoudFrames = 0
                        bargeInHoldFrames = 0
                        _userAmplitude.value = computeNormalizedRms(buf, read)
                        out.write(buf, 0, read)
                    } else if (!fullDuplex) {
                        consecutiveLoudFrames = 0
                        bargeInHoldFrames = 0
                        _userAmplitude.value = 0f
                        out.write(silenceChunk, 0, read)
                    } else {
                        val rawMicRms = computeNormalizedRms(buf, read)
                        val threshold = computeDoubleTalkThreshold(aiEnvelopeRms, inActiveTail)
                        if (rawMicRms >= threshold) {
                            consecutiveLoudFrames++
                            if (consecutiveLoudFrames >= 2) {
                                bargeInHoldFrames = 14
                            }
                        } else {
                            consecutiveLoudFrames = 0
                        }
                        if (bargeInHoldFrames > 0) {
                            bargeInHoldFrames--
                            _userAmplitude.value = rawMicRms
                            out.write(buf, 0, read)
                        } else {
                            attenuatePcm16InPlace(buf, read, ECHO_ATTENUATE_GAIN)
                            _userAmplitude.value = 0f
                            out.write(buf, 0, read)
                        }
                    }
                    out.flush()
                } else if (read < 0) {
                    if (serverRunning && audioActive) {
                        Log.w(TAG, "AudioRecord.read returned $read")
                    }
                    break
                }
            }
        } catch (e: Exception) {
            if (serverRunning && audioActive) {
                Log.i(TAG, "Mic uplink closed: ${e.message}")
            }
        } finally {
            _userAmplitude.value = 0f
        }
    }

    private fun handleSpeakerClient(
        sock: Socket,
        rawIn: java.io.InputStream,
        peekBuf: ByteArray,
        peekLen: Int
    ) {
        val out = sock.getOutputStream()
        val headerBytes = ArrayList<Byte>(64)
        var consumed = 0
        var foundNl = false
        while (consumed < peekLen) {
            val b = peekBuf[consumed++]
            headerBytes.add(b)
            if (b == '\n'.code.toByte()) {
                foundNl = true
                break
            }
        }
        val bis = BufferedInputStream(rawIn, 8192)
        if (!foundNl) {
            sock.soTimeout = 1000
            while (headerBytes.size < 256) {
                val next = bis.read()
                if (next < 0) return
                headerBytes.add(next.toByte())
                if (next == '\n'.code) {
                    foundNl = true
                    break
                }
            }
        }
        if (!foundNl) {
            runCatching {
                out.write("JETSKI-AUDIO/1 ERR bad handshake\n".toByteArray(StandardCharsets.UTF_8))
                out.flush()
            }
            return
        }

        val line = String(headerBytes.toByteArray(), StandardCharsets.UTF_8).trim()
        val rate = RATE_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: DEFAULT_SPEAKER_RATE
        runCatching {
            ensureAudioTrack(rate)
        }.onFailure { e ->
            Log.e(TAG, "Speaker AudioTrack init failed: ${e.message}")
            runCatching {
                out.write("JETSKI-AUDIO/1 ERR audio init failed\n".toByteArray(StandardCharsets.UTF_8))
                out.flush()
            }
            onError(e.message ?: AppI18n.tr("扬声器初始化失败", "Failed to initialize speaker"))
            return
        }

        out.write("JETSKI-AUDIO/1 OK\n".toByteArray(StandardCharsets.UTF_8))
        out.flush()
        Log.i(TAG, "JETSKI-AUDIO/1 speaker downlink connected (rate=$rate)")
        onSpeakerConnected()

        sock.soTimeout = 1000
        val leftover = if (consumed < peekLen) peekBuf.copyOfRange(consumed, peekLen) else ByteArray(0)
        val reader = PrefixedStreamReader(leftover, bis)
        val frameHdr = ByteArray(5)
        var payloadBuf = ByteArray(32_768)

        try {
            while (serverRunning && audioActive && !sock.isClosed) {
                val ok = reader.readFully(frameHdr, 5) { serverRunning && audioActive }
                if (!ok) break

                val fType = frameHdr[0].toInt() and 0xFF
                val fLen = (frameHdr[1].toInt() and 0xFF) or
                    ((frameHdr[2].toInt() and 0xFF) shl 8) or
                    ((frameHdr[3].toInt() and 0xFF) shl 16) or
                    ((frameHdr[4].toInt() and 0xFF) shl 24)

                if (fLen < 0 || fLen > MAX_FRAME_BYTES) {
                    Log.w(TAG, "Invalid frame length=$fLen type=$fType; closing speaker stream")
                    break
                }

                if (fLen > payloadBuf.size) {
                    payloadBuf = ByteArray(fLen)
                }
                if (fLen > 0) {
                    val readPayload = reader.readFully(payloadBuf, fLen) { serverRunning && audioActive }
                    if (!readPayload) break
                }

                when (fType) {
                    FRAME_AUDIO -> {
                        if (fLen > 0) {
                            val frameRms = computeNormalizedRms(payloadBuf, fLen)
                            _aiAmplitude.value = frameRms
                            val chunkMs = (fLen * 1000L) / (rate.coerceAtLeast(8_000) * 2L)
                            aiPlaybackUntilMs = maxOf(aiPlaybackUntilMs, System.currentTimeMillis() + chunkMs + ECHO_TAIL_MS)
                            aiEnvelopeRms = maxOf(frameRms, aiEnvelopeRms * 0.85f)
                            onAiAudioChunk(fLen)
                            writePcmToTrack(payloadBuf, fLen, rate)
                        }
                    }
                    FRAME_CLEAR -> {
                        aiPlaybackUntilMs = 0L
                        aiEnvelopeRms = 0f
                        flushPlaybackForBargeIn()
                        onBargeInClear()
                    }
                    else -> {
                        Log.w(TAG, "Ignoring unknown JETSKI-AUDIO frame type=$fType len=$fLen")
                    }
                }
            }
        } catch (e: Exception) {
            if (serverRunning && audioActive && e !is EOFException) {
                Log.i(TAG, "Speaker downlink closed: ${e.message}")
            }
        } finally {
            _aiAmplitude.value = 0f
        }
    }

    private fun writePcmToTrack(pcm: ByteArray, len: Int, rate: Int) {
        synchronized(trackLock) {
            var track = audioTrack ?: return
            var written = 0
            var retriedDead = false
            while (written < len && serverRunning && audioActive) {
                val n = runCatching {
                    track.write(pcm, written, len - written, AudioTrack.WRITE_BLOCKING)
                }.getOrDefault(AudioTrack.ERROR_DEAD_OBJECT)
                if (n > 0) {
                    written += n
                } else if (n == AudioTrack.ERROR_DEAD_OBJECT && !retriedDead) {
                    retriedDead = true
                    track = runCatching { ensureAudioTrack(rate) }.getOrNull() ?: return
                } else {
                    break
                }
            }
        }
    }

    private fun flushPlaybackForBargeIn() {
        synchronized(trackLock) {
            val track = audioTrack ?: return
            runCatching {
                track.pause()
                track.flush()
                track.play()
            }
        }
        _aiAmplitude.value = 0f
    }

    /** Immediately releases mic/speaker/AEC/AudioFocus while keeping loopback ServerSocket bound. */
    fun deactivateAudio() = synchronized(lifecycleLock) {
        val wasActive = audioActive || audioRecord != null || audioTrack != null || audioStateCaptured
        audioActive = false
        aiPlaybackUntilMs = 0L
        aiEnvelopeRms = 0f
        _userAmplitude.value = 0f
        _aiAmplitude.value = 0f

        val socketsSnapshot = synchronized(clientSockets) {
            clientSockets.toList().also { clientSockets.clear() }
        }
        socketsSnapshot.forEach { runCatching { it.close() } }

        val threadsSnapshot = synchronized(workerThreads) {
            workerThreads.toList().also { workerThreads.clear() }
        }
        threadsSnapshot.forEach { runCatching { it.join(250L) } }

        synchronized(recordLock) {
            val rec = audioRecord
            audioRecord = null
            runCatching { rec?.stop() }
            runCatching { rec?.release() }
        }

        runCatching { aec?.release() }; aec = null
        runCatching { ns?.release() }; ns = null
        runCatching { agc?.release() }; agc = null

        synchronized(trackLock) {
            releaseAudioTrackLocked()
        }
        audioSessionId = 0

        focusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        focusRequest = null

        if (audioStateCaptured) {
            audioStateCaptured = false
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                }
            }
            runCatching {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = prevSpeakerphoneOn
            }
            runCatching { audioManager.mode = prevAudioMode }
        }

        if (wasActive) {
            Log.i(TAG, "LiveVoiceAudioBridge audio deactivated and AudioManager restored")
        }
    }

    /** Tears down audio hardware AND closes the loopback ServerSocket. */
    fun shutdownAll() = synchronized(lifecycleLock) {
        deactivateAudio()
        serverRunning = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { acceptThread?.join(300L) }
        acceptThread = null
        port = 0
        Log.i(TAG, "LiveVoiceAudioBridge fully shut down")
    }

    fun stop() = shutdownAll()

    private class PrefixedStreamReader(
        private val prefix: ByteArray,
        private val stream: BufferedInputStream
    ) {
        private var prefixPos = 0

        fun readFully(dst: ByteArray, len: Int, isRunning: () -> Boolean): Boolean {
            var off = 0
            while (off < len && prefixPos < prefix.size) {
                dst[off++] = prefix[prefixPos++]
            }
            while (off < len && isRunning()) {
                val n = try {
                    stream.read(dst, off, len - off)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                if (n < 0) return false
                off += n
            }
            return off == len
        }
    }

    companion object {
        private const val TAG = "LiveVoiceAudioBridge"
        private const val MIC_SAMPLE_RATE = 16_000
        private const val DEFAULT_SPEAKER_RATE = 24_000
        private const val MIC_CHUNK_BYTES = 1_280 // 40ms @ 16kHz mono S16_LE
        private const val HANDSHAKE_PEEK_MS = 250
        private const val MAX_FRAME_BYTES = 1_048_576
        private const val FRAME_AUDIO = 'A'.code
        private const val FRAME_CLEAR = 'C'.code
        private const val ECHO_TAIL_MS = 380L
        private const val ECHO_ATTENUATE_GAIN = 0.03f
        private val RATE_REGEX = Regex("""rate=(\d+)""")

        internal fun computeDoubleTalkThreshold(aiEnvelopeRms: Float, inActiveTail: Boolean): Float {
            val effAi = if (inActiveTail) maxOf(aiEnvelopeRms, 0.08f) else aiEnvelopeRms
            return (0.14f + effAi * 0.42f).coerceIn(0.14f, 0.48f)
        }

        internal fun attenuatePcm16InPlace(pcm: ByteArray, len: Int, gain: Float) {
            val safeGain = gain.coerceIn(0f, 1f)
            var i = 0
            while (i + 1 < len) {
                val lo = pcm[i].toInt() and 0xFF
                val hi = pcm[i + 1].toInt()
                val sample = (hi shl 8) or lo
                val scaled = (sample * safeGain).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                pcm[i] = (scaled and 0xFF).toByte()
                pcm[i + 1] = ((scaled shr 8) and 0xFF).toByte()
                i += 2
            }
        }

        private fun computeNormalizedRms(pcm: ByteArray, len: Int): Float {
            if (len < 2) return 0f
            var sumSq = 0.0
            var count = 0
            var i = 0
            while (i + 1 < len) {
                val lo = pcm[i].toInt() and 0xFF
                val hi = pcm[i + 1].toInt()
                val sample = (hi shl 8) or lo
                val norm = sample / 32768.0
                sumSq += norm * norm
                count++
                i += 2
            }
            if (count == 0) return 0f
            val rms = sqrt(sumSq / count).toFloat()
            return (rms * 4.5f).coerceIn(0f, 1f)
        }
    }
}
