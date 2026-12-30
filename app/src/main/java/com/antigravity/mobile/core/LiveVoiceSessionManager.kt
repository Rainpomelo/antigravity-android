package com.antigravity.mobile.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

enum class LiveVoicePhase {
    IDLE,
    CONNECTING,
    LISTENING,
    USER_SPEAKING,
    THINKING,
    SPEAKING,
    ERROR
}

data class LiveVoiceTranscriptLine(
    val role: String, // "ROLE_USER", "ROLE_VOICE", "ROLE_HANDOFF", "ROLE_THOUGHT", "ROLE_TOOL"
    val text: String,
    val timeIso: String,
    val durationMs: Long = 0L,
    val toolKind: String = "",
    val isActive: Boolean = false,
    val isBackendWritten: Boolean = false
)

data class LiveVoiceSessionEndEvent(
    val conversationId: String?,
    val requestedResumeId: String?,
    val hadNewInteraction: Boolean,
    val hadToolHandoff: Boolean
)

data class LiveVoiceState(
    val phase: LiveVoicePhase = LiveVoicePhase.IDLE,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = true,
    val isFullDuplex: Boolean = true,
    val isPausedForCall: Boolean = false,
    val startedAtMs: Long = 0L,
    val conversationId: String? = null,
    val requestedResumeId: String? = null,
    val hasNewInteraction: Boolean = false,
    val hadToolHandoff: Boolean = false,
    val voiceName: String = "",
    val modelLabel: String = "",
    val statusDetail: String = "",
    val errorMessage: String? = null,
    val userAmplitude: Float = 0f,
    val aiAmplitude: Float = 0f,
    val isToolRunning: Boolean = false,
    val activeToolKind: String = "",
    val bargeInCount: Int = 0,
    val transcriptLines: List<LiveVoiceTranscriptLine> = emptyList()
) {
    val isActive: Boolean
        get() = phase != LiveVoicePhase.IDLE && phase != LiveVoicePhase.ERROR

    fun phaseLabel(isEn: Boolean): String = if (isPausedForCall && isActive) {
        if (isEn) "Paused (call)" else "来电暂停"
    } else when (phase) {
        LiveVoicePhase.IDLE -> ""
        LiveVoicePhase.CONNECTING -> if (isEn) "Connecting" else "连接中"
        LiveVoicePhase.LISTENING -> if (isEn) "Listening" else "聆听中"
        LiveVoicePhase.USER_SPEAKING -> if (isEn) "Speaking" else "你在说话"
        LiveVoicePhase.THINKING -> when {
            isToolRunning -> when (activeToolKind) {
                "search" -> if (isEn) "Searching" else "搜索中"
                "fetch" -> if (isEn) "Fetching" else "查询中"
                "read" -> if (isEn) "Reading" else "读取中"
                "edit" -> if (isEn) "Editing" else "编辑中"
                "mcp" -> if (isEn) "Controlling phone" else "控机中"
                else -> if (isEn) "Running" else "执行中"
            }
            else -> if (isEn) "Thinking" else "思考中"
        }
        LiveVoicePhase.SPEAKING -> if (isEn) "Replying" else "回复中"
        LiveVoicePhase.ERROR -> if (isEn) "Call failed" else "通话失败"
    }
}

internal fun shouldStopOnVoiceSessionEnd(
    activeCallInFlight: Boolean,
    voiceSessionStarted: Boolean,
    activeSessionId: String?,
    endSessionId: String?
): Boolean {
    if (!activeCallInFlight || !voiceSessionStarted) return false
    if (!activeSessionId.isNullOrBlank() && !endSessionId.isNullOrBlank() && activeSessionId != endSessionId) {
        return false
    }
    return true
}

internal fun normalizeVoiceQueryKey(raw: String): String {
    val sb = StringBuilder(raw.length)
    for (ch in raw) {
        if (ch.isLetterOrDigit()) sb.append(ch.lowercaseChar())
    }
    return sb.toString()
}

private fun voiceBigramDice(a: String, b: String): Double {
    if (a.length < 2 || b.length < 2) return 0.0
    val counts = HashMap<String, Int>(a.length)
    for (i in 0 until a.length - 1) {
        val bg = a.substring(i, i + 2)
        counts[bg] = (counts[bg] ?: 0) + 1
    }
    var overlap = 0
    for (i in 0 until b.length - 1) {
        val bg = b.substring(i, i + 2)
        val c = counts[bg] ?: 0
        if (c > 0) {
            overlap++
            counts[bg] = c - 1
        }
    }
    return (2.0 * overlap) / ((a.length - 1) + (b.length - 1))
}

internal fun applyTranscriptInsights(
    lines: List<LiveVoiceTranscriptLine>,
    syntheticQueries: Set<String>,
    plannerAnswers: List<String>
): List<LiveVoiceTranscriptLine> {
    val afterSynthetic = if (syntheticQueries.isEmpty()) {
        lines
    } else {
        lines.filterNot { ln ->
            ln.role == "ROLE_USER" && normalizeVoiceQueryKey(ln.text).let { it.isNotEmpty() && it in syntheticQueries }
        }
    }
    if (plannerAnswers.isEmpty() || afterSynthetic.isEmpty()) return afterSynthetic

    val normAnswers = plannerAnswers.map { it to normalizeVoiceQueryKey(it) }
        .filter { it.second.length >= 20 }
    if (normAnswers.isEmpty()) return afterSynthetic

    val out = ArrayList<LiveVoiceTranscriptLine>(afterSynthetic.size)
    var replacedWrittenInCurrentTurn = false
    var i = 0
    while (i < afterSynthetic.size) {
        val ln = afterSynthetic[i]
        val role = ln.role.uppercase()
        if (role == "ROLE_USER" || role == "ROLE_THOUGHT" || role == "ROLE_TOOL") {
            replacedWrittenInCurrentTurn = false
            out.add(ln)
            i++
            continue
        }
        if (role == "ROLE_VOICE") {
            if (replacedWrittenInCurrentTurn) {
                i++
                continue
            }
            val groupTexts = StringBuilder(ln.text)
            var j = i + 1
            while (j < afterSynthetic.size && afterSynthetic[j].role.equals("ROLE_VOICE", ignoreCase = true)) {
                groupTexts.append('\n').append(afterSynthetic[j].text)
                j++
            }
            val normLine = normalizeVoiceQueryKey(ln.text)
            val normGroup = normalizeVoiceQueryKey(groupTexts.toString())
            val matched = normAnswers.lastOrNull { (_, normAns) ->
                (normLine.length >= 16 && (normAns.contains(normLine) || normLine.contains(normAns))) ||
                    (normGroup.length >= 16 && (normAns.contains(normGroup) || normGroup.contains(normAns))) ||
                    (normLine.length >= 20 && (normAns.startsWith(normLine.take(20)) || normLine.startsWith(normAns.take(20)))) ||
                    (normGroup.length >= 20 && voiceBigramDice(normGroup, normAns) >= 0.45)
            }?.first
            if (matched != null) {
                out.add(ln.copy(text = matched, isBackendWritten = true))
                replacedWrittenInCurrentTurn = true
                i = j
                continue
            }
        }
        out.add(ln)
        i++
    }
    return out
}

/**
 * Manages an isolated interactive `agy-bin --no-server` PTY session running `/voice live`
 * backed by [LiveVoiceAudioBridge] (`JETSKI-AUDIO/1`).
 *
 * Supports:
 * - Zero-hardware warm standby PTY prewarm (no idle timeout; stays warm with the engine
 *   until `shutdownStandby()` is called) so pressing Live Voice connects in ~1–2 seconds.
 * - Instant 0ms hang-up in ANY state including `CONNECTING`.
 * - Voice speaker selection via `/voice speaker <name>` (9 built-in presets).
 * - Live transcript polling from `.gemini/antigravity-cli/voice_chats/<convId>.json`.
 */
object LiveVoiceSessionManager {

    private const val TAG = "LiveVoiceSession"
    private const val DEFAULT_VOICE_MODEL = "gemini-4-hydrogen-low"
    private const val DEFAULT_VOICE_SPEAKER = "Fola"
    private const val SPEAKING_HOLD_MS = 450L
    private const val MCP_CONFIG_REL = ".gemini/config/mcp_config.json"

