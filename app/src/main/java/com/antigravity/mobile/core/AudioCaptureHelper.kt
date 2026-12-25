package com.antigravity.mobile.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.util.Base64
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Lightweight 16kHz mono 16-bit PCM -> WAV recorder for zero-focus native Gemini audio input.
 * Intentionally never requests AudioManager audio focus so foreground apps keep playing normally.
 */
object AudioCaptureHelper {

    private const val SAMPLE_RATE = 16_000
    private const val CHANNELS = 1
    private const val BITS_PER_SAMPLE = 16
    private const val MIN_DURATION_MS = 350L
    const val MAX_DURATION_MS = 60_000L

    @Volatile
    private var recorder: AudioRecord? = null
    @Volatile
    private var recordThread: Thread? = null
    @Volatile
    private var recordingActive = false
    @Volatile
    private var startedAtMs = 0L
    private var pcmBuffer = ByteArrayOutputStream()
    private val lock = Any()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    @Volatile
    private var activePlayer: MediaPlayer? = null
    private val _playingPath = MutableStateFlow<String?>(null)
    val playingPath: StateFlow<String?> = _playingPath.asStateFlow()

    fun hasRecordPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun startRecording(context: Context, onAutoStop: ((AttachedAudio) -> Unit)? = null): Result<Unit> {
        if (!hasRecordPermission(context)) {
            return Result.failure(SecurityException(AppI18n.tr("未授予麦克风权限", "Microphone permission not granted")))
        }
        synchronized(lock) {
            if (recordingActive) return Result.success(Unit)
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                return Result.failure(IllegalStateException(AppI18n.tr("设备不支持 16kHz 单声道录音", "Device does not support 16kHz mono recording")))
            }
            val bufSize = (minBuf * 2).coerceAtLeast(4096)
            val rec = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
            }.getOrElse { e ->
                return Result.failure(e)
            }
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { rec.release() }
                return Result.failure(IllegalStateException(AppI18n.tr("录音器初始化失败", "Audio recorder failed to initialize")))
            }
            runCatching { rec.startRecording() }.onFailure { e ->
                runCatching { rec.release() }
                return Result.failure(e)
            }
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                runCatching { rec.release() }
                return Result.failure(IllegalStateException(AppI18n.tr("无法启动录音（可能被系统拦截或麦克风被占用）", "Unable to start recording (blocked by system or mic in use)")))
            }

            pcmBuffer = ByteArrayOutputStream()
            recorder = rec
            startedAtMs = System.currentTimeMillis()
            recordingActive = true
            _isRecording.value = true
            _elapsedMs.value = 0L
            _amplitude.value = 0f

            val appCtx = context.applicationContext
            recordThread = Thread({
                val chunk = ByteArray(1024)
                var hitMax = false
                while (recordingActive) {
                    val read = runCatching { rec.read(chunk, 0, chunk.size) }.getOrDefault(-1)
                    if (read > 0) {
                        synchronized(lock) {
                            pcmBuffer.write(chunk, 0, read)
                        }
                        var sumSq = 0.0
                        val sampleCount = read / 2
                        var i = 0
                        while (i + 1 < read) {
                            val lo = chunk[i].toInt() and 0xFF
                            val hi = chunk[i + 1].toInt()
                            val sample = (hi shl 8) or lo
                            val norm = sample / 32768.0
                            sumSq += norm * norm
                            i += 2
                        }
                        val rms = if (sampleCount > 0) sqrt(sumSq / sampleCount).toFloat() else 0f
                        _amplitude.value = (rms * 4.2f).coerceIn(0f, 1f)
                    } else if (read < 0) {
                        break
                    }
                    val elapsed = System.currentTimeMillis() - startedAtMs
                    _elapsedMs.value = elapsed
                    if (elapsed >= MAX_DURATION_MS) {
                        hitMax = true
                        break
                    }
                }
                if (hitMax && recordingActive) {
                    val result = stopAndBuildWav(appCtx)
                    result.getOrNull()?.let { onAutoStop?.invoke(it) }
                }
            }, "AgyAudioCapture").apply {
                isDaemon = true
                start()
            }
        }
        return Result.success(Unit)
    }

    fun cancelRecording() {
        val rec: AudioRecord?
        val thread: Thread?
        synchronized(lock) {
            if (!recordingActive && recorder == null) return
            recordingActive = false
            rec = recorder
            recorder = null
            thread = recordThread
            recordThread = null
        }
        runCatching { rec?.stop() }
        runCatching { thread?.join(400L) }
        runCatching { rec?.release() }
        synchronized(lock) {
            pcmBuffer = ByteArrayOutputStream()
        }
        _isRecording.value = false
        _elapsedMs.value = 0L
        _amplitude.value = 0f
    }

    fun stopAndBuildWav(context: Context): Result<AttachedAudio> {
        val rec: AudioRecord?
        val thread: Thread?
        val elapsed: Long
        synchronized(lock) {
            if (!recordingActive && recorder == null) {
                return Result.failure(IllegalStateException(AppI18n.tr("当前未在录音", "Not currently recording")))
            }
            recordingActive = false
            elapsed = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
            rec = recorder
            recorder = null
            thread = recordThread
            recordThread = null
        }
        runCatching { rec?.stop() }
        if (thread != null && Thread.currentThread() !== thread) {
            runCatching { thread.join(600L) }
        }
        runCatching { rec?.release() }

        val pcm: ByteArray
        synchronized(lock) {
            pcm = pcmBuffer.toByteArray()
            pcmBuffer = ByteArrayOutputStream()
        }
        _isRecording.value = false
        _elapsedMs.value = 0L
        _amplitude.value = 0f

        val bytesPerSecond = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
        val computedDurationMs = if (bytesPerSecond > 0) (pcm.size * 1000L) / bytesPerSecond else elapsed
        val finalDurationMs = maxOf(computedDurationMs, elapsed)
        if (pcm.isEmpty() || finalDurationMs < MIN_DURATION_MS) {
            return Result.failure(IllegalArgumentException(AppI18n.tr("说话时间太短，已取消", "Recording too short, cancelled")))
        }

        val wavBytes = wrapPcmAsWav(pcm)
        val voiceDir = File(context.filesDir, "attachments").apply { mkdirs() }
        val outFile = File(voiceDir, "voice_${System.currentTimeMillis()}.wav")
        runCatching {
            FileOutputStream(outFile).use { it.write(wavBytes) }
            outFile.setReadable(true, false)
        }
        val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        return Result.success(
            AttachedAudio(
                base64 = b64,
                mimeType = "audio/wav",
                durationMs = finalDurationMs,
                localPath = outFile.absolutePath
            )
        )
    }

    fun togglePlayback(path: String) {
        if (_playingPath.value == path) {
            stopPlayback()
            return
        }
        stopPlayback()
        val f = File(path)
        if (!f.isFile || !f.canRead()) return
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(f.absolutePath)
                setOnCompletionListener {
                    stopPlayback()
                }
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    true
                }
                prepare()
                start()
            }
            activePlayer = mp
            _playingPath.value = path
        }.onFailure {
            stopPlayback()
        }
    }

    fun stopPlayback() {
        val mp = activePlayer
        activePlayer = null
        _playingPath.value = null
        runCatching { mp?.stop() }
        runCatching { mp?.release() }
    }

    fun formatDuration(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(1L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return if (m > 0L) "%d:%02d".format(m, s) else AppI18n.tr("${s} 秒", "${s}s")
    }

    private fun wrapPcmAsWav(pcm: ByteArray): ByteArray {
        val byteRate = SAMPLE_RATE * CHANNELS * BITS_PER_SAMPLE / 8
        val blockAlign = CHANNELS * BITS_PER_SAMPLE / 8
        val totalDataLen = pcm.size + 36
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1.toShort()) // AudioFormat PCM
            putShort(CHANNELS.toShort())
            putInt(SAMPLE_RATE)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(BITS_PER_SAMPLE.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcm.size)
        }.array()
        return ByteArray(header.size + pcm.size).apply {
            System.arraycopy(header, 0, this, 0, header.size)
            System.arraycopy(pcm, 0, this, header.size, pcm.size)
        }
    }
}
