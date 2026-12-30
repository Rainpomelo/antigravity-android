package com.antigravity.mobile.core

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/**
 * Plays bundled offline voice preview samples from `assets/voice_previews/<id>.ogg`
 * for instant zero-quota auditioning inside the speaker picker modal.
 */
object LiveVoicePreviewPlayer {
    private const val TAG = "LiveVoicePreview"

    private val lock = Any()
    private var player: MediaPlayer? = null

    private val _playingVoiceId = MutableStateFlow<String?>(null)
    val playingVoiceId: StateFlow<String?> = _playingVoiceId.asStateFlow()

    fun togglePlay(context: Context, voiceId: String) {
        val normalized = voiceId.trim()
        if (normalized.isEmpty()) return
        val current = _playingVoiceId.value
        if (current != null && current.equals(normalized, ignoreCase = true)) {
            stop()
            return
        }
        stop()
        val appCtx = context.applicationContext
        val fileName = "${normalized.lowercase(Locale.US)}.ogg"
        val assetPath = "voice_previews/$fileName"
        runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            val openedViaFd = runCatching {
                appCtx.assets.openFd(assetPath).use { afd ->
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                true
            }.getOrDefault(false)
            if (!openedViaFd) {
                val cacheDir = File(appCtx.cacheDir, "voice_previews").apply { mkdirs() }
                val cached = File(cacheDir, fileName)
                if (!cached.isFile || cached.length() == 0L) {
                    appCtx.assets.open(assetPath).use { ins ->
                        cached.outputStream().use { out -> ins.copyTo(out) }
                    }
                }
                mp.setDataSource(cached.absolutePath)
            }
            mp.setOnCompletionListener {
                synchronized(lock) {
                    if (player === it) {
                        player = null
                        _playingVoiceId.value = null
                    }
                }
                runCatching { it.release() }
            }
            mp.setOnErrorListener { failed, what, extra ->
                Log.w(TAG, "Preview playback error ($assetPath): what=$what extra=$extra")
                synchronized(lock) {
                    if (player === failed) {
                        player = null
                        _playingVoiceId.value = null
                    }
                }
                runCatching { failed.release() }
                true
            }
            mp.prepare()
            synchronized(lock) {
                player = mp
                _playingVoiceId.value = normalized
            }
            mp.start()
        }.onFailure { e ->
            Log.w(TAG, "Failed to play voice preview $assetPath: ${e.message}")
            stop()
        }
    }

    fun stop() {
        val old: MediaPlayer?
        synchronized(lock) {
            old = player
            player = null
            _playingVoiceId.value = null
        }
        if (old != null) {
            runCatching { if (old.isPlaying) old.stop() }
            runCatching { old.release() }
        }
    }
}