    val AVAILABLE_VOICES: List<Pair<String, String>> = listOf(
        "Fola" to "Fola (默认)",
        "Arlo" to "Arlo",
        "Cleo" to "Cleo",
        "Finn" to "Finn",
        "Gero" to "Gero",
        "Lora" to "Lora",
        "Neno" to "Neno",
        "Olin" to "Olin",
        "Tari" to "Tari"
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val standbyGen = AtomicLong(0L)
    private val callGen = AtomicLong(0L)

    private val _state = MutableStateFlow(LiveVoiceState())
    val state: StateFlow<LiveVoiceState> = _state.asStateFlow()

    var onSessionEnded: ((LiveVoiceSessionEndEvent) -> Unit)? = null

    private data class McpBackup(
        val mode: ExecutionMode,
        val existed: Boolean,
        val originalContent: String
    )

    // --- Standby PTY state (persists across calls when prewarm is enabled) ---
    private val standbyLock = Any()
    @Volatile private var standbyBridge: LiveVoiceAudioBridge? = null
    @Volatile private var standbyProc: Process? = null
    @Volatile private var standbyStdin: OutputStream? = null
    @Volatile private var standbyMode: ExecutionMode = ExecutionMode.NORMAL
    @Volatile private var standbyModel: String = ""
    @Volatile private var standbyWorkspace: String = ""
    @Volatile private var standbyLogFile: File? = null
    @Volatile private var standbyMcpBackup: McpBackup? = null
    @Volatile private var standbyWakeLockHeld = false
    @Volatile private var standbyTuiReady = false
    @Volatile private var standbyTrustAccepted = false
    @Volatile private var standbyAuthReady = false
    @Volatile private var standbyReady = false
    @Volatile private var standbyModelSwitchConfirmed = false
    @Volatile private var standbyModelNoMatch = false
    @Volatile private var standbyConfiguredSpeaker = ""
    @Volatile private var standbyConfiguredDuplex: Boolean? = null
    @Volatile private var standbyActiveConvId: String? = null
    @Volatile private var standbyResumeNotFoundId: String? = null
    @Volatile private var standbyConversationDirty = false
    @Volatile private var standbyWarmingJob: Job? = null
    @Volatile private var standbyStdoutJob: Job? = null
    @Volatile private var standbyLogTailJob: Job? = null
    @Volatile private var normalHomeDirCache: File? = null
    private val standbyScreen = PtyVirtualScreen(cols = 220, rows = 60)

    // --- Per-call state (cleared immediately on stopSession) ---
    @Volatile private var activeCallInFlight = false
    @Volatile private var activeCallGenSnapshot = 0L
    @Volatile private var speakerConnected = false
    @Volatile private var micConnected = false
    @Volatile private var voiceSessionStarted = false
    @Volatile private var activeVoiceSessionId: String? = null
    @Volatile private var activeCallUsingStandby = false
    @Volatile private var callRequestedResumeId: String? = null
    @Volatile private var callBaselineLines: List<LiveVoiceTranscriptLine> = emptyList()
    @Volatile private var callBaselineLineCount: Int = 0
    private data class TranscriptInsights(
        val syntheticQueries: Set<String> = emptySet(),
        val plannerAnswers: List<String> = emptyList()
    )

    @Volatile private var callStartMarkerCount: Int = 0
    @Volatile private var callHadNewInteraction = false
    @Volatile private var callHadToolHandoff = false
    @Volatile private var callTranscriptInsights: TranscriptInsights = TranscriptInsights()
    private var ampJob: Job? = null
    private var callDriverJob: Job? = null
    private var speakIdleJob: Job? = null
    private var transcriptPollJob: Job? = null
    private var ptyDeferredExtractJob: Job? = null
    private val ptyRollingText = StringBuilder()

    private val ANSI_CSI_REGEX = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
    private val ANSI_OSC_REGEX = Regex("""\u001B\][^\u0007\u001B]*(?:\u0007|\u001B\\)""")
    private val CONV_ID_REGEX = Regex("""conversation_id:([A-Za-z0-9-]+)""")
    private val STREAMING_CONV_REGEX = Regex("""Streaming conversation ([A-Za-z0-9-]+)""")
    private val VOICE_NAME_REGEX = Regex("""voice:([A-Za-z0-9_-]+)""")
    private val SESSION_ID_REGEX = Regex("""session_id:([A-Za-z0-9_-]+)""")
    private val END_REASON_REGEX = Regex("""end_reason:([A-Za-z0-9_-]+)""")
    private val SYNTHETIC_USER_LINE_REGEX = Regex("""^user\s*:\s*"(.*)"\s*$""", RegexOption.IGNORE_CASE)

    fun dismissError() {
        if (_state.value.phase == LiveVoicePhase.ERROR) {
            _state.value = LiveVoiceState()
        }
    }

    private fun isGeminiVoiceCompatible(modelId: String): Boolean {
        val lower = modelId.trim().lowercase()
        return lower.startsWith("gemini") || lower.contains("orchestrator")
    }

    private fun resolveVoiceModel(prefs: AppPrefs, preferredModel: String? = null): String {
        val preferred = preferredModel?.trim().orEmpty()
        if (preferred.isNotEmpty() && isGeminiVoiceCompatible(preferred)) {
            return preferred
        }
        return prefs.fastControlModel.ifBlank { DEFAULT_VOICE_MODEL }
    }

    private fun resolveVoiceSpeaker(prefs: AppPrefs): String {
        val raw = prefs.liveVoiceSpeaker.trim()
        return if (AVAILABLE_VOICES.any { it.first.equals(raw, ignoreCase = true) }) {
            AVAILABLE_VOICES.first { it.first.equals(raw, ignoreCase = true) }.first
        } else {
            DEFAULT_VOICE_SPEAKER
        }
    }

    /**
     * Silently boots and warms an idle PTY + loopback TCP server (zero audio hardware opened)
     * so pressing Live Voice connects in ~1–2 seconds. Safe to call repeatedly.
     */
    fun prewarmStandby(context: Context, mode: ExecutionMode, preferredModel: String? = null) {
        val appCtx = context.applicationContext
        val prefs = AppPrefs(appCtx)
        if (!prefs.liveVoicePrewarm) {
            if (!activeCallInFlight) shutdownStandby(appCtx)
            return
        }
        if (!AgyBinaryResolver.resolve(appCtx).isAvailable) return
        if (!File(appCtx.applicationInfo.nativeLibraryDir, "libptyexec.so").exists()) return
        if (!File(appCtx.cacheDir, "phone_ctl_endpoint.json").isFile) return

        val desiredModel = resolveVoiceModel(prefs, preferredModel)
        val desiredSpeaker = resolveVoiceSpeaker(prefs)
        val desiredDuplex = prefs.liveVoiceFullDuplex
        val desiredWorkspace = prefs.workspaceCwd.ifBlank { "/sdcard" }

        synchronized(standbyLock) {
            val alive = standbyProc?.isAlive == true && standbyBridge != null
            if (alive && standbyMode == mode &&
                standbyWorkspace == desiredWorkspace &&
                standbyModel == desiredModel &&
                (standbyReady || standbyWarmingJob?.isActive == true)
            ) {
                // Keep idle standby speaker/duplex synced in place without rebooting PTY or touching settings.json via /model
                if (standbyReady && !activeCallInFlight) {
                    scope.launch {
                        syncStandbyVoiceSettings(desiredDuplex, desiredSpeaker)
                    }
                }
                return
            }
        }

        scope.launch {
            if (!activeCallInFlight) {
                shutdownStandbySync(appCtx)
            } else {
                return@launch
            }
            launchStandbyProcess(appCtx, mode, desiredModel, desiredDuplex, desiredSpeaker)
        }
    }

    /** Re-warms standby PTY with `--model` when target model changes so global settings.json is never overwritten by `/model`. */
    fun syncStandbyModel(context: Context, mode: ExecutionMode, targetModel: String?) {
        val appCtx = context.applicationContext
        val prefs = AppPrefs(appCtx)
        if (!prefs.liveVoicePrewarm || activeCallInFlight) return
        val desiredModel = resolveVoiceModel(prefs, targetModel)
        val desiredWorkspace = prefs.workspaceCwd.ifBlank { "/sdcard" }
        val needsRestart = synchronized(standbyLock) {
            standbyProc?.isAlive == true &&
                standbyMode == mode &&
                standbyWorkspace == desiredWorkspace &&
                standbyModel != desiredModel
        }
        if (!needsRestart) return
        prewarmStandby(appCtx, mode, desiredModel)
    }

    /** Updates speaker/duplex in place when model matches; re-warms with `--model` if model changed. */
    fun notifySettingsChanged(context: Context, mode: ExecutionMode, preferredModel: String? = null) {
        val appCtx = context.applicationContext
        val prefs = AppPrefs(appCtx)
        if (!prefs.liveVoicePrewarm) {
            if (!activeCallInFlight) shutdownStandby(appCtx)
            return
        }
        val desiredModel = resolveVoiceModel(prefs, preferredModel)
        val desiredSpeaker = resolveVoiceSpeaker(prefs)
        val desiredDuplex = prefs.liveVoiceFullDuplex
        val desiredWorkspace = prefs.workspaceCwd.ifBlank { "/sdcard" }
        if (standbyProc?.isAlive == true && standbyMode == mode &&
            standbyWorkspace == desiredWorkspace && standbyModel == desiredModel && standbyReady
        ) {
            if (!activeCallInFlight) {
                scope.launch {
                    syncStandbyVoiceSettings(desiredDuplex, desiredSpeaker)
                }
            }
        } else if (!activeCallInFlight) {
            prewarmStandby(appCtx, mode, desiredModel)
        }
    }

    private fun switchStandbyModelInPlace(targetModel: String, allowDuringCall: Boolean = false): Boolean {
        val cleanTarget = targetModel.trim()
        if (cleanTarget.isEmpty()) return false
        if (standbyModel == cleanTarget) return true
        if (standbyProc?.isAlive != true || (!allowDuringCall && activeCallInFlight)) return false

        val authDeadline = System.currentTimeMillis() + 5_000L
        while (!standbyAuthReady && standbyProc?.isAlive == true && System.currentTimeMillis() < authDeadline) {
            try {
                Thread.sleep(100L)
            } catch (_: InterruptedException) {
                return false
            }
        }
        if (standbyProc?.isAlive != true || !standbyAuthReady) {
            Log.w(TAG, "Skip in-place /model $cleanTarget: standby auth not ready")
            return false
        }

        val os = standbyStdin ?: return false
        standbyModelSwitchConfirmed = false
        standbyModelNoMatch = false
        Log.i(TAG, "In-place switching standby model: $standbyModel -> $cleanTarget")

        writePty(os, "\u001B\u0015")
        try {
            Thread.sleep(120L)
        } catch (_: InterruptedException) {
            return false
        }
        sendSlashCommand(os, "/model $cleanTarget")
        try {
            Thread.sleep(260L)
        } catch (_: InterruptedException) {
            return false
        }
        if (standbyModelNoMatch) {
            Log.w(TAG, "In-place /model $cleanTarget returned No matches; clearing prompt")
            writePty(os, "\u001B\u0015")
            return false
        }
        writePty(os, "\r")

        val confirmDeadline = System.currentTimeMillis() + 1_800L
        while (!standbyModelSwitchConfirmed && !standbyModelNoMatch &&
            standbyProc?.isAlive == true && System.currentTimeMillis() < confirmDeadline
        ) {
            try {
                Thread.sleep(80L)
            } catch (_: InterruptedException) {
                return false
            }
        }
        return if (standbyModelSwitchConfirmed) {
            standbyModel = cleanTarget
            Log.i(TAG, "In-place model switch confirmed: $cleanTarget")
            true
        } else {
            Log.w(TAG, "In-place /model $cleanTarget not confirmed (noMatch=$standbyModelNoMatch); clearing prompt")
            writePty(os, "\u001B\u0015")
            false
        }
    }

    private fun syncStandbyVoiceSettings(fullDuplex: Boolean, speaker: String) {
        synchronized(standbyLock) {
            if (!standbyReady || standbyProc?.isAlive != true || activeCallInFlight) return
            if (standbyConfiguredDuplex != fullDuplex) {
                standbyBridge?.setFullDuplex(fullDuplex)
                sendSlashCommand(standbyStdin, if (fullDuplex) "/voice duplex on" else "/voice duplex off")
                standbyConfiguredDuplex = fullDuplex
                try { Thread.sleep(250L) } catch (_: InterruptedException) {}
            }
            if (!standbyConfiguredSpeaker.equals(speaker, ignoreCase = true)) {
                sendSlashCommand(standbyStdin, "/voice speaker $speaker")
                standbyConfiguredSpeaker = speaker
                try { Thread.sleep(250L) } catch (_: InterruptedException) {}
            }
        }
    }

    private fun launchStandbyProcess(
        appCtx: Context,
        mode: ExecutionMode,
        voiceModel: String,
        fullDuplex: Boolean,
        speaker: String
    ): Long {
        val mySGen = standbyGen.incrementAndGet()
        standbyTuiReady = false
        standbyTrustAccepted = false
        standbyAuthReady = false
        standbyReady = false
        standbyModelSwitchConfirmed = false
        standbyModelNoMatch = false
        standbyConfiguredSpeaker = ""
        standbyConfiguredDuplex = null
        standbyActiveConvId = null
        standbyConversationDirty = false
        standbyScreen.reset()
        synchronized(ptyRollingText) { ptyRollingText.setLength(0) }

        val job = scope.launch {
            try {
                val binSpec = AgyBinaryResolver.resolve(appCtx)
                val ptyHelper = File(appCtx.applicationInfo.nativeLibraryDir, "libptyexec.so")
                val prefs = AppPrefs(appCtx)

                val bridge = LiveVoiceAudioBridge(
                    context = appCtx,
                    initialSpeakerOn = true,
                    onMicConnected = {
                        if (activeCallInFlight) {
                            micConnected = true
                            Log.i(TAG, "Bridge mic connected")
                        }
                    },
                    onSpeakerConnected = {
                        if (activeCallInFlight) {
                            speakerConnected = true
                            Log.i(TAG, "Bridge speaker connected")
                        }
                    },
                    onAiAudioChunk = {
                        if (activeCallInFlight) {
                            onAiSpeakingFrame(activeCallGenSnapshot)
                        }
                    },
                    onBargeInClear = {
                        if (activeCallInFlight) {
                            speakIdleJob?.cancel()
                            _state.update { cur ->
                                if (!cur.isActive || cur.isPausedForCall) cur else cur.copy(
                                    phase = LiveVoicePhase.USER_SPEAKING,
                                    aiAmplitude = 0f,
                                    isToolRunning = false,
                                    activeToolKind = ""
                                )
                            }
                        }
                    },
                    onPhoneCallPauseChanged = { paused ->
                        if (activeCallInFlight) {
                            if (paused) {
                                speakIdleJob?.cancel()
                                val detail = AppI18n.tr("来电暂停", "Paused (call)")
                                _state.update { cur ->
                                    if (!cur.isActive) cur else cur.copy(
                                        isPausedForCall = true,
                                        phase = if (cur.phase == LiveVoicePhase.CONNECTING) cur.phase else LiveVoicePhase.LISTENING,
                                        userAmplitude = 0f,
                                        aiAmplitude = 0f,
                                        statusDetail = detail
                                    )
                                }
                                AgyEngineService.updateLiveVoiceNotification(appCtx, detail)
                            } else {
                                val detail = AppI18n.tr("聆听中", "Listening")
                                _state.update { cur ->
                                    if (!cur.isActive) cur else cur.copy(
                                        isPausedForCall = false,
                                        phase = if (cur.phase == LiveVoicePhase.CONNECTING) cur.phase else LiveVoicePhase.LISTENING,
                                        statusDetail = detail
                                    )
                                }
                                AgyEngineService.updateLiveVoiceNotification(appCtx, detail)
                            }
                        }
                    },
                    onError = { msg ->
                        if (activeCallInFlight) {
                            failCallAndReset(appCtx, activeCallGenSnapshot, msg, killStandby = false)
                        }
                    }
                )
                val bridgePort = bridge.bindServer().getOrThrow()
                if (standbyGen.get() != mySGen) {
                    bridge.shutdownAll()
                    return@launch
                }

                val backup = backupAndInjectPhoneMcp(appCtx, mode)
                if (standbyGen.get() != mySGen) {
                    restoreMcpBackup(backup)
                    bridge.shutdownAll()
                    return@launch
                }

                val tmpDir = File(appCtx.cacheDir, "tmp").apply { mkdirs() }
                val logFile = File(tmpDir, "live_voice_${System.currentTimeMillis()}.log").apply {
                    runCatching {
                        createNewFile()
                        setReadable(true, false)
                        setWritable(true, false)
                    }
                }

                val certFile = ensureCaCert(appCtx)
                val workspace = prefs.workspaceCwd.ifBlank { "/sdcard" }
                val trustedDirs = buildList {
                    add(workspace)
                    add("/sdcard")
                    add("/storage/emulated/0")
                    add("/data/adb/agy-root/tmp")
                    add(tmpDir.absolutePath)
                }.distinct()
                val settingsJson = JSONObject().apply {
                    put("trustedWorkspaces", JSONArray(trustedDirs))
                    put("allowNonWorkspaceAccess", true)
                    put("toolPermission", "always-proceed")
                    put("enableTerminalSandbox", false)
                }.toString()

                val agyArgs = mutableListOf<String>().apply {
                    addAll(binSpec.commandPrefix)
                    add("--no-server")
                    if (prefs.autoApprovePermissions) add("--dangerously-skip-permissions")
                    add("--model")
                    add(voiceModel)
                    add("--settings")
                    add(settingsJson)
                    add("--log-file")
                    add(logFile.absolutePath)
                }

                val proc = if (mode == ExecutionMode.ROOT) {
                    val ptyCmd = buildList {
                        add(ptyHelper.absolutePath)
                        add("--cols"); add("220")
                        add("--rows"); add("60")
                        add("--")
                        addAll(agyArgs)
                    }.joinToString(" ") { shellEscape(it) }

                    val script = buildString {
                        append("mkdir -p /data/adb/agy-root/bin /data/adb/agy-root/tmp /data/adb/agy-root/.gemini/config /data/adb/agy-root/.gemini/antigravity-cli && ")
                        append(BundledTools.rootToolsInitShellSnippet(appCtx, ::shellEscape)).append(" && ")
                        append("touch ").append(shellEscape(logFile.absolutePath)).append(" && chmod 666 ").append(shellEscape(logFile.absolutePath)).append(" && ")
                        append("cd ").append(shellEscape(workspace)).append(" 2>/dev/null || cd /data/adb/agy-root/tmp; ")
                        append("export HOME=/data/adb/agy-root TMPDIR=/data/adb/agy-root/tmp ")
                        append("SHELL=/data/adb/agy-root/bin/bash ")
                        append("PATH=/data/adb/agy-root/bin:/data/adb/ksu/bin:/product/bin:/system_ext/bin:/system/bin:/system/xbin:/vendor/bin ")
                        append("TERM=xterm-256color LANG=en_US.UTF-8 ")
                        append("SSL_CERT_FILE=").append(shellEscape(certFile.absolutePath)).append(" ")
                        append("ANTIGRAVITY_MIC=").append(shellEscape("127.0.0.1:$bridgePort")).append(" ")
                        append("AGY_PHONE_CTL_EP=").append(shellEscape(File(appCtx.cacheDir, "phone_ctl_endpoint.json").absolutePath)).append(" ")
                        if (prefs.proxyUrl.isNotBlank()) {
                            val p = shellEscape(prefs.proxyUrl)
                            append("HTTP_PROXY=").append(p).append(" HTTPS_PROXY=").append(p).append(" ALL_PROXY=").append(p).append(" ")
                        }
                        if (prefs.apiKey.isNotBlank()) {
                            append("GEMINI_API_KEY=").append(shellEscape(prefs.apiKey)).append(" ")
                        }
                        if (prefs.gcpProject.isNotBlank()) {
                            append("GOOGLE_CLOUD_PROJECT=").append(shellEscape(prefs.gcpProject)).append(" ")
                        }
                        if (prefs.gcpLocation.isNotBlank()) {
                            append("GOOGLE_CLOUD_LOCATION=").append(shellEscape(prefs.gcpLocation)).append(" ")
                        }
                        append("; echo -1000 > /proc/$$/oom_score_adj 2>/dev/null || true")
                        append("; echo agy_voice_root > /sys/power/wake_lock 2>/dev/null || true")
                        append("; exec ").append(ptyCmd)
                    }
                    standbyWakeLockHeld = true
                    ProcessBuilder("/system/bin/su", "-M", "-c", script)
                        .redirectErrorStream(true)
                        .start()
                } else {
                    val homeDir = File(appCtx.filesDir, "home").apply { mkdirs() }
                    val binDir = BundledTools.ensureNormalToolsBin(appCtx, homeDir)
                    val fullCmd = buildList {
                        add(ptyHelper.absolutePath)
                        add("--cols"); add("220")
                        add("--rows"); add("60")
                        add("--")
                        addAll(agyArgs)
                    }
                    val workDir = File(workspace).takeIf { it.isDirectory && it.canRead() } ?: homeDir
                    ProcessBuilder(fullCmd).apply {
                        directory(workDir)
                        redirectErrorStream(true)
                        val env = environment()
                        env["HOME"] = homeDir.absolutePath
                        env["TMPDIR"] = tmpDir.absolutePath
                        env["SSL_CERT_FILE"] = certFile.absolutePath
                        env["SHELL"] = File(binDir, "bash").absolutePath
                        env["PATH"] = "${binDir.absolutePath}:/product/bin:/system_ext/bin:/system/bin:/system/xbin:/vendor/bin"
                        env["TERM"] = "xterm-256color"
                        env["LANG"] = "en_US.UTF-8"
                        env["ANTIGRAVITY_MIC"] = "127.0.0.1:$bridgePort"
                        env["AGY_PHONE_CTL_EP"] = File(appCtx.cacheDir, "phone_ctl_endpoint.json").absolutePath
                        env["AGY_BASH"] = File(binDir, "bash").absolutePath
                        env["AGY_JQ"] = File(binDir, "jq").absolutePath
                        env["AGY_BUSYBOX"] = File(appCtx.applicationInfo.nativeLibraryDir, "libbusybox.so").absolutePath
                        env["AGY_PHONE_CTL_SCRIPT"] = File(binDir, "phone-ctl.sh").absolutePath
                        if (prefs.proxyUrl.isNotBlank()) {
                            env["HTTP_PROXY"] = prefs.proxyUrl
                            env["HTTPS_PROXY"] = prefs.proxyUrl
                            env["ALL_PROXY"] = prefs.proxyUrl
                        }
                        if (prefs.apiKey.isNotBlank()) {
                            env["GEMINI_API_KEY"] = prefs.apiKey
                        }
                        if (prefs.gcpProject.isNotBlank()) {
                            env["GOOGLE_CLOUD_PROJECT"] = prefs.gcpProject
                        }
                        if (prefs.gcpLocation.isNotBlank()) {
                            env["GOOGLE_CLOUD_LOCATION"] = prefs.gcpLocation
                        }
                    }.start()
                }

                if (standbyGen.get() != mySGen) {
                    runCatching { proc.outputStream.close() }
                    runCatching { proc.destroyForcibly() }
                    restoreMcpBackup(backup)
                    runCatching { logFile.delete() }
                    bridge.shutdownAll()
                    return@launch
                }

                synchronized(standbyLock) {
                    standbyBridge = bridge
                    standbyProc = proc
                    standbyStdin = proc.outputStream
                    standbyMode = mode
                    standbyModel = voiceModel
                    standbyWorkspace = workspace
                    standbyLogFile = logFile
                    standbyMcpBackup = backup
                }

                standbyStdoutJob = scope.launch { readPtyOutput(proc, mySGen, appCtx) }
                standbyLogTailJob = scope.launch { tailStructuredLog(logFile, mySGen, appCtx) }

                // Wait for TUI prompt (? for shortcuts)
                val readyDeadline = System.currentTimeMillis() + 22_000L
                while (standbyGen.get() == mySGen && !standbyTuiReady && System.currentTimeMillis() < readyDeadline) {
                    delay(150L)
                }
                if (standbyGen.get() != mySGen) return@launch
                if (!standbyTuiReady) {
                    Log.w(TAG, "Standby timed out waiting for TUI prompt")
                    shutdownStandbySync(appCtx, expectedGen = mySGen)
                    return@launch
                }

                // Wait for Experiments refreshed after login (max 9s)
                val authDeadline = System.currentTimeMillis() + 9_000L
                while (standbyGen.get() == mySGen && !standbyAuthReady && System.currentTimeMillis() < authDeadline) {
                    delay(150L)
                }
                if (standbyGen.get() != mySGen) return@launch
                delay(250L)

                // Dismiss startup banner and pre-apply duplex & speaker
                writePty(standbyStdin, "\u001b")
                delay(200L)
                sendSlashCommand(standbyStdin, if (fullDuplex) "/voice duplex on" else "/voice duplex off")
                standbyConfiguredDuplex = fullDuplex
                delay(350L)
                sendSlashCommand(standbyStdin, "/voice speaker $speaker")
                standbyConfiguredSpeaker = speaker
                delay(300L)

                if (standbyGen.get() == mySGen && standbyProc?.isAlive == true) {
                    standbyReady = true
                    Log.i(TAG, "Standby ready (mode=$mode, model=$voiceModel, speaker=$speaker, duplex=$fullDuplex)")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Standby launch failed: ${e.message}")
                if (standbyGen.get() == mySGen) {
                    shutdownStandbySync(appCtx, expectedGen = mySGen)
                }
            }
        }
        standbyWarmingJob = job
        return mySGen
    }

    /** Starts a live voice call using warm standby (~1–2s) when ready, or cold boot otherwise. */
    fun startSession(
        context: Context,
        mode: ExecutionMode,
        resumeSessionId: String? = null,
        isAcpStreaming: Boolean = false,
        preferredModel: String? = null
    ) {
        val appCtx = context.applicationContext
        if (_state.value.isActive) {
            Log.i(TAG, "Live voice already active; ignoring duplicate startSession")
            return
        }
        if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            emitError(AppI18n.tr("未授予麦克风权限", "Microphone permission not granted"))
            return
        }
        val binSpec = AgyBinaryResolver.resolve(appCtx)
        if (!binSpec.isAvailable) {
            emitError(AppI18n.tr("尚未检测到本地 CLI 内核，请在「版本」中下载安装", "Local CLI kernel not found. Install it under Versions first."))
            return
        }
        if (!File(appCtx.applicationInfo.nativeLibraryDir, "libptyexec.so").exists()) {
            emitError(AppI18n.tr("缺少 PTY 组件 libptyexec.so", "Missing PTY helper libptyexec.so"))
            return
        }

        AudioCaptureHelper.cancelRecording()

        val prefs = AppPrefs(appCtx)
        val fullDuplex = prefs.liveVoiceFullDuplex
        val voiceModel = resolveVoiceModel(prefs, preferredModel)
        val desiredSpeaker = resolveVoiceSpeaker(prefs)
        val desiredWorkspace = prefs.workspaceCwd.ifBlank { "/sdcard" }
        val modelLabel = OrchestratorModelCatalog.formatModelWithEffort(voiceModel, voiceModel)
        val usePrewarm = prefs.liveVoicePrewarm
        val safeResumeId = resumeSessionId?.trim()?.takeIf {
            it.isNotEmpty() && !isAcpStreaming && Regex("^[A-Za-z0-9_-]{4,80}$").matches(it)
        }

        val myCallGen = callGen.incrementAndGet()
        activeCallGenSnapshot = myCallGen
        activeCallInFlight = true
        activeCallUsingStandby = usePrewarm
        speakerConnected = false
        micConnected = false
        voiceSessionStarted = false
        activeVoiceSessionId = null
        callRequestedResumeId = safeResumeId
        callBaselineLines = emptyList()
        callBaselineLineCount = 0
        callStartMarkerCount = 0
        callHadNewInteraction = false
        callHadToolHandoff = false
        callTranscriptInsights = TranscriptInsights()
        ptyDeferredExtractJob?.cancel()
        ptyDeferredExtractJob = null

        _state.value = LiveVoiceState(
            phase = LiveVoicePhase.CONNECTING,
            isMuted = false,
            isSpeakerOn = true,
            isFullDuplex = fullDuplex,
            startedAtMs = System.currentTimeMillis(),
            conversationId = safeResumeId,
            requestedResumeId = safeResumeId,
            hasNewInteraction = false,
            hadToolHandoff = false,
            voiceName = desiredSpeaker,
            modelLabel = modelLabel,
            statusDetail = AppI18n.tr("连接中", "Connecting")
        )
        AgyEngineService.setLiveVoiceActive(appCtx, active = true, status = AppI18n.tr("连接中", "Connecting"))

        callDriverJob?.cancel()
        callDriverJob = scope.launch {
            try {
                // Ensure a matching standby is running (restart with session-only --model on mismatch so global settings.json stays untouched)
                val matchingAlive = standbyProc?.isAlive == true &&
                    standbyBridge != null &&
                    standbyMode == mode &&
                    standbyWorkspace == desiredWorkspace &&
                    standbyModel == voiceModel

                if (!matchingAlive) {
                    shutdownStandbySync(appCtx)
                    if (callGen.get() != myCallGen) return@launch
                    launchStandbyProcess(appCtx, mode, voiceModel, fullDuplex, desiredSpeaker)
                }

                // Wait for standbyReady (0ms when already prewarmed!)
                val waitDeadline = System.currentTimeMillis() + 32_000L
                while (callGen.get() == myCallGen && !standbyReady && System.currentTimeMillis() < waitDeadline) {
                    if (standbyWarmingJob?.isActive != true && !standbyReady) break
                    delay(80L)
                }
                if (callGen.get() != myCallGen) return@launch

                val bridge = standbyBridge
                val stdin = standbyStdin
                if (!standbyReady || bridge == null || stdin == null || standbyProc?.isAlive != true) {
                    failCallAndReset(
                        appCtx,
                        myCallGen,
                        AppI18n.tr("语音引擎启动失败，请重试", "Voice engine failed to start. Please retry."),
                        killStandby = true
                    )
                    return@launch
                }

                // Activate real mic/speaker hardware with AEC now
                val actRes = bridge.activateAudio(speakerOn = true, muted = false, fullDuplex = fullDuplex)
                if (actRes.isFailure) {
                    failCallAndReset(
                        appCtx,
                        myCallGen,
                        actRes.exceptionOrNull()?.message ?: AppI18n.tr("音频启动失败", "Failed to start audio"),
                        killStandby = !usePrewarm
                    )
                    return@launch
                }

                // Mirror RMS amplitudes while call is active
                ampJob?.cancel()
                ampJob = scope.launch {
                    launch {
                        bridge.userAmplitude.collect { uAmp ->
                            if (callGen.get() == myCallGen) {
                                _state.update { cur ->
                                    if (!cur.isActive || cur.userAmplitude == uAmp) cur
                                    else cur.copy(userAmplitude = uAmp)
                                }
                            }
                        }
                    }
                    launch {
                        bridge.aiAmplitude.collect { aAmp ->
                            if (callGen.get() == myCallGen) {
                                _state.update { cur ->
                                    if (!cur.isActive || cur.aiAmplitude == aAmp) cur
                                    else cur.copy(aiAmplitude = aAmp)
                                }
                            }
                        }
                    }
                }

                // Ensure latest duplex & speaker settings are applied in place (model is already pinned via --model)
                if (standbyConfiguredDuplex != fullDuplex) {
                    sendSlashCommand(stdin, if (fullDuplex) "/voice duplex on" else "/voice duplex off")
                    standbyConfiguredDuplex = fullDuplex
                    delay(260L)
                }
                if (!standbyConfiguredSpeaker.equals(desiredSpeaker, ignoreCase = true)) {
                    sendSlashCommand(stdin, "/voice speaker $desiredSpeaker")
                    standbyConfiguredSpeaker = desiredSpeaker
                    delay(260L)
                }
                if (callGen.get() != myCallGen) return@launch

                // Route to target existing conversation (/resume <id>) or ensure a fresh one (/new)
                if (safeResumeId != null) {
                    val baseLines = readVoiceChatLinesDirect(appCtx, mode, safeResumeId)
                    callBaselineLines = baseLines
                    callBaselineLineCount = baseLines.size
                    if (standbyActiveConvId != safeResumeId) {
                        standbyResumeNotFoundId = null
                        sendSlashCommand(stdin, "/resume $safeResumeId")
                        val swStart = System.currentTimeMillis()
                        val swDeadline = swStart + 2_200L
                        var sentSwEnter = false
                        while (
                            callGen.get() == myCallGen &&
                            standbyActiveConvId != safeResumeId &&
                            standbyResumeNotFoundId != safeResumeId &&
                            System.currentTimeMillis() < swDeadline
                        ) {
                            if (!sentSwEnter && System.currentTimeMillis() - swStart > 650L) {
                                writePty(stdin, "\r")
                                sentSwEnter = true
                            }
                            delay(80L)
                        }
                        if (callGen.get() != myCallGen) return@launch
                        delay(if (standbyResumeNotFoundId == safeResumeId) 0L else 200L)
                    }
                    standbyConversationDirty = true
                } else {
                    callBaselineLines = emptyList()
                    callBaselineLineCount = 0
                    if (standbyConversationDirty) {
                        val prevCid = standbyActiveConvId
                        sendSlashCommand(stdin, "/new")
                        val newStart = System.currentTimeMillis()
                        val newDeadline = newStart + 2_000L
                        var sentNewEnter = false
                        while (callGen.get() == myCallGen && standbyActiveConvId == prevCid && System.currentTimeMillis() < newDeadline) {
                            if (!sentNewEnter && System.currentTimeMillis() - newStart > 650L) {
                                writePty(stdin, "\r")
                                sentNewEnter = true
                            }
                            delay(80L)
                        }
                        if (callGen.get() != myCallGen) return@launch
                        standbyConversationDirty = false
                        delay(200L)
                    }
                }
                if (callGen.get() != myCallGen) return@launch

                // Snapshot existing start markers so reused warm standby never leaks previous calls
                callStartMarkerCount = standbyScreen.countVoiceChatStarts()
                // Fire /voice live directly on the warm PTY (~1–2s connect!)
                sendSlashCommand(stdin, "/voice live")

                var waited = 0L
                while (callGen.get() == myCallGen && !speakerConnected && !voiceSessionStarted && waited < 1_200L) {
                    delay(100L)
                    waited += 100L
                }
                if (callGen.get() != myCallGen) return@launch
                if (!speakerConnected && !voiceSessionStarted) {
                    Log.i(TAG, "Speaker not connected yet; sending fallback Enter")
                    writePty(stdin, "\r")
                }

                waited = 0L
                while (callGen.get() == myCallGen && !speakerConnected && !voiceSessionStarted && waited < 3_000L) {
                    delay(150L)
                    waited += 150L
                }
                if (callGen.get() != myCallGen) return@launch
                if (!speakerConnected && !voiceSessionStarted) {
                    Log.i(TAG, "Retrying /voice live once")
                    writePty(stdin, "\u001b")
                    delay(200L)
                    sendSlashCommand(stdin, "/voice live")
                }

                waited = 0L
                while (callGen.get() == myCallGen && !voiceSessionStarted && waited < 14_000L) {
                    delay(150L)
                    waited += 150L
                }
                if (callGen.get() != myCallGen) return@launch
                if (!voiceSessionStarted && !speakerConnected) {
                    failCallAndReset(
                        appCtx,
                        myCallGen,
                        AppI18n.tr("无法连接到实时语音服务，请检查网络或账号登录状态", "Could not connect to live voice service. Check network or login."),
                        killStandby = !usePrewarm
                    )
                    return@launch
                }
                if (_state.value.phase == LiveVoicePhase.CONNECTING) {
                    _state.update { cur ->
                        if (cur.phase != LiveVoicePhase.CONNECTING) cur
                        else {
                            val detail = if (cur.isPausedForCall) {
                                AppI18n.tr("来电暂停", "Paused (call)")
                            } else {
                                AppI18n.tr("聆听中", "Listening")
                            }
                            cur.copy(phase = LiveVoicePhase.LISTENING, statusDetail = detail)
                        }
                    }
                    val notifDetail = if (_state.value.isPausedForCall) {
                        AppI18n.tr("来电暂停", "Paused (call)")
                    } else {
                        AppI18n.tr("聆听中", "Listening")
                    }
                    AgyEngineService.updateLiveVoiceNotification(appCtx, notifDetail)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "startSession failed: ${e.message}", e)
                if (callGen.get() == myCallGen) {
                    failCallAndReset(
                        appCtx,
                        myCallGen,
                        e.message ?: AppI18n.tr("启动实时语音失败", "Failed to start live voice"),
                        killStandby = !usePrewarm
                    )
                }
            }
        }
    }

    private suspend fun readPtyOutput(proc: Process, mySGen: Long, appCtx: Context) {
        val buf = CharArray(4096)
        try {
            val reader = InputStreamReader(proc.inputStream, StandardCharsets.UTF_8)
            while (scope.isActive && standbyGen.get() == mySGen) {
                val n = runCatching { reader.read(buf) }.getOrDefault(-1)
                if (n < 0) break
                if (n == 0) continue
                val chunk = String(buf, 0, n)
                standbyScreen.feed(chunk)
                val clean = ANSI_OSC_REGEX.replace(ANSI_CSI_REGEX.replace(chunk, ""), "")
                val snapshot = synchronized(ptyRollingText) {
                    ptyRollingText.append(clean)
                    if (ptyRollingText.length > 16_384) {
                        ptyRollingText.delete(0, ptyRollingText.length - 12_288)
                    }
                    ptyRollingText.toString()
                }
                if (clean.contains("Model set to ", ignoreCase = true)) {
                    standbyModelSwitchConfirmed = true
                }
                if (clean.contains("No matches", ignoreCase = true)) {
                    standbyModelNoMatch = true
                }
                if (!standbyTuiReady) {
                    if (!standbyTrustAccepted && snapshot.contains("trust the contents", ignoreCase = true)) {
                        standbyTrustAccepted = true
                        standbyTuiReady = false
                        synchronized(ptyRollingText) { ptyRollingText.setLength(0) }
                        Log.i(TAG, "Accepting workspace trust prompt via PTY")
                        writePty(standbyStdin, "\r")
                    } else if (clean.contains("? for shortcuts", ignoreCase = true) ||
                        snapshot.contains("? for shortcuts", ignoreCase = true)
                    ) {
                        standbyTuiReady = true
                        Log.i(TAG, "Standby PTY TUI prompt ready")
                    }
                }
                if (activeCallInFlight && clean.contains("Calling MCP tool", ignoreCase = true)) {
                    callHadToolHandoff = true
                    callHadNewInteraction = true
                    standbyConversationDirty = true
                    _state.update { cur ->
                        if (!cur.isActive) cur else cur.copy(
                            phase = LiveVoicePhase.THINKING,
                            isToolRunning = true,
                            activeToolKind = "mcp",
                            hasNewInteraction = true,
                            hadToolHandoff = true,
                            statusDetail = AppI18n.tr("控机中", "Controlling phone")
                        )
                    }
                }
                if (activeCallInFlight && voiceSessionStarted) {
                    val myCG = activeCallGenSnapshot
                    if (!standbyScreen.isCursorHidden()) {
                        ptyDeferredExtractJob?.cancel()
                        ptyDeferredExtractJob = null
                        emitLivePtyLines(myCG)
                    } else if (ptyDeferredExtractJob?.isActive != true) {
                        ptyDeferredExtractJob = scope.launch {
                            delay(45L)
                            if (callGen.get() == myCG && activeCallInFlight && voiceSessionStarted) {
                                emitLivePtyLines(myCG)
                            }
                        }
                    }
                }
                if (clean.contains("Couldn't open the microphone", ignoreCase = true) ||
                    clean.contains("Unknown voice", ignoreCase = true)
                ) {
                    Log.w(TAG, "PTY notice: ${clean.take(200).replace('\n', ' ')}")
                }
            }
        } catch (_: Exception) {
        } finally {
            val rc = runCatching { proc.waitFor() }.getOrDefault(-1)
            if (standbyGen.get() == mySGen) {
                Log.w(TAG, "Standby PTY exited (rc=$rc)")
                standbyReady = false
                if (activeCallInFlight) {
                    failCallAndReset(
                        appCtx,
                        activeCallGenSnapshot,
                        if (voiceSessionStarted) {
                            AppI18n.tr("语音会话已断开 (code=$rc)", "Voice session disconnected (code=$rc)")
                        } else {
                            AppI18n.tr("语音引擎启动失败 (code=$rc)", "Voice engine failed to start (code=$rc)")
                        },
                        killStandby = true
                    )
                } else {
                    shutdownStandbySync(appCtx, expectedGen = mySGen)
                }
            }
        }
    }

    private suspend fun tailStructuredLog(logFile: File, mySGen: Long, appCtx: Context) {
        var offset = 0L
        val partial = StringBuilder()
        while (scope.isActive && standbyGen.get() == mySGen) {
            try {
                if (logFile.exists() && logFile.canRead()) {
                    val len = logFile.length()
                    if (len > offset) {
                        RandomAccessFile(logFile, "r").use { raf ->
                            raf.seek(offset)
                            val chunkLen = (len - offset).coerceAtMost(65_536L).toInt()
                            val bytes = ByteArray(chunkLen)
                            val n = raf.read(bytes)
                            if (n > 0) {
                                offset += n
                                partial.append(String(bytes, 0, n, StandardCharsets.UTF_8))
                                var nl = partial.indexOf("\n")
                                while (nl >= 0) {
                                    val line = partial.substring(0, nl).trim()
                                    partial.delete(0, nl + 1)
                                    if (line.isNotEmpty()) {
                                        parseLogLine(line, mySGen, appCtx)
                                    }
                                    nl = partial.indexOf("\n")
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
            delay(140L)
        }
    }

    private fun parseLogLine(line: String, mySGen: Long, appCtx: Context) {
        if (standbyGen.get() != mySGen) return
        when {
            line.contains("Experiments refreshed after login") -> {
                standbyAuthReady = true
            }
            line.contains("Switching model in session ") -> {
                standbyModelSwitchConfirmed = true
            }
            line.contains("Streaming conversation ") -> {
                val scid = STREAMING_CONV_REGEX.find(line)?.groupValues?.get(1)
                if (!scid.isNullOrBlank()) {
                    standbyActiveConvId = scid
                    if (standbyResumeNotFoundId == scid) standbyResumeNotFoundId = null
                }
            }
            line.contains("GetConversationDetail: conversation ") && line.contains("not found locally") -> {
                val missing = line.substringAfter("GetConversationDetail: conversation ")
                    .substringBefore(" ")
                    .trim()
                if (missing.isNotEmpty()) {
                    standbyResumeNotFoundId = missing
                    Log.w(TAG, "Target resume conversation not found locally: $missing")
                }
            }
            line.contains("voice_session_start") -> {
                if (!activeCallInFlight) return
                voiceSessionStarted = true
                activeVoiceSessionId = SESSION_ID_REGEX.find(line)?.groupValues?.get(1)
                val cid = CONV_ID_REGEX.find(line)?.groupValues?.get(1)
                if (!cid.isNullOrBlank()) {
                    standbyActiveConvId = cid
                }
                val vName = VOICE_NAME_REGEX.find(line)?.groupValues?.get(1).orEmpty()
                Log.i(TAG, "voice_session_start conv=$cid sessionId=$activeVoiceSessionId voice=$vName")
                val pausedNow = _state.value.isPausedForCall
                val detail = if (pausedNow) AppI18n.tr("来电暂停", "Paused (call)") else AppI18n.tr("聆听中", "Listening")
                _state.update { cur ->
                    if (!cur.isActive) cur else cur.copy(
                        phase = LiveVoicePhase.LISTENING,
                        conversationId = cid ?: cur.conversationId,
                        voiceName = vName.ifBlank { cur.voiceName },
                        statusDetail = detail
                    )
                }
                AgyEngineService.updateLiveVoiceNotification(appCtx, detail)
                if (!cid.isNullOrBlank()) {
                    startTranscriptPolling(appCtx, cid, activeCallGenSnapshot)
                }
            }
            line.contains("type:SPEECH_STARTED") -> {
                if (!activeCallInFlight) return
                speakIdleJob?.cancel()
                _state.update { cur ->
                    if (!cur.isActive || cur.isPausedForCall) cur else cur.copy(
                        phase = LiveVoicePhase.USER_SPEAKING,
                        isToolRunning = false,
                        activeToolKind = "",
                        statusDetail = AppI18n.tr("你在说话", "Speaking")
                    )
                }
            }
            line.contains("type:SPEECH_ENDED") -> {
                if (!activeCallInFlight) return
                _state.update { cur ->
                    if (!cur.isActive || cur.isPausedForCall) cur else cur.copy(
                        phase = LiveVoicePhase.THINKING,
                        statusDetail = AppI18n.tr("思考中", "Thinking")
                    )
                }
                refreshTranscriptOnce(appCtx, activeCallGenSnapshot)
            }
            line.contains("event voice_handoff") -> {
                if (!activeCallInFlight) return
                callHadToolHandoff = true
                callHadNewInteraction = true
                standbyConversationDirty = true
                _state.update { cur ->
                    if (!cur.isActive) cur else cur.copy(
                        isToolRunning = false,
                        activeToolKind = "",
                        hasNewInteraction = true,
                        hadToolHandoff = true,
                        statusDetail = if (cur.isPausedForCall) cur.statusDetail else AppI18n.tr("准备回复", "Preparing reply")
                    )
                }
                refreshTranscriptOnce(appCtx, activeCallGenSnapshot)
            }
            line.contains("event voice_barge_in") -> {
                if (!activeCallInFlight) return
                speakIdleJob?.cancel()
                _state.update { cur ->
                    if (!cur.isActive || cur.isPausedForCall) cur else cur.copy(
                        phase = LiveVoicePhase.USER_SPEAKING,
                        isToolRunning = false,
                        activeToolKind = "",
                        bargeInCount = cur.bargeInCount + 1,
                        statusDetail = AppI18n.tr("已打断", "Interrupted")
                    )
                }
            }
            line.contains("live_voice_start_failed") -> {
                if (!activeCallInFlight) return
                val reason = line.substringAfter("live_voice_start_failed").trim().take(120)
                failCallAndReset(
                    appCtx,
                    activeCallGenSnapshot,
                    if (reason.isNotBlank()) {
                        AppI18n.tr("实时语音启动失败: $reason", "Live voice failed: $reason")
                    } else {
                        AppI18n.tr("实时语音启动失败", "Live voice failed to start")
                    },
                    killStandby = false
                )
            }
            line.contains("voice_session_end") -> {
                val endSid = SESSION_ID_REGEX.find(line)?.groupValues?.get(1)
                val endReason = END_REASON_REGEX.find(line)?.groupValues?.get(1).orEmpty()
                if (shouldStopOnVoiceSessionEnd(activeCallInFlight, voiceSessionStarted, activeVoiceSessionId, endSid)) {
                    Log.i(TAG, "Remote voice_session_end received (sessionId=$endSid, reason=$endReason); stopping call")
                    stopSession(appCtx)
                } else {
                    Log.i(TAG, "Ignoring stale/inactive voice_session_end (sessionId=$endSid, active=$activeVoiceSessionId, reason=$endReason)")
                }
            }
        }
    }

    private fun readTranscriptInsightsDirect(
        appCtx: Context,
        mode: ExecutionMode,
        convId: String
    ): TranscriptInsights {
        val cleanId = convId.trim()
        if (!Regex("^[A-Za-z0-9_-]{4,80}$").matches(cleanId)) return TranscriptInsights()
        val rel = ".gemini/antigravity-cli/brain/$cleanId/.system_generated/logs/transcript.jsonl"
        val (exists, content) = runCatching { readConfigFile(appCtx, mode, rel) }
            .getOrDefault(false to "")
        if (!exists || content.isBlank()) return TranscriptInsights()
        val syntheticOut = HashSet<String>()
        val answersOut = ArrayList<String>()
        content.lineSequence().forEach { line ->
            val hasCtx = line.contains("<talker_agent_context>")
            val hasPlanner = line.contains("\"PLANNER_RESPONSE\"")
            if (!hasCtx && !hasPlanner) return@forEach
            runCatching {
                val obj = JSONObject(line)
                if (hasCtx) {
                    val rawContent = obj.optString("content", "")
                    val startTag = "<talker_agent_context>"
                    val endTag = "</talker_agent_context>"
                    var searchFrom = 0
                    while (true) {
                        val sIdx = rawContent.indexOf(startTag, startIndex = searchFrom)
                        if (sIdx < 0) break
                        val bodyStart = sIdx + startTag.length
                        val eIdx = rawContent.indexOf(endTag, startIndex = bodyStart)
                        val body = if (eIdx >= 0) rawContent.substring(bodyStart, eIdx) else rawContent.substring(bodyStart)
                        body.lineSequence().forEach { entryLine ->
                            val m = SYNTHETIC_USER_LINE_REGEX.matchEntire(entryLine.trim()) ?: return@forEach
                            val key = normalizeVoiceQueryKey(m.groupValues[1])
                            if (key.isNotEmpty()) syntheticOut.add(key)
                        }
                        if (eIdx < 0) break
                        searchFrom = eIdx + endTag.length
                    }
                }
                if (hasPlanner && obj.optString("type").equals("PLANNER_RESPONSE", ignoreCase = true)) {
                    val ans = obj.optString("content", "").trim()
                    if (ans.isNotEmpty()) {
                        answersOut.add(ans)
                    }
                }
            }
        }
        return TranscriptInsights(syntheticQueries = syntheticOut, plannerAnswers = answersOut)
    }

    private fun emitLivePtyLines(myCallGen: Long) {
        if (callGen.get() != myCallGen || !activeCallInFlight || !voiceSessionStarted) return
        val rawLive = standbyScreen.extractLiveVoiceLines(minStartCount = callStartMarkerCount + 1)
        val insights = callTranscriptInsights
        val filtered = applyTranscriptInsights(rawLive, insights.syntheticQueries, insights.plannerAnswers)
        if (filtered.isEmpty()) return
        val combined = if (callBaselineLines.isEmpty()) filtered else callBaselineLines + filtered
        callHadNewInteraction = true
        standbyConversationDirty = true
        val activeTool = filtered.lastOrNull { it.role == "ROLE_TOOL" && it.isActive }
        val tail = filtered.lastOrNull()
        val tailActiveTool = tail != null && tail.role == "ROLE_TOOL" && tail.isActive
        val tailActiveThought = tail != null && tail.role == "ROLE_THOUGHT" && tail.isActive
        _state.update { cur ->
            if (!cur.isActive) cur
            else {
                val nextToolRunning = when {
                    tailActiveTool -> true
                    cur.phase == LiveVoicePhase.SPEAKING -> false
                    activeTool == null -> false
                    else -> cur.isToolRunning
                }
                val nextToolKind = when {
                    tailActiveTool -> tail!!.toolKind
                    !nextToolRunning -> ""
                    activeTool != null -> activeTool.toolKind
                    else -> cur.activeToolKind
                }
                val nextPhase = when {
                    cur.phase == LiveVoicePhase.SPEAKING -> cur.phase
                    tailActiveTool || tailActiveThought -> LiveVoicePhase.THINKING
                    else -> cur.phase
                }
                val nextDetail = when {
                    nextPhase == LiveVoicePhase.THINKING && nextToolRunning -> when (nextToolKind) {
                        "search" -> AppI18n.tr("搜索中", "Searching")
                        "fetch" -> AppI18n.tr("查询中", "Fetching")
                        "read" -> AppI18n.tr("读取中", "Reading")
                        "edit" -> AppI18n.tr("编辑中", "Editing")
                        "mcp" -> AppI18n.tr("控机中", "Controlling phone")
                        else -> AppI18n.tr("执行中", "Running")
                    }
                    nextPhase == LiveVoicePhase.THINKING && !nextToolRunning -> AppI18n.tr("思考中", "Thinking")
                    else -> cur.statusDetail
                }
                if (cur.hasNewInteraction &&
                    cur.transcriptLines == combined &&
                    cur.isToolRunning == nextToolRunning &&
                    cur.activeToolKind == nextToolKind &&
                    cur.phase == nextPhase &&
                    cur.statusDetail == nextDetail
                ) {
                    cur
                } else {
                    cur.copy(
                        hasNewInteraction = true,
                        transcriptLines = combined,
                        isToolRunning = nextToolRunning,
                        activeToolKind = nextToolKind,
                        phase = nextPhase,
                        statusDetail = nextDetail
                    )
                }
            }
        }
    }

    private fun startTranscriptPolling(appCtx: Context, convId: String, myCallGen: Long) {
        transcriptPollJob?.cancel()
        transcriptPollJob = scope.launch {
            while (scope.isActive && callGen.get() == myCallGen && activeCallInFlight) {
                val nextInsights = readTranscriptInsightsDirect(appCtx, standbyMode, convId)
                if (callGen.get() == myCallGen && nextInsights != callTranscriptInsights) {
                    callTranscriptInsights = nextInsights
                    emitLivePtyLines(myCallGen)
                }
                val lines = readVoiceChatLinesDirect(appCtx, standbyMode, convId)
                if (callGen.get() == myCallGen) {
                    val hasNew = lines.size > callBaselineLineCount
                    if (hasNew) {
                        callHadNewInteraction = true
                        standbyConversationDirty = true
                        val jsonDialogCount = lines.count { it.role == "ROLE_USER" || it.role == "ROLE_VOICE" }
                        _state.update { cur ->
                            if (!cur.isActive) cur
                            else if (cur.transcriptLines.any { it.role == "ROLE_THOUGHT" || it.role == "ROLE_TOOL" || it.isBackendWritten }) cur
                            else if (cur.hasNewInteraction && cur.transcriptLines == lines) cur
                            else {
                                val curDialogCount = cur.transcriptLines.count { it.role == "ROLE_USER" || it.role == "ROLE_VOICE" }
                                if (jsonDialogCount <= curDialogCount) cur
                                else cur.copy(
                                    hasNewInteraction = true,
                                    transcriptLines = lines
                                )
                            }
                        }
                    }
                }
                delay(if (standbyMode == ExecutionMode.ROOT) 550L else 350L)
            }
        }
    }

    private fun refreshTranscriptOnce(appCtx: Context, myCallGen: Long) {
        val cid = _state.value.conversationId ?: return
        scope.launch {
            val nextInsights = readTranscriptInsightsDirect(appCtx, standbyMode, cid)
            if (callGen.get() == myCallGen && nextInsights != callTranscriptInsights) {
                callTranscriptInsights = nextInsights
                emitLivePtyLines(myCallGen)
            }
            val lines = readVoiceChatLinesDirect(appCtx, standbyMode, cid)
            if (callGen.get() == myCallGen && lines.size > callBaselineLineCount) {
                callHadNewInteraction = true
                standbyConversationDirty = true
                val jsonDialogCount = lines.count { it.role == "ROLE_USER" || it.role == "ROLE_VOICE" }
                _state.update { cur ->
                    if (!cur.isActive) cur
                    else if (cur.transcriptLines.any { it.role == "ROLE_THOUGHT" || it.role == "ROLE_TOOL" || it.isBackendWritten }) cur
                    else if (cur.hasNewInteraction && cur.transcriptLines == lines) cur
                    else {
                        val curDialogCount = cur.transcriptLines.count { it.role == "ROLE_USER" || it.role == "ROLE_VOICE" }
                        if (jsonDialogCount <= curDialogCount) cur
                        else cur.copy(
                            hasNewInteraction = true,
                            transcriptLines = lines
                        )
                    }
                }
            }
        }
    }

    private fun onAiSpeakingFrame(myCallGen: Long) {
        if (callGen.get() != myCallGen || !activeCallInFlight) return
        _state.update { cur ->
            if (!cur.isActive || cur.isPausedForCall || cur.phase == LiveVoicePhase.SPEAKING) cur
            else cur.copy(
                phase = LiveVoicePhase.SPEAKING,
                isToolRunning = false,
                activeToolKind = "",
                statusDetail = AppI18n.tr("回复中", "Replying")
            )
        }
        speakIdleJob?.cancel()
        speakIdleJob = scope.launch {
            delay(SPEAKING_HOLD_MS)
            if (callGen.get() == myCallGen && activeCallInFlight) {
                _state.update { cur ->
                    if (cur.phase == LiveVoicePhase.SPEAKING && !cur.isPausedForCall) {
                        cur.copy(
                            phase = LiveVoicePhase.LISTENING,
                            aiAmplitude = 0f,
                            statusDetail = AppI18n.tr("聆听中", "Listening")
                        )
                    } else {
                        cur
                    }
                }
            }
        }
    }

    fun toggleMute() {
        val next = !_state.value.isMuted
        standbyBridge?.setMuted(next)
        _state.update { cur -> cur.copy(isMuted = next, userAmplitude = if (next) 0f else cur.userAmplitude) }
    }

    fun toggleSpeaker() {
        val next = !_state.value.isSpeakerOn
        standbyBridge?.setSpeakerOn(next)
        _state.update { cur -> cur.copy(isSpeakerOn = next) }
    }

    private fun failCallAndReset(appCtx: Context, myCallGen: Long, message: String, killStandby: Boolean) {
        if (callGen.get() != myCallGen) return
        val failToken = callGen.incrementAndGet()
        activeCallInFlight = false
        voiceSessionStarted = false
        activeVoiceSessionId = null
        val convId = _state.value.conversationId
        callDriverJob?.cancel(); callDriverJob = null
        speakIdleJob?.cancel(); speakIdleJob = null
        transcriptPollJob?.cancel(); transcriptPollJob = null
        ptyDeferredExtractJob?.cancel(); ptyDeferredExtractJob = null
        callTranscriptInsights = TranscriptInsights()
        ampJob?.cancel(); ampJob = null
        _state.value = LiveVoiceState(
            phase = LiveVoicePhase.ERROR,
            errorMessage = message,
            conversationId = convId
        )
        AgyEngineService.setLiveVoiceActive(appCtx, active = false)
        scope.launch {
            if (callGen.get() != failToken) return@launch
            standbyBridge?.deactivateAudio()
            if (callGen.get() == failToken && (killStandby || !AppPrefs(appCtx).liveVoicePrewarm)) {
                shutdownStandbySync(appCtx)
            }
        }
    }

    /**
     * Instant hang-up in ANY state including `CONNECTING`:
     * UI returns to `IDLE` synchronously (0ms); audio & PTY hang-up run asynchronously.
     */
    fun stopSession(context: Context) {
        val appCtx = context.applicationContext
        val convId = _state.value.conversationId
        val reqResumeId = callRequestedResumeId
        val baselineSnapshot = callBaselineLineCount
        val hadInteractionSnapshot = callHadNewInteraction
        val hadHandoffSnapshot = callHadToolHandoff
        val modeSnapshot = standbyMode
        val wasInCall = activeCallInFlight || _state.value.isActive
        val keepStandby = AppPrefs(appCtx).liveVoicePrewarm && standbyReady && standbyProc?.isAlive == true

        // Synchronously invalidate current call and collapse UI immediately (0ms!)
        val stopToken = callGen.incrementAndGet()
        activeCallInFlight = false
        voiceSessionStarted = false
        activeVoiceSessionId = null
        callDriverJob?.cancel(); callDriverJob = null
        speakIdleJob?.cancel(); speakIdleJob = null
        transcriptPollJob?.cancel(); transcriptPollJob = null
        ptyDeferredExtractJob?.cancel(); ptyDeferredExtractJob = null
        callTranscriptInsights = TranscriptInsights()
        ampJob?.cancel(); ampJob = null
        _state.value = LiveVoiceState()
        AgyEngineService.setLiveVoiceActive(appCtx, active = false)

        if (!wasInCall) return

        scope.launch {
            // Immediately release mic, speaker, and AudioManager mode (< 50ms) unless a new call started
            if (callGen.get() == stopToken) {
                runCatching { standbyBridge?.deactivateAudio() }
            }

            if (callGen.get() == stopToken) {
                if (keepStandby && standbyProc?.isAlive == true) {
                    // Gracefully hang up /voice live (F7) while leaving the warm PTY ready at '>'
                    val os = standbyStdin
                    if (os != null) {
                        runCatching {
                            os.write("\u001b[18~".toByteArray(StandardCharsets.UTF_8))
                            os.flush()
                        }
                    }
                    delay(420L)
                } else {
                    // Either cancelled during boot or prewarm disabled: send F7 and let transcript flush
                    val os = standbyStdin
                    if (os != null) {
                        runCatching {
                            os.write("\u001b[18~".toByteArray(StandardCharsets.UTF_8))
                            os.flush()
                        }
                        delay(260L)
                    }
                }
            }

            // Poll flushed voice_chats/<id>.json up to 2.4s after F7 so final lines aren't missed
            var flushedLines = if (!convId.isNullOrBlank()) {
                readVoiceChatLinesDirect(appCtx, modeSnapshot, convId)
            } else {
                emptyList()
            }
            if ((hadInteractionSnapshot || hadHandoffSnapshot) &&
                !convId.isNullOrBlank() &&
                flushedLines.size <= baselineSnapshot
            ) {
                val pollEnd = System.currentTimeMillis() + 2_400L
                while (flushedLines.size <= baselineSnapshot && System.currentTimeMillis() < pollEnd) {
                    delay(250L)
                    flushedLines = readVoiceChatLinesDirect(appCtx, modeSnapshot, convId)
                }
            }

            if (callGen.get() == stopToken && (!keepStandby || standbyProc?.isAlive != true)) {
                shutdownStandbySync(appCtx)
                if (activeCallUsingStandby && AppPrefs(appCtx).liveVoicePrewarm) {
                    prewarmStandby(appCtx, modeSnapshot)
                }
            }

            val finalHadInteraction = hadInteractionSnapshot || hadHandoffSnapshot ||
                (flushedLines.size > baselineSnapshot)

            if (finalHadInteraction || reqResumeId != null) {
                standbyConversationDirty = true
                // Proactively rotate warm standby onto a brand-new conversation UUID for the next fresh call
                if (callGen.get() == stopToken && keepStandby && standbyProc?.isAlive == true && !activeCallInFlight) {
                    val prevCid = standbyActiveConvId
                    sendSlashCommand(standbyStdin, "/new")
                    val rotDeadline = System.currentTimeMillis() + 1_600L
                    while (callGen.get() == stopToken && !activeCallInFlight && standbyActiveConvId == prevCid && System.currentTimeMillis() < rotDeadline) {
                        delay(80L)
                    }
                    if (callGen.get() == stopToken && !activeCallInFlight) {
                        standbyConversationDirty = false
                    }
                }
            }
            if (!finalHadInteraction && !convId.isNullOrBlank() && convId != reqResumeId && flushedLines.isEmpty()) {
                deleteEmptyVoiceChatFiles(appCtx, modeSnapshot, convId)
            }

            if (callGen.get() == stopToken && keepStandby && standbyProc?.isAlive != true) {
                shutdownStandbySync(appCtx)
                if (AppPrefs(appCtx).liveVoicePrewarm) {
                    prewarmStandby(appCtx, modeSnapshot)
                }
            }

            val endEvent = LiveVoiceSessionEndEvent(
                conversationId = convId,
                requestedResumeId = reqResumeId,
                hadNewInteraction = finalHadInteraction,
                hadToolHandoff = hadHandoffSnapshot
            )
            mainHandler.post { onSessionEnded?.invoke(endEvent) }
        }
    }

    /** Completely shuts down the standby PTY, loopback server, MCP backup, temp log, and wake lock. */
    fun shutdownStandby(context: Context) {
        val appCtx = context.applicationContext
        if (activeCallInFlight) {
            stopSession(appCtx)
        }
        scope.launch {
            shutdownStandbySync(appCtx)
        }
    }

    private fun shutdownStandbySync(appCtx: Context, expectedGen: Long? = null) {
        val proc: Process?
        val os: OutputStream?
        val bridge: LiveVoiceAudioBridge?
        val backup: McpBackup?
        val logFile: File?
        val wakeHeld: Boolean
        val modeSnapshot: ExecutionMode
        synchronized(standbyLock) {
            if (expectedGen != null && standbyGen.get() != expectedGen) return
            standbyGen.incrementAndGet()
            standbyReady = false
            standbyWorkspace = ""
            standbyConfiguredSpeaker = ""
            standbyConfiguredDuplex = null
            standbyActiveConvId = null
            standbyConversationDirty = false
            standbyWarmingJob?.cancel(); standbyWarmingJob = null
            standbyStdoutJob?.cancel(); standbyStdoutJob = null
            standbyLogTailJob?.cancel(); standbyLogTailJob = null
            ptyDeferredExtractJob?.cancel(); ptyDeferredExtractJob = null
            callTranscriptInsights = TranscriptInsights()
            os = standbyStdin; standbyStdin = null
            proc = standbyProc; standbyProc = null
            bridge = standbyBridge; standbyBridge = null
            backup = standbyMcpBackup; standbyMcpBackup = null
            logFile = standbyLogFile; standbyLogFile = null
            wakeHeld = standbyWakeLockHeld; standbyWakeLockHeld = false
            modeSnapshot = standbyMode
        }

        runCatching { os?.close() }
        runCatching { bridge?.shutdownAll() }

        if (proc != null) {
            val exited = runCatching { proc.waitFor(1500L, TimeUnit.MILLISECONDS) }.getOrDefault(false)
            if (!exited) {
                runCatching { proc.destroyForcibly() }
            }
        }

        if (backup != null) {
            restoreMcpBackup(backup)
        }

        if (logFile != null) {
            if (modeSnapshot == ExecutionMode.ROOT) {
                runCatching {
                    ProcessBuilder("/system/bin/su", "-c", "rm -f ${shellEscape(logFile.absolutePath)}")
                        .start().waitFor(1200L, TimeUnit.MILLISECONDS)
                }
            }
            runCatching { logFile.delete() }
        }

        if (wakeHeld) {
            runCatching {
                ProcessBuilder(
                    "/system/bin/su", "-c",
                    "echo agy_voice_root > /sys/power/wake_unlock 2>/dev/null || true"
                ).start().waitFor(1200L, TimeUnit.MILLISECONDS)
            }
        }
    }

    private fun deleteEmptyVoiceChatFiles(appCtx: Context, mode: ExecutionMode, convId: String) {
        val cleanId = convId.trim()
        if (!Regex("^[A-Za-z0-9_-]{4,80}$").matches(cleanId)) return
        runCatching {
            if (mode == ExecutionMode.NORMAL) {
                val dir = File(File(appCtx.filesDir, "home"), ".gemini/antigravity-cli/voice_chats")
                File(dir, "$cleanId.json").delete()
                File(dir, "$cleanId.meta").delete()
            } else {
                val base = "/data/adb/agy-root/.gemini/antigravity-cli/voice_chats"
                val p = ProcessBuilder(
                    "/system/bin/su", "-c",
                    "rm -f ${shellEscape("$base/$cleanId.json")} ${shellEscape("$base/$cleanId.meta")} 2>/dev/null || true"
                ).start()
                if (!p.waitFor(2000L, TimeUnit.MILLISECONDS)) p.destroyForcibly()
            }
            Log.i(TAG, "Removed empty voice chat files for $cleanId")
        }
    }

    private fun readVoiceChatLinesDirect(appCtx: Context, mode: ExecutionMode, convId: String): List<LiveVoiceTranscriptLine> {
        val cleanId = convId.trim()
        if (!Regex("^[A-Za-z0-9_-]{4,80}$").matches(cleanId)) return emptyList()
        val rel = ".gemini/antigravity-cli/voice_chats/$cleanId.json"
        val raw = runCatching {
            val (exists, content) = readConfigFile(appCtx, mode, rel)
            if (exists) content else ""
        }.getOrDefault("")
        return parseVoiceChatJson(raw)
    }

    fun parseVoiceChatJson(raw: String, includeHandoff: Boolean = false): List<LiveVoiceTranscriptLine> {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return emptyList()
        return runCatching {
            val root = JSONObject(trimmed)
            val chats = root.optJSONArray("chats") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until chats.length()) {
                    val cObj = chats.optJSONObject(i) ?: continue
                    val lines = cObj.optJSONArray("lines") ?: continue
                    for (j in 0 until lines.length()) {
                        val ln = lines.optJSONObject(j) ?: continue
                        val role = ln.optString("role", "").trim()
                        val text = ln.optString("text", "").trim()
                        val time = ln.optString("time", "").trim()
                        val isHandoff = role.equals("ROLE_HANDOFF", ignoreCase = true)
                        if (role.isNotEmpty() && (text.isNotEmpty() || (includeHandoff && isHandoff))) {
                            add(LiveVoiceTranscriptLine(role = role, text = text, timeIso = time))
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun sendSlashCommand(os: OutputStream?, cmd: String) {
        if (os == null) return
        Log.i(TAG, "Sending PTY command: $cmd")
        writePty(os, "\u001b[200~$cmd\u001b[201~")
        try {
            Thread.sleep(100L)
        } catch (_: InterruptedException) {
        }
        writePty(os, "\r")
    }

    private fun writePty(os: OutputStream?, text: String) {
        if (os == null) return
        runCatching {
            os.write(text.toByteArray(StandardCharsets.UTF_8))
            os.flush()
        }
    }

    private fun emitError(message: String) {
        _state.value = LiveVoiceState(
            phase = LiveVoicePhase.ERROR,
            errorMessage = message
        )
    }

    private fun backupAndInjectPhoneMcp(appCtx: Context, mode: ExecutionMode): McpBackup {
        val epFile = File(appCtx.cacheDir, "phone_ctl_endpoint.json")
        if (!epFile.isFile) {
            error(AppI18n.tr("手机控制服务未就绪", "Phone control server is not running"))
        }
        val ep = JSONObject(epFile.readText(Charsets.UTF_8))
        val mcpPort = ep.optInt("port", 0)
        val token = ep.optString("token", "")
        if (mcpPort <= 0 || token.isBlank()) {
            error(AppI18n.tr("手机控制端口信息无效", "Invalid phone control endpoint"))
        }

        val (existed, original) = readConfigFile(appCtx, mode, MCP_CONFIG_REL)
        val rootObj = runCatching {
            val trimmed = original.trim()
            if (trimmed.startsWith("{")) JSONObject(trimmed) else JSONObject()
        }.getOrDefault(JSONObject())

        val servers = rootObj.optJSONObject("mcpServers") ?: JSONObject().also {
            rootObj.put("mcpServers", it)
        }
        servers.put("phone", JSONObject().apply {
            put("disabled", false)
            put("headers", JSONObject().apply {
                put("X-Agy-Token", token)
            })
            put("serverUrl", "http://127.0.0.1:$mcpPort/mcp")
        })

        writeConfigFile(appCtx, mode, MCP_CONFIG_REL, rootObj.toString(2).replace("\\/", "/") + "\n")
        Log.i(TAG, "Temporarily injected phone MCP (127.0.0.1:$mcpPort/mcp) for mode=$mode")
        return McpBackup(mode = mode, existed = existed, originalContent = original)
    }

    private fun restoreMcpBackup(backup: McpBackup) {
        runCatching {
            if (backup.mode == ExecutionMode.NORMAL) {
                val f = File(normalHomeDirCache, MCP_CONFIG_REL)
                if (backup.existed) {
                    f.parentFile?.mkdirs()
                    f.writeText(backup.originalContent, Charsets.UTF_8)
                } else {
                    f.delete()
                }
            } else {
                val fullPath = "/data/adb/agy-root/$MCP_CONFIG_REL"
                val script = if (backup.existed) {
                    val parent = File(fullPath).parent ?: "/data/adb/agy-root/.gemini/config"
                    val b64 = Base64.encodeToString(backup.originalContent.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    "mkdir -p ${shellEscape(parent)} && echo ${shellEscape(b64)} | base64 -d > ${shellEscape(fullPath)} && chown 0:0 ${shellEscape(fullPath)}"
                } else {
                    "rm -f ${shellEscape(fullPath)}"
                }
                val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
                if (!p.waitFor(3000L, TimeUnit.MILLISECONDS)) p.destroyForcibly()
            }
            Log.i(TAG, "Restored $MCP_CONFIG_REL (existed=${backup.existed}, mode=${backup.mode})")
        }.onFailure { e ->
            Log.w(TAG, "Failed to restore $MCP_CONFIG_REL: ${e.message}")
        }
    }

    private fun readConfigFile(appCtx: Context, mode: ExecutionMode, rel: String): Pair<Boolean, String> {
        val homeDir = File(appCtx.filesDir, "home").apply { mkdirs() }
        normalHomeDirCache = homeDir
        return if (mode == ExecutionMode.NORMAL) {
            val f = File(homeDir, rel)
            if (f.exists()) true to f.readText(Charsets.UTF_8) else false to ""
        } else {
            val fullPath = "/data/adb/agy-root/$rel"
            val sentinel = "___AGY_EXISTS___"
            val script = "if [ -f ${shellEscape(fullPath)} ]; then printf '$sentinel\\n'; cat ${shellEscape(fullPath)}; fi"
            val p = ProcessBuilder("/system/bin/su", "-c", script).start()
            val out = p.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (!p.waitFor(3000L, TimeUnit.MILLISECONDS)) p.destroyForcibly()
            if (out.startsWith("$sentinel\n")) {
                true to out.removePrefix("$sentinel\n")
            } else {
                false to ""
            }
        }
    }

    private fun writeConfigFile(appCtx: Context, mode: ExecutionMode, rel: String, content: String) {
        val homeDir = File(appCtx.filesDir, "home").apply { mkdirs() }
        normalHomeDirCache = homeDir
        if (mode == ExecutionMode.NORMAL) {
            val f = File(homeDir, rel)
            f.parentFile?.mkdirs()
            f.writeText(content, Charsets.UTF_8)
        } else {
            val fullPath = "/data/adb/agy-root/$rel"
            val parent = File(fullPath).parent ?: "/data/adb/agy-root/.gemini/config"
            val b64 = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val script = "mkdir -p ${shellEscape(parent)} && echo ${shellEscape(b64)} | base64 -d > ${shellEscape(fullPath)} && chown 0:0 ${shellEscape(fullPath)}"
            val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (!p.waitFor(3000L, TimeUnit.MILLISECONDS)) {
                p.destroyForcibly()
                error("Root write timeout for $rel")
            }
            if (p.exitValue() != 0) error(out.ifBlank { "Root write failed for $rel" })
        }
    }

    private fun ensureCaCert(context: Context): File {
        val certFile = File(context.filesDir, "cacert.pem")
        if (!certFile.exists() || certFile.length() == 0L) {
            context.assets.open("cacert.pem").use { input ->
                certFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return certFile
    }

    private fun shellEscape(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"
}
