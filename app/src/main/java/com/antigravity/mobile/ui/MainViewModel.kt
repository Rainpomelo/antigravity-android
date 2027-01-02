package com.antigravity.mobile.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.antigravity.mobile.BuildConfig
import com.antigravity.mobile.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToLong

private val DEFAULT_SLASH_COMMANDS: List<SlashCommand> = AppI18n.DEFAULT_SLASH_COMMANDS

data class MainUiState(
    val mode: ExecutionMode = ExecutionMode.NORMAL,
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val statusText: String = AppI18n.tr("正在启动本地 ACP 引擎...", "Starting local ACP engine..."),
    val engineVersion: String = "",
    val workspaceCwd: String = "/sdcard",
    val additionalDirs: List<String> = emptyList(),
    val sessions: List<SessionSummary> = emptyList(),
    val groupSessionsByWorkspace: Boolean = true,
    val currentSessionId: String? = null,
    val currentSessionTitle: String = AppI18n.tr("新对话", "New chat"),
    val messages: List<ChatMessage> = emptyList(),
    val isLoadingSession: Boolean = false,
    val sessionLoadedVersion: Int = 0,
    val isStreaming: Boolean = false,
    val runningSessionIds: Set<String> = emptySet(),
    val unreadCompletedSessionIds: Set<String> = emptySet(),
    val liveVoiceSessionIds: Set<String> = emptySet(),
    val configOptions: List<ConfigOption> = emptyList(),
    val slashCommands: List<SlashCommand> = AppI18n.localizeSlashCommands(DEFAULT_SLASH_COMMANDS),
    val attachedImages: List<AttachedImage> = emptyList(),
    val attachedFiles: List<AttachedFile> = emptyList(),
    val pendingPermission: PermissionRequest? = null,
    val pendingElicitation: ElicitationRequest? = null,
    val focusText: String = "",
    val currentModeId: String = "",
    val pendingPlanApproval: PlanApprovalState? = null,
    val quotedSnippets: List<QuotedSnippet> = emptyList(),
    val sideQuestion: SideQuestionState = SideQuestionState(),
    val contextUsedTokens: Long = 0L,
    val contextMaxTokens: Long = 0L,
    val usageStats: TurnUsageStats = TurnUsageStats(),
    val isSwitchingMode: Boolean = false,
    val appUpdate: AppUpdateState = AppUpdateState(),
    val cliUpdate: CliUpdateState = CliUpdateState(),
    val accountProfile: AccountProfile = AccountProfile(),
    val quotaSummary: QuotaSummary = QuotaSummary(),
    val savedApiKeys: List<SavedApiKeyEntry> = emptyList(),
    val savedAccounts: List<SavedGoogleAccount> = emptyList(),
    val activeAccountId: String = "",
    val isAddingAccount: Boolean = false,
    val authUrl: String? = null,
    val inAppOnboardingUrl: String? = null,
    val bannerMessage: String? = null,
    val lastErrorCode: String? = null,
    val hasPendingCrash: Boolean = false,
    val showSignInPrompt: Boolean = false,
    val suppressBootCapsule: Boolean = false,
    val manuallyStopped: Boolean = false,
    val autoApprove: Boolean = true,
    val proxyUrl: String = "",
    val apiKey: String = "",
    val fastControlUseDirectApi: Boolean = false,
    val fastControlModel: String = "",
    val fastControlDirectApiModel: String = "",
    val liveVoiceFullDuplex: Boolean = true,
    val liveVoicePrewarm: Boolean = true,
    val liveVoiceSpeaker: String = "Fola",
    val showControlPointer: Boolean = true,
    val preferBackgroundVd: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val useDynamicColor: Boolean = false,
    val alwaysShowSuperIsland: Boolean = false,
    val alwaysShowFloatingCapsule: Boolean = false,
    val capsuleAnchorVersion: Int = 0,
    val showContextIndicator: Boolean = true,
    val autoExpandThinking: Boolean = false,
    val overlayConflictMode: OverlayConflictMode = OverlayConflictMode.PASSTHROUGH,
    val voiceTriggerMode: VoiceTriggerMode = VoiceTriggerMode.HOLD_TO_TALK,
    val lightPalette: ModeColorPalette = ModeColorPalette(),
    val darkPalette: ModeColorPalette = ModeColorPalette(),
    val particleConfig: ParticleBackgroundConfig = ParticleBackgroundConfig(),
    val gcpProject: String = "",
    val gcpLocation: String = "global",
    val orchestratorPlanner: String = "",
    val orchestratorExecutor: String = ""
)

data class SettingsUiState(
    val isLoading: Boolean = false,
    val isSavingAndRestarting: Boolean = false,
    val cliSettings: CliSettingsModel = CliSettingsModel(),
    val availableModels: List<ModelOption> = emptyList(),
    val availableAgents: List<AgentOption> = emptyList(),
    val plugins: List<PluginItem> = emptyList(),
    val mcpServers: List<McpServerItem> = emptyList(),
    val skills: List<SkillItem> = emptyList(),
    val globalRules: String = "",
    val hooksJson: String = "{}",
    val defaultAgent: String = "",
    val installingPluginId: String? = null,
    val feedbackMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = AppPrefs(application)
    private val client = AcpClient(application)
    private val cliManager = AgyCliManager(application)
    private val updater = AgyUpdater(application)
    private val promotedOnBoot = runCatching { AgyBinaryResolver.promoteStagedBinary(application) }.getOrNull()
    private val initialSpec = AgyBinaryResolver.resolve(application)
    @Volatile private var isApplyingPendingCliUpdate = false
    private val initialMode = prefs.executionMode
    private val initialLanguage = prefs.appLanguage.also { AppI18n.apply(it) }
    private val initialIsEn = AppI18n.resolveIsEnglish(initialLanguage)
    private var rawSlashCommands: List<SlashCommand> = DEFAULT_SLASH_COMMANDS
    private var dismissedSignInPrompt = false
    private var stoppedForTaskRemoved = false
    @Volatile private var lastConnectDurationMs: Long = -1L
    @Volatile private var recentErrorCount: Int = 0

    private val _uiState = MutableStateFlow(
        MainUiState(
            mode = initialMode,
            statusText = if (initialIsEn) "Waking engine" else "唤醒引擎",
            currentSessionTitle = if (initialIsEn) "New chat" else "新对话",
            slashCommands = AppI18n.localizeSlashCommands(DEFAULT_SLASH_COMMANDS, initialIsEn),
            workspaceCwd = prefs.workspaceCwd,
            additionalDirs = prefs.additionalDirectories,
            groupSessionsByWorkspace = prefs.groupSessionsByWorkspace,
            accountProfile = prefs.loadCachedAccountProfile(initialMode),
            quotaSummary = prefs.loadCachedQuotaSummary(initialMode),
            savedApiKeys = prefs.savedApiKeys,
            savedAccounts = prefs.savedAccounts,
            activeAccountId = prefs.activeAccountId,
            autoApprove = prefs.autoApprovePermissions,
            proxyUrl = prefs.proxyUrl,
            apiKey = prefs.apiKey,
            fastControlUseDirectApi = prefs.fastControlUseDirectApi,
            fastControlModel = prefs.fastControlModel,
            fastControlDirectApiModel = prefs.fastControlDirectApiModel,
            liveVoiceFullDuplex = prefs.liveVoiceFullDuplex,
            liveVoicePrewarm = prefs.liveVoicePrewarm,
            liveVoiceSpeaker = prefs.liveVoiceSpeaker,
            showControlPointer = prefs.showControlPointer,
            preferBackgroundVd = prefs.preferBackgroundVd,
            themeMode = prefs.themeMode,
            appLanguage = initialLanguage,
            useDynamicColor = prefs.useDynamicColor,
            alwaysShowSuperIsland = prefs.alwaysShowSuperIsland,
            alwaysShowFloatingCapsule = prefs.alwaysShowFloatingCapsule,
            showContextIndicator = prefs.showContextIndicator,
            autoExpandThinking = prefs.autoExpandThinking,
            overlayConflictMode = prefs.getOverlayConflictMode(initialMode),
            voiceTriggerMode = prefs.voiceTriggerMode,
            lightPalette = prefs.lightPalette,
            darkPalette = prefs.darkPalette,
            particleConfig = prefs.particleConfig,
            gcpProject = prefs.gcpProject,
            gcpLocation = prefs.gcpLocation,
            hasPendingCrash = DiagnosticsHelper.hasPendingCrash(application),
            cliUpdate = CliUpdateState(
                currentVersion = initialSpec.version,
                previousVersion = AgyBinaryResolver.getPreviousVersion(application),
                isHotUpdated = initialSpec.isHotUpdated,
                isKernelMissing = !initialSpec.isAvailable
            )
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _settingsState = MutableStateFlow(
        SettingsUiState(defaultAgent = prefs.defaultAgent)
    )
    val settingsState: StateFlow<SettingsUiState> = _settingsState.asStateFlow()

    val liveVoiceState: StateFlow<LiveVoiceState> = LiveVoiceSessionManager.state

    val logs: StateFlow<List<String>> = client.logs

    private var activeAssistantId: String? = null
    private var replayingHistory = false
    private var replayBuffer: MutableList<ChatMessage> = mutableListOf()
    private var openSessionJob: Job? = null
    private var replayGeneration: Long = 0L
    private val sessionTurnTokens = mutableMapOf<String, Long>()
    private val inFlightPrompts = mutableMapOf<String, Int>()
    private val backgroundSessions = mutableMapOf<String, BackgroundSession>()
    private val pendingElicitationsBySession = mutableMapOf<String, ElicitationRequest>()
    private val pendingPlanApprovalsBySession = mutableMapOf<String, PlanApprovalState>()
    private val dismissedPlanApprovalSessionTurns = mutableSetOf<Pair<String, Long>>()
    private val ephemeralSideSessionIds = mutableSetOf<String>()
    private var sideQuestionActiveAssistantId: String? = null
    private var sideQuestionTurnJob: Job? = null
    private var rawSessions: List<SessionSummary> = emptyList()
    private var connectJob: Job? = null
    private var cachedManifest: CliUpdateManifest? = null
    private var autoUpdateChecked = false
    private var pendingModeIdAfterConnect: String? = null
    private var turnStartMs: Long = 0L
    private var turnFirstTokenMs: Long = 0L
    private var turnLastChunkMs: Long = 0L
    private var turnActiveGenMs: Long = 0L
    private var turnMeasuredTokens: Double = 0.0
    private var turnVisibleEstTokens: Double = 0.0
    private var turnThoughtEstTokens: Double = 0.0
    private var turnBurstIntervals: Int = 0
    private var turnToolRunning: Boolean = false
    private var turnHadToolCall: Boolean = false
    private var lastLiveSpeedUpdateMs: Long = 0L
    private var lastIslandUpdateMs: Long = 0L
    private data class QueuedPrompt(
        val text: String,
        val images: List<AttachedImage>,
        val files: List<AttachedFile>,
        val audios: List<AttachedAudio> = emptyList()
    )



    private val pendingSteeringQueue = ArrayDeque<QueuedPrompt>()
    private var lastQuotaRefreshMs: Long = 0L
    private var accountQuotaJob: Job? = null
    private var authFlowJob: Job? = null
    private var authWatcherJob: Job? = null
    private var pendingPrevAccountId: String? = null
    private var changelogLoadedForVersion: String? = null
    private var changelogJob: Job? = null

    private val liveVoiceBlockStartMs = mutableMapOf<String, Long>()
    private var liveVoiceBlockStartCallMs: Long = 0L
    private var lastAllocatedLiveBlockMs: Long = 0L
    @Volatile private var lastEndedLiveVoiceStartedAtMs: Long = 0L
    private val lastEndedLiveVoiceStartedAtBySession = java.util.concurrent.ConcurrentHashMap<String, Long>()

    companion object {
        private const val PENDING_LIVE_VOICE_SESSION_ID = "__live_voice_pending__"
    }

    private fun stableLiveVoiceBlockStartMs(key: String, callStartedAtMs: Long): Long {
        if (callStartedAtMs != liveVoiceBlockStartCallMs) {
            liveVoiceBlockStartMs.clear()
            liveVoiceBlockStartCallMs = callStartedAtMs
            lastAllocatedLiveBlockMs = 0L
        }
        return liveVoiceBlockStartMs.getOrPut(key) {
            val candidate = maxOf(System.currentTimeMillis(), lastAllocatedLiveBlockMs + 1L)
            lastAllocatedLiveBlockMs = candidate
            candidate
        }
    }

    private fun activeLiveVoiceSessionIds(lv: LiveVoiceState = LiveVoiceSessionManager.state.value): Set<String> {
        if (!lv.isActive) return emptySet()
        val ids = buildSet {
            lv.requestedResumeId?.takeIf { it.isNotBlank() }?.let(::add)
            lv.conversationId?.takeIf { it.isNotBlank() }?.let(::add)
        }
        return if (ids.isNotEmpty()) ids else setOf(PENDING_LIVE_VOICE_SESSION_ID)
    }

    private fun activeLiveVoicePrimaryId(lv: LiveVoiceState = LiveVoiceSessionManager.state.value): String? {
        if (!lv.isActive) return null
        return lv.requestedResumeId?.takeIf { it.isNotBlank() }
            ?: lv.conversationId?.takeIf { it.isNotBlank() }
            ?: PENDING_LIVE_VOICE_SESSION_ID
    }

    private fun withActiveLiveVoiceSession(sessions: List<SessionSummary>): List<SessionSummary> {
        val lv = LiveVoiceSessionManager.state.value
        if (!lv.isActive) return sessions
        val primaryId = activeLiveVoicePrimaryId(lv) ?: return sessions
        val firstUserTitle = lv.transcriptLines
            .firstOrNull { it.role.equals("ROLE_USER", ignoreCase = true) && it.text.isNotBlank() }
            ?.text
            ?.let(::cleanLiveVoiceText)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(36)
        val liveTitle = firstUserTitle?.takeIf { it.isNotBlank() }
            ?: AppI18n.tr("实时语音", "Live voice")
        val placeholders = setOf("", "新对话", "New chat", "Untitled", "未命名")
        val callIso = if (lv.startedAtMs > 0L) {
            java.time.Instant.ofEpochMilli(lv.startedAtMs).toString()
        } else {
            java.time.Instant.now().toString()
        }
        val existingIdx = sessions.indexOfFirst { it.sessionId == primaryId }
        if (existingIdx >= 0) {
            if (!lv.hasNewInteraction) return sessions
            val existing = sessions[existingIdx]
            val nextTitle = if (existing.title.trim() in placeholders) liveTitle else existing.title
            val patched = existing.copy(title = nextTitle, updatedAt = callIso)
            val others = sessions.toMutableList().apply { removeAt(existingIdx) }
            return if (patched.isPinned) {
                listOf(patched) + others
            } else {
                val pinnedCount = others.count { it.isPinned }
                others.toMutableList().apply { add(pinnedCount, patched) }
            }
        }
        val synthetic = SessionSummary(
            sessionId = primaryId,
            title = liveTitle,
            cwd = _uiState.value.workspaceCwd.ifBlank { normalizeWorkspacePath(prefs.workspaceCwd.ifBlank { "/sdcard" }) },
            updatedAt = callIso,
            isPinned = false
        )
        val pinnedCount = sessions.count { it.isPinned }
        return sessions.toMutableList().apply { add(pinnedCount, synthetic) }
    }

    private data class BackgroundSession(
        val sessionId: String,
        val title: String,
        val cwd: String,
        val messages: List<ChatMessage>,
        val activeAssistantId: String?,
        val configOptions: List<ConfigOption>,
        val contextUsedTokens: Long,
        val contextMaxTokens: Long,
        val usageStats: TurnUsageStats,
        val pendingSteeringQueue: List<QueuedPrompt>,
        val turnStartMs: Long,
        val turnFirstTokenMs: Long,
        val turnLastChunkMs: Long,
        val turnActiveGenMs: Long,
        val turnMeasuredTokens: Double,
        val turnVisibleEstTokens: Double,
        val turnThoughtEstTokens: Double,
        val turnBurstIntervals: Int,
        val turnToolRunning: Boolean,
        val turnHadToolCall: Boolean,
        val isStreaming: Boolean = true,
        val focusText: String = "",
        val currentModeId: String = "",
        val pendingElicitation: ElicitationRequest? = null,
        val pendingPlanApproval: PlanApprovalState? = null
    )

    private fun extractModeId(options: List<ConfigOption>, fallback: String = ""): String {
        val modeOpt = options.firstOrNull { it.id == "mode" || it.category == "mode" }
        return modeOpt?.currentValue?.trim()?.takeIf { it.isNotEmpty() } ?: fallback
    }

    private fun isPlanModeId(modeId: String): Boolean =
        modeId.contains("plan", ignoreCase = true)

    private fun resolveNonPlanModeId(options: List<ConfigOption>): String {
        val modeOpt = options.firstOrNull { it.id == "mode" || it.category == "mode" }
        val choices = modeOpt?.choices.orEmpty()
        val preferred = choices.firstOrNull { it.value.equals("auto", ignoreCase = true) }
            ?: choices.firstOrNull {
                it.value.equals("default", ignoreCase = true) ||
                    it.value.contains("default", ignoreCase = true) ||
                    it.value.contains("ask", ignoreCase = true)
            }
            ?: choices.firstOrNull { it.value.contains("accept", ignoreCase = true) }
            ?: choices.firstOrNull { !it.value.contains("plan", ignoreCase = true) }
        return preferred?.value ?: "default"
    }

    private fun latestPlanItemsFromMessages(messages: List<ChatMessage>): List<PlanItem> {
        val lastAssistant = messages.lastOrNull() as? ChatMessage.AssistantMessage ?: return emptyList()
        val planBlock = lastAssistant.blocks.lastOrNull { it is AssistantBlock.PlanBlock } as? AssistantBlock.PlanBlock
        return planBlock?.items.orEmpty()
    }

    private fun nextTurnToken(sessionId: String): Long {
        val next = (sessionTurnTokens[sessionId] ?: 0L) + 1L
        sessionTurnTokens[sessionId] = next
        return next
    }

    private fun detachCurrentSessionIfStreaming() {
        val st = _uiState.value
        val sid = st.currentSessionId ?: return
        val isLiveVoice = sid in activeLiveVoiceSessionIds()
        if (!st.isStreaming && !isLiveVoice) return
        backgroundSessions[sid] = BackgroundSession(
            sessionId = sid,
            title = st.currentSessionTitle,
            cwd = st.workspaceCwd,
            messages = st.messages,
            activeAssistantId = activeAssistantId,
            configOptions = st.configOptions,
            contextUsedTokens = st.contextUsedTokens,
            contextMaxTokens = st.contextMaxTokens,
            usageStats = st.usageStats,
            pendingSteeringQueue = pendingSteeringQueue.toList(),
            turnStartMs = turnStartMs,
            turnFirstTokenMs = turnFirstTokenMs,
            turnLastChunkMs = turnLastChunkMs,
            turnActiveGenMs = turnActiveGenMs,
            turnMeasuredTokens = turnMeasuredTokens,
            turnVisibleEstTokens = turnVisibleEstTokens,
            turnThoughtEstTokens = turnThoughtEstTokens,
            turnBurstIntervals = turnBurstIntervals,
            turnToolRunning = turnToolRunning,
            turnHadToolCall = turnHadToolCall,
            isStreaming = st.isStreaming,
            focusText = st.focusText,
            currentModeId = st.currentModeId,
            pendingElicitation = st.pendingElicitation?.takeIf { it.sessionId.isBlank() || it.sessionId == sid },
            pendingPlanApproval = st.pendingPlanApproval?.takeIf { it.sessionId == sid }
        )
        _uiState.update { cur ->
            cur.copy(
                runningSessionIds = if (st.isStreaming) cur.runningSessionIds + sid else cur.runningSessionIds,
                unreadCompletedSessionIds = cur.unreadCompletedSessionIds - sid
            )
        }
    }

    private fun restoreBackgroundSession(bg: BackgroundSession) {
        activeAssistantId = bg.activeAssistantId
        pendingSteeringQueue.clear()
        pendingSteeringQueue.addAll(bg.pendingSteeringQueue)
        turnStartMs = bg.turnStartMs
        turnFirstTokenMs = bg.turnFirstTokenMs
        turnLastChunkMs = bg.turnLastChunkMs
        turnActiveGenMs = bg.turnActiveGenMs
        turnMeasuredTokens = bg.turnMeasuredTokens
        turnVisibleEstTokens = bg.turnVisibleEstTokens
        turnThoughtEstTokens = bg.turnThoughtEstTokens
        turnBurstIntervals = bg.turnBurstIntervals
        turnToolRunning = bg.turnToolRunning
        turnHadToolCall = bg.turnHadToolCall
        replayingHistory = false
        replayBuffer.clear()
        val lv = LiveVoiceSessionManager.state.value
        val restoredMessages = if (bg.sessionId in activeLiveVoiceSessionIds(lv) && lv.transcriptLines.isNotEmpty()) {
            mergeVoiceChatLines(bg.messages, lv.transcriptLines, replaceLivePrefix = true, callStartedAtMs = lv.startedAtMs)
        } else {
            bg.messages
        }
        val keepInRunning = bg.isStreaming || bg.sessionId in inFlightPrompts
        val restoredElicitation = bg.pendingElicitation
            ?: pendingElicitationsBySession[bg.sessionId]
        val restoredModeId = bg.currentModeId.ifBlank { extractModeId(bg.configOptions, "") }
        val restoredPlanApproval = (bg.pendingPlanApproval ?: pendingPlanApprovalsBySession[bg.sessionId])
            ?.takeIf { it.sessionId == bg.sessionId }
        _uiState.update { st ->
            st.copy(
                currentSessionId = bg.sessionId,
                currentSessionTitle = bg.title,
                workspaceCwd = bg.cwd.ifEmpty { st.workspaceCwd },
                messages = restoredMessages,
                configOptions = bg.configOptions.ifEmpty { st.configOptions },
                isLoadingSession = false,
                isStreaming = bg.isStreaming,
                runningSessionIds = if (keepInRunning) st.runningSessionIds + bg.sessionId else st.runningSessionIds - bg.sessionId,
                unreadCompletedSessionIds = st.unreadCompletedSessionIds - bg.sessionId,
                bannerMessage = null,
                contextUsedTokens = bg.contextUsedTokens,
                contextMaxTokens = bg.contextMaxTokens,
                usageStats = bg.usageStats,
                pendingElicitation = restoredElicitation,
                focusText = bg.focusText,
                currentModeId = restoredModeId,
                pendingPlanApproval = restoredPlanApproval,
                sessionLoadedVersion = st.sessionLoadedVersion + 1,
                statusText = if (bg.isStreaming) {
                    "${st.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("生成中", "Generating")}"
                } else {
                    "${st.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}"
                }
            )
        }
    }

    private fun recordBackgroundChunk(bg: BackgroundSession, text: String, isThought: Boolean): BackgroundSession {
        if (text.isEmpty()) return bg
        val now = System.currentTimeMillis()
        val startMs = if (bg.turnStartMs > 0L) bg.turnStartMs else now
        val firstMs = if (bg.turnFirstTokenMs > 0L) bg.turnFirstTokenMs else now
        val chunkToks = estimateTokenCount(text)
        val visEst = if (isThought) bg.turnVisibleEstTokens else bg.turnVisibleEstTokens + chunkToks
        val thEst = if (isThought) bg.turnThoughtEstTokens + chunkToks else bg.turnThoughtEstTokens
        var activeGen = bg.turnActiveGenMs
        var measured = bg.turnMeasuredTokens
        var bursts = bg.turnBurstIntervals
        if (!bg.turnToolRunning && bg.turnLastChunkMs > 0L) {
            val gap = now - bg.turnLastChunkMs
            if (gap in 1L..30_000L) {
                activeGen += gap
                measured += chunkToks
                bursts += 1
            }
        }
        return bg.copy(
            turnStartMs = startMs,
            turnFirstTokenMs = firstMs,
            turnLastChunkMs = now,
            turnActiveGenMs = activeGen,
            turnMeasuredTokens = measured,
            turnVisibleEstTokens = visEst,
            turnThoughtEstTokens = thEst,
            turnBurstIntervals = bursts,
            turnToolRunning = false
        )
    }

    private fun computeFinalTurnUsage(
        prev: TurnUsageStats,
        promptRes: PromptResult,
        now: Long,
        startMs: Long,
        firstMs: Long,
        activeGenMs: Long,
        measuredTokens: Double,
        visibleEst: Double,
        thoughtEst: Double,
        burstIntervals: Int,
        hadToolCall: Boolean
    ): TurnUsageStats {
        val durationMs = (now - startMs).coerceAtLeast(1L)
        val ttftMs = if (firstMs > startMs) firstMs - startMs else 0L
        val totalEst = visibleEst + thoughtEst
        // In agy-bin ACP usage, outputTokens already includes thoughtTokens (input + cached + output == total)
        val baseIn = promptRes.inputTokens + promptRes.cachedReadTokens
        val serverGen = when {
            promptRes.totalTokens > 0L && baseIn + promptRes.outputTokens == promptRes.totalTokens ->
                promptRes.outputTokens
            promptRes.totalTokens > 0L && baseIn + promptRes.outputTokens + promptRes.thoughtTokens == promptRes.totalTokens ->
                promptRes.outputTokens + promptRes.thoughtTokens
            else -> maxOf(promptRes.outputTokens, promptRes.thoughtTokens)
        }
        val estVis = visibleEst.roundToLong().coerceAtLeast(if (visibleEst > 0.0) 1L else 0L)
        val estThought = thoughtEst.roundToLong()
        val visibleOut = if (promptRes.outputTokens > 0L) promptRes.outputTokens else estVis
        val thoughtOut = if (promptRes.thoughtTokens > 0L) promptRes.thoughtTokens else estThought
        val totalOutForSession = if (serverGen > 0L) serverGen else (estVis + estThought)
        val streamSpanMs = if (firstMs > startMs && now > firstMs) now - firstMs else 0L
        val (speed, sampleToks, sampleDurMs) = when {
            !hadToolCall && serverGen >= 20L && maxOf(activeGenMs, streamSpanMs) >= 1000L -> {
                val effDur = maxOf(activeGenMs, streamSpanMs)
                val s = (serverGen.toDouble() / (effDur.toDouble() / 1000.0)).coerceIn(0.1, 999.9)
                Triple(s, serverGen.toDouble(), effDur)
            }
            hadToolCall && activeGenMs >= 1000L && burstIntervals >= 1 && measuredTokens > 0.0 -> {
                // Scale measured tokens by actual server/estimate tokenizer ratio without clamping up on buffered dumps
                val calibToks = if (serverGen > 0L && totalEst >= 20.0) {
                    val tokScale = (serverGen.toDouble() / totalEst).coerceIn(0.5, 1.5)
                    measuredTokens * tokScale
                } else {
                    measuredTokens
                }
                val s = (calibToks / (activeGenMs.toDouble() / 1000.0)).coerceIn(0.1, 999.9)
                Triple(s, calibToks, activeGenMs)
            }
            else -> Triple(0.0, 0.0, 0L)
        }
        val turnTotal = if (promptRes.totalTokens > 0L) {
            promptRes.totalTokens
        } else {
            baseIn + totalOutForSession
        }
        // Only accumulate non-buffered turns (>= 1.5s real gen span, >= 20 tokens, and realistic throughput <= 600 t/s)
        val isStableSpeedSample = sampleDurMs >= 1500L && sampleToks >= 20.0 && speed in 1.0..600.0
        val nextWeightedToks = if (isStableSpeedSample) prev.weightedSpeedTokens + sampleToks else prev.weightedSpeedTokens
        val nextWeightedMs = if (isStableSpeedSample) prev.weightedSpeedMs + sampleDurMs else prev.weightedSpeedMs
        val nextSpeedCount = if (isStableSpeedSample) prev.speedCount + 1 else prev.speedCount
        val nextTtftSum = if (ttftMs > 0L) prev.ttftSumMs + ttftMs else prev.ttftSumMs
        val nextTtftCount = if (ttftMs > 0L) prev.ttftCount + 1 else prev.ttftCount
        return prev.copy(
            lastInputTokens = promptRes.inputTokens,
            lastOutputTokens = visibleOut,
            lastCachedReadTokens = promptRes.cachedReadTokens,
            lastThoughtTokens = thoughtOut,
            lastTotalTokens = turnTotal,
            sessionInputTokens = prev.sessionInputTokens + promptRes.inputTokens,
            sessionOutputTokens = prev.sessionOutputTokens + totalOutForSession,
            sessionTotalTokens = prev.sessionTotalTokens + turnTotal,
            lastTokensPerSec = speed,
            lastTtftMs = ttftMs,
            lastDurationMs = durationMs,
            speedIsEstimated = (serverGen == 0L && totalOutForSession > 0L),
            speedSum = 0.0,
            speedCount = nextSpeedCount,
            weightedSpeedTokens = nextWeightedToks,
            weightedSpeedMs = nextWeightedMs,
            ttftSumMs = nextTtftSum,
            ttftCount = nextTtftCount
        )
    }

    private fun mergeAccountProfile(
        prev: AccountProfile,
        fetched: AccountProfile,
        tierOverride: String
    ): AccountProfile {
        val resolvedTier = tierOverride.ifBlank { fetched.tierName.ifBlank { prev.tierName } }
        val emailFallback = fetched.email.substringBefore("@")
        val sameEmail = fetched.email.isNotBlank() && fetched.email == prev.email
        val resolvedName = if (sameEmail && fetched.displayName == emailFallback && prev.displayName.isNotBlank()) {
            prev.displayName
        } else {
            fetched.displayName
        }
        val resolvedAvatarUrl = fetched.avatarUrl.ifBlank {
            if (sameEmail) prev.avatarUrl else ""
        }
        val resolvedAvatarBytes = fetched.avatarBytes ?: if (sameEmail && prev.avatarBytes != null) {
            prev.avatarBytes
        } else {
            null
        }
        return fetched.copy(
            displayName = resolvedName,
            avatarUrl = resolvedAvatarUrl,
            avatarBytes = resolvedAvatarBytes,
            tierName = resolvedTier
        )
    }

    private fun accountIdForEmail(email: String): String {
        val norm = email.trim().lowercase()
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(norm.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    private suspend fun recordSavedAccount(mode: ExecutionMode, profile: AccountProfile) {
        val email = profile.email.trim()
        if (email.isEmpty()) return
        val id = accountIdForEmail(email)
        val snapOk = client.snapshotCurrentAuthToken(mode, id)
        if (!snapOk && !client.hasSavedAuthToken(id)) return
        prefs.saveSavedAccountAvatar(id, profile.avatarBytes)
        val entry = SavedGoogleAccount(
            id = id,
            email = email,
            displayName = profile.displayName.trim(),
            tierName = profile.tierName.trim(),
            avatarUrl = profile.avatarUrl.trim(),
            lastUsedMs = System.currentTimeMillis()
        )
        prefs.upsertSavedAccount(entry)
        prefs.activeAccountId = id
        _uiState.update {
            it.copy(
                savedAccounts = prefs.savedAccounts,
                activeAccountId = id
            )
        }
    }

    fun addSavedApiKey(name: String, key: String) {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty()) return
        val existing = prefs.savedApiKeys.toMutableList()
        val cleanName = name.trim().ifEmpty { "Key ${existing.size + 1}" }
        val matchIdx = existing.indexOfFirst { it.key == cleanKey }
        if (matchIdx >= 0) {
            existing[matchIdx] = existing[matchIdx].copy(name = cleanName)
        } else {
            existing.add(
                SavedApiKeyEntry(
                    id = UUID.randomUUID().toString().replace("-", "").take(12),
                    name = cleanName,
                    key = cleanKey
                )
            )
        }
        prefs.savedApiKeys = existing
        _uiState.update { it.copy(savedApiKeys = existing) }
    }

    fun deleteSavedApiKey(id: String) {
        val next = prefs.savedApiKeys.filterNot { it.id == id }
        prefs.savedApiKeys = next
        _uiState.update { it.copy(savedApiKeys = next) }
    }

    fun refreshAccountAndQuota(force: Boolean = false) {
        val cur = _uiState.value
        val now = System.currentTimeMillis()
        if (!force &&
            now - lastQuotaRefreshMs < 45_000L &&
            cur.quotaSummary.groups.isNotEmpty() &&
            cur.accountProfile.email.isNotBlank()
        ) {
            return
        }
        if (force) {
            accountQuotaJob?.cancel()
        } else if (accountQuotaJob?.isActive == true) {
            return
        }
        accountQuotaJob = viewModelScope.launch {
            val st = _uiState.value
            val targetMode = st.mode
            val proxyUrl = st.proxyUrl
            val apiKey = st.apiKey
            val cachedBefore = st.accountProfile

            _uiState.update {
                if (it.mode == targetMode) {
                    it.copy(quotaSummary = it.quotaSummary.copy(isLoading = true, error = null))
                } else {
                    it
                }
            }

            var quotaSucceeded = false
            val profileJob = launch {
                val profileRes = cliManager.fetchAccountProfile(
                    mode = targetMode,
                    proxyUrl = proxyUrl,
                    tierName = client.accountTierName.ifBlank { cachedBefore.tierName },
                    cachedAvatarUrl = cachedBefore.avatarUrl,
                    cachedAvatarBytes = cachedBefore.avatarBytes
                )
                if (_uiState.value.mode != targetMode) return@launch
                profileRes.onSuccess { fetched ->
                    if (fetched.email.isBlank() && fetched.displayName.isBlank()) {
                        prefs.clearAccountQuotaCache(targetMode)
                        val emptyProfile = AccountProfile(tierName = client.accountTierName)
                        _uiState.update {
                            if (it.mode == targetMode) it.copy(accountProfile = emptyProfile) else it
                        }
                    } else {
                        val merged = mergeAccountProfile(
                            prev = _uiState.value.accountProfile,
                            fetched = fetched,
                            tierOverride = client.accountTierName
                        )
                        _uiState.update {
                            if (it.mode == targetMode) it.copy(accountProfile = merged) else it
                        }
                        prefs.saveCachedAccountProfile(targetMode, merged)
                        recordSavedAccount(targetMode, merged)
                    }
                }
            }

            val quotaJob = launch {
                val quotaRes = cliManager.fetchQuotaSummary(targetMode, proxyUrl, apiKey)
                if (_uiState.value.mode != targetMode) return@launch
                quotaRes.onSuccess { q ->
                    quotaSucceeded = true
                    lastQuotaRefreshMs = System.currentTimeMillis()
                    val readyQuota = q.copy(isLoading = false, error = null)
                    _uiState.update {
                        if (it.mode == targetMode) it.copy(quotaSummary = readyQuota) else it
                    }
                    prefs.saveCachedQuotaSummary(targetMode, readyQuota)
                }.onFailure { e ->
                    val raw = e.message.orEmpty().lowercase()
                    val isAuthErr = raw.contains("authentication") || raw.contains("not logged in") || raw.contains("unauth")
                    val friendlyErr = if (isAuthErr) null else AppI18n.tr(
                        "额度暂时获取失败，点刷新重试",
                        "Couldn't load quota. Tap refresh to retry."
                    )
                    _uiState.update {
                        if (it.mode == targetMode) {
                            it.copy(
                                quotaSummary = it.quotaSummary.copy(
                                    isLoading = false,
                                    error = friendlyErr
                                )
                            )
                        } else {
                            it
                        }
                    }
                }
            }

            profileJob.join()
            quotaJob.join()

            val after = _uiState.value
            if (after.mode == targetMode &&
                quotaSucceeded &&
                after.accountProfile.email.isNotBlank() &&
                after.accountProfile.avatarBytes == null
            ) {
                val retryRes = cliManager.fetchAccountProfile(
                    mode = targetMode,
                    proxyUrl = proxyUrl,
                    tierName = client.accountTierName.ifBlank { after.accountProfile.tierName },
                    cachedAvatarUrl = after.accountProfile.avatarUrl,
                    cachedAvatarBytes = after.accountProfile.avatarBytes
                )
                if (_uiState.value.mode == targetMode) {
                    retryRes.onSuccess { fetched ->
                        if (fetched.email.isNotBlank() || fetched.displayName.isNotBlank()) {
                            val merged = mergeAccountProfile(
                                prev = _uiState.value.accountProfile,
                                fetched = fetched,
                                tierOverride = client.accountTierName
                            )
                            _uiState.update {
                                if (it.mode == targetMode) it.copy(accountProfile = merged) else it
                            }
                            prefs.saveCachedAccountProfile(targetMode, merged)
                            recordSavedAccount(targetMode, merged)
                        }
                    }
                }
            }
        }
    }

    private fun estimateTokenCount(text: String): Double {
        if (text.isEmpty()) return 0.0
        var total = 0.0
        for (ch in text) {
            val code = ch.code
            total += when {
                code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF ||
                    code in 0x3000..0x303F || code in 0xFF00..0xFFEF -> 0.65
                ch.isLetterOrDigit() || ch == ' ' -> 0.26
                else -> 0.45
            }
        }
        return total
    }

    private fun recordStreamChunk(text: String, isThought: Boolean = false) {
        if (text.isEmpty()) return
        val now = System.currentTimeMillis()
        if (turnStartMs <= 0L) turnStartMs = now
        if (turnFirstTokenMs <= 0L) turnFirstTokenMs = now
        val chunkToks = estimateTokenCount(text)
        if (isThought) {
            turnThoughtEstTokens += chunkToks
        } else {
            turnVisibleEstTokens += chunkToks
        }
        if (!turnToolRunning && turnLastChunkMs > 0L) {
            val gap = now - turnLastChunkMs
            if (gap in 1L..30_000L) {
                turnActiveGenMs += gap
                turnMeasuredTokens += chunkToks
                turnBurstIntervals += 1
            }
        }
        turnToolRunning = false
        turnLastChunkMs = now
        if (now - lastLiveSpeedUpdateMs >= 300L) {
            lastLiveSpeedUpdateMs = now
            val liveSpeed = if (turnActiveGenMs >= 1000L && turnBurstIntervals >= 1 && turnMeasuredTokens > 0.0) {
                (turnMeasuredTokens / (turnActiveGenMs / 1000.0)).coerceIn(0.1, 999.9)
            } else {
                0.0
            }
            val estVis = turnVisibleEstTokens.roundToLong().coerceAtLeast(if (turnVisibleEstTokens > 0.0) 1L else 0L)
            val estThought = turnThoughtEstTokens.roundToLong()
            val ttft = (turnFirstTokenMs - turnStartMs).coerceAtLeast(0L)
            val dur = (now - turnStartMs).coerceAtLeast(1L)
            _uiState.update { st ->
                val prev = st.usageStats
                st.copy(
                    usageStats = prev.copy(
                        lastInputTokens = 0L,
                        lastCachedReadTokens = 0L,
                        lastOutputTokens = estVis,
                        lastThoughtTokens = estThought,
                        lastTotalTokens = estVis + estThought,
                        lastTokensPerSec = if (liveSpeed > 0.0) liveSpeed else prev.lastTokensPerSec,
                        lastTtftMs = ttft,
                        lastDurationMs = dur,
                        speedIsEstimated = true
                    )
                )
            }
        }
    }

    init {
        AppI18n.apply(prefs.appLanguage)
        FastPhoneExecutor.activeAcpClient = client
        client.learnedInlineLimitMb = prefs.learnedInlineMediaLimitMb
        client.onInlineMediaLimitLearned = { limitMb, _, _ ->
            prefs.learnedInlineMediaLimitMb = limitMb
        }
        client.onInlineMediaNotice = { notice ->
            _uiState.update { it.copy(bannerMessage = notice) }
        }
        AgyEngineService.onUserStopRequested = {
            viewModelScope.launch { stopEngine() }
        }
        PhoneControlServer.onLocalOnboardingUrl = { url ->
            _uiState.update { it.copy(inAppOnboardingUrl = url, showSignInPrompt = false) }
        }
        PhoneControlServer.onExternalAuthUrl = { url ->
            _uiState.update { it.copy(authUrl = url) }
        }
        AgyEngineService.onTaskRemovedRequested = {
            shutdownForTaskRemoved()
        }
        AgyEngineService.onTaskCancelRequested = {
            viewModelScope.launch { cancelGeneration() }
        }
        AgyEngineService.onFollowUpPromptRequested = { txt ->
            viewModelScope.launch { sendSteeringMessage(txt) }
        }
        AgyEngineService.onAudioPromptRequested = { audio ->
            viewModelScope.launch { sendAudioPrompt(audio) }
        }
        AgyEngineService.onAttachImageUriRequested = { uri -> attachImageUri(uri) }
        AgyEngineService.onAttachFileUriRequested = { uri -> attachFileUri(uri) }
        AgyEngineService.onRemoveAttachedImageRequested = { idx -> removeAttachedImage(idx) }
        AgyEngineService.onRemoveAttachedFileRequested = { idx -> removeAttachedFile(idx) }
        AgyEngineService.onSelectSessionRequested = { session -> openSession(session) }
        AgyEngineService.onExitSessionRequested = { newConversation() }
        AgyEngineService.onTogglePinSessionRequested = { id -> togglePinSession(id) }
        AgyEngineService.onRenameSessionRequested = { id, title -> renameSession(id, title) }
        AgyEngineService.onDeleteSessionRequested = { id -> deleteSession(id) }
        AgyEngineService.onStartLiveVoiceRequested = { startLiveVoice() }
        AgyEngineService.onStopLiveVoiceRequested = { stopLiveVoice() }
        AgyEngineService.onLiveVoiceHangupRequested = { stopLiveVoice() }
        AgyEngineService.onFocusLiveVoiceSessionRequested = { focusActiveLiveVoiceSession() }
        AgyEngineService.onRespondElicitationFromOverlay = { rpcId, action, content ->
            respondElicitationByRpcId(rpcId, action, if (action == "accept") content else null)
        }
        AgyEngineService.onExitPlanModeFromOverlay = { exitPlanMode() }
        AgyEngineService.onApprovePlanFromOverlay = { approvePlanAndExecute() }
        AgyEngineService.onDismissPlanApprovalFromOverlay = { dismissPlanApproval() }
        AgyEngineService.onAddQuotedSnippetFromOverlay = { text, sourceRole -> addQuotedSnippet(text, sourceRole) }
        AgyEngineService.onRemoveQuotedSnippetFromOverlay = { id -> removeQuotedSnippet(id) }
        LiveVoiceSessionManager.onSessionEnded = onEnd@{ event ->
            if (!event.hadNewInteraction) {
                return@onEnd
            }
            refreshSessions()
            val targetId = event.conversationId?.takeIf { it.isNotBlank() }
                ?: event.requestedResumeId?.takeIf { it.isNotBlank() }
                ?: return@onEnd
            val endedCallStartedAtMs = lastEndedLiveVoiceStartedAtBySession[targetId]
                ?: event.requestedResumeId?.let { lastEndedLiveVoiceStartedAtBySession[it] }
                ?: lastEndedLiveVoiceStartedAtMs
            // Do not overwrite/strip a newer call's live overlay if user rapidly started Call #2 during F7 flush
            if (LiveVoiceSessionManager.state.value.isActive) {
                return@onEnd
            }
            viewModelScope.launch {
                val activeMode = _uiState.value.mode
                val flushedVoice = cliManager.loadVoiceChatLines(activeMode, targetId)
                if (LiveVoiceSessionManager.state.value.isActive) return@launch
                val hasAnyHandoff = event.hadToolHandoff ||
                    flushedVoice.any { it.role.equals("ROLE_HANDOFF", ignoreCase = true) }
                val curBeforeSync = _uiState.value
                val sameConvBefore = curBeforeSync.currentSessionId == targetId ||
                    (event.requestedResumeId != null && curBeforeSync.currentSessionId == event.requestedResumeId)
                val isBlankNewVoiceBefore = event.requestedResumeId == null && curBeforeSync.messages.isEmpty()
                val willSyncHistory = hasAnyHandoff &&
                    !curBeforeSync.isStreaming &&
                    curBeforeSync.connectionState == ConnectionState.READY &&
                    (sameConvBefore || isBlankNewVoiceBefore)

                if (willSyncHistory) {
                    if (isBlankNewVoiceBefore && curBeforeSync.currentSessionId == null) {
                        _uiState.update { st ->
                            if (LiveVoiceSessionManager.state.value.isActive) return@update st
                            if (st.currentSessionId == null && st.messages.isEmpty()) {
                                st.copy(currentSessionId = targetId)
                            } else st
                        }
                    }
                    if (LiveVoiceSessionManager.state.value.isActive) return@launch
                    val synced = syncVoiceSessionSilently(targetId, flushedVoice)
                    if (!synced && flushedVoice.isNotEmpty() && !LiveVoiceSessionManager.state.value.isActive) {
                        val diskHandoffs = cliManager.loadTranscriptHandoffTurns(activeMode, targetId)
                        if (LiveVoiceSessionManager.state.value.isActive) return@launch
                        _uiState.update { st ->
                            if (LiveVoiceSessionManager.state.value.isActive) return@update st
                            val sameConv = st.currentSessionId == targetId ||
                                (event.requestedResumeId != null && st.currentSessionId == event.requestedResumeId)
                            val isBlankNewVoice = event.requestedResumeId == null && st.messages.isEmpty()
                            if (!sameConv && !isBlankNewVoice) return@update st
                            val useDiskBase = diskHandoffs.isNotEmpty() &&
                                (st.messages.isEmpty() || st.messages.all { isLiveVoiceMsgId(it.id) })
                            val base = if (useDiskBase) {
                                diskHandoffs.flatMap { (u, a) -> listOf(u, a) }
                            } else {
                                st.messages
                            }
                            val merged = mergeVoiceChatLines(
                                baseMessages = base,
                                voiceLines = flushedVoice,
                                replaceLivePrefix = !useDiskBase,
                                callStartedAtMs = endedCallStartedAtMs
                            )
                            st.copy(
                                currentSessionId = if (isBlankNewVoice) targetId else st.currentSessionId,
                                messages = merged
                            )
                        }
                    }
                } else if (flushedVoice.isNotEmpty()) {
                    val firstUserTitle = flushedVoice
                        .firstOrNull { it.role.equals("ROLE_USER", ignoreCase = true) && it.text.isNotBlank() }
                        ?.text
                        ?.let(::cleanLiveVoiceText)
                        ?.replace(Regex("\\s+"), " ")
                        ?.trim()
                        ?.take(36)
                    _uiState.update { st ->
                        if (LiveVoiceSessionManager.state.value.isActive) return@update st
                        val sameConv = st.currentSessionId == targetId ||
                            (event.requestedResumeId != null && st.currentSessionId == event.requestedResumeId)
                        val isBlankNewVoice = event.requestedResumeId == null && st.messages.isEmpty()
                        if (!sameConv && !isBlankNewVoice) return@update st
                        val merged = mergeVoiceChatLines(
                            baseMessages = st.messages,
                            voiceLines = flushedVoice,
                            replaceLivePrefix = true,
                            callStartedAtMs = endedCallStartedAtMs
                        )
                        val nextTitle = if (
                            isBlankNewVoice &&
                            !firstUserTitle.isNullOrBlank() &&
                            (st.currentSessionTitle.isBlank() ||
                                st.currentSessionTitle == "新对话" ||
                                st.currentSessionTitle == "New chat")
                        ) {
                            firstUserTitle
                        } else {
                            st.currentSessionTitle
                        }
                        st.copy(
                            currentSessionId = if (isBlankNewVoice) targetId else st.currentSessionId,
                            currentSessionTitle = nextTitle,
                            messages = merged
                        )
                    }
                } else {
                    // Keep the live-streamed messages already visible if voice_chats JSON wasn't flushed yet
                    _uiState.update { st ->
                        if (LiveVoiceSessionManager.state.value.isActive) return@update st
                        val sameConv = st.currentSessionId == targetId ||
                            (event.requestedResumeId != null && st.currentSessionId == event.requestedResumeId)
                        val isBlankNewVoice = event.requestedResumeId == null && st.messages.isEmpty()
                        if (!sameConv && !isBlankNewVoice) return@update st
                        if (isBlankNewVoice && st.currentSessionId == null) {
                            st.copy(currentSessionId = targetId)
                        } else st
                    }
                }
            }
        }
        // Automatically apply deferred CLI/App updates once all active sessions become idle.
        viewModelScope.launch {
            combine(_uiState, LiveVoiceSessionManager.state) { st, lv ->
                Triple(
                    hasActiveRunningSessions(st, lv),
                    st.cliUpdate.pendingApplyVersion != null,
                    st.appUpdate.pendingInstallAfterIdle
                )
            }
                .distinctUntilChanged()
                .collect { (busy, hasPendingCli, hasPendingApp) ->
                    if (busy || (!hasPendingCli && !hasPendingApp)) return@collect
                    kotlinx.coroutines.delay(450L)
                    if (hasActiveRunningSessions()) return@collect
                    val latestSt = _uiState.value
                    val cliPending = latestSt.cliUpdate.pendingApplyVersion
                    val appPending = latestSt.appUpdate.pendingInstallAfterIdle
                    if (cliPending != null && appPending) {
                        val promoted = runCatching { AgyBinaryResolver.promoteStagedBinary(getApplication()) }.getOrNull() ?: cliPending
                        _uiState.update { cur ->
                            cur.copy(
                                cliUpdate = cur.cliUpdate.copy(
                                    currentVersion = promoted,
                                    previousVersion = AgyBinaryResolver.getPreviousVersion(getApplication()),
                                    isHotUpdated = true,
                                    isKernelMissing = false,
                                    latestVersion = promoted,
                                    hasUpdate = false,
                                    pendingApplyVersion = null,
                                    statusMessage = AppI18n.tr("已暂存内核 v$promoted，即将安装新版应用", "Staged kernel v$promoted; launching app installer")
                                ),
                                statusText = "${cur.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("正在安装新版应用", "Installing app update")}"
                            )
                        }
                        installDownloadedAppUpdate()
                    } else if (cliPending != null) {
                        applyPendingCliUpdate(forceNow = false)
                    } else if (appPending) {
                        _uiState.update { cur ->
                            cur.copy(
                                statusText = "${cur.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("正在安装新版应用", "Installing app update")}"
                            )
                        }
                        installDownloadedAppUpdate()
                    }
                }
        }

        viewModelScope.launch {
            var lastSyncedKey = ""
            var lastPresenceKey = ""
            var refreshedCallKey = ""
            var lastActiveLiveIds: Set<String> = emptySet()
            var activeCallStartedAtMs = 0L
            var activeCallHadInteraction = false
            var activeCallSummary: SessionSummary? = null
            LiveVoiceSessionManager.state.collect { lv ->
                if (!lv.isActive) {
                    val endedIds = lastActiveLiveIds
                    val endedStartedAt = activeCallStartedAtMs
                    val endedHadInteraction = activeCallHadInteraction
                    val endedSummary = activeCallSummary
                    lastActiveLiveIds = emptySet()
                    activeCallStartedAtMs = 0L
                    activeCallHadInteraction = false
                    activeCallSummary = null
                    lastSyncedKey = ""
                    lastPresenceKey = ""
                    refreshedCallKey = ""
                    liveVoiceBlockStartMs.clear()
                    liveVoiceBlockStartCallMs = 0L
                    lastAllocatedLiveBlockMs = 0L
                    if (endedStartedAt > 0L) {
                        lastEndedLiveVoiceStartedAtMs = endedStartedAt
                        endedIds.forEach { eid ->
                            if (eid != PENDING_LIVE_VOICE_SESSION_ID) {
                                lastEndedLiveVoiceStartedAtBySession[eid] = endedStartedAt
                            }
                        }
                    }
                    if (endedIds.isNotEmpty() || _uiState.value.liveVoiceSessionIds.isNotEmpty()) {
                        endedIds.forEach { eid ->
                            val bg = backgroundSessions[eid]
                            if (bg != null && !bg.isStreaming) {
                                backgroundSessions.remove(eid)
                            }
                        }
                        // Prevent sidebar / floating picker flicker while onSessionEnded finishes flushing voice_chats JSON
                        if (endedHadInteraction &&
                            endedSummary != null &&
                            endedSummary.sessionId != PENDING_LIVE_VOICE_SESSION_ID &&
                            rawSessions.none { it.sessionId == endedSummary.sessionId }
                        ) {
                            rawSessions = listOf(endedSummary) + rawSessions
                        }
                        var needResetSyntheticCurrent = false
                        _uiState.update { st ->
                            val nextRunning = st.runningSessionIds.filterTo(mutableSetOf()) { rid ->
                                rid !in endedIds || rid in inFlightPrompts || (st.currentSessionId == rid && st.isStreaming)
                            }
                            val nextSessions = applySessionMetadata(rawSessions)
                            val curSid = st.currentSessionId
                            if (curSid == PENDING_LIVE_VOICE_SESSION_ID ||
                                (curSid != null && curSid in endedIds && st.messages.isEmpty() && nextSessions.none { it.sessionId == curSid })
                            ) {
                                needResetSyntheticCurrent = true
                            }
                            st.copy(
                                liveVoiceSessionIds = emptySet(),
                                runningSessionIds = nextRunning,
                                sessions = nextSessions
                            )
                        }
                        if (needResetSyntheticCurrent && _uiState.value.connectionState == ConnectionState.READY) {
                            newConversation()
                        }
                    }
                    return@collect
                }

                if (lv.startedAtMs > 0L) {
                    activeCallStartedAtMs = lv.startedAtMs
                }
                if (lv.hasNewInteraction) {
                    activeCallHadInteraction = true
                }
                val activeIds = activeLiveVoiceSessionIds(lv)
                val primaryId = activeLiveVoicePrimaryId(lv) ?: PENDING_LIVE_VOICE_SESSION_ID
                lastActiveLiveIds = activeIds

                val firstUserTitle = lv.transcriptLines
                    .firstOrNull { it.role.equals("ROLE_USER", ignoreCase = true) && it.text.isNotBlank() }
                    ?.text
                    ?.let(::cleanLiveVoiceText)
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    ?.take(36)
                val liveTitleNow = firstUserTitle?.takeIf { it.isNotBlank() }
                    ?: AppI18n.tr("实时语音", "Live voice")
                if (primaryId != PENDING_LIVE_VOICE_SESSION_ID) {
                    val callIso = if (lv.startedAtMs > 0L) {
                        java.time.Instant.ofEpochMilli(lv.startedAtMs).toString()
                    } else {
                        java.time.Instant.now().toString()
                    }
                    val resolvedCwd = _uiState.value.workspaceCwd.ifBlank {
                        normalizeWorkspacePath(prefs.workspaceCwd.ifBlank { "/sdcard" })
                    }
                    activeCallSummary = SessionSummary(
                        sessionId = primaryId,
                        title = liveTitleNow,
                        cwd = resolvedCwd,
                        updatedAt = callIso,
                        isPinned = primaryId in prefs.pinnedSessionIds
                    )
                }
                val presenceKey = "${lv.startedAtMs}|${activeIds.sorted().joinToString(",")}|${lv.hasNewInteraction}|${firstUserTitle.orEmpty()}"
                if (presenceKey != lastPresenceKey) {
                    lastPresenceKey = presenceKey
                    _uiState.update { st ->
                        val updatedSessions = applySessionMetadata(rawSessions)
                        val upgradedCurrentId = if (
                            st.currentSessionId == PENDING_LIVE_VOICE_SESSION_ID &&
                            primaryId != PENDING_LIVE_VOICE_SESSION_ID
                        ) primaryId else st.currentSessionId
                        st.copy(
                            currentSessionId = upgradedCurrentId,
                            liveVoiceSessionIds = activeIds,
                            unreadCompletedSessionIds = st.unreadCompletedSessionIds - activeIds,
                            sessions = updatedSessions
                        )
                    }
                }

                val cid = lv.conversationId
                if (cid.isNullOrBlank() || !lv.hasNewInteraction || lv.transcriptLines.isEmpty()) {
                    return@collect
                }
                val callKey = "${lv.startedAtMs}:$cid"
                val key = "$callKey:" + lv.transcriptLines.joinToString("\u001F") {
                    "${it.role}:${it.text}:${it.durationMs}:${it.toolKind}:${it.isActive}"
                }
                if (key == lastSyncedKey) return@collect
                lastSyncedKey = key
                val liveTitleFallback = firstUserTitle?.takeIf { it.isNotBlank() }
                    ?: AppI18n.tr("实时语音", "Live voice")
                _uiState.update { st ->
                    val isMatchingExisting = lv.requestedResumeId != null && st.currentSessionId == lv.requestedResumeId
                    val isBlankOrSameVoice = st.currentSessionId == null ||
                        st.currentSessionId == PENDING_LIVE_VOICE_SESSION_ID ||
                        st.currentSessionId == cid ||
                        st.messages.isEmpty() ||
                        st.messages.all { isLiveVoiceMsgId(it.id) }
                    val updatedSessions = applySessionMetadata(rawSessions)
                    if (!isMatchingExisting && !isBlankOrSameVoice) {
                        val prevBg = backgroundSessions[primaryId]
                        val baseBgMsgs = prevBg?.messages.orEmpty()
                        val mergedBg = mergeVoiceChatLines(
                            baseMessages = baseBgMsgs,
                            voiceLines = lv.transcriptLines,
                            replaceLivePrefix = true,
                            callStartedAtMs = lv.startedAtMs
                        )
                        backgroundSessions[primaryId] = (prevBg ?: BackgroundSession(
                            sessionId = primaryId,
                            title = liveTitleFallback,
                            cwd = st.workspaceCwd,
                            messages = mergedBg,
                            activeAssistantId = null,
                            configOptions = st.configOptions,
                            contextUsedTokens = 0L,
                            contextMaxTokens = 0L,
                            usageStats = TurnUsageStats(),
                            pendingSteeringQueue = emptyList(),
                            turnStartMs = 0L,
                            turnFirstTokenMs = 0L,
                            turnLastChunkMs = 0L,
                            turnActiveGenMs = 0L,
                            turnMeasuredTokens = 0.0,
                            turnVisibleEstTokens = 0.0,
                            turnThoughtEstTokens = 0.0,
                            turnBurstIntervals = 0,
                            turnToolRunning = false,
                            turnHadToolCall = false,
                            isStreaming = false
                        )).copy(
                            title = prevBg?.title?.takeIf { it.isNotBlank() && it != "新对话" && it != "New chat" } ?: liveTitleFallback,
                            messages = mergedBg
                        )
                        return@update st.copy(
                            sessions = updatedSessions,
                            liveVoiceSessionIds = activeIds,
                            unreadCompletedSessionIds = st.unreadCompletedSessionIds - activeIds
                        )
                    }
                    val merged = mergeVoiceChatLines(
                        baseMessages = st.messages,
                        voiceLines = lv.transcriptLines,
                        replaceLivePrefix = true,
                        callStartedAtMs = lv.startedAtMs
                    )
                    val nextTitle = if (
                        !isMatchingExisting &&
                        !firstUserTitle.isNullOrBlank() &&
                        (st.currentSessionTitle.isBlank() ||
                            st.currentSessionTitle == "新对话" ||
                            st.currentSessionTitle == "New chat" ||
                            st.currentSessionTitle == "实时语音" ||
                            st.currentSessionTitle == "Live voice")
                    ) {
                        firstUserTitle
                    } else {
                        st.currentSessionTitle
                    }
                    st.copy(
                        currentSessionId = if (isMatchingExisting) st.currentSessionId else cid,
                        currentSessionTitle = nextTitle,
                        messages = merged,
                        sessions = updatedSessions,
                        liveVoiceSessionIds = activeIds,
                        unreadCompletedSessionIds = st.unreadCompletedSessionIds - activeIds
                    )
                }
                if (callKey != refreshedCallKey) {
                    refreshedCallKey = callKey
                    refreshSessions()
                }
            }
        }
        registerSelfBridge()
        viewModelScope.launch {
            _uiState.collect { st ->
                val activeModelOpt = st.configOptions.firstOrNull {
                    it.category == "model" || it.id.contains("model", ignoreCase = true)
                }
                val activeModelLabel = activeModelOpt?.choices?.firstOrNull { it.value == activeModelOpt.currentValue }?.name
                    ?: activeModelOpt?.currentValue.orEmpty()
                LiveTaskStateHolder.updateOverlayPrefs(
                    executionMode = st.mode,
                    conflictMode = st.overlayConflictMode,
                    voiceTriggerMode = st.voiceTriggerMode,
                    activeModelName = activeModelLabel,
                    autoExpandThinking = st.autoExpandThinking
                )
                LiveTaskStateHolder.syncConversation(
                    messages = st.messages,
                    isStreaming = st.isStreaming,
                    attachedImages = st.attachedImages,
                    attachedFiles = st.attachedFiles,
                    sessions = st.sessions,
                    currentSessionId = st.currentSessionId,
                    isLoadingSession = st.isLoadingSession,
                    hasAnyRunningTask = st.isStreaming || st.runningSessionIds.isNotEmpty() || st.liveVoiceSessionIds.isNotEmpty(),
                    runningSessionIds = st.runningSessionIds,
                    unreadCompletedSessionIds = st.unreadCompletedSessionIds,
                    liveVoiceSessionIds = st.liveVoiceSessionIds
                )
                LiveTaskStateHolder.updateTaskModeState(
                    focusText = st.focusText,
                    planItems = latestPlanItemsFromMessages(st.messages),
                    currentModeId = st.currentModeId,
                    pendingElicitation = st.pendingElicitation,
                    pendingPlanApproval = st.pendingPlanApproval,
                    slashCommands = st.slashCommands
                )
            }
        }
        observeEvents()
        autoUpdateChecked = true
        connectAndReady()
        checkAppUpdate(silent = true)
        checkCliUpdate(silent = true)
    }

    private fun observeEvents() {
        viewModelScope.launch {
            client.events.collect { ev ->
                when (ev) {
                    is AcpEvent.UserChunk -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && replayingHistory) {
                            appendReplayedUserText(ev.text)
                        }
                    }
                    is AcpEvent.UserImageChunk -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && replayingHistory) {
                            appendReplayedUserImage(ev.bytes)
                        }
                    }
                    is AcpEvent.UserVideoChunk -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && replayingHistory) {
                            appendReplayedUserVideo(ev.uri, ev.mimeType)
                        }
                    }
                    is AcpEvent.UserAudioChunk -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && replayingHistory) {
                            appendReplayedUserAudio(ev.bytes, ev.mimeType)
                        }
                    }
                    is AcpEvent.UserAudioUriChunk -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && replayingHistory) {
                            appendReplayedUserAudioPlaceholder(ev.uri, ev.mimeType)
                        }
                    }
                    is AcpEvent.AgentTextChunk -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && (replayingHistory || _uiState.value.isStreaming)) {
                            if (!replayingHistory) {
                                recordStreamChunk(ev.text, isThought = false)
                                LiveTaskStateHolder.updatePhase(
                                    AppI18n.tr("回复中", "Replying"),
                                    AppI18n.tr("正在生成回复…", "Generating reply…"),
                                    80
                                )
                                val now = System.currentTimeMillis()
                                if (now - lastIslandUpdateMs >= 800L) {
                                    lastIslandUpdateMs = now
                                    AgyEngineService.updateLiveTask(
                                        context = getApplication(),
                                        shortStatus = AppI18n.tr("回复中", "Replying"),
                                        title = "Antigravity",
                                        detail = AppI18n.tr("正在生成回复…", "Generating reply…"),
                                        progress = 80,
                                        isRunning = true
                                    )
                                }
                            }
                            appendAssistantText(ev.text)
                        } else if (ev.sessionId == _uiState.value.sideQuestion.tempSessionId) {
                            appendSideQuestionText(ev.text)
                        } else {
                            val bg = backgroundSessions[ev.sessionId]
                            if (bg != null) {
                                val (nextMsgs, nextAid) = appendAssistantTextTo(
                                    bg.messages, bg.activeAssistantId, ev.text, replaying = false, now = System.currentTimeMillis()
                                )
                                backgroundSessions[ev.sessionId] = recordBackgroundChunk(bg, ev.text, isThought = false)
                                    .copy(messages = nextMsgs, activeAssistantId = nextAid)
                            }
                        }
                    }
                    is AcpEvent.AgentThoughtChunk -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && (replayingHistory || _uiState.value.isStreaming)) {
                            if (!replayingHistory) {
                                recordStreamChunk(ev.text, isThought = true)
                                LiveTaskStateHolder.appendThought(ev.text)
                                val now = System.currentTimeMillis()
                                if (now - lastIslandUpdateMs >= 800L) {
                                    lastIslandUpdateMs = now
                                    AgyEngineService.updateLiveTask(
                                        context = getApplication(),
                                        shortStatus = AppI18n.tr("思考中", "Thinking"),
                                        title = "Antigravity",
                                        detail = AppI18n.tr("正在深度思考…", "Thinking deeply…"),
                                        progress = 30,
                                        isRunning = true
                                    )
                                }
                            }
                            appendAssistantThought(ev.text)
                        } else if (ev.sessionId == _uiState.value.sideQuestion.tempSessionId) {
                            appendSideQuestionThought(ev.text)
                        } else {
                            val bg = backgroundSessions[ev.sessionId]
                            if (bg != null) {
                                val (nextMsgs, nextAid) = appendAssistantThoughtTo(
                                    bg.messages, bg.activeAssistantId, ev.text, replaying = false, now = System.currentTimeMillis()
                                )
                                backgroundSessions[ev.sessionId] = recordBackgroundChunk(bg, ev.text, isThought = true)
                                    .copy(messages = nextMsgs, activeAssistantId = nextAid)
                            }
                        }
                    }
                    is AcpEvent.ToolCallEvent -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && (replayingHistory || _uiState.value.isStreaming)) {
                            if (!replayingHistory) {
                                val now = System.currentTimeMillis()
                                if (turnFirstTokenMs <= 0L && turnStartMs > 0L) turnFirstTokenMs = now
                                turnHadToolCall = true
                                turnToolRunning = true
                                lastIslandUpdateMs = now
                                LiveTaskStateHolder.upsertTool(
                                    id = ev.block.toolCallId,
                                    title = ev.block.title,
                                    kind = ev.block.kind,
                                    input = ev.block.input,
                                    status = ev.block.status
                                )
                                val friendly = LiveTaskStateHolder.formatFriendlyToolLabel(
                                    ev.block.title, ev.block.kind, ev.block.input
                                )
                                AgyEngineService.updateLiveTask(
                                    context = getApplication(),
                                    shortStatus = AppI18n.tr("执行中", "Running"),
                                    title = "Antigravity",
                                    detail = friendly,
                                    progress = 55,
                                    isRunning = true
                                )
                            }
                            upsertToolCall(ev.block)
                        } else if (ev.sessionId == _uiState.value.sideQuestion.tempSessionId) {
                            upsertSideQuestionToolCall(ev.block)
                        } else {
                            val bg = backgroundSessions[ev.sessionId]
                            if (bg != null) {
                                val now = System.currentTimeMillis()
                                val (nextMsgs, nextAid) = upsertToolCallIn(
                                    bg.messages, bg.activeAssistantId, ev.block, replaying = false, now = now
                                )
                                backgroundSessions[ev.sessionId] = bg.copy(
                                    messages = nextMsgs,
                                    activeAssistantId = nextAid,
                                    turnFirstTokenMs = if (bg.turnFirstTokenMs <= 0L && bg.turnStartMs > 0L) now else bg.turnFirstTokenMs,
                                    turnHadToolCall = true,
                                    turnToolRunning = true
                                )
                            }
                        }
                    }
                    is AcpEvent.PlanEvent -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && (replayingHistory || _uiState.value.isStreaming)) {
                            upsertPlan(ev.items)
                            if (!replayingHistory) {
                                LiveTaskStateHolder.updatePlanItems(ev.items)
                            }
                        } else if (ev.sessionId == _uiState.value.sideQuestion.tempSessionId) {
                            upsertSideQuestionPlan(ev.items)
                        } else {
                            val bg = backgroundSessions[ev.sessionId]
                            if (bg != null) {
                                val (nextMsgs, nextAid) = upsertPlanIn(
                                    bg.messages, bg.activeAssistantId, ev.items, replaying = false, now = System.currentTimeMillis()
                                )
                                backgroundSessions[ev.sessionId] = bg.copy(messages = nextMsgs, activeAssistantId = nextAid)
                            }
                        }
                    }
                    is AcpEvent.FocusUpdated -> {
                        val cleanFocus = ev.focus.replace('\n', ' ').trim()
                        if (ev.sessionId == _uiState.value.currentSessionId) {
                            if (!replayingHistory && _uiState.value.isStreaming) {
                                _uiState.update { it.copy(focusText = cleanFocus) }
                                LiveTaskStateHolder.updateFocus(cleanFocus)
                            }
                        } else if (ev.sessionId == _uiState.value.sideQuestion.tempSessionId) {
                            _uiState.update { st ->
                                if (st.sideQuestion.tempSessionId == ev.sessionId) {
                                    st.copy(sideQuestion = st.sideQuestion.copy(focusText = cleanFocus))
                                } else st
                            }
                        } else {
                            backgroundSessions[ev.sessionId]?.let { bg ->
                                backgroundSessions[ev.sessionId] = bg.copy(focusText = cleanFocus)
                            }
                        }
                    }
                    is AcpEvent.PlanApprovalRequested -> {
                        val turnKey = ev.sessionId to (sessionTurnTokens[ev.sessionId] ?: 0L)
                        if (turnKey in dismissedPlanApprovalSessionTurns) {
                            // User already dismissed approval for this turn; ignore trailing tool_call_update frames
                        } else if (ev.sessionId == _uiState.value.currentSessionId) {
                            if (!replayingHistory) {
                                _uiState.update { st ->
                                    val summary = ev.summary.ifBlank { st.pendingPlanApproval?.summary.orEmpty() }
                                    val nextApproval = PlanApprovalState(sessionId = ev.sessionId, summary = summary)
                                    pendingPlanApprovalsBySession[ev.sessionId] = nextApproval
                                    st.copy(pendingPlanApproval = nextApproval)
                                }
                            }
                        } else {
                            val existingSummary = backgroundSessions[ev.sessionId]?.pendingPlanApproval?.summary
                                ?: pendingPlanApprovalsBySession[ev.sessionId]?.summary
                                ?: ""
                            val nextApproval = PlanApprovalState(
                                sessionId = ev.sessionId,
                                summary = ev.summary.ifBlank { existingSummary }
                            )
                            pendingPlanApprovalsBySession[ev.sessionId] = nextApproval
                            backgroundSessions[ev.sessionId]?.let { bg ->
                                backgroundSessions[ev.sessionId] = bg.copy(pendingPlanApproval = nextApproval)
                            }
                        }
                    }
                    is AcpEvent.CommandsUpdated -> {
                        if (ev.sessionId == _uiState.value.currentSessionId) {
                            rawSlashCommands = AppI18n.mergeRawSlashCommands(ev.commands)
                            _uiState.update { it.copy(slashCommands = AppI18n.localizeSlashCommands(rawSlashCommands)) }
                        }
                    }
                    is AcpEvent.ConfigOptionsUpdated -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && activeConfigOptionSwitchCount == 0) {
                            _uiState.update { st ->
                                val nextMode = extractModeId(ev.options, st.currentModeId)
                                if (!isPlanModeId(nextMode)) pendingPlanApprovalsBySession.remove(ev.sessionId)
                                st.copy(
                                    configOptions = ev.options,
                                    currentModeId = nextMode,
                                    pendingPlanApproval = if (isPlanModeId(nextMode)) st.pendingPlanApproval else null
                                )
                            }
                        } else if (ev.sessionId == _uiState.value.sideQuestion.tempSessionId) {
                            _uiState.update { st ->
                                st.copy(sideQuestion = st.sideQuestion.copy(configOptions = ev.options))
                            }
                        } else {
                            backgroundSessions[ev.sessionId]?.let { bg ->
                                val nextMode = extractModeId(ev.options, bg.currentModeId)
                                if (!isPlanModeId(nextMode)) pendingPlanApprovalsBySession.remove(ev.sessionId)
                                backgroundSessions[ev.sessionId] = bg.copy(
                                    configOptions = ev.options,
                                    currentModeId = nextMode,
                                    pendingPlanApproval = if (isPlanModeId(nextMode)) bg.pendingPlanApproval else null
                                )
                            }
                        }
                    }
                    is AcpEvent.ModeUpdated -> {
                        if (!isPlanModeId(ev.modeId)) pendingPlanApprovalsBySession.remove(ev.sessionId)
                        if (ev.sessionId == _uiState.value.currentSessionId) {
                            _uiState.update { st ->
                                val updatedOpts = st.configOptions.map { o ->
                                    if (o.id == "mode" || o.category == "mode") o.copy(currentValue = ev.modeId) else o
                                }
                                st.copy(
                                    configOptions = updatedOpts,
                                    currentModeId = ev.modeId,
                                    pendingPlanApproval = if (isPlanModeId(ev.modeId)) st.pendingPlanApproval else null
                                )
                            }
                        } else {
                            backgroundSessions[ev.sessionId]?.let { bg ->
                                val updatedOpts = bg.configOptions.map { o ->
                                    if (o.id == "mode" || o.category == "mode") o.copy(currentValue = ev.modeId) else o
                                }
                                backgroundSessions[ev.sessionId] = bg.copy(
                                    configOptions = updatedOpts,
                                    currentModeId = ev.modeId,
                                    pendingPlanApproval = if (isPlanModeId(ev.modeId)) bg.pendingPlanApproval else null
                                )
                            }
                        }
                    }
                    is AcpEvent.SessionInfoUpdated -> {
                        if (ev.title != null) {
                            if (ev.sessionId == _uiState.value.currentSessionId) {
                                _uiState.update { it.copy(currentSessionTitle = ev.title) }
                            } else {
                                backgroundSessions[ev.sessionId]?.let { bg ->
                                    backgroundSessions[ev.sessionId] = bg.copy(title = ev.title)
                                }
                            }
                        }
                    }
                    is AcpEvent.PermissionRequested -> {
                        _uiState.update { it.copy(pendingPermission = ev.request) }
                    }
                    is AcpEvent.ElicitationRequested -> {
                        val reqSid = ev.request.sessionId.trim()
                        val curSid = _uiState.value.currentSessionId
                        if (reqSid.isNotEmpty()) {
                            pendingElicitationsBySession[reqSid] = ev.request
                        }
                        if (reqSid.isEmpty() || reqSid == curSid) {
                            _uiState.update { it.copy(pendingElicitation = ev.request) }
                        } else {
                            backgroundSessions[reqSid]?.let { bg ->
                                backgroundSessions[reqSid] = bg.copy(pendingElicitation = ev.request)
                            }
                        }
                    }
                    is AcpEvent.UsageUpdated -> {
                        if (ev.sessionId == _uiState.value.currentSessionId) {
                            _uiState.update {
                                it.copy(
                                    contextUsedTokens = ev.usedTokens,
                                    contextMaxTokens = if (ev.maxTokens > 0L) ev.maxTokens else it.contextMaxTokens
                                )
                            }
                        } else {
                            backgroundSessions[ev.sessionId]?.let { bg ->
                                backgroundSessions[ev.sessionId] = bg.copy(
                                    contextUsedTokens = ev.usedTokens,
                                    contextMaxTokens = if (ev.maxTokens > 0L) ev.maxTokens else bg.contextMaxTokens
                                )
                            }
                        }
                    }
                    is AcpEvent.AuthUrlDetected -> {
                        val prev = _uiState.value.authUrl
                        _uiState.update { it.copy(authUrl = ev.url) }
                        if (ev.url != prev) {
                            openExternalUrl(ev.url)
                        }
                    }
                    is AcpEvent.ProcessExited -> {
                        activeAssistantId = null
                        backgroundSessions.clear()
                        pendingElicitationsBySession.clear()
                        pendingPlanApprovalsBySession.clear()
                        dismissedPlanApprovalSessionTurns.clear()
                        sessionTurnTokens.clear()
                        inFlightPrompts.clear()
                        LiveTaskStateHolder.clear()
                        AgyEngineService.dismissLiveTask(getApplication())
                        _uiState.update {
                            it.copy(
                                connectionState = ConnectionState.ERROR,
                                isStreaming = false,
                                focusText = "",
                                currentModeId = "",
                                pendingPlanApproval = null,
                                runningSessionIds = emptySet(),
                                unreadCompletedSessionIds = emptySet(),
                                liveVoiceSessionIds = activeLiveVoiceSessionIds(),
                                lastErrorCode = "E_PROCESS_EXIT_${ev.exitCode}",
                                statusText = AppI18n.tr(
                                    "引擎已退出 (code=${ev.exitCode})",
                                    "Engine exited (code=${ev.exitCode})"
                                ),
                                bannerMessage = ev.message.ifBlank {
                                    AppI18n.tr(
                                        "ACP 引擎意外退出，请检查日志或重试",
                                        "ACP engine exited unexpectedly. Check logs or retry."
                                    )
                                }
                            )
                        }
                    }
                    is AcpEvent.SyncBarrier -> {
                        ev.done.complete(Unit)
                    }
                }
            }
        }
    }

    fun connectAndReady(force: Boolean = false, forceQuotaRefresh: Boolean = false) {
        if (force) {
            connectJob?.cancel()
        } else if (connectJob?.isActive == true) {
            return
        }
        connectJob = viewModelScope.launch {
            val connectStartMs = System.currentTimeMillis()
            try {
                val st = _uiState.value
                val preSpec = AgyBinaryResolver.resolve(getApplication())
                if (!preSpec.isAvailable) {
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.ERROR,
                            lastErrorCode = "E_KERNEL_MISSING",
                            statusText = AppI18n.tr("需先下载 CLI 内核", "CLI kernel download required"),
                            bannerMessage = AppI18n.tr(
                                "当前为轻量升级包，尚未检测到本地 CLI 内核，请点击「下载内核」安装官方 agy-bin",
                                "This is a lightweight build without a local CLI kernel. Tap \"Download Kernel\" to install the official agy-bin."
                            ),
                            cliUpdate = it.cliUpdate.copy(
                                currentVersion = "",
                                isHotUpdated = false,
                                isKernelMissing = true
                            )
                        )
                    }
                    checkCliUpdate(silent = true)
                    return@launch
                }
                val modeLabel = st.mode.label(AppI18n.isEnglish)
                stoppedForTaskRemoved = false
                val hasLikelyCreds = st.apiKey.isNotBlank() ||
                    st.gcpProject.isNotBlank() ||
                    st.accountProfile.email.isNotBlank() ||
                    client.hasAnyLocalAuthToken(st.mode)
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.CONNECTING,
                            suppressBootCapsule = !hasLikelyCreds,
                            statusText = if (hasLikelyCreds) {
                                AppI18n.tr("唤醒引擎", "Waking engine")
                            } else {
                                AppI18n.tr("未登录", "Not signed in")
                            },
                            bannerMessage = null,
                            lastErrorCode = null,
                            manuallyStopped = false,
                            authUrl = null,
                            cliUpdate = it.cliUpdate.copy(isKernelMissing = false)
                        )
                    }
                AgyEngineService.startOrUpdate(
                    getApplication(),
                    AppI18n.tr(
                        "${modeLabel}模式 · 连接本地 ACP...",
                        "$modeLabel · Connecting local ACP..."
                    )
                )

                val savedCliDeferred = async { cliManager.loadCliSettings(st.mode).getOrNull() }
                val startRes = client.start(
                    mode = st.mode,
                    autoApprove = st.autoApprove,
                    proxyUrl = st.proxyUrl,
                    apiKey = st.apiKey,
                    agentName = prefs.defaultAgent,
                    additionalDirs = st.additionalDirs,
                    gcpProject = st.gcpProject,
                    gcpLocation = st.gcpLocation,
                    enableSandbox = prefs.enableTerminalSandbox
                )
                if (startRes.isFailure) {
                    savedCliDeferred.cancel()
                    val rawMsg = startRes.exceptionOrNull()?.message ?: AppI18n.tr("启动失败", "Startup failed")
                    val friendly = if (rawMsg.contains("Timed out", ignoreCase = true)) {
                        AppI18n.tr(
                            "连接 Google 服务超时，请先开启 VPN 或在设置中配置 HTTP 代理后再点「重连」",
                            "Connection to Google timed out. Enable VPN or configure an HTTP proxy in Settings, then tap Reconnect."
                        )
                    } else if (st.mode == ExecutionMode.ROOT) {
                        AppI18n.tr(
                            "Root 模式启动失败，请确认已在 KernelSU 中授权 Antigravity：$rawMsg",
                            "Failed to start ROOT mode. Ensure Antigravity is granted root in KernelSU: $rawMsg"
                        )
                    } else rawMsg
                    _uiState.update {
                        it.copy(
                            connectionState = ConnectionState.ERROR,
                            lastErrorCode = DiagnosticsHelper.classifyErrorCode(rawMsg, startRes.exceptionOrNull(), st.mode),
                            statusText = AppI18n.tr("启动失败", "Startup failed"),
                            bannerMessage = friendly,
                            cliUpdate = it.cliUpdate.copy(
                                statusMessage = resolvePostRestartCliStatusMessage(
                                    it.cliUpdate.statusMessage,
                                    it.cliUpdate.currentVersion,
                                    ConnectionState.ERROR
                                )
                            )
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        engineVersion = client.agentVersion,
                        statusText = AppI18n.tr("同步会话", "Syncing session")
                    )
                }
                AgyEngineService.startOrUpdate(
                    getApplication(),
                    AppI18n.tr(
                        "${modeLabel}模式运行中 · v${client.agentVersion}",
                        "$modeLabel running · v${client.agentVersion}"
                    )
                )

                // Mirror shared OAuth token silently before creating session if target mode lacks one
                client.ensureSharedTokenIfMissing(st.mode)
                var newRes = client.newSession(st.workspaceCwd, st.additionalDirs)
                if (newRes.isFailure) {
                    val firstErr = newRes.exceptionOrNull()
                    if (firstErr is AcpRpcException && firstErr.code == -32000) {
                        val otherMode = if (st.mode == ExecutionMode.ROOT) ExecutionMode.NORMAL else ExecutionMode.ROOT
                        if (client.mirrorAuthToken(otherMode)) {
                            newRes = client.newSession(st.workspaceCwd, st.additionalDirs)
                        }
                    }
                }
                if (newRes.isSuccess) {
                    val cachedCfg = savedCliDeferred.await()
                    if (cachedCfg != null) {
                        if (cachedCfg.enableTerminalSandbox != prefs.enableTerminalSandbox) {
                            prefs.enableTerminalSandbox = cachedCfg.enableTerminalSandbox
                        }
                        _settingsState.update { cur ->
                            cur.copy(cliSettings = cachedCfg)
                        }
                    }
                    val (sid, opts) = newRes.getOrThrow()
                    val pendingMode = pendingModeIdAfterConnect
                    pendingModeIdAfterConnect = null
                    val appliedOpts = applyConfiguredSessionDefaults(
                        sid,
                        opts,
                        explicitModeOverride = pendingMode,
                        preloadedCfg = cachedCfg
                    )
                    val specNow = AgyBinaryResolver.resolve(getApplication())
                    val liveTier = client.accountTierName
                    _uiState.update {
                        val patchedProfile = if (liveTier.isNotBlank() && liveTier != it.accountProfile.tierName) {
                            it.accountProfile.copy(tierName = liveTier)
                        } else {
                            it.accountProfile
                        }
                        if (patchedProfile !== it.accountProfile &&
                            (patchedProfile.email.isNotBlank() || patchedProfile.displayName.isNotBlank())
                        ) {
                            prefs.saveCachedAccountProfile(st.mode, patchedProfile)
                        }
                        val preserveLiveVoice = LiveVoiceSessionManager.state.value.isActive &&
                            it.currentSessionId in activeLiveVoiceSessionIds() &&
                            it.messages.isNotEmpty()
                        it.copy(
                            connectionState = ConnectionState.READY,
                            accountProfile = patchedProfile,
                            currentSessionId = if (preserveLiveVoice) it.currentSessionId else sid,
                            currentSessionTitle = if (preserveLiveVoice) it.currentSessionTitle else AppI18n.tr("新对话", "New chat"),
                            messages = if (preserveLiveVoice) it.messages else emptyList(),
                            configOptions = appliedOpts,
                            focusText = "",
                            currentModeId = extractModeId(appliedOpts, ""),
                            pendingPlanApproval = null,
                            contextUsedTokens = 0L,
                            contextMaxTokens = 0L,
                            usageStats = TurnUsageStats(),
                            pendingElicitation = null,
                            cliUpdate = it.cliUpdate.copy(
                                currentVersion = client.agentVersion.ifBlank { specNow.version },
                                isHotUpdated = specNow.isHotUpdated,
                                isKernelMissing = !specNow.isAvailable,
                                statusMessage = resolvePostRestartCliStatusMessage(
                                    it.cliUpdate.statusMessage,
                                    client.agentVersion.ifBlank { specNow.version },
                                    ConnectionState.READY
                                )
                            ),
                            orchestratorPlanner = cachedCfg?.orchestratorPlanner ?: it.orchestratorPlanner,
                            orchestratorExecutor = cachedCfg?.orchestratorExecutor ?: it.orchestratorExecutor,
                            statusText = "${st.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}",
                            bannerMessage = null,
                            lastErrorCode = null,
                            suppressBootCapsule = false,
                            showSignInPrompt = false,
                            inAppOnboardingUrl = null,
                            manuallyStopped = false
                        )
                    }
                    lastConnectDurationMs = (System.currentTimeMillis() - connectStartMs).coerceAtLeast(0L)
                    refreshSessions()
                    if (!autoUpdateChecked) {
                        autoUpdateChecked = true
                        checkCliUpdate(silent = true)
                    }
                    // Defer /usage & /credits CLI spawns and voice prewarm until after session/list settles
                    viewModelScope.launch {
                        kotlinx.coroutines.delay(if (forceQuotaRefresh) 350L else 1200L)
                        if (_uiState.value.connectionState == ConnectionState.READY && _uiState.value.mode == st.mode) {
                            refreshAccountAndQuota(force = forceQuotaRefresh)
                        }
                        if (prefs.liveVoicePrewarm && _uiState.value.connectionState == ConnectionState.READY && _uiState.value.mode == st.mode) {
                            LiveVoiceSessionManager.prewarmStandby(
                                getApplication(),
                                st.mode,
                                resolveActiveSessionVoiceModel(_uiState.value)
                            )
                        }
                    }
                } else {
                    savedCliDeferred.cancel()
                    val err = newRes.exceptionOrNull()
                    if (err is AcpRpcException && err.code == -32000) {
                        prefs.clearAccountQuotaCache(st.mode)
                        rawSessions = emptyList()
                        _uiState.update {
                            it.copy(
                                connectionState = ConnectionState.AUTH_REQUIRED,
                                lastErrorCode = "E_AUTH_REQUIRED",
                                suppressBootCapsule = true,
                                sessions = emptyList(),
                                accountProfile = AccountProfile(),
                                quotaSummary = QuotaSummary(),
                                showSignInPrompt = !dismissedSignInPrompt,
                                statusText = AppI18n.tr("未登录", "Not signed in"),
                                bannerMessage = null,
                                cliUpdate = it.cliUpdate.copy(
                                    statusMessage = resolvePostRestartCliStatusMessage(
                                        it.cliUpdate.statusMessage,
                                        client.agentVersion.ifBlank { it.cliUpdate.currentVersion },
                                        ConnectionState.AUTH_REQUIRED
                                    )
                                )
                            )
                        }
                    } else {
                        val rawErr = err?.message ?: AppI18n.tr("未知错误", "Unknown error")
                        val friendlyErr = if (rawErr.contains("Timed out", ignoreCase = true)) {
                            AppI18n.tr(
                                "连接 Google 服务超时，请先开启 VPN 或在设置中配置 HTTP 代理后再点「重连」",
                                "Connection to Google timed out. Enable VPN or configure an HTTP proxy in Settings, then tap Reconnect."
                            )
                        } else {
                            rawErr
                        }
                        recentErrorCount += 1
                        _uiState.update {
                            it.copy(
                                connectionState = ConnectionState.ERROR,
                                lastErrorCode = DiagnosticsHelper.classifyErrorCode(rawErr, err, st.mode),
                                statusText = if (rawErr.contains("Timed out", ignoreCase = true)) {
                                    AppI18n.tr("连接超时", "Connection timed out")
                                } else {
                                    AppI18n.tr("建会话失败", "Session failed")
                                },
                                bannerMessage = friendlyErr,
                                cliUpdate = it.cliUpdate.copy(
                                    statusMessage = resolvePostRestartCliStatusMessage(
                                        it.cliUpdate.statusMessage,
                                        client.agentVersion.ifBlank { it.cliUpdate.currentVersion },
                                        ConnectionState.ERROR
                                    )
                                )
                            )
                        }
                    }
                }
            } finally {
                _uiState.update { it.copy(isSwitchingMode = false) }
            }
        }
    }

    fun switchMode(target: ExecutionMode) {
        val st = _uiState.value
        if (st.isSwitchingMode || st.connectionState == ConnectionState.CONNECTING || connectJob?.isActive == true) return
        if (target == st.mode && st.connectionState == ConnectionState.READY) return
        LiveVoiceSessionManager.shutdownStandby(getApplication())
        prefs.executionMode = target
        val suggestedCwd = if (target == ExecutionMode.ROOT && st.workspaceCwd.startsWith(getApplication<Application>().filesDir.absolutePath)) {
            "/data/adb/agy-root"
        } else {
            st.workspaceCwd
        }
        prefs.workspaceCwd = suggestedCwd
        lastQuotaRefreshMs = 0L
        accountQuotaJob?.cancel()
        backgroundSessions.clear()
        pendingElicitationsBySession.clear()
        pendingPlanApprovalsBySession.clear()
        dismissedPlanApprovalSessionTurns.clear()
        sessionTurnTokens.clear()
        inFlightPrompts.clear()
        val cachedProfile = prefs.loadCachedAccountProfile(target)
        val cachedQuota = prefs.loadCachedQuotaSummary(target)
        _uiState.update {
            it.copy(
                mode = target,
                runningSessionIds = emptySet(),
                unreadCompletedSessionIds = emptySet(),
                liveVoiceSessionIds = emptySet(),
                overlayConflictMode = prefs.getOverlayConflictMode(target),
                isSwitchingMode = true,
                accountProfile = cachedProfile,
                quotaSummary = cachedQuota,
                connectionState = ConnectionState.CONNECTING,
                workspaceCwd = suggestedCwd,
                currentSessionId = null,
                messages = emptyList(),
                focusText = "",
                currentModeId = "",
                pendingPlanApproval = null
            )
        }
        connectAndReady()
    }

    fun updateWorkspaceAndDirs(cwd: String, additionalDirs: List<String>) {
        val clean = normalizeWorkspacePath(cwd).ifEmpty { "/sdcard" }
        val cleanDirs = additionalDirs.map { it.trim() }.filter { it.isNotEmpty() && it != clean }.distinct()
        val dirsChanged = cleanDirs != _uiState.value.additionalDirs
        prefs.workspaceCwd = clean
        prefs.additionalDirectories = cleanDirs
        _uiState.update { it.copy(workspaceCwd = clean, additionalDirs = cleanDirs) }
        if (prefs.liveVoicePrewarm && _uiState.value.connectionState == ConnectionState.READY) {
            LiveVoiceSessionManager.notifySettingsChanged(
                getApplication(),
                _uiState.value.mode,
                resolveActiveSessionVoiceModel(_uiState.value)
            )
        }
        if (dirsChanged) {
            connectAndReady()
        } else {
            newConversation()
        }
    }

    private fun normalizeWorkspacePath(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed == "/storage/emulated/0" || trimmed == "/storage/self/primary" -> "/sdcard"
            trimmed.startsWith("/storage/emulated/0/") -> "/sdcard/" + trimmed.removePrefix("/storage/emulated/0/")
            trimmed.startsWith("/storage/self/primary/") -> "/sdcard/" + trimmed.removePrefix("/storage/self/primary/")
            else -> trimmed
        }
    }

    private fun persistSessionConfig(sessionId: String, options: List<ConfigOption>) {
        val map = options
            .filter { it.id != "mode" && it.category != "mode" && it.currentValue.isNotBlank() }
            .associate { it.id to it.currentValue }
        if (map.isNotEmpty()) {
            prefs.saveSessionConfig(sessionId, map)
        }
    }

    private suspend fun applyModelAndEffort(
        sid: String,
        initialOpts: List<ConfigOption>,
        rawModel: String
    ): List<ConfigOption> {
        val trimmed = rawModel.trim()
        if (trimmed.isEmpty()) return initialOpts
        var currentOpts = initialOpts

        suspend fun applyOption(optId: String, targetVal: String) {
            client.setConfigOption(sid, optId, targetVal).onSuccess { updated ->
                currentOpts = if (updated.isNotEmpty()) {
                    updated
                } else {
                    currentOpts.map { if (it.id == optId) it.copy(currentValue = targetVal) else it }
                }
            }
        }

        val idEffortRegex = Regex("^(.*)-(none|low|medium|high|xhigh|extra|max)$", RegexOption.IGNORE_CASE)
        val labelEffortRegex = Regex("^(.*)\\s*\\((none|low|medium|high|xhigh|extra|max)\\)$", RegexOption.IGNORE_CASE)
        val idMatch = idEffortRegex.matchEntire(trimmed)
        val labelMatch = if (idMatch == null) labelEffortRegex.matchEntire(trimmed) else null
        val baseModel = (idMatch?.groupValues?.get(1) ?: labelMatch?.groupValues?.get(1) ?: trimmed).trim()
        val rawEffort = (idMatch?.groupValues?.get(2) ?: labelMatch?.groupValues?.get(2))?.lowercase()
        val normalizedEffort = if (rawEffort == "extra") "xhigh" else rawEffort

        val modelOpt = currentOpts.firstOrNull {
            it.category == "model" || it.id.contains("model", ignoreCase = true)
        }
        if (modelOpt != null) {
            val matchedChoice = modelOpt.choices.firstOrNull { it.value.equals(trimmed, ignoreCase = true) }
                ?: modelOpt.choices.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
                ?: modelOpt.choices.firstOrNull { it.value.equals(baseModel, ignoreCase = true) }
                ?: modelOpt.choices.firstOrNull { it.name.equals(baseModel, ignoreCase = true) }
            if (matchedChoice != null && matchedChoice.value != modelOpt.currentValue) {
                applyOption(modelOpt.id, matchedChoice.value)
            }
        }

        if (normalizedEffort != null) {
            val thoughtOpt = currentOpts.firstOrNull {
                it.id.contains("thought", ignoreCase = true) ||
                    it.id.contains("thinking", ignoreCase = true) ||
                    it.id.contains("reasoning", ignoreCase = true) ||
                    it.id.contains("effort", ignoreCase = true) ||
                    it.category.contains("thought", ignoreCase = true) ||
                    it.category.contains("thinking", ignoreCase = true) ||
                    it.category.contains("reasoning", ignoreCase = true) ||
                    it.category.contains("effort", ignoreCase = true)
            }
            if (thoughtOpt != null) {
                val matchedEffort = thoughtOpt.choices.firstOrNull { ef ->
                    ef.value.equals(normalizedEffort, ignoreCase = true) ||
                        ef.name.equals(normalizedEffort, ignoreCase = true) ||
                        (normalizedEffort == "xhigh" &&
                            (ef.value.equals("extra", ignoreCase = true) || ef.name.equals("extra", ignoreCase = true)))
                }
                if (matchedEffort != null && matchedEffort.value != thoughtOpt.currentValue) {
                    applyOption(thoughtOpt.id, matchedEffort.value)
                }
            }
        }

        return currentOpts
    }

    private suspend fun restoreSessionConfig(
        sid: String,
        initialOpts: List<ConfigOption>,
        fallbackLastModel: String?
    ): List<ConfigOption> {
        var currentOpts = initialOpts
        val saved = prefs.getSessionConfig(sid)

        suspend fun applyOptionIfNeeded(opt: ConfigOption, targetVal: String) {
            if (targetVal.isBlank() || targetVal == opt.currentValue) return
            if (opt.choices.none { it.value == targetVal }) return
            client.setConfigOption(sid, opt.id, targetVal).onSuccess { updated ->
                currentOpts = if (updated.isNotEmpty()) {
                    updated
                } else {
                    currentOpts.map { if (it.id == opt.id) it.copy(currentValue = targetVal) else it }
                }
            }
        }

        if (saved.isNotEmpty()) {
            val modelOpt = currentOpts.firstOrNull {
                it.category == "model" || it.id.contains("model", ignoreCase = true)
            }
            if (modelOpt != null) {
                saved[modelOpt.id]?.let { applyOptionIfNeeded(modelOpt, it) }
            }
            val otherIds = currentOpts
                .filter { it.id != "mode" && it.category != "mode" && it.id != modelOpt?.id }
                .map { it.id }
            for (optId in otherIds) {
                val targetVal = saved[optId] ?: continue
                val liveOpt = currentOpts.firstOrNull { it.id == optId } ?: continue
                val effectiveVal = if (isThoughtConfigOpt(liveOpt)) {
                    val activeModel = currentOpts.firstOrNull(::isModelConfigOpt)?.currentValue.orEmpty()
                    val globalEffort = if (activeModel.isNotBlank() && !OrchestratorModelCatalog.isOrchestratorModel(activeModel)) {
                        prefs.getModelEffort(activeModel)
                    } else null
                    globalEffort?.let { matchEffortChoice(liveOpt.choices, it)?.value } ?: targetVal
                } else {
                    targetVal
                }
                applyOptionIfNeeded(liveOpt, effectiveVal)
            }
        } else if (!fallbackLastModel.isNullOrBlank()) {
            currentOpts = applyModelAndEffort(sid, currentOpts, fallbackLastModel)
        }

        // Global per-model effort memory takes priority over stale per-session effort
        val finalActiveModel = currentOpts.firstOrNull(::isModelConfigOpt)?.currentValue.orEmpty()
        if (finalActiveModel.isNotBlank() && !OrchestratorModelCatalog.isOrchestratorModel(finalActiveModel)) {
            val savedEffort = prefs.getModelEffort(finalActiveModel)
            val thoughtOpt = currentOpts.firstOrNull(::isThoughtConfigOpt)
            if (savedEffort != null && thoughtOpt != null) {
                val matched = matchEffortChoice(thoughtOpt.choices, savedEffort)
                if (matched != null && matched.value != thoughtOpt.currentValue) {
                    applyOptionIfNeeded(thoughtOpt, matched.value)
                }
            }
        }

        return currentOpts
    }

    private suspend fun applyConfiguredSessionDefaults(
        sid: String,
        initialOpts: List<ConfigOption>,
        explicitModeOverride: String? = null,
        preloadedCfg: CliSettingsModel? = null
    ): List<ConfigOption> {
        val cfg = preloadedCfg ?: cliManager.loadCliSettings(_uiState.value.mode).getOrNull()
        var currentOpts = initialOpts

        suspend fun applyOption(optId: String, targetVal: String) {
            client.setConfigOption(sid, optId, targetVal).onSuccess { updated ->
                currentOpts = if (updated.isNotEmpty()) {
                    updated
                } else {
                    currentOpts.map { if (it.id == optId) it.copy(currentValue = targetVal) else it }
                }
            }
        }

        // 1. Apply configured default model (+ optional effort suffix like -high / (High))
        val rawModel = cfg?.model?.trim().orEmpty()
        if (rawModel.isNotEmpty()) {
            currentOpts = applyModelAndEffort(sid, currentOpts, rawModel)
        }

        // 1b. If default model had no explicit effort suffix, restore last remembered effort for active model
        if (OrchestratorModelCatalog.splitModelEffort(rawModel).second.isEmpty()) {
            val activeModelOpt = currentOpts.firstOrNull(::isModelConfigOpt)
            val activeModelVal = activeModelOpt?.currentValue.orEmpty()
            if (activeModelVal.isNotBlank() && !OrchestratorModelCatalog.isOrchestratorModel(activeModelVal)) {
                val savedEffort = prefs.getModelEffort(activeModelVal)
                val thoughtOpt = currentOpts.firstOrNull(::isThoughtConfigOpt)
                if (savedEffort != null && thoughtOpt != null) {
                    val matched = matchEffortChoice(thoughtOpt.choices, savedEffort)
                    if (matched != null && matched.value != thoughtOpt.currentValue) {
                        applyOption(thoughtOpt.id, matched.value)
                    }
                }
            }
        }

        // 2. Apply mode override or configured agentMode (skip "auto", which is terminal-only)
        val rawMode = (explicitModeOverride ?: cfg?.agentMode)?.trim()?.lowercase().orEmpty()
        if (rawMode.isNotEmpty() && rawMode != "auto") {
            val modeOpt = currentOpts.firstOrNull { it.id == "mode" || it.category == "mode" }
            if (modeOpt != null) {
                val matchedMode = when {
                    rawMode.contains("plan") -> modeOpt.choices.firstOrNull {
                        it.value.contains("plan", ignoreCase = true) || it.name.contains("plan", ignoreCase = true)
                    }
                    rawMode.contains("accept") -> modeOpt.choices.firstOrNull {
                        it.value.contains("accept", ignoreCase = true) || it.name.contains("accept", ignoreCase = true)
                    }
                    else -> modeOpt.choices.firstOrNull {
                        it.value.contains("default", ignoreCase = true) || it.name.contains("default", ignoreCase = true)
                    }
                }
                if (matchedMode != null && matchedMode.value != modeOpt.currentValue) {
                    applyOption(modeOpt.id, matchedMode.value)
                }
            }
        }

        return currentOpts
    }

    fun dismissBanner() {
        _uiState.update {
            if (it.bannerMessage != null || it.lastErrorCode != null) {
                it.copy(bannerMessage = null, lastErrorCode = null)
            } else it
        }
    }

    fun dismissPendingCrash() {
        DiagnosticsHelper.dismissPendingCrash(getApplication())
        _uiState.update { it.copy(hasPendingCrash = false) }
    }

    fun copyDiagnostics(clearCrashAfter: Boolean = false) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val st = _uiState.value
            val report = DiagnosticsHelper.buildReport(
                context = app,
                mode = st.mode,
                connectionState = st.connectionState,
                kernelVersion = st.engineVersion.ifBlank { st.cliUpdate.currentVersion },
                proxyUrl = st.proxyUrl,
                hasApiKey = st.apiKey.isNotBlank(),
                errorCode = st.lastErrorCode,
                errorSummary = st.bannerMessage ?: st.statusText,
                memoryLogs = logs.value
            )
            com.antigravity.mobile.ui.components.copyTextToClipboard(app, report)
            if (clearCrashAfter) {
                DiagnosticsHelper.dismissPendingCrash(app)
                _uiState.update { it.copy(hasPendingCrash = false) }
            }
            android.widget.Toast.makeText(
                app,
                AppI18n.tr("已复制诊断信息（已自动脱敏）", "Diagnostics copied (redacted)"),
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun openGitHubIssues() {
        openExternalUrl(DiagnosticsHelper.ISSUES_URL)
    }

    fun newConversation() {
        openSessionJob?.cancel()
        val gen = ++replayGeneration
        replayingHistory = false
        replayBuffer.clear()
        openSessionJob = viewModelScope.launch {
            if (_uiState.value.connectionState != ConnectionState.READY) {
                connectAndReady()
                return@launch
            }
            // Keep any currently streaming session alive in the background so switching back resumes seamlessly
            detachCurrentSessionIfStreaming()
            activeAssistantId = null
            pendingSteeringQueue.clear()
            val defaultCwd = normalizeWorkspacePath(prefs.workspaceCwd.ifBlank { "/sdcard" }).ifBlank { "/sdcard" }
            _uiState.update {
                it.copy(
                    currentSessionId = null,
                    currentSessionTitle = AppI18n.tr("新对话", "New chat"),
                    workspaceCwd = defaultCwd,
                    statusText = AppI18n.tr("正在新建对话...", "Creating new chat..."),
                    messages = emptyList(),
                    isLoadingSession = false,
                    isStreaming = false,
                    contextUsedTokens = 0L,
                    contextMaxTokens = 0L,
                    usageStats = TurnUsageStats(),
                    pendingElicitation = null,
                    focusText = "",
                    currentModeId = "",
                    pendingPlanApproval = null,
                    quotedSnippets = emptyList(),
                    bannerMessage = null
                )
            }
            val res = client.newSession(defaultCwd, _uiState.value.additionalDirs)
            if (replayGeneration != gen) return@launch
            if (res.isSuccess) {
                val (sid, opts) = res.getOrThrow()
                val appliedOpts = applyConfiguredSessionDefaults(sid, opts)
                if (replayGeneration != gen) return@launch
                _uiState.update {
                    it.copy(
                        currentSessionId = sid,
                        currentSessionTitle = AppI18n.tr("新对话", "New chat"),
                        configOptions = appliedOpts,
                        currentModeId = extractModeId(appliedOpts, ""),
                        statusText = "${it.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}"
                    )
                }
                refreshSessions()
            } else {
                val e = res.exceptionOrNull()
                _uiState.update {
                    it.copy(bannerMessage = AppI18n.tr("新建对话失败: ${e?.message}", "Failed to create chat: ${e?.message}"))
                }
            }
        }
    }

    private fun applySessionMetadata(raw: List<SessionSummary>): List<SessionSummary> {
        val deleted = prefs.deletedSessionIds
        val pinned = prefs.pinnedSessionIds
        val customTitles = prefs.sessionCustomTitles
        val base = raw
            .distinctBy { it.sessionId }
            .filterNot { it.sessionId in deleted }
            .map { s ->
                val customTitle = customTitles[s.sessionId]?.takeIf { it.isNotBlank() }
                s.copy(
                    title = customTitle ?: s.title,
                    isPinned = s.sessionId in pinned
                )
            }
            .sortedByDescending { it.isPinned }
        return withActiveLiveVoiceSession(base)
    }

    fun toggleGroupSessionsByWorkspace() {
        val next = !_uiState.value.groupSessionsByWorkspace
        prefs.groupSessionsByWorkspace = next
        _uiState.update { it.copy(groupSessionsByWorkspace = next) }
    }

    fun togglePinSession(sessionId: String) {
        val nextPinned = prefs.pinnedSessionIds.toMutableSet()
        if (!nextPinned.add(sessionId)) {
            nextPinned.remove(sessionId)
        }
        prefs.pinnedSessionIds = nextPinned
        _uiState.update { it.copy(sessions = applySessionMetadata(rawSessions)) }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        val clean = newTitle.trim()
        val map = prefs.sessionCustomTitles.toMutableMap()
        if (clean.isEmpty()) {
            map.remove(sessionId)
        } else {
            map[sessionId] = clean
        }
        prefs.sessionCustomTitles = map
        _uiState.update { st ->
            val updatedList = applySessionMetadata(rawSessions)
            val resolvedTitle = updatedList.firstOrNull { it.sessionId == sessionId }?.title ?: clean.ifEmpty { st.currentSessionTitle }
            st.copy(
                sessions = updatedList,
                currentSessionTitle = if (st.currentSessionId == sessionId) resolvedTitle else st.currentSessionTitle
            )
        }
    }

    fun deleteSession(sessionId: String) {
        val nextDeleted = prefs.deletedSessionIds.toMutableSet().apply { add(sessionId) }
        prefs.deletedSessionIds = nextDeleted
        val nextPinned = prefs.pinnedSessionIds.toMutableSet().apply { remove(sessionId) }
        prefs.pinnedSessionIds = nextPinned
        val nextTitles = prefs.sessionCustomTitles.toMutableMap().apply { remove(sessionId) }
        prefs.sessionCustomTitles = nextTitles
        prefs.removeSessionConfig(sessionId)
        prefs.removeSessionUsageStats(sessionId)

        val wasCurrent = _uiState.value.currentSessionId == sessionId
        rawSessions = rawSessions.filterNot { it.sessionId == sessionId }
        backgroundSessions.remove(sessionId)
        pendingElicitationsBySession.remove(sessionId)
        pendingPlanApprovalsBySession.remove(sessionId)
        dismissedPlanApprovalSessionTurns.removeAll { it.first == sessionId }
        sessionTurnTokens.remove(sessionId)
        inFlightPrompts.remove(sessionId)
        _uiState.update {
            it.copy(
                runningSessionIds = it.runningSessionIds - sessionId,
                unreadCompletedSessionIds = it.unreadCompletedSessionIds - sessionId,
                liveVoiceSessionIds = it.liveVoiceSessionIds - sessionId
            )
        }
        if (wasCurrent) {
            openSessionJob?.cancel()
            ++replayGeneration
            replayingHistory = false
            replayBuffer.clear()
            activeAssistantId = null
            pendingSteeringQueue.clear()
            val defaultCwd = normalizeWorkspacePath(prefs.workspaceCwd.ifBlank { "/sdcard" }).ifBlank { "/sdcard" }
            _uiState.update {
                it.copy(
                    sessions = applySessionMetadata(rawSessions),
                    currentSessionId = null,
                    currentSessionTitle = AppI18n.tr("新对话", "New chat"),
                    workspaceCwd = defaultCwd,
                    messages = emptyList(),
                    attachedImages = emptyList(),
                    attachedFiles = emptyList(),
                    isLoadingSession = false,
                    isStreaming = false,
                    contextUsedTokens = 0L,
                    contextMaxTokens = 0L,
                    usageStats = TurnUsageStats(),
                    pendingElicitation = null,
                    focusText = "",
                    currentModeId = "",
                    pendingPlanApproval = null,
                    quotedSnippets = emptyList(),
                    bannerMessage = null,
                    statusText = "${it.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}"
                )
            }
            if (_uiState.value.connectionState == ConnectionState.READY) {
                newConversation()
            }
        } else {
            _uiState.update { it.copy(sessions = applySessionMetadata(rawSessions)) }
        }

        viewModelScope.launch {
            runCatching { client.cancelPrompt(sessionId) }
            runCatching { client.closeSession(sessionId) }
            client.deleteSessionFiles(_uiState.value.mode, sessionId)
        }
    }

    fun closeSession(sessionId: String) {
        deleteSession(sessionId)
    }

    fun refreshSessions() {
        viewModelScope.launch {
            val mode = _uiState.value.mode
            val fallbackCwd = normalizeWorkspacePath(prefs.workspaceCwd.ifBlank { "/sdcard" }).ifBlank { "/sdcard" }
            val acpList = client.listSessions().getOrElse { rawSessions }.map { s ->
                val norm = normalizeWorkspacePath(s.cwd)
                if (norm.isNotEmpty() && norm != s.cwd) s.copy(cwd = norm) else s
            }
            val voiceList = cliManager.listVoiceChatSessions(mode, fallbackCwd)
            val merged = mergeSessionLists(acpList, voiceList)
                .filterNot { it.sessionId in ephemeralSideSessionIds }
            rawSessions = merged
            _uiState.update { it.copy(sessions = applySessionMetadata(merged)) }
        }
    }

    private fun mergeSessionLists(
        acpSessions: List<SessionSummary>,
        voiceSessions: List<SessionSummary>
    ): List<SessionSummary> {
        if (voiceSessions.isEmpty()) return acpSessions
        val voiceById = voiceSessions.associateBy { it.sessionId }
        val placeholderTitles = setOf("", "新对话", "New chat", "Untitled", "未命名")
        val updatedAcp = acpSessions.map { s ->
            val v = voiceById[s.sessionId] ?: return@map s
            val betterUpdatedAt = when {
                v.updatedAt.isNullOrBlank() -> s.updatedAt
                s.updatedAt.isNullOrBlank() -> v.updatedAt
                v.updatedAt > s.updatedAt -> v.updatedAt
                else -> s.updatedAt
            }
            val betterTitle = if (s.title.trim() in placeholderTitles && v.title.isNotBlank()) v.title else s.title
            s.copy(title = betterTitle, updatedAt = betterUpdatedAt)
        }
        val acpIds = acpSessions.map { it.sessionId }.toHashSet()
        val voiceOnly = voiceSessions.filterNot { it.sessionId in acpIds }
        return (updatedAcp + voiceOnly).sortedByDescending { it.updatedAt.orEmpty() }
    }

    private fun appendMissingDiskVoiceHandoffs(
        replayed: List<ChatMessage>,
        diskHandoffs: List<Pair<ChatMessage.UserMessage, ChatMessage.AssistantMessage>>
    ): List<ChatMessage> {
        if (diskHandoffs.isEmpty()) return replayed
        val replayedHandoffCount = replayed.count {
            it is ChatMessage.UserMessage && isVoiceHandoffRawText(it.text)
        }
        if (diskHandoffs.size <= replayedHandoffCount) return replayed
        return replayed + diskHandoffs.drop(replayedHandoffCount).flatMap { (u, a) -> listOf(u, a) }
    }

    private fun hydrateReplayedMessages(
        sessionId: String,
        replayed: List<ChatMessage>,
        transcriptMeta: AgyCliManager.SessionTranscriptMeta
    ): List<ChatMessage> {
        val turnMedia = transcriptMeta.turns
        val savedDurs = prefs.loadSessionTurnDurations(sessionId)
        val replayedUserCount = replayed.count { it is ChatMessage.UserMessage }
        val userCountsAligned = replayedUserCount == turnMedia.size
        val hasMedia = turnMedia.any {
            it.images.isNotEmpty() || it.videos.isNotEmpty() || it.audios.isNotEmpty()
        }
        val hasDurations = savedDurs.any { it > 0L } || turnMedia.any { it.durationMs > 0L }
        val hasTimestamps = turnMedia.any { it.createdAtMs > 0L }
        val mappedMessages = if (hasMedia || hasDurations || hasTimestamps) {
            var uIdx = 0
            var tmCursor = 0
            var lastMatchedTurn: AgyCliManager.SessionTurnMedia? = null
            var aIdx = 0
            replayed.map { m ->
                when (m) {
                    is ChatMessage.UserMessage -> {
                        val curIdx = uIdx++
                        val matched = if (userCountsAligned) {
                            turnMedia.getOrNull(curIdx)
                        } else {
                            val foundIdx = matchReplayUserTurnIndex(m, turnMedia, tmCursor)
                            if (foundIdx >= 0) {
                                tmCursor = foundIdx + 1
                                turnMedia[foundIdx]
                            } else {
                                null
                            }
                        }
                        lastMatchedTurn = matched
                        if (matched != null) {
                            val nextTs = if (matched.createdAtMs > 0L) matched.createdAtMs else m.timestamp
                            val needsAudioRestore = m.audioPreviews.isEmpty() || m.audioPreviews.any {
                                it.localPath.isBlank() || !java.io.File(it.localPath).canRead()
                            }
                            val nextAudios = when {
                                matched.audios.isEmpty() -> m.audioPreviews
                                m.audioPreviews.isEmpty() -> matched.audios
                                needsAudioRestore -> matched.audios
                                else -> m.audioPreviews
                            }
                            val nextImages = m.imagePreviews.ifEmpty { matched.images }
                            val nextVideos = m.videoPreviews.ifEmpty { matched.videos }
                            if (nextTs != m.timestamp ||
                                nextImages !== m.imagePreviews ||
                                nextVideos !== m.videoPreviews ||
                                nextAudios !== m.audioPreviews
                            ) {
                                m.copy(
                                    imagePreviews = nextImages,
                                    videoPreviews = nextVideos,
                                    audioPreviews = nextAudios,
                                    timestamp = nextTs
                                )
                            } else m
                        } else m
                    }
                    is ChatMessage.AssistantMessage -> {
                        val curAIdx = aIdx++
                        val restoredDur = if (m.durationMs <= 0L) {
                            savedDurs.getOrNull(curAIdx)?.takeIf { it > 0L }
                                ?: lastMatchedTurn?.durationMs?.takeIf { it > 0L }
                                ?: 0L
                        } else m.durationMs
                        val nextTs = if (m.timestamp <= 0L && (lastMatchedTurn?.createdAtMs ?: 0L) > 0L) {
                            lastMatchedTurn!!.createdAtMs
                        } else m.timestamp
                        if (restoredDur != m.durationMs || nextTs != m.timestamp) {
                            m.copy(durationMs = restoredDur, timestamp = nextTs)
                        } else m
                    }
                }
            }
        } else {
            replayed
        }
        // Recover pure-audio user turns that agy acp omitted (and split merged assistant replies)
        val splitMessages = if (turnMedia.any { it.audios.isNotEmpty() }) {
            val userCount = mappedMessages.count { it is ChatMessage.UserMessage }
            if (userCount < turnMedia.size) {
                recoverMissingAudioTurns(mappedMessages, turnMedia, savedDurs)
            } else {
                mappedMessages
            }
        } else {
            mappedMessages
        }
        // Hydrate invoke_subagent conversationId/logAbsoluteUri stripped by agy acp replay
        val hydratedMessages = if (transcriptMeta.subagents.isNotEmpty()) {
            val remainingRefs = transcriptMeta.subagents.toMutableList()
            splitMessages.map { msg ->
                if (msg !is ChatMessage.AssistantMessage || remainingRefs.isEmpty()) {
                    msg
                } else {
                    var changed = false
                    val updatedBlocks = msg.blocks.map { b ->
                        if (b is AssistantBlock.ToolCallBlock &&
                            SubagentInspector.isInvokeSubagentTool(b) &&
                            !b.output.contains("conversationId") &&
                            remainingRefs.isNotEmpty()
                        ) {
                            val matchedIdx = remainingRefs.indexOfFirst { ref ->
                                ref.role.isNotBlank() && ref.role != "子智能体" && ref.role != "Subagent" && b.input.contains(ref.role)
                            }.takeIf { it >= 0 } ?: 0
                            val ref = remainingRefs.removeAt(matchedIdx)
                            changed = true
                            val hydratedOut = buildString {
                                append("Created the following subagent:\n{\n")
                                append("  \"conversationId\": \"${ref.conversationId}\"")
                                if (ref.logPath.isNotBlank()) {
                                    append(",\n  \"logAbsoluteUri\": \"file://${ref.logPath}\"")
                                }
                                append("\n}")
                            }
                            b.copy(output = hydratedOut)
                        } else b
                    }
                    if (changed) msg.copy(blocks = updatedBlocks) else msg
                }
            }
        } else {
            splitMessages
        }
        val savedElicitations = prefs.loadSessionElicitationSteps(sessionId)
        return if (savedElicitations.isNotEmpty()) {
            mergePersistedElicitationSteps(hydratedMessages, savedElicitations)
        } else {
            hydratedMessages
        }
    }

    private suspend fun syncVoiceSessionSilently(
        sessionId: String,
        flushedVoice: List<LiveVoiceTranscriptLine>
    ): Boolean {
        if (_uiState.value.isStreaming) return false
        val gen = ++replayGeneration
        replayBuffer = mutableListOf()
        replayingHistory = true
        try {
            val cwd = _uiState.value.workspaceCwd
            val activeMode = _uiState.value.mode
            val res = client.loadSession(sessionId, cwd, _uiState.value.additionalDirs)
            client.awaitEventsDrained()
            if (replayGeneration == gen && res.isSuccess) {
                val transcriptMeta = cliManager.loadSessionTranscriptMeta(activeMode, sessionId)
                val loadedOpts = res.getOrNull().orEmpty()
                if (loadedOpts.isNotEmpty()) {
                    val restored = restoreSessionConfig(
                        sid = sessionId,
                        initialOpts = loadedOpts,
                        fallbackLastModel = transcriptMeta.lastModel
                    )
                    if (_uiState.value.currentSessionId == sessionId) {
                        _uiState.update {
                            val nextMode = extractModeId(restored, it.currentModeId)
                            it.copy(
                                configOptions = restored,
                                currentModeId = nextMode,
                                pendingPlanApproval = if (isPlanModeId(nextMode)) it.pendingPlanApproval else null
                            )
                        }
                    }
                }
                val replayed = hydrateReplayedMessages(sessionId, replayBuffer.toList(), transcriptMeta)
                val diskHandoffs = cliManager.loadTranscriptHandoffTurns(activeMode, sessionId)
                val hydratedReplayed = appendMissingDiskVoiceHandoffs(replayed, diskHandoffs)
                val merged = if (flushedVoice.isNotEmpty()) {
                    mergeVoiceChatLines(hydratedReplayed, flushedVoice, replaceLivePrefix = false)
                } else {
                    sanitizeVoiceHandoffMessages(hydratedReplayed)
                }
                if (merged.isNotEmpty() && _uiState.value.currentSessionId == sessionId && !_uiState.value.isStreaming) {
                    _uiState.update { st ->
                        st.copy(messages = merged)
                    }
                    return true
                }
            }
            return false
        } finally {
            if (replayGeneration == gen) {
                replayingHistory = false
                replayBuffer.clear()
            }
        }
    }

    private fun findTextAnchor(text: String, anchor: String, minStart: Int): Int {
        val clean = anchor.trim()
        if (clean.isEmpty() || minStart >= text.length) return -1
        for (len in listOf(clean.length, 16, 8).distinct()) {
            if (clean.length < len && len != clean.length) continue
            val needle = clean.take(len)
            if (needle.length < 3 && clean.length >= 3) continue
            val idx = text.indexOf(needle, startIndex = minStart.coerceAtLeast(0))
            if (idx >= 0) return idx
        }
        return -1
    }

    private fun recoverMissingAudioTurns(
        mappedMessages: List<ChatMessage>,
        turnMedia: List<AgyCliManager.SessionTurnMedia>,
        savedDurs: List<Long>
    ): List<ChatMessage> {
        val msgs = mappedMessages.toMutableList()
        var searchMsgIdx = 0
        var searchBlockIdx = 0
        var searchCharIdx = 0
        val matchedUserIds = mutableSetOf<String>()

        for (turn in turnMedia) {
            if (turn.audios.isEmpty()) {
                // Advance cursor past an existing user message belonging to this non-audio turn
                val uIdx = msgs.indices.firstOrNull { idx ->
                    idx >= searchMsgIdx &&
                        msgs[idx] is ChatMessage.UserMessage &&
                        msgs[idx].id !in matchedUserIds &&
                        (turn.userText.isBlank() || (msgs[idx] as ChatMessage.UserMessage).text.trim() == turn.userText)
                }
                if (uIdx != null) {
                    val existingU = msgs[uIdx] as ChatMessage.UserMessage
                    if (existingU.timestamp <= 0L && turn.createdAtMs > 0L) {
                        msgs[uIdx] = existingU.copy(timestamp = turn.createdAtMs)
                    }
                    matchedUserIds += existingU.id
                    searchMsgIdx = uIdx + 1
                    searchBlockIdx = 0
                    searchCharIdx = 0
                }
                continue
            }

            // Skip if this exact audio turn is already attached to a UserMessage
            val targetPath = turn.audios.firstOrNull()?.localPath.orEmpty()
            val alreadyIdx = msgs.indices.firstOrNull { idx ->
                val m = msgs[idx]
                m is ChatMessage.UserMessage &&
                    m.id !in matchedUserIds &&
                    targetPath.isNotEmpty() &&
                    m.audioPreviews.any { it.localPath == targetPath }
            }
            if (alreadyIdx != null) {
                val existingU = msgs[alreadyIdx] as ChatMessage.UserMessage
                if (existingU.timestamp <= 0L && turn.createdAtMs > 0L) {
                    msgs[alreadyIdx] = existingU.copy(timestamp = turn.createdAtMs)
                }
                matchedUserIds += existingU.id
                searchMsgIdx = alreadyIdx + 1
                searchBlockIdx = 0
                searchCharIdx = 0
                continue
            }

            // Locate split point inside AssistantMessage blocks using first reply anchor
            var splitMsgIdx = -1
            var splitBlockIdx = -1
            var splitCharOffset = 0
            val kind = turn.firstReplyKind
            val anchor = turn.firstReplyAnchor
            val hint = turn.firstToolHint

            if (kind == "text" && anchor.isNotBlank()) {
                outer@ for (mi in searchMsgIdx until msgs.size) {
                    val m = msgs[mi] as? ChatMessage.AssistantMessage ?: continue
                    val startBi = if (mi == searchMsgIdx) searchBlockIdx else 0
                    for (bi in startBi until m.blocks.size) {
                        val b = m.blocks[bi]
                        if (b is AssistantBlock.TextBlock) {
                            val startCi = if (mi == searchMsgIdx && bi == searchBlockIdx) searchCharIdx else 0
                            val found = findTextAnchor(b.text, anchor, startCi)
                            if (found >= 0) {
                                splitMsgIdx = mi
                                splitBlockIdx = bi
                                splitCharOffset = found
                                break@outer
                            }
                        }
                    }
                }
            } else if (kind == "thought" && anchor.isNotBlank()) {
                outer@ for (mi in searchMsgIdx until msgs.size) {
                    val m = msgs[mi] as? ChatMessage.AssistantMessage ?: continue
                    val startBi = if (mi == searchMsgIdx) searchBlockIdx else 0
                    for (bi in startBi until m.blocks.size) {
                        val b = m.blocks[bi]
                        if (b is AssistantBlock.ThoughtBlock && findTextAnchor(b.text, anchor, 0) >= 0) {
                            splitMsgIdx = mi
                            splitBlockIdx = bi
                            splitCharOffset = 0
                            break@outer
                        }
                    }
                }
            } else if (kind == "tool" && (anchor.isNotBlank() || hint.isNotBlank())) {
                fun normHay(b: AssistantBlock.ToolCallBlock): String =
                    "${b.title}\n${b.input}\n${b.output}"
                        .replace("\\\"", "\"")
                        .replace(Regex("""["'\\]"""), " ")
                        .replace(Regex("""\s+"""), " ")
                val normHint = hint.replace(Regex("""["'\\]"""), " ").replace(Regex("""\s+"""), " ").trim()
                val isGenericBuiltin = anchor in setOf("run_command", "read_file", "search_web", "edit_file", "write_file", "update_steps", "call_mcp_tool")

                // Pass 1: match tool hint (works for double-escaped run_command whose ACP title omits "run_command")
                if (normHint.isNotBlank()) {
                    outer@ for (mi in searchMsgIdx until msgs.size) {
                        val m = msgs[mi] as? ChatMessage.AssistantMessage ?: continue
                        val startBi = if (mi == searchMsgIdx) searchBlockIdx else 0
                        for (bi in startBi until m.blocks.size) {
                            val b = m.blocks[bi]
                            if (b is AssistantBlock.ToolCallBlock) {
                                val hay = normHay(b)
                                val nameOk = isGenericBuiltin || anchor.isBlank() || hay.contains(anchor, ignoreCase = true)
                                if (nameOk && hay.contains(normHint, ignoreCase = true)) {
                                    splitMsgIdx = mi
                                    splitBlockIdx = bi
                                    splitCharOffset = 0
                                    break@outer
                                }
                            }
                        }
                    }
                }
                // Pass 2: retry hint alone even if tool name format differed in ACP title
                if (splitMsgIdx < 0 && normHint.length >= 4) {
                    outer@ for (mi in searchMsgIdx until msgs.size) {
                        val m = msgs[mi] as? ChatMessage.AssistantMessage ?: continue
                        val startBi = if (mi == searchMsgIdx) searchBlockIdx else 0
                        for (bi in startBi until m.blocks.size) {
                            val b = m.blocks[bi]
                            if (b is AssistantBlock.ToolCallBlock && normHay(b).contains(normHint, ignoreCase = true)) {
                                splitMsgIdx = mi
                                splitBlockIdx = bi
                                splitCharOffset = 0
                                break@outer
                            }
                        }
                    }
                }
                // Pass 3: fallback to non-generic tool name (e.g. MCP tool names like phone_island / phone_act)
                if (splitMsgIdx < 0 && anchor.isNotBlank() && !isGenericBuiltin) {
                    outer@ for (mi in searchMsgIdx until msgs.size) {
                        val m = msgs[mi] as? ChatMessage.AssistantMessage ?: continue
                        val startBi = if (mi == searchMsgIdx) searchBlockIdx else 0
                        for (bi in startBi until m.blocks.size) {
                            val b = m.blocks[bi]
                            if (b is AssistantBlock.ToolCallBlock && normHay(b).contains(anchor, ignoreCase = true)) {
                                splitMsgIdx = mi
                                splitBlockIdx = bi
                                splitCharOffset = 0
                                break@outer
                            }
                        }
                    }
                }
            }

            val restoredUser = ChatMessage.UserMessage(
                id = UUID.randomUUID().toString(),
                text = "",
                audioPreviews = turn.audios,
                timestamp = turn.createdAtMs
            )
            matchedUserIds += restoredUser.id

            if (splitMsgIdx >= 0) {
                val target = msgs[splitMsgIdx] as ChatMessage.AssistantMessage
                val targetBlock = target.blocks[splitBlockIdx]
                val leftBlocks = mutableListOf<AssistantBlock>()
                val rightBlocks = mutableListOf<AssistantBlock>()
                leftBlocks.addAll(target.blocks.subList(0, splitBlockIdx))
                if (targetBlock is AssistantBlock.TextBlock && splitCharOffset > 0) {
                    val before = targetBlock.text.substring(0, splitCharOffset).trimEnd()
                    val after = targetBlock.text.substring(splitCharOffset).trimStart()
                    if (before.isNotEmpty()) leftBlocks.add(targetBlock.copy(text = before))
                    if (after.isNotEmpty()) rightBlocks.add(targetBlock.copy(text = after))
                    rightBlocks.addAll(target.blocks.subList(splitBlockIdx + 1, target.blocks.size))
                } else {
                    rightBlocks.addAll(target.blocks.subList(splitBlockIdx, target.blocks.size))
                }

                if (leftBlocks.isEmpty()) {
                    val prev = msgs.getOrNull(splitMsgIdx - 1)
                    if (prev is ChatMessage.UserMessage && prev.text.isBlank() && prev.audioPreviews.isEmpty()) {
                        msgs[splitMsgIdx - 1] = prev.copy(
                            audioPreviews = turn.audios,
                            timestamp = if (prev.timestamp > 0L) prev.timestamp else turn.createdAtMs
                        )
                        matchedUserIds += prev.id
                        searchMsgIdx = splitMsgIdx
                    } else {
                        msgs.add(splitMsgIdx, restoredUser)
                        searchMsgIdx = splitMsgIdx + 1
                    }
                    searchBlockIdx = if (rightBlocks.firstOrNull() is AssistantBlock.TextBlock) 0 else 1
                    searchCharIdx = if (rightBlocks.firstOrNull() is AssistantBlock.TextBlock) 1 else 0
                } else {
                    val leftAsst = target.copy(id = UUID.randomUUID().toString(), blocks = leftBlocks, durationMs = 0L)
                    val rightAsst = target.copy(id = UUID.randomUUID().toString(), blocks = rightBlocks, durationMs = 0L)
                    msgs[splitMsgIdx] = leftAsst
                    msgs.add(splitMsgIdx + 1, restoredUser)
                    msgs.add(splitMsgIdx + 2, rightAsst)
                    searchMsgIdx = splitMsgIdx + 2
                    searchBlockIdx = if (rightBlocks.firstOrNull() is AssistantBlock.TextBlock) 0 else 1
                    searchCharIdx = if (rightBlocks.firstOrNull() is AssistantBlock.TextBlock) 1 else 0
                }
            } else {
                // Fallback without poisoning searchMsgIdx so subsequent anchored turns still split cleanly
                val orphanAsstIdx = msgs.indices.firstOrNull { idx ->
                    idx >= searchMsgIdx &&
                        msgs[idx] is ChatMessage.AssistantMessage &&
                        msgs.getOrNull(idx - 1) !is ChatMessage.UserMessage
                }
                if (orphanAsstIdx != null) {
                    msgs.add(orphanAsstIdx, restoredUser)
                    searchMsgIdx = orphanAsstIdx + 1
                    searchBlockIdx = 0
                    searchCharIdx = 0
                } else {
                    msgs.add(restoredUser)
                }
            }
        }

        // Re-align per-turn durations across the recovered message sequence
        var lastUserIdx = -1
        var aOrdinal = 0
        return msgs.map { msg ->
            when (msg) {
                is ChatMessage.UserMessage -> {
                    lastUserIdx++
                    msg
                }
                is ChatMessage.AssistantMessage -> {
                    val ord = aOrdinal++
                    val dur = savedDurs.getOrNull(ord)?.takeIf { it > 0L }
                        ?: turnMedia.getOrNull(lastUserIdx)?.durationMs?.takeIf { it > 0L }
                        ?: msg.durationMs
                    if (dur > 0L && dur != msg.durationMs) msg.copy(durationMs = dur) else msg
                }
            }
        }
    }

    private fun isVoiceHandoffRawText(text: String): Boolean =
        isVoiceHandoffRawTextCompat(text)

    private fun cleanLiveVoiceText(raw: String): String =
        cleanLiveVoiceTextCompat(raw)

    private fun sanitizeVoiceHandoffMessages(messages: List<ChatMessage>): List<ChatMessage> =
        sanitizeVoiceHandoffMessagesCompat(messages)

    private fun isLiveVoiceMsgId(id: String): Boolean =
        isLiveVoiceMsgIdCompat(id)

    private fun mergeVoiceChatLines(
        baseMessages: List<ChatMessage>,
        voiceLines: List<LiveVoiceTranscriptLine>,
        replaceLivePrefix: Boolean = false,
        callStartedAtMs: Long = LiveVoiceSessionManager.state.value.startedAtMs
    ): List<ChatMessage> = mergeVoiceHistoryMessages(
        baseMessages = baseMessages,
        voiceLines = voiceLines,
        replaceLivePrefix = replaceLivePrefix,
        callStartedAtMs = callStartedAtMs,
        stableBlockStartMs = ::stableLiveVoiceBlockStartMs
    )

    fun openSession(session: SessionSummary, forceReload: Boolean = false) {
        if (!forceReload && session.sessionId == _uiState.value.currentSessionId && !_uiState.value.isLoadingSession) {
            if (session.sessionId in _uiState.value.unreadCompletedSessionIds) {
                _uiState.update { it.copy(unreadCompletedSessionIds = it.unreadCompletedSessionIds - session.sessionId) }
            }
            return
        }
        openSessionJob?.cancel()
        val gen = ++replayGeneration
        // Preserve the outgoing session if it is still streaming so returning does not interrupt or reload it
        detachCurrentSessionIfStreaming()
        if (session.sessionId == PENDING_LIVE_VOICE_SESSION_ID) {
            activeAssistantId = null
            pendingSteeringQueue.clear()
            replayingHistory = false
            replayBuffer.clear()
            val lvNow = LiveVoiceSessionManager.state.value
            val liveMsgs = if (lvNow.transcriptLines.isNotEmpty()) {
                mergeVoiceChatLines(emptyList(), lvNow.transcriptLines, replaceLivePrefix = true, callStartedAtMs = lvNow.startedAtMs)
            } else emptyList()
            _uiState.update { st ->
                st.copy(
                    currentSessionId = activeLiveVoicePrimaryId(lvNow) ?: PENDING_LIVE_VOICE_SESSION_ID,
                    currentSessionTitle = session.title.ifBlank { AppI18n.tr("实时语音", "Live voice") },
                    messages = liveMsgs,
                    isLoadingSession = false,
                    isStreaming = false,
                    unreadCompletedSessionIds = st.unreadCompletedSessionIds - session.sessionId,
                    pendingElicitation = null,
                    focusText = "",
                    currentModeId = "",
                    pendingPlanApproval = null,
                    quotedSnippets = emptyList(),
                    bannerMessage = null,
                    sessionLoadedVersion = st.sessionLoadedVersion + 1,
                    statusText = "${st.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}"
                )
            }
            return
        }
        val liveBg = backgroundSessions.remove(session.sessionId)
        if (liveBg != null) {
            restoreBackgroundSession(liveBg)
            return
        }
        openSessionJob = viewModelScope.launch {
            activeAssistantId = null
            pendingSteeringQueue.clear()
            replayBuffer = mutableListOf()
            replayingHistory = true
            val normSessionCwd = normalizeWorkspacePath(session.cwd)
            _uiState.update {
                it.copy(
                    currentSessionId = session.sessionId,
                    currentSessionTitle = session.title,
                    workspaceCwd = normSessionCwd.ifEmpty { it.workspaceCwd },
                    messages = emptyList(),
                    isLoadingSession = true,
                    isStreaming = false,
                    unreadCompletedSessionIds = it.unreadCompletedSessionIds - session.sessionId,
                    contextUsedTokens = 0L,
                    contextMaxTokens = 0L,
                    usageStats = prefs.loadSessionUsageStats(session.sessionId),
                    pendingElicitation = pendingElicitationsBySession[session.sessionId],
                    focusText = "",
                    currentModeId = "",
                    pendingPlanApproval = pendingPlanApprovalsBySession[session.sessionId],
                    quotedSnippets = emptyList(),
                    bannerMessage = null,
                    statusText = AppI18n.tr("正在加载历史消息...", "Loading history...")
                )
            }
            try {
                val res = client.loadSession(
                    session.sessionId,
                    normSessionCwd.ifEmpty { _uiState.value.workspaceCwd },
                    _uiState.value.additionalDirs
                )
                client.awaitEventsDrained()
                if (replayGeneration == gen) {
                    res.onSuccess { opts ->
                        val activeMode = _uiState.value.mode
                        val transcriptMeta = cliManager.loadSessionTranscriptMeta(activeMode, session.sessionId)
                        val baseOpts = if (opts.isNotEmpty()) {
                            opts
                        } else {
                            val liveMode = _uiState.value.currentModeId
                            val fallbackNonPlan = resolveNonPlanModeId(_uiState.value.configOptions)
                            _uiState.value.configOptions.map { o ->
                                if (o.id == "mode" || o.category == "mode") {
                                    o.copy(currentValue = liveMode.ifBlank { fallbackNonPlan })
                                } else o
                            }
                        }
                        val restoredOpts = restoreSessionConfig(
                            sid = session.sessionId,
                            initialOpts = baseOpts,
                            fallbackLastModel = transcriptMeta.lastModel
                        )
                        val elicitationMerged = hydrateReplayedMessages(
                            sessionId = session.sessionId,
                            replayed = replayBuffer.toList(),
                            transcriptMeta = transcriptMeta
                        )
                        val voiceLines = cliManager.loadVoiceChatLines(activeMode, session.sessionId)
                        val historyMerged = if (voiceLines.isNotEmpty()) {
                            val diskHandoffs = cliManager.loadTranscriptHandoffTurns(activeMode, session.sessionId)
                            val hydratedBase = appendMissingDiskVoiceHandoffs(elicitationMerged, diskHandoffs)
                            mergeVoiceChatLines(hydratedBase, voiceLines, replaceLivePrefix = false)
                        } else {
                            sanitizeVoiceHandoffMessages(elicitationMerged)
                        }
                        val lvNow = LiveVoiceSessionManager.state.value
                        val nextMessages = if (
                            session.sessionId in activeLiveVoiceSessionIds(lvNow) &&
                            lvNow.transcriptLines.isNotEmpty()
                        ) {
                            mergeVoiceChatLines(
                                baseMessages = historyMerged,
                                voiceLines = lvNow.transcriptLines,
                                replaceLivePrefix = true,
                                callStartedAtMs = lvNow.startedAtMs
                            )
                        } else {
                            historyMerged
                        }
                        if (replayGeneration == gen) {
                            replayingHistory = false
                            _uiState.update { st ->
                                val nextMode = if (opts.isNotEmpty()) {
                                    extractModeId(restoredOpts, st.currentModeId)
                                } else {
                                    st.currentModeId
                                }
                                val storedApproval = pendingPlanApprovalsBySession[session.sessionId]
                                val nextApproval = when {
                                    isPlanModeId(nextMode) -> st.pendingPlanApproval ?: storedApproval
                                    storedApproval != null -> storedApproval
                                    else -> null
                                }
                                st.copy(
                                    messages = nextMessages,
                                    configOptions = restoredOpts,
                                    currentModeId = nextMode,
                                    pendingElicitation = pendingElicitationsBySession[session.sessionId],
                                    pendingPlanApproval = nextApproval,
                                    isLoadingSession = false,
                                    sessionLoadedVersion = st.sessionLoadedVersion + 1,
                                    statusText = "${st.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}"
                                )
                            }
                            if (prefs.liveVoicePrewarm && _uiState.value.connectionState == ConnectionState.READY) {
                                LiveVoiceSessionManager.syncStandbyModel(
                                    getApplication(),
                                    _uiState.value.mode,
                                    resolveActiveSessionVoiceModel(_uiState.value)
                                )
                            }
                        }
                    }.onFailure { e ->
                        val activeMode = _uiState.value.mode
                        val lvNow = LiveVoiceSessionManager.state.value
                        val voiceOnlyLines = cliManager.loadVoiceChatLines(activeMode, session.sessionId)
                        val isActiveLiveSession = session.sessionId in activeLiveVoiceSessionIds(lvNow)
                        val useLiveOverlay = isActiveLiveSession && lvNow.transcriptLines.isNotEmpty()
                        if ((isActiveLiveSession || voiceOnlyLines.isNotEmpty()) && replayGeneration == gen) {
                            val voiceMsgs = when {
                                useLiveOverlay -> mergeVoiceChatLines(
                                    baseMessages = emptyList(),
                                    voiceLines = lvNow.transcriptLines,
                                    replaceLivePrefix = true,
                                    callStartedAtMs = lvNow.startedAtMs
                                )
                                voiceOnlyLines.isNotEmpty() -> mergeVoiceChatLines(
                                    baseMessages = emptyList(),
                                    voiceLines = voiceOnlyLines,
                                    replaceLivePrefix = false
                                )
                                else -> emptyList()
                            }
                            _uiState.update { st ->
                                st.copy(
                                    messages = voiceMsgs,
                                    isLoadingSession = false,
                                    sessionLoadedVersion = st.sessionLoadedVersion + 1,
                                    bannerMessage = null,
                                    statusText = "${st.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}"
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    isLoadingSession = false,
                                    bannerMessage = AppI18n.tr("加载会话失败: ${e.message}", "Failed to load chat: ${e.message}")
                                )
                            }
                        }
                    }
                }
            } finally {
                if (replayGeneration == gen) {
                    replayingHistory = false
                    replayBuffer.clear()
                    _uiState.update {
                        if (it.isLoadingSession) it.copy(isLoadingSession = false) else it
                    }
                }
            }
        }
    }

    fun sendMessage(text: String) {
        val st = _uiState.value
        if (st.isStreaming) {
            sendSteeringMessage(text)
            return
        }
        val imgs = st.attachedImages
        val files = st.attachedFiles
        val quotes = st.quotedSnippets
        if (text.isBlank() && imgs.isEmpty() && files.isEmpty() && quotes.isEmpty()) return
        if (text.trim().equals("/clear", ignoreCase = true) && imgs.isEmpty() && files.isEmpty() && quotes.isEmpty()) {
            newConversation()
            return
        }
        val sid = st.currentSessionId ?: run {
            _uiState.update {
                it.copy(bannerMessage = AppI18n.tr("尚未建立会话，请先登录或重启引擎", "No active session. Sign in or restart the engine first."))
            }
            return
        }
        val combinedText = formatPromptWithQuotes(quotes, text)
        if (quotes.isNotEmpty()) {
            clearQuotedSnippets()
        }
        persistSessionConfig(sid, st.configOptions)
        dispatchPromptTurn(sid, combinedText, imgs, files, appendUserMessage = true)
    }

    private fun dispatchPromptTurn(
        sid: String,
        text: String,
        imgs: List<AttachedImage>,
        files: List<AttachedFile>,
        appendUserMessage: Boolean,
        audios: List<AttachedAudio> = emptyList()
    ) {
        val myToken = nextTurnToken(sid)
        pendingPlanApprovalsBySession.remove(sid)
        dismissedPlanApprovalSessionTurns.removeAll { it.first == sid }
        inFlightPrompts[sid] = 1
        val now = System.currentTimeMillis()
        val assistantId = UUID.randomUUID().toString()
        val placeholder = ChatMessage.AssistantMessage(
            id = assistantId,
            blocks = emptyList(),
            isStreaming = true,
            startedAtMs = now
        )

        if (_uiState.value.currentSessionId == sid) {
            turnStartMs = now
            turnFirstTokenMs = 0L
            turnLastChunkMs = 0L
            turnActiveGenMs = 0L
            turnMeasuredTokens = 0.0
            turnVisibleEstTokens = 0.0
            turnThoughtEstTokens = 0.0
            turnBurstIntervals = 0
            turnToolRunning = false
            turnHadToolCall = false
            lastLiveSpeedUpdateMs = 0L
            lastIslandUpdateMs = now
            activeAssistantId = assistantId
            val fallbackLabel = if (audios.isNotEmpty()) {
                AppI18n.tr("语音指令", "Voice prompt")
            } else {
                AppI18n.tr("处理附件中", "Processing attachments")
            }
            LiveTaskStateHolder.startTurn(text.ifEmpty { fallbackLabel })
            AgyEngineService.updateLiveTask(
                context = getApplication(),
                shortStatus = AppI18n.tr("思考中", "Thinking"),
                title = "Antigravity",
                detail = text.trim().ifEmpty { fallbackLabel }.take(36),
                progress = 15,
                isRunning = true
            )

            val attachedVideosFromFiles = files.filter { it.isVideo && it.localPath.isNotBlank() }.map { f ->
                VideoAttachmentPreview(
                    uri = f.localPath,
                    mimeType = f.mimeType,
                    displayName = f.name,
                    requiresRootCopy = false,
                    thumbnailBytes = f.thumbnailBytes,
                    fromGallery = f.fromGallery
                )
            }
            val audioPreviews = audios.map { a ->
                AudioAttachmentPreview(
                    localPath = a.localPath,
                    mimeType = a.mimeType,
                    durationMs = a.durationMs
                )
            }
            val nonVideoFileNames = files.filterNot { it.isVideo && it.localPath.isNotBlank() }.map { it.name }
            val userMsg = if (appendUserMessage) {
                ChatMessage.UserMessage(
                    id = UUID.randomUUID().toString(),
                    text = text,
                    imagePreviews = imgs.map { it.previewBytes },
                    imageFromGallery = imgs.map { it.fromGallery },
                    videoPreviews = attachedVideosFromFiles,
                    audioPreviews = audioPreviews,
                    attachedFileNames = nonVideoFileNames
                )
            } else null

            _uiState.update { cur ->
                val finishedPrevious = cur.messages.map { m ->
                    if (m is ChatMessage.AssistantMessage && m.isStreaming) closeMessageDuration(m, now) else m
                }
                val nextMsgs = if (userMsg != null) {
                    finishedPrevious + userMsg + placeholder
                } else {
                    finishedPrevious + placeholder
                }
                cur.copy(
                    messages = nextMsgs,
                    attachedImages = if (appendUserMessage) emptyList() else cur.attachedImages,
                    attachedFiles = if (appendUserMessage) emptyList() else cur.attachedFiles,
                    isStreaming = true,
                    focusText = "",
                    pendingPlanApproval = null,
                    runningSessionIds = cur.runningSessionIds + sid,
                    unreadCompletedSessionIds = cur.unreadCompletedSessionIds - sid,
                    bannerMessage = null,
                    statusText = "${cur.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("生成中", "Generating")}"
                )
            }
        } else {
            val bg = backgroundSessions[sid] ?: return
            val finishedPrev = bg.messages.map { m ->
                if (m is ChatMessage.AssistantMessage && m.isStreaming) closeMessageDuration(m, now) else m
            }
            backgroundSessions[sid] = bg.copy(
                messages = finishedPrev + placeholder,
                activeAssistantId = assistantId,
                pendingSteeringQueue = emptyList(),
                focusText = "",
                pendingPlanApproval = null,
                turnStartMs = now,
                turnFirstTokenMs = 0L,
                turnLastChunkMs = 0L,
                turnActiveGenMs = 0L,
                turnMeasuredTokens = 0.0,
                turnVisibleEstTokens = 0.0,
                turnThoughtEstTokens = 0.0,
                turnBurstIntervals = 0,
                turnToolRunning = false,
                turnHadToolCall = false
            )
            _uiState.update { cur ->
                cur.copy(
                    runningSessionIds = cur.runningSessionIds + sid,
                    unreadCompletedSessionIds = cur.unreadCompletedSessionIds - sid
                )
            }
        }

        launchTrackedPromptRpc(
            sid = sid,
            myToken = myToken,
            text = text,
            imgs = imgs,
            files = files,
            audios = audios,
            isSteering = false
        )
    }

    private fun launchTrackedPromptRpc(
        sid: String,
        myToken: Long,
        text: String,
        imgs: List<AttachedImage>,
        files: List<AttachedFile>,
        audios: List<AttachedAudio> = emptyList(),
        isSteering: Boolean
    ) {
        viewModelScope.launch {
            val res = client.sendPrompt(sid, text, imgs, files, audios)
            res.onSuccess { promptRes ->
                val hasRealUsage = promptRes.totalTokens > 0L || promptRes.outputTokens > 0L || promptRes.inputTokens > 0L
                if (sessionTurnTokens[sid] == myToken && hasRealUsage) {
                    val doneAt = System.currentTimeMillis()
                    if (_uiState.value.currentSessionId == sid) {
                        var latestSaved: TurnUsageStats? = null
                        _uiState.update { st ->
                            val nextUsage = computeFinalTurnUsage(
                                prev = st.usageStats,
                                promptRes = promptRes,
                                now = doneAt,
                                startMs = turnStartMs,
                                firstMs = turnFirstTokenMs,
                                activeGenMs = turnActiveGenMs,
                                measuredTokens = turnMeasuredTokens,
                                visibleEst = turnVisibleEstTokens,
                                thoughtEst = turnThoughtEstTokens,
                                burstIntervals = turnBurstIntervals,
                                hadToolCall = turnHadToolCall
                            )
                            latestSaved = nextUsage
                            st.copy(usageStats = nextUsage)
                        }
                        latestSaved?.let { prefs.saveSessionUsageStats(sid, it) }
                    } else {
                        backgroundSessions[sid]?.let { bg ->
                            val nextUsage = computeFinalTurnUsage(
                                prev = bg.usageStats,
                                promptRes = promptRes,
                                now = doneAt,
                                startMs = bg.turnStartMs,
                                firstMs = bg.turnFirstTokenMs,
                                activeGenMs = bg.turnActiveGenMs,
                                measuredTokens = bg.turnMeasuredTokens,
                                visibleEst = bg.turnVisibleEstTokens,
                                thoughtEst = bg.turnThoughtEstTokens,
                                burstIntervals = bg.turnBurstIntervals,
                                hadToolCall = bg.turnHadToolCall
                            )
                            backgroundSessions[sid] = bg.copy(usageStats = nextUsage)
                            prefs.saveSessionUsageStats(sid, nextUsage)
                        }
                    }
                }
            }.onFailure { e ->
                if (sessionTurnTokens[sid] == myToken) {
                    if (isSteering) {
                        // Server rejected concurrent steering RPC; fall back to sending right after current turn finishes
                        val queuedItem = QueuedPrompt(text = text, images = imgs, files = files, audios = audios)
                        if (_uiState.value.currentSessionId == sid) {
                            pendingSteeringQueue.addLast(queuedItem)
                        } else {
                            backgroundSessions[sid]?.let { bg ->
                                backgroundSessions[sid] = bg.copy(
                                    pendingSteeringQueue = bg.pendingSteeringQueue + queuedItem
                                )
                            }
                        }
                    } else if (_uiState.value.currentSessionId == sid) {
                        appendAssistantText(AppI18n.tr("\n\n⚠️ 请求出错：${e.message}", "\n\n⚠️ Request error: ${e.message}"))
                    }
                }
            }
            client.awaitEventsDrained()
            if (sessionTurnTokens[sid] == myToken) {
                val remaining = ((inFlightPrompts[sid] ?: 1) - 1).coerceAtLeast(0)
                if (remaining > 0) {
                    // Another prompt RPC is still steering/continuing this exact turn; keep streaming alive
                    inFlightPrompts[sid] = remaining
                    return@launch
                }
                inFlightPrompts.remove(sid)
                if (_uiState.value.currentSessionId == sid) {
                    finishStreaming(activeAssistantId)
                    if (pendingSteeringQueue.isNotEmpty()) {
                        val queued = buildList {
                            while (pendingSteeringQueue.isNotEmpty()) {
                                add(pendingSteeringQueue.removeFirst())
                            }
                        }
                        val combinedText = queued.mapNotNull { it.text.takeIf(String::isNotBlank) }.joinToString("\n")
                        val combinedImgs = queued.flatMap { it.images }
                        val combinedFiles = queued.flatMap { it.files }
                        val combinedAudios = queued.flatMap { it.audios }
                        dispatchPromptTurn(sid, combinedText, combinedImgs, combinedFiles, appendUserMessage = false, audios = combinedAudios)
                    } else {
                        _uiState.update { it.copy(statusText = "${it.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}") }
                        if (backgroundSessions.values.none { it.isStreaming }) {
                            val replyHint = AppI18n.tr("点击查看回复", "Tap to view reply")
                            LiveTaskStateHolder.finishTurn(replyHint)
                            AgyEngineService.finishLiveTask(getApplication(), replyHint)
                        }
                        refreshSessions()
                        refreshAccountAndQuota(force = false)
                    }
                } else {
                    val bg = backgroundSessions[sid]
                    val queued = bg?.pendingSteeringQueue.orEmpty()
                    if (bg != null && queued.isNotEmpty()) {
                        val combinedText = queued.mapNotNull { it.text.takeIf(String::isNotBlank) }.joinToString("\n")
                        val combinedImgs = queued.flatMap { it.images }
                        val combinedFiles = queued.flatMap { it.files }
                        val combinedAudios = queued.flatMap { it.audios }
                        dispatchPromptTurn(sid, combinedText, combinedImgs, combinedFiles, appendUserMessage = false, audios = combinedAudios)
                    } else {
                        backgroundSessions.remove(sid)
                        bg?.let {
                            val finNow = System.currentTimeMillis()
                            val finalized = it.messages.map { m ->
                                if (m is ChatMessage.AssistantMessage && (m.id == it.activeAssistantId || m.isStreaming)) {
                                    closeMessageDuration(m, finNow)
                                } else m
                            }
                            persistTurnDurations(sid, finalized)
                            val finishedAssistant = finalized.lastOrNull { m ->
                                m is ChatMessage.AssistantMessage && (it.activeAssistantId == null || m.id == it.activeAssistantId)
                            } as? ChatMessage.AssistantMessage
                            val hasOutput = finishedAssistant?.blocks?.any { b ->
                                (b is AssistantBlock.TextBlock && b.text.isNotBlank()) ||
                                    (b is AssistantBlock.PlanBlock && b.items.isNotEmpty())
                            } == true
                            val turnKey = sid to (sessionTurnTokens[sid] ?: 0L)
                            if (turnKey !in dismissedPlanApprovalSessionTurns) {
                                val bgApproval = it.pendingPlanApproval
                                    ?: if (isPlanModeId(it.currentModeId) && hasOutput) {
                                        PlanApprovalState(sessionId = sid, summary = "")
                                    } else null
                                if (bgApproval != null) {
                                    pendingPlanApprovalsBySession[sid] = bgApproval
                                }
                            }
                        }
                        _uiState.update { st ->
                            st.copy(
                                runningSessionIds = st.runningSessionIds - sid,
                                unreadCompletedSessionIds = if (st.currentSessionId == sid) {
                                    st.unreadCompletedSessionIds - sid
                                } else {
                                    st.unreadCompletedSessionIds + sid
                                }
                            )
                        }
                        if (backgroundSessions.values.none { it.isStreaming } && !_uiState.value.isStreaming) {
                            val replyHint = AppI18n.tr("点击查看回复", "Tap to view reply")
                            LiveTaskStateHolder.finishTurn(replyHint)
                            AgyEngineService.finishLiveTask(getApplication(), replyHint)
                        }
                        refreshSessions()
                        refreshAccountAndQuota(force = false)
                    }
                }
            }
        }
    }

    fun sendAudioPrompt(audio: AttachedAudio) {
        val st = _uiState.value
        val sid = st.currentSessionId ?: run {
            LiveTaskStateHolder.setOverlayFeedback(
                AppI18n.tr("尚未建立会话，请先回到主界面登录或新建对话", "No active session. Return to the app to sign in or start a new chat.")
            )
            _uiState.update {
                it.copy(bannerMessage = AppI18n.tr("尚未建立会话，请先登录或重启引擎", "No active session. Sign in or restart the engine first."))
            }
            return
        }
        persistSessionConfig(sid, st.configOptions)
        if (!st.isStreaming) {
            dispatchPromptTurn(
                sid = sid,
                text = "",
                imgs = emptyList(),
                files = emptyList(),
                appendUserMessage = true,
                audios = listOf(audio)
            )
            return
        }
        sendSteeringInternal(sid = sid, clean = "", imgs = emptyList(), files = emptyList(), audios = listOf(audio))
    }

    fun addQuotedSnippet(text: String, sourceRole: String = "assistant") {
        val clean = text.trim()
        if (clean.isEmpty()) return
        _uiState.update { st ->
            val current = st.quotedSnippets
            if (current.lastOrNull()?.text == clean) return@update st
            val next = (current + QuotedSnippet(text = clean, sourceRole = sourceRole)).takeLast(8)
            LiveTaskStateHolder.updateQuotedSnippets(next)
            st.copy(quotedSnippets = next)
        }
    }

    fun removeQuotedSnippet(id: String) {
        _uiState.update { st ->
            val next = st.quotedSnippets.filterNot { it.id == id }
            if (next.size == st.quotedSnippets.size) return@update st
            LiveTaskStateHolder.updateQuotedSnippets(next)
            st.copy(quotedSnippets = next)
        }
    }

    fun clearQuotedSnippets() {
        _uiState.update { st ->
            if (st.quotedSnippets.isEmpty()) return@update st
            LiveTaskStateHolder.updateQuotedSnippets(emptyList())
            st.copy(quotedSnippets = emptyList())
        }
    }

    private fun appendSideQuestionText(chunk: String) {
        val now = System.currentTimeMillis()
        _uiState.update { st ->
            val sq = st.sideQuestion
            if (!sq.isOpen) return@update st
            val (nextMsgs, nextAid) = appendAssistantTextTo(
                sq.messages, sideQuestionActiveAssistantId, chunk, replaying = false, now = now
            )
            sideQuestionActiveAssistantId = nextAid
            st.copy(sideQuestion = sq.copy(messages = nextMsgs))
        }
    }

    private fun appendSideQuestionThought(chunk: String) {
        val now = System.currentTimeMillis()
        _uiState.update { st ->
            val sq = st.sideQuestion
            if (!sq.isOpen) return@update st
            val (nextMsgs, nextAid) = appendAssistantThoughtTo(
                sq.messages, sideQuestionActiveAssistantId, chunk, replaying = false, now = now
            )
            sideQuestionActiveAssistantId = nextAid
            st.copy(sideQuestion = sq.copy(messages = nextMsgs))
        }
    }

    private fun upsertSideQuestionToolCall(block: AssistantBlock.ToolCallBlock) {
        val now = System.currentTimeMillis()
        _uiState.update { st ->
            val sq = st.sideQuestion
            if (!sq.isOpen) return@update st
            val (nextMsgs, nextAid) = upsertToolCallIn(
                sq.messages, sideQuestionActiveAssistantId, block, replaying = false, now = now
            )
            sideQuestionActiveAssistantId = nextAid
            st.copy(sideQuestion = sq.copy(messages = nextMsgs))
        }
    }

    private fun upsertSideQuestionPlan(items: List<PlanItem>) {
        val now = System.currentTimeMillis()
        _uiState.update { st ->
            val sq = st.sideQuestion
            if (!sq.isOpen) return@update st
            val (nextMsgs, nextAid) = upsertPlanIn(
                sq.messages, sideQuestionActiveAssistantId, items, replaying = false, now = now
            )
            sideQuestionActiveAssistantId = nextAid
            st.copy(sideQuestion = sq.copy(messages = nextMsgs))
        }
    }

    private fun finalizeSideQuestionStreaming(errorMsg: String? = null) {
        val now = System.currentTimeMillis()
        val aid = sideQuestionActiveAssistantId
        sideQuestionActiveAssistantId = null
        _uiState.update { st ->
            val sq = st.sideQuestion
            if (!sq.isOpen && !sq.isStreaming) return@update st
            val nextMsgs = sq.messages.map { m ->
                if (m is ChatMessage.AssistantMessage && (m.id == aid || m.isStreaming)) {
                    val dur = if (m.startedAtMs > 0L) (now - m.startedAtMs).coerceAtLeast(0L) else m.durationMs
                    m.copy(
                        blocks = closeOpenThoughts(m.blocks, now),
                        isStreaming = false,
                        durationMs = dur
                    )
                } else m
            }
            st.copy(
                sideQuestion = sq.copy(
                    messages = nextMsgs,
                    isStreaming = false,
                    focusText = "",
                    errorMessage = errorMsg
                )
            )
        }
    }

    fun openSideQuestion(selectedText: String, surroundingContext: String) {
        val cleanSel = selectedText.trim()
        if (cleanSel.isEmpty()) return
        val prevTemp = _uiState.value.sideQuestion.tempSessionId
        sideQuestionTurnJob?.cancel()
        sideQuestionTurnJob = null
        sideQuestionActiveAssistantId = null
        if (prevTemp != null && prevTemp in ephemeralSideSessionIds) {
            val mode = _uiState.value.mode
            viewModelScope.launch {
                runCatching { client.cancelPrompt(prevTemp) }
                runCatching { client.closeSession(prevTemp) }
                runCatching { client.deleteSessionFiles(mode, prevTemp) }
                ephemeralSideSessionIds.remove(prevTemp)
            }
        }
        val inheritedOpts = _uiState.value.configOptions
        _uiState.update { st ->
            st.copy(
                sideQuestion = SideQuestionState(
                    isOpen = true,
                    tempSessionId = null,
                    selectedText = cleanSel,
                    surroundingContext = surroundingContext.trim(),
                    messages = emptyList(),
                    isStreaming = false,
                    configOptions = inheritedOpts,
                    focusText = "",
                    errorMessage = null
                )
            )
        }
    }

    fun setSideQuestionModelAndEffort(baseId: String, effort: String) {
        val cleanBase = baseId.trim()
        if (cleanBase.isEmpty()) return
        val targetModelId = if (effort.isNotBlank()) "$cleanBase-${effort.trim().lowercase()}" else cleanBase
        val st = _uiState.value
        val sq = st.sideQuestion
        if (!sq.isOpen) return
        val modelOpt = sq.configOptions.firstOrNull(::isModelConfigOpt)
        val thoughtOpt = sq.configOptions.firstOrNull(::isThoughtConfigOpt)
        val nextOpts = sq.configOptions.map { opt ->
            when {
                opt.id == modelOpt?.id -> {
                    val matched = opt.choices.firstOrNull { it.value.equals(targetModelId, ignoreCase = true) }
                        ?: opt.choices.firstOrNull { it.value.equals(cleanBase, ignoreCase = true) }
                    if (matched != null) opt.copy(currentValue = matched.value) else opt.copy(currentValue = targetModelId)
                }
                opt.id == thoughtOpt?.id && effort.isNotBlank() -> {
                    val matched = matchEffortChoice(opt.choices, effort)
                    if (matched != null) opt.copy(currentValue = matched.value) else opt.copy(currentValue = effort)
                }
                else -> opt
            }
        }
        _uiState.update { cur ->
            if (!cur.sideQuestion.isOpen) cur else cur.copy(sideQuestion = cur.sideQuestion.copy(configOptions = nextOpts))
        }
        val tempSid = sq.tempSessionId
        if (!tempSid.isNullOrBlank()) {
            viewModelScope.launch {
                applyModelAndEffort(tempSid, nextOpts, targetModelId)
            }
        }
    }

    fun sendSideQuestionMessage(questionText: String) {
        val cleanQ = questionText.trim()
        val st = _uiState.value
        val sq = st.sideQuestion
        if (!sq.isOpen || sq.isStreaming || cleanQ.isEmpty()) return
        if (st.connectionState != ConnectionState.READY) {
            _uiState.update {
                it.copy(sideQuestion = it.sideQuestion.copy(errorMessage = AppI18n.tr("引擎尚未就绪", "Engine not ready")))
            }
            return
        }
        val now = System.currentTimeMillis()
        val isFirstTurn = sq.tempSessionId == null && sq.messages.isEmpty()
        val userMsg = ChatMessage.UserMessage(
            id = "sq_u_${UUID.randomUUID()}",
            text = cleanQ,
            timestamp = now
        )
        val aid = "sq_a_${UUID.randomUUID()}"
        val placeholder = ChatMessage.AssistantMessage(
            id = aid,
            blocks = emptyList(),
            isStreaming = true,
            startedAtMs = now,
            timestamp = now
        )
        sideQuestionActiveAssistantId = aid
        val desiredOpts = sq.configOptions
        val desiredModelId = desiredOpts.firstOrNull(::isModelConfigOpt)?.currentValue.orEmpty()
        val desiredEffort = desiredOpts.firstOrNull(::isThoughtConfigOpt)?.currentValue.orEmpty()
        val combinedModelTarget = when {
            desiredModelId.isNotBlank() && !OrchestratorModelCatalog.isOrchestratorModel(desiredModelId) &&
                OrchestratorModelCatalog.splitModelEffort(desiredModelId).second.isEmpty() && desiredEffort.isNotBlank() ->
                "$desiredModelId-$desiredEffort"
            else -> desiredModelId
        }
        val wirePrompt = if (isFirstTurn) {
            formatSideQuestionFirstPrompt(sq.selectedText, sq.surroundingContext, cleanQ)
        } else {
            cleanQ
        }
        val cwd = st.workspaceCwd
        val addDirs = st.additionalDirs

        _uiState.update { cur ->
            cur.copy(
                sideQuestion = cur.sideQuestion.copy(
                    messages = cur.sideQuestion.messages + userMsg + placeholder,
                    isStreaming = true,
                    focusText = "",
                    errorMessage = null
                )
            )
        }

        sideQuestionTurnJob?.cancel()
        sideQuestionTurnJob = viewModelScope.launch {
            try {
                val activeSid = _uiState.value.sideQuestion.tempSessionId ?: run {
                    val created = client.newSession(cwd, addDirs, includePhoneMcp = true)
                    if (created.isFailure) {
                        finalizeSideQuestionStreaming(
                            AppI18n.tr("创建临时提问失败: ${created.exceptionOrNull()?.message}", "Failed to start side ask: ${created.exceptionOrNull()?.message}")
                        )
                        return@launch
                    }
                    val (newSid, rawOpts) = created.getOrThrow()
                    ephemeralSideSessionIds.add(newSid)
                    val appliedOpts = if (combinedModelTarget.isNotBlank()) {
                        applyModelAndEffort(newSid, rawOpts, combinedModelTarget)
                    } else rawOpts
                    _uiState.update { cur ->
                        if (!cur.sideQuestion.isOpen) cur else cur.copy(
                            sideQuestion = cur.sideQuestion.copy(
                                tempSessionId = newSid,
                                configOptions = appliedOpts.ifEmpty { cur.sideQuestion.configOptions }
                            )
                        )
                    }
                    newSid
                }
                if (!_uiState.value.sideQuestion.isOpen) return@launch
                val res = client.sendPrompt(activeSid, wirePrompt, emptyList(), emptyList(), emptyList())
                if (res.isFailure) {
                    finalizeSideQuestionStreaming(
                        AppI18n.tr("提问失败: ${res.exceptionOrNull()?.message}", "Side ask failed: ${res.exceptionOrNull()?.message}")
                    )
                } else {
                    finalizeSideQuestionStreaming(null)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                finalizeSideQuestionStreaming(null)
                throw e
            } catch (e: Exception) {
                finalizeSideQuestionStreaming(e.message ?: AppI18n.tr("提问异常", "Side ask error"))
            }
        }
    }

    fun cancelSideQuestion() {
        val tempSid = _uiState.value.sideQuestion.tempSessionId
        sideQuestionTurnJob?.cancel()
        sideQuestionTurnJob = null
        if (!tempSid.isNullOrBlank()) {
            viewModelScope.launch { runCatching { client.cancelPrompt(tempSid) } }
        }
        finalizeSideQuestionStreaming(null)
    }

    fun quoteSideQuestionToMain() {
        val sq = _uiState.value.sideQuestion
        val latestReply = sq.messages
            .filterIsInstance<ChatMessage.AssistantMessage>()
            .lastOrNull()
            ?.blocks
            ?.filterIsInstance<AssistantBlock.TextBlock>()
            ?.map { it.text.trim() }
            ?.filter { it.isNotEmpty() }
            ?.joinToString("\n\n")
            .orEmpty()
        val chosen = latestReply.ifBlank { sq.selectedText }
        if (chosen.isNotBlank()) {
            addQuotedSnippet(chosen, if (latestReply.isNotBlank()) "assistant" else "user")
        }
        closeSideQuestion()
    }

    fun promoteSideQuestionToSession() {
        val st = _uiState.value
        val sq = st.sideQuestion
        val tempSid = sq.tempSessionId ?: return
        if (sq.messages.isEmpty()) return
        ephemeralSideSessionIds.remove(tempSid)
        detachCurrentSessionIfStreaming()
        val title = sq.messages
            .firstOrNull { it is ChatMessage.UserMessage }
            ?.let { (it as ChatMessage.UserMessage).text }
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(36)
            ?.ifBlank { AppI18n.tr("侧边提问", "Side question") }
            ?: AppI18n.tr("侧边提问", "Side question")
        val promotedMsgs = sq.messages.mapIndexed { idx, msg ->
            if (idx == 0 && msg is ChatMessage.UserMessage && sq.selectedText.isNotBlank() &&
                parseQuotedUserMessage(msg.text).quotes.isEmpty()
            ) {
                msg.copy(text = formatPromptWithQuotes(listOf(QuotedSnippet(text = sq.selectedText)), msg.text))
            } else msg
        }
        val nextOpts = sq.configOptions.ifEmpty { st.configOptions }
        val nextMode = extractModeId(nextOpts, "")
        activeAssistantId = if (sq.isStreaming) sideQuestionActiveAssistantId else null
        sideQuestionActiveAssistantId = null
        sideQuestionTurnJob = null
        _uiState.update { cur ->
            cur.copy(
                currentSessionId = tempSid,
                currentSessionTitle = title,
                messages = promotedMsgs,
                configOptions = nextOpts,
                currentModeId = nextMode,
                isStreaming = sq.isStreaming,
                focusText = sq.focusText,
                pendingElicitation = null,
                pendingPlanApproval = null,
                quotedSnippets = emptyList(),
                sideQuestion = SideQuestionState(),
                sessionLoadedVersion = cur.sessionLoadedVersion + 1,
                statusText = "${cur.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}"
            )
        }
        LiveTaskStateHolder.updateQuotedSnippets(emptyList())
        persistSessionConfig(tempSid, nextOpts)
        refreshSessions()
    }

    fun closeSideQuestion() {
        val tempSid = _uiState.value.sideQuestion.tempSessionId
        sideQuestionTurnJob?.cancel()
        sideQuestionTurnJob = null
        sideQuestionActiveAssistantId = null
        _uiState.update { it.copy(sideQuestion = SideQuestionState()) }
        if (tempSid != null && tempSid in ephemeralSideSessionIds) {
            val mode = _uiState.value.mode
            viewModelScope.launch {
                runCatching { client.cancelPrompt(tempSid) }
                runCatching { client.closeSession(tempSid) }
                runCatching { client.deleteSessionFiles(mode, tempSid) }
                ephemeralSideSessionIds.remove(tempSid)
            }
        }
    }

    fun sendSteeringMessage(text: String) {
        val clean = text.trim()
        val st = _uiState.value
        val imgs = st.attachedImages
        val files = st.attachedFiles
        val quotes = st.quotedSnippets
        if (clean.isEmpty() && imgs.isEmpty() && files.isEmpty() && quotes.isEmpty()) return
        val sid = st.currentSessionId ?: run {
            _uiState.update {
                it.copy(bannerMessage = AppI18n.tr("尚未建立会话，请先登录或重启引擎", "No active session. Sign in or restart the engine first."))
            }
            return
        }
        if (!st.isStreaming) {
            sendMessage(clean)
            return
        }
        val combinedText = formatPromptWithQuotes(quotes, clean)
        if (quotes.isNotEmpty()) {
            clearQuotedSnippets()
        }
        sendSteeringInternal(sid = sid, clean = combinedText, imgs = imgs, files = files, audios = emptyList())
    }

    private fun sendSteeringInternal(
        sid: String,
        clean: String,
        imgs: List<AttachedImage>,
        files: List<AttachedFile>,
        audios: List<AttachedAudio>
    ) {
        // agy acp v1.6.0 natively steers a running turn when another session/prompt is sent on the same session.
        // Keep the same turnToken and ref-count inFlightPrompts so an early return from prompt #1 never stops streaming.
        val now = System.currentTimeMillis()
        val myToken = sessionTurnTokens[sid] ?: nextTurnToken(sid)
        pendingPlanApprovalsBySession.remove(sid)
        dismissedPlanApprovalSessionTurns.removeAll { it.first == sid }
        inFlightPrompts[sid] = (inFlightPrompts[sid] ?: 1) + 1

        val noteText = clean.ifEmpty {
            if (audios.isNotEmpty()) {
                AppI18n.tr(
                    "语音引导 (${AudioCaptureHelper.formatDuration(audios.first().durationMs)})",
                    "Voice steer (${AudioCaptureHelper.formatDuration(audios.first().durationMs)})"
                )
            } else {
                AppI18n.tr(
                    "附加图片/文件 (${imgs.size + files.size})",
                    "Attached media/files (${imgs.size + files.size})"
                )
            }
        }
        LiveTaskStateHolder.appendSteeringNote(noteText)
        val steerVideos = files.filter { it.isVideo && it.localPath.isNotBlank() }.map { f ->
            VideoAttachmentPreview(
                uri = f.localPath,
                mimeType = f.mimeType,
                displayName = f.name,
                requiresRootCopy = false,
                thumbnailBytes = f.thumbnailBytes,
                fromGallery = f.fromGallery
            )
        }
        val steerAudios = audios.map { a ->
            AudioAttachmentPreview(
                localPath = a.localPath,
                mimeType = a.mimeType,
                durationMs = a.durationMs
            )
        }
        val steerFileNames = files.filterNot { it.isVideo && it.localPath.isNotBlank() }.map { it.name }
        val userMsg = ChatMessage.UserMessage(
            id = UUID.randomUUID().toString(),
            text = clean,
            imagePreviews = imgs.map { it.previewBytes },
            imageFromGallery = imgs.map { it.fromGallery },
            videoPreviews = steerVideos,
            audioPreviews = steerAudios,
            attachedFileNames = steerFileNames
        )
        val steerAssistantId = UUID.randomUUID().toString()
        val steerPlaceholder = ChatMessage.AssistantMessage(
            id = steerAssistantId,
            blocks = emptyList(),
            isStreaming = true,
            startedAtMs = now
        )
        val prevAid = activeAssistantId
        activeAssistantId = steerAssistantId
        var savedMessages: List<ChatMessage> = emptyList()
        _uiState.update { cur ->
            val closedPrev = cur.messages.map { m ->
                if (m is ChatMessage.AssistantMessage && (m.id == prevAid || m.isStreaming)) {
                    closeMessageDuration(m, now)
                } else m
            }
            savedMessages = closedPrev
            cur.copy(
                messages = closedPrev + userMsg + steerPlaceholder,
                attachedImages = if (audios.isEmpty()) emptyList() else cur.attachedImages,
                attachedFiles = if (audios.isEmpty()) emptyList() else cur.attachedFiles,
                isStreaming = true,
                focusText = "",
                pendingPlanApproval = null,
                statusText = "${cur.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("已插入引导", "Steered")}"
            )
        }
        persistTurnDurations(sid, savedMessages)

        launchTrackedPromptRpc(
            sid = sid,
            myToken = myToken,
            text = clean,
            imgs = imgs,
            files = files,
            audios = audios,
            isSteering = true
        )
    }

    fun cancelGeneration() {
        FastPhoneExecutor.cancelActiveRun()
        val sid = _uiState.value.currentSessionId ?: return
        nextTurnToken(sid)
        inFlightPrompts.remove(sid)
        backgroundSessions.remove(sid)
        pendingSteeringQueue.clear()
        client.cancelPrompt(sid)
        finishStreaming(activeAssistantId, triggerPlanApprovalIfInPlanMode = false)
        val curUsage = _uiState.value.usageStats
        if (curUsage.lastDurationMs > 0L || curUsage.lastOutputTokens > 0L || curUsage.lastTokensPerSec > 0.0) {
            prefs.saveSessionUsageStats(sid, curUsage)
        }
        LiveTaskStateHolder.cancelTurn()
        AgyEngineService.dismissLiveTask(getApplication())
    }

    fun retryAssistantMessage(assistantMessageId: String) {
        val st = _uiState.value
        if (st.connectionState != ConnectionState.READY || st.isStreaming) return
        val idx = st.messages.indexOfFirst { it.id == assistantMessageId }
        if (idx <= 0) {
            _uiState.update { it.copy(bannerMessage = AppI18n.tr("找不到对应的提问消息，无法重试", "Original prompt not found; cannot retry.")) }
            return
        }
        val prevUser = st.messages[idx - 1] as? ChatMessage.UserMessage ?: run {
            _uiState.update { it.copy(bannerMessage = AppI18n.tr("找不到对应的提问消息，无法重试", "Original prompt not found; cannot retry.")) }
            return
        }
        if (prevUser.text.isBlank()) {
            _uiState.update { it.copy(bannerMessage = AppI18n.tr("上一条消息不含可重发的文本，无法重试", "Previous message has no text to resend.")) }
            return
        }
        sendMessage(prevUser.text)
    }

    private fun closeMessageDuration(
        m: ChatMessage.AssistantMessage,
        now: Long
    ): ChatMessage.AssistantMessage {
        val closedBlocks = closeOpenActivities(m.blocks, now)
        val dur = if (m.startedAtMs > 0L && m.durationMs == 0L) {
            (now - m.startedAtMs).coerceAtLeast(1000L)
        } else {
            m.durationMs
        }
        return m.copy(isStreaming = false, blocks = closedBlocks, durationMs = dur)
    }

    private fun persistTurnDurations(sessionId: String?, messages: List<ChatMessage>) {
        val sid = sessionId?.trim().orEmpty()
        if (sid.isEmpty()) return
        val durs = messages.filterIsInstance<ChatMessage.AssistantMessage>().map { m ->
            m.durationMs.coerceAtLeast(0L)
        }
        if (durs.any { it > 0L }) {
            prefs.saveSessionTurnDurations(sid, durs)
        }
    }

    private fun finishStreaming(
        targetId: String?,
        triggerPlanApprovalIfInPlanMode: Boolean = true
    ) {
        activeAssistantId = null
        val now = System.currentTimeMillis()
        var savedSid: String? = null
        var savedMessages: List<ChatMessage> = emptyList()
        _uiState.update { st ->
            savedSid = st.currentSessionId
            val updatedMessages = st.messages.map { m ->
                if (m is ChatMessage.AssistantMessage && (targetId == null || m.id == targetId || m.isStreaming)) {
                    closeMessageDuration(m, now)
                } else m
            }
            savedMessages = updatedMessages
            val finishedAssistant = updatedMessages.lastOrNull { m ->
                m is ChatMessage.AssistantMessage && (targetId == null || m.id == targetId)
            } as? ChatMessage.AssistantMessage
            val hasAssistantOutput = finishedAssistant?.blocks?.any { b ->
                when (b) {
                    is AssistantBlock.TextBlock -> b.text.isNotBlank()
                    is AssistantBlock.PlanBlock -> b.items.isNotEmpty()
                    else -> false
                }
            } == true
            val turnKey = savedSid?.let { it to (sessionTurnTokens[it] ?: 0L) }
            val wasDismissedThisTurn = turnKey != null && turnKey in dismissedPlanApprovalSessionTurns
            val nextPlanApproval = when {
                !triggerPlanApprovalIfInPlanMode || wasDismissedThisTurn -> st.pendingPlanApproval
                st.pendingPlanApproval != null && st.pendingPlanApproval.sessionId == savedSid -> st.pendingPlanApproval
                savedSid != null && isPlanModeId(st.currentModeId) && hasAssistantOutput ->
                    PlanApprovalState(sessionId = savedSid!!, summary = "")
                else -> st.pendingPlanApproval
            }
            if (savedSid != null) {
                if (nextPlanApproval != null) {
                    pendingPlanApprovalsBySession[savedSid!!] = nextPlanApproval
                } else {
                    pendingPlanApprovalsBySession.remove(savedSid!!)
                }
            }
            st.copy(
                isStreaming = false,
                focusText = "",
                pendingPlanApproval = nextPlanApproval,
                runningSessionIds = if (savedSid != null) st.runningSessionIds - savedSid!! else st.runningSessionIds,
                messages = updatedMessages
            )
        }
        persistTurnDurations(savedSid, savedMessages)
    }

    fun exitPlanMode() {
        val st = _uiState.value
        val sid = st.currentSessionId ?: run {
            _uiState.update { it.copy(currentModeId = "", pendingPlanApproval = null) }
            return
        }
        val modeOpt = st.configOptions.firstOrNull { it.id == "mode" || it.category == "mode" }
        val modeOptId = modeOpt?.id ?: "mode"
        val targetModeId = resolveNonPlanModeId(st.configOptions)
        val previousOptions = st.configOptions
        val previousModeId = st.currentModeId
        val previousApproval = st.pendingPlanApproval
        val optimisticOptions = previousOptions.map {
            if (it.id == modeOptId || it.category == "mode") it.copy(currentValue = targetModeId) else it
        }
        val gen = ++configOptionGeneration
        pendingPlanApprovalsBySession.remove(sid)
        _uiState.update {
            it.copy(
                configOptions = optimisticOptions,
                currentModeId = targetModeId,
                pendingPlanApproval = null
            )
        }
        activeConfigOptionSwitchCount++
        viewModelScope.launch {
            try {
                var res = client.setConfigOption(sid, modeOptId, targetModeId)
                if (res.isFailure && targetModeId != "default") {
                    res = client.setConfigOption(sid, modeOptId, "default")
                }
                res.onSuccess { opts ->
                    if (configOptionGeneration != gen) return@onSuccess
                    val nextOpts = if (opts.isNotEmpty()) opts else optimisticOptions
                    val nextMode = extractModeId(nextOpts, targetModeId)
                    if (!isPlanModeId(nextMode)) pendingPlanApprovalsBySession.remove(sid)
                    _uiState.update {
                        it.copy(
                            configOptions = nextOpts,
                            currentModeId = nextMode,
                            pendingPlanApproval = if (isPlanModeId(nextMode)) it.pendingPlanApproval else null
                        )
                    }
                }.onFailure { e ->
                    if (configOptionGeneration != gen) return@onFailure
                    if (previousApproval != null) pendingPlanApprovalsBySession[sid] = previousApproval
                    _uiState.update {
                        it.copy(
                            configOptions = previousOptions,
                            currentModeId = previousModeId,
                            pendingPlanApproval = previousApproval,
                            bannerMessage = AppI18n.tr("退出规划模式失败: ${e.message}", "Failed to exit plan mode: ${e.message}")
                        )
                    }
                }
            } finally {
                activeConfigOptionSwitchCount = (activeConfigOptionSwitchCount - 1).coerceAtLeast(0)
            }
        }
    }

    fun approvePlanAndExecute() {
        val st = _uiState.value
        val sid = st.currentSessionId ?: return
        val wasInPlanMode = isPlanModeId(st.currentModeId)
        val modeOpt = st.configOptions.firstOrNull { it.id == "mode" || it.category == "mode" }
        val modeOptId = modeOpt?.id ?: "mode"
        val targetModeId = resolveNonPlanModeId(st.configOptions)
        val previousOptions = st.configOptions
        val previousModeId = st.currentModeId
        val previousApproval = st.pendingPlanApproval
        val optimisticOptions = if (wasInPlanMode) {
            previousOptions.map {
                if (it.id == modeOptId || it.category == "mode") it.copy(currentValue = targetModeId) else it
            }
        } else {
            previousOptions
        }
        val gen = if (wasInPlanMode) ++configOptionGeneration else configOptionGeneration
        pendingPlanApprovalsBySession.remove(sid)
        _uiState.update {
            it.copy(
                configOptions = optimisticOptions,
                currentModeId = if (wasInPlanMode) targetModeId else it.currentModeId,
                pendingPlanApproval = null
            )
        }
        viewModelScope.launch {
            var modeExitSucceeded = true
            if (wasInPlanMode) {
                activeConfigOptionSwitchCount++
                try {
                    var res = client.setConfigOption(sid, modeOptId, targetModeId)
                    if (res.isFailure && targetModeId != "default") {
                        res = client.setConfigOption(sid, modeOptId, "default")
                    }
                    if (res.isSuccess) {
                        val opts = res.getOrNull().orEmpty()
                        if (configOptionGeneration == gen && opts.isNotEmpty()) {
                            val nextMode = extractModeId(opts, targetModeId)
                            if (isPlanModeId(nextMode)) {
                                modeExitSucceeded = false
                                if (previousApproval != null) pendingPlanApprovalsBySession[sid] = previousApproval
                                _uiState.update {
                                    it.copy(
                                        configOptions = opts,
                                        currentModeId = nextMode,
                                        pendingPlanApproval = previousApproval,
                                        bannerMessage = AppI18n.tr("仍处于规划模式，请重试退出后再执行", "Still in plan mode; retry exiting before execution.")
                                    )
                                }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        configOptions = opts,
                                        currentModeId = nextMode,
                                        pendingPlanApproval = null
                                    )
                                }
                            }
                        }
                    } else {
                        modeExitSucceeded = false
                        val err = res.exceptionOrNull()
                        if (configOptionGeneration == gen) {
                            if (previousApproval != null) pendingPlanApprovalsBySession[sid] = previousApproval
                            _uiState.update {
                                it.copy(
                                    configOptions = previousOptions,
                                    currentModeId = previousModeId,
                                    pendingPlanApproval = previousApproval,
                                    bannerMessage = AppI18n.tr(
                                        "退出规划模式失败，未开始执行: ${err?.message}",
                                        "Failed to exit plan mode; execution not started: ${err?.message}"
                                    )
                                )
                            }
                        }
                    }
                } finally {
                    activeConfigOptionSwitchCount = (activeConfigOptionSwitchCount - 1).coerceAtLeast(0)
                }
            }
            if (!modeExitSucceeded) return@launch
            val nowState = _uiState.value
            if (!nowState.isStreaming && nowState.currentSessionId == sid && nowState.connectionState == ConnectionState.READY) {
                sendMessage(
                    AppI18n.tr(
                        "方案已确认，请按计划开始执行。",
                        "Plan approved. Please proceed with execution."
                    )
                )
            }
        }
    }

    fun dismissPlanApproval() {
        val sid = _uiState.value.currentSessionId
        if (sid != null) {
            pendingPlanApprovalsBySession.remove(sid)
            dismissedPlanApprovalSessionTurns.add(sid to (sessionTurnTokens[sid] ?: 0L))
        }
        _uiState.update {
            if (it.pendingPlanApproval == null) it else it.copy(pendingPlanApproval = null)
        }
    }

    private var configOptionGeneration: Long = 0L
    private var activeConfigOptionSwitchCount: Int = 0

    private fun isModelConfigOpt(opt: ConfigOption): Boolean =
        opt.category == "model" || opt.id.contains("model", ignoreCase = true)

    private fun isThoughtConfigOpt(opt: ConfigOption): Boolean =
        opt.id.contains("thought", ignoreCase = true) ||
            opt.id.contains("thinking", ignoreCase = true) ||
            opt.id.contains("reasoning", ignoreCase = true) ||
            opt.id.contains("effort", ignoreCase = true) ||
            opt.category.contains("thought", ignoreCase = true) ||
            opt.category.contains("thinking", ignoreCase = true) ||
            opt.category.contains("reasoning", ignoreCase = true) ||
            opt.category.contains("effort", ignoreCase = true)

    private fun matchEffortChoice(choices: List<ConfigChoice>, targetEffort: String): ConfigChoice? {
        val norm = targetEffort.trim().lowercase().let { if (it == "extra") "xhigh" else it }
        return choices.firstOrNull { ef ->
            val v = ef.value.trim().lowercase()
            val n = ef.name.trim().lowercase()
            v == norm || n == norm || (norm == "xhigh" && (v == "extra" || n == "extra"))
        }
    }

    fun setOrchestratorPlannerEffort(effort: String) {
        val st = _uiState.value
        val modelOpt = st.configOptions.firstOrNull(::isModelConfigOpt)
        val selectedOrchVal = modelOpt?.currentValue.orEmpty()
        val availModels = _settingsState.value.availableModels
        val baseId = OrchestratorModelCatalog.resolvePlannerBase(selectedOrchVal, st.orchestratorPlanner)
        val clampedEffort = OrchestratorModelCatalog.resolvePlannerEffort(
            configuredPlanner = "$baseId-${effort.trim().lowercase()}",
            baseId = baseId,
            availableModels = availModels
        )
        val newPlanner = "$baseId-$clampedEffort"
        val prevPlanner = st.orchestratorPlanner

        if (selectedOrchVal.isNotBlank()) {
            prefs.saveModelEffort(selectedOrchVal, clampedEffort)
        }

        _uiState.update { it.copy(orchestratorPlanner = newPlanner) }
        _settingsState.update { cur ->
            cur.copy(cliSettings = cur.cliSettings.copy(orchestratorPlanner = newPlanner))
        }

        viewModelScope.launch {
            cliManager.saveOrchestratorConfig(st.mode, newPlanner, st.orchestratorExecutor)
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            orchestratorPlanner = prevPlanner,
                            bannerMessage = AppI18n.tr("保存编排强度失败: ${e.message}", "Failed to save Orchestrator effort: ${e.message}")
                        )
                    }
                    _settingsState.update { cur ->
                        cur.copy(cliSettings = cur.cliSettings.copy(orchestratorPlanner = prevPlanner))
                    }
                }
        }
    }

    fun setConfigOption(configId: String, value: String) {
        val st = _uiState.value
        val sid = st.currentSessionId ?: return
        val previousOptions = st.configOptions
        val prevOrchPlanner = st.orchestratorPlanner
        val targetOpt = previousOptions.firstOrNull { it.id == configId }
        val gen = ++configOptionGeneration

        // Case A: Changing reasoning effort / thought_level
        val isThoughtChange = targetOpt?.let(::isThoughtConfigOpt)
            ?: (configId.contains("thought", ignoreCase = true) ||
                configId.contains("effort", ignoreCase = true) ||
                configId.contains("reasoning", ignoreCase = true))
        if (isThoughtChange) {
            val activeModelId = previousOptions.firstOrNull(::isModelConfigOpt)?.currentValue.orEmpty()
            if (activeModelId.isNotBlank()) {
                prefs.saveModelEffort(activeModelId, value)
            }
            val optimisticOptions = previousOptions.map {
                if (it.id == configId) it.copy(currentValue = value) else it
            }
            _uiState.update { it.copy(configOptions = optimisticOptions) }
            activeConfigOptionSwitchCount++
            viewModelScope.launch {
                try {
                    client.setConfigOption(sid, configId, value).onSuccess { opts ->
                        if (configOptionGeneration != gen) return@onSuccess
                        val finalOpts = if (opts.isNotEmpty()) opts else optimisticOptions
                        if (opts.isNotEmpty()) {
                            _uiState.update { it.copy(configOptions = opts) }
                        }
                        persistSessionConfig(sid, finalOpts)
                        if (prefs.liveVoicePrewarm && _uiState.value.connectionState == ConnectionState.READY) {
                            LiveVoiceSessionManager.syncStandbyModel(
                                getApplication(),
                                _uiState.value.mode,
                                resolveActiveSessionVoiceModel(_uiState.value)
                            )
                        }
                    }.onFailure { e ->
                        if (configOptionGeneration != gen) return@onFailure
                        _uiState.update {
                            it.copy(
                                configOptions = previousOptions,
                                bannerMessage = AppI18n.tr("切换选项失败: ${e.message}", "Failed to switch option: ${e.message}")
                            )
                        }
                    }
                } finally {
                    activeConfigOptionSwitchCount = (activeConfigOptionSwitchCount - 1).coerceAtLeast(0)
                }
            }
            return
        }

        // Case B: Changing model (remember per-model effort & keep slider flicker-free)
        if (targetOpt != null && isModelConfigOpt(targetOpt)) {
            val savedEffort = prefs.getModelEffort(value)
            val isTargetOrch = OrchestratorModelCatalog.isOrchestratorModel(value)
            val availModels = _settingsState.value.availableModels
            val prevThought = previousOptions.firstOrNull(::isThoughtConfigOpt)
            val targetEffort: String? = if (!isTargetOrch) {
                savedEffort ?: prevThought?.currentValue?.takeIf { it.isNotBlank() }
            } else {
                savedEffort
            }

            var nextOrchPlanner = prevOrchPlanner
            val optimisticOptions = if (isTargetOrch) {
                if (savedEffort != null) {
                    val baseId = OrchestratorModelCatalog.resolvePlannerBase(value, prevOrchPlanner)
                    val clamped = OrchestratorModelCatalog.resolvePlannerEffort("$baseId-$savedEffort", baseId, availModels)
                    nextOrchPlanner = "$baseId-$clamped"
                }
                previousOptions
                    .filterNot(::isThoughtConfigOpt)
                    .map { if (it.id == configId) it.copy(currentValue = value) else it }
            } else {
                val predictedChoices = OrchestratorModelCatalog.effortChoicesForBase(value, availModels)
                val predictedEffort = targetEffort?.let { matchEffortChoice(predictedChoices, it)?.value }
                    ?: predictedChoices.firstOrNull { it.value.equals("high", ignoreCase = true) }?.value
                    ?: predictedChoices.lastOrNull()?.value.orEmpty()
                val updatedList = previousOptions.map { opt ->
                    when {
                        opt.id == configId -> opt.copy(currentValue = value)
                        isThoughtConfigOpt(opt) -> opt.copy(currentValue = predictedEffort, choices = predictedChoices)
                        else -> opt
                    }
                }
                if (updatedList.none(::isThoughtConfigOpt) && predictedChoices.isNotEmpty()) {
                    val modelIdx = updatedList.indexOfFirst { it.id == configId }
                    val synthetic = ConfigOption(
                        id = "thought_level",
                        name = "Thinking Level",
                        category = "thought_level",
                        currentValue = predictedEffort,
                        choices = predictedChoices
                    )
                    updatedList.toMutableList().apply {
                        add(if (modelIdx >= 0) modelIdx + 1 else size, synthetic)
                    }
                } else {
                    updatedList
                }
            }

            _uiState.update {
                it.copy(
                    configOptions = optimisticOptions,
                    orchestratorPlanner = nextOrchPlanner
                )
            }
            if (isTargetOrch && nextOrchPlanner != prevOrchPlanner) {
                _settingsState.update { cur ->
                    cur.copy(cliSettings = cur.cliSettings.copy(orchestratorPlanner = nextOrchPlanner))
                }
            }

            activeConfigOptionSwitchCount++
            viewModelScope.launch {
                try {
                    client.setConfigOption(sid, configId, value).onSuccess { opts ->
                        if (configOptionGeneration != gen) return@onSuccess
                        if (!isTargetOrch && targetEffort != null && opts.isNotEmpty()) {
                            val returnedThought = opts.firstOrNull(::isThoughtConfigOpt)
                            val matched = returnedThought?.let { matchEffortChoice(it.choices, targetEffort) }
                            if (matched != null && matched.value != returnedThought.currentValue) {
                                // Keep UI showing target effort while applying follow-up RPC
                                val bridged = opts.map {
                                    if (it.id == returnedThought.id) it.copy(currentValue = matched.value) else it
                                }
                                _uiState.update { it.copy(configOptions = bridged) }
                                val followRes = client.setConfigOption(sid, returnedThought.id, matched.value)
                                if (configOptionGeneration != gen) return@onSuccess
                                val finalOpts = followRes.getOrNull()?.takeIf { it.isNotEmpty() } ?: bridged
                                finalOpts.firstOrNull(::isThoughtConfigOpt)?.currentValue
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let { prefs.saveModelEffort(value, it) }
                                _uiState.update { it.copy(configOptions = finalOpts) }
                                persistSessionConfig(sid, finalOpts)
                                if (prefs.liveVoicePrewarm && _uiState.value.connectionState == ConnectionState.READY) {
                                    LiveVoiceSessionManager.syncStandbyModel(
                                        getApplication(),
                                        _uiState.value.mode,
                                        resolveActiveSessionVoiceModel(_uiState.value)
                                    )
                                }
                                return@onSuccess
                            }
                        } else if (isTargetOrch && savedEffort != null && nextOrchPlanner != prevOrchPlanner) {
                            cliManager.saveOrchestratorConfig(st.mode, nextOrchPlanner, st.orchestratorExecutor)
                        }
                        val finalOpts = if (opts.isNotEmpty()) opts else optimisticOptions
                        if (!isTargetOrch) {
                            finalOpts.firstOrNull(::isThoughtConfigOpt)?.currentValue
                                ?.takeIf { it.isNotBlank() }
                                ?.let { prefs.saveModelEffort(value, it) }
                        }
                        if (opts.isNotEmpty()) {
                            _uiState.update { it.copy(configOptions = opts) }
                        }
                        persistSessionConfig(sid, finalOpts)
                        if (prefs.liveVoicePrewarm && _uiState.value.connectionState == ConnectionState.READY) {
                            LiveVoiceSessionManager.syncStandbyModel(
                                getApplication(),
                                _uiState.value.mode,
                                resolveActiveSessionVoiceModel(_uiState.value)
                            )
                        }
                    }.onFailure { e ->
                        if (configOptionGeneration != gen) return@onFailure
                        _uiState.update {
                            it.copy(
                                configOptions = previousOptions,
                                orchestratorPlanner = prevOrchPlanner,
                                bannerMessage = AppI18n.tr("切换模型失败: ${e.message}", "Failed to switch model: ${e.message}")
                            )
                        }
                        if (nextOrchPlanner != prevOrchPlanner) {
                            _settingsState.update { cur ->
                                cur.copy(cliSettings = cur.cliSettings.copy(orchestratorPlanner = prevOrchPlanner))
                            }
                        }
                    }
                } finally {
                    activeConfigOptionSwitchCount = (activeConfigOptionSwitchCount - 1).coerceAtLeast(0)
                }
            }
            return
        }

        // Case C: Other options (e.g. mode)
        val isModeChange = configId == "mode" || targetOpt?.category == "mode"
        val previousModeId = st.currentModeId
        val optimisticOptions = previousOptions.map {
            if (it.id == configId) it.copy(currentValue = value) else it
        }
        _uiState.update {
            it.copy(
                configOptions = optimisticOptions,
                currentModeId = if (isModeChange) value else it.currentModeId,
                pendingPlanApproval = if (isModeChange && !isPlanModeId(value)) null else it.pendingPlanApproval
            )
        }
        activeConfigOptionSwitchCount++
        viewModelScope.launch {
            try {
                client.setConfigOption(sid, configId, value).onSuccess { opts ->
                    if (configOptionGeneration != gen) return@onSuccess
                    val finalOpts = if (opts.isNotEmpty()) opts else optimisticOptions
                    val nextMode = extractModeId(finalOpts, if (isModeChange) value else _uiState.value.currentModeId)
                    _uiState.update {
                        it.copy(
                            configOptions = if (opts.isNotEmpty()) opts else it.configOptions,
                            currentModeId = nextMode,
                            pendingPlanApproval = if (isPlanModeId(nextMode)) it.pendingPlanApproval else null
                        )
                    }
                    if (!isModeChange) {
                        persistSessionConfig(sid, finalOpts)
                    }
                }.onFailure { e ->
                    if (configOptionGeneration != gen) return@onFailure
                    _uiState.update {
                        it.copy(
                            configOptions = previousOptions,
                            currentModeId = previousModeId,
                            bannerMessage = AppI18n.tr("切换选项失败: ${e.message}", "Failed to switch option: ${e.message}")
                        )
                    }
                }
            } finally {
                activeConfigOptionSwitchCount = (activeConfigOptionSwitchCount - 1).coerceAtLeast(0)
            }
        }
    }

    fun setQuickPermissionPreset(preset: QuickPermissionPreset) {
        val st = _uiState.value
        val modeOpt = st.configOptions.firstOrNull { it.id == "mode" || it.category == "mode" }
        val targetModeId = when (preset) {
            QuickPermissionPreset.PLAN -> modeOpt?.choices?.firstOrNull {
                it.value.contains("plan", ignoreCase = true) || it.name.contains("plan", ignoreCase = true)
            }?.value ?: "plan"
            QuickPermissionPreset.ACCEPT_EDITS -> modeOpt?.choices?.firstOrNull {
                it.value.contains("accept", ignoreCase = true) || it.name.contains("accept", ignoreCase = true)
            }?.value ?: "accept_edits"
            QuickPermissionPreset.TURBO, QuickPermissionPreset.DEFAULT -> modeOpt?.choices?.firstOrNull {
                it.value.contains("default", ignoreCase = true) ||
                    it.value.contains("ask", ignoreCase = true) ||
                    it.name.contains("default", ignoreCase = true)
            }?.value ?: "default"
        }
        val targetAutoApprove = when (preset) {
            QuickPermissionPreset.TURBO -> true
            QuickPermissionPreset.DEFAULT, QuickPermissionPreset.ACCEPT_EDITS -> false
            QuickPermissionPreset.PLAN -> st.autoApprove
        }
        if (targetAutoApprove != st.autoApprove) {
            if (st.isSwitchingMode || st.connectionState == ConnectionState.CONNECTING || connectJob?.isActive == true) {
                return
            }
            prefs.autoApprovePermissions = targetAutoApprove
            pendingModeIdAfterConnect = targetModeId
            _uiState.update {
                it.copy(
                    autoApprove = targetAutoApprove,
                    isSwitchingMode = true,
                    statusText = AppI18n.tr("正在切换权限模式...", "Switching permission mode...")
                )
            }
            connectAndReady()
        } else if (modeOpt != null && modeOpt.currentValue != targetModeId) {
            setConfigOption(modeOpt.id, targetModeId)
        }
    }

    fun attachImageUri(uri: Uri, fromGallery: Boolean? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val inGallery = fromGallery ?: com.antigravity.mobile.ui.components.isUriFromGallery(app, uri)
                val cr = app.contentResolver
                val mime = cr.getType(uri) ?: "image/jpeg"
                val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                val att = AttachedImage(base64 = b64, mimeType = mime, previewBytes = bytes, fromGallery = inGallery)
                _uiState.update { it.copy(attachedImages = it.attachedImages + att) }
            }
        }
    }

    fun removeAttachedImage(index: Int) {
        _uiState.update { st ->
            st.copy(attachedImages = st.attachedImages.filterIndexed { i, _ -> i != index })
        }
    }

    private fun formatFileSizeLabel(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    fun attachMediaUri(uri: Uri, fromGallery: Boolean? = null) {
        val cr = getApplication<Application>().contentResolver
        val mime = cr.getType(uri)?.lowercase().orEmpty()
        if (mime.startsWith("video/")) {
            attachFileUri(uri, fromGallery = fromGallery)
        } else {
            attachImageUri(uri, fromGallery = fromGallery)
        }
    }

    fun attachFileUri(uri: Uri, fromGallery: Boolean? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val inGallery = fromGallery ?: com.antigravity.mobile.ui.components.isUriFromGallery(app, uri)
                val cr = app.contentResolver
                var displayName = "attachment"
                var queriedSize = -1L
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = c.getString(nameIdx) ?: displayName
                        if (sizeIdx >= 0 && !c.isNull(sizeIdx)) queriedSize = c.getLong(sizeIdx)
                    }
                }
                val mime = cr.getType(uri)?.lowercase().orEmpty().ifBlank { "application/octet-stream" }
                val ext = displayName.substringAfterLast('.', "").lowercase()
                val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
                val videoExts = setOf("mp4", "mkv", "webm", "mov", "m4v", "3gp", "avi")
                val isImage = mime.startsWith("image/") || ext in imageExts
                val isVideo = mime.startsWith("video/") || ext in videoExts

                if (isImage) {
                    attachImageUri(uri, fromGallery = inGallery)
                    return@runCatching
                }

                val maxStagedBytes = 200L * 1024L * 1024L
                val maxInlineTextBytes = 2L * 1024L * 1024L
                if (queriedSize > maxStagedBytes) {
                    _uiState.update {
                        it.copy(
                            bannerMessage = AppI18n.tr(
                                "文件过大（超过 200MB 上限）：$displayName（${formatFileSizeLabel(queriedSize)}）",
                                "File too large (over 200 MB limit): $displayName (${formatFileSizeLabel(queriedSize)})"
                            )
                        )
                    }
                    return@runCatching
                }

                val isClearlyBinary = isVideo ||
                    mime.startsWith("audio/") ||
                    mime.startsWith("application/zip") ||
                    mime.startsWith("application/x-") ||
                    mime == "application/pdf" ||
                    mime == "application/vnd.android.package-archive" ||
                    ext in setOf("zip", "rar", "7z", "tar", "gz", "apk", "pdf", "doc", "docx", "xls", "xlsx", "so", "bin", "mp3", "wav", "m4a", "flac", "ogg")

                // Inline small non-binary text files (up to 2 MB) directly as ACP embedded resource text
                if (!isClearlyBinary && queriedSize in 0L..maxInlineTextBytes) {
                    val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching
                    val sampleLen = minOf(bytes.size, 4096)
                    val hasNul = (0 until sampleLen).any { bytes[it] == 0.toByte() }
                    if (!hasNul && bytes.size <= maxInlineTextBytes) {
                        val att = AttachedFile(
                            name = displayName,
                            uri = "file:///$displayName",
                            mimeType = if (mime == "application/octet-stream") "text/plain" else mime,
                            text = bytes.toString(Charsets.UTF_8),
                            sizeBytes = bytes.size.toLong()
                        )
                        _uiState.update { it.copy(attachedFiles = it.attachedFiles + att) }
                        return@runCatching
                    }
                }

                // Stream-copy videos, binaries, or large (>2 MB) files into local app storage (no giant RAM/UTF-8 blowup)
                val attachDir = java.io.File(app.filesDir, "attachments").apply { mkdirs() }
                val cutoff = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
                attachDir.listFiles()?.forEach { old ->
                    if (old.lastModified() < cutoff) old.delete()
                }
                val safeName = displayName.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "attachment.bin" }
                val targetFile = java.io.File(attachDir, safeName)
                var copiedBytes = 0L
                val buf = ByteArray(64 * 1024)
                cr.openInputStream(uri)?.use { input ->
                    java.io.FileOutputStream(targetFile).use { out ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            copiedBytes += n
                            if (copiedBytes > maxStagedBytes) {
                                targetFile.delete()
                                _uiState.update {
                                    it.copy(
                                        bannerMessage = AppI18n.tr(
                                            "文件过大（超过 200MB 上限）：$displayName",
                                            "File too large (over 200 MB limit): $displayName"
                                        )
                                    )
                                }
                                return@runCatching
                            }
                            out.write(buf, 0, n)
                        }
                    }
                } ?: return@runCatching
                targetFile.setReadable(true, false)

                val thumbBytes = if (isVideo) {
                    runCatching {
                        val mmr = android.media.MediaMetadataRetriever()
                        try {
                            mmr.setDataSource(targetFile.absolutePath)
                            val bmp = mmr.getFrameAtTime(0L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            if (bmp != null) {
                                val baos = java.io.ByteArrayOutputStream()
                                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 75, baos)
                                bmp.recycle()
                                baos.toByteArray()
                            } else null
                        } finally {
                            mmr.release()
                        }
                    }.getOrNull()
                } else null

                val sizeLabel = formatFileSizeLabel(copiedBytes)
                val kindLabelZh = if (isVideo) "视频" else "文件"
                val kindLabelEn = if (isVideo) "video" else "file"
                val effectiveMime = if (isVideo && (mime.isBlank() || mime == "application/octet-stream")) {
                    when (ext) {
                        "mp4", "m4v" -> "video/mp4"
                        "webm" -> "video/webm"
                        "mov" -> "video/quicktime"
                        "3gp" -> "video/3gpp"
                        "mkv" -> "video/x-matroska"
                        "avi" -> "video/x-msvideo"
                        else -> "video/mp4"
                    }
                } else {
                    mime
                }
                val maxRawVideoBytes = client.effectiveMaxInlineRawBytes()
                val inlineVideoEligible = isVideo && copiedBytes in 1L..maxRawVideoBytes
                val hintText = buildString {
                    append(
                        AppI18n.tr(
                            "用户附加了本地$kindLabelZh：$displayName ($sizeLabel, $effectiveMime)\n",
                            "User attached local $kindLabelEn: $displayName ($sizeLabel, $effectiveMime)\n"
                        )
                    )
                    append(
                        AppI18n.tr(
                            "本地路径：${targetFile.absolutePath}\n",
                            "Local path: ${targetFile.absolutePath}\n"
                        )
                    )
                    if (isVideo) {
                        if (inlineVideoEligible) {
                            append(
                                AppI18n.tr(
                                    "注：该视频将优先通过 ACP 内联资源直传；若当前模型或通道拒绝内联视频，请直接通过工具读取该路径文件进行分析。",
                                    "Note: This video will be sent inline via ACP when supported; if rejected, inspect this local path directly with tools."
                                )
                            )
                        } else {
                            val mb = (maxRawVideoBytes / (1024L * 1024L)).coerceAtLeast(1L)
                            append(
                                AppI18n.tr(
                                    "注：视频超过当前单次直传上限（${mb} MB），请直接通过工具读取该路径文件进行分析（如抽帧或读取元信息）。",
                                    "Note: Video exceeds the current inline limit ($mb MB). Inspect this local path directly with tools (e.g. extract frames or metadata)."
                                )
                            )
                        }
                    } else {
                        append(
                            AppI18n.tr(
                                "注：文件较大或为二进制格式，请直接通过工具按需读取该路径文件。",
                                "Note: File is large or binary. Read this local path on demand with tools."
                            )
                        )
                    }
                }
                val att = AttachedFile(
                    name = displayName,
                    uri = "file://${targetFile.absolutePath}",
                    mimeType = effectiveMime,
                    text = hintText,
                    localPath = targetFile.absolutePath,
                    sizeBytes = copiedBytes,
                    isVideo = isVideo,
                    thumbnailBytes = thumbBytes,
                    inlineBlob = inlineVideoEligible,
                    fromGallery = inGallery
                )
                _uiState.update { it.copy(attachedFiles = it.attachedFiles + att) }
            }.onFailure { e ->
                _uiState.update { it.copy(bannerMessage = AppI18n.tr("读取文件失败: ${e.message}", "Failed to read file: ${e.message}")) }
            }
        }
    }

    fun removeAttachedFile(index: Int) {
        _uiState.update { st ->
            st.copy(attachedFiles = st.attachedFiles.filterIndexed { i, _ -> i != index })
        }
    }

    fun respondPermission(optionId: String?) {
        val req = _uiState.value.pendingPermission ?: return
        _uiState.update { it.copy(pendingPermission = null) }
        client.respondPermission(req.rpcId, optionId)
    }

    fun respondElicitation(action: String, content: Map<String, Any>? = null) {
        val req = _uiState.value.pendingElicitation ?: return
        val reqSid = req.sessionId.trim()
        if (reqSid.isNotEmpty()) {
            pendingElicitationsBySession.remove(reqSid)
            backgroundSessions[reqSid]?.let { bg ->
                backgroundSessions[reqSid] = bg.copy(pendingElicitation = null)
            }
        }
        _uiState.update { it.copy(pendingElicitation = null) }
        val stepBlock = buildElicitationToolCallBlock(req, action, content)
        upsertToolCall(stepBlock)
        val st = _uiState.value
        persistElicitationStep(st.currentSessionId, st.messages, req, stepBlock)
        client.respondElicitation(req.rpcId, action, content)
    }

    fun respondElicitationByRpcId(rpcId: Long, action: String, content: Map<String, Any>? = null) {
        val req = _uiState.value.pendingElicitation ?: return
        if (req.rpcId != rpcId) return
        respondElicitation(action, content)
    }

    private fun persistElicitationStep(
        sessionId: String?,
        messages: List<ChatMessage>,
        req: ElicitationRequest,
        stepBlock: AssistantBlock.ToolCallBlock
    ) {
        val sid = sessionId?.trim().orEmpty()
        if (sid.isEmpty()) return
        var aIdx = -1
        var foundAIdx = -1
        var foundBIdx = -1
        for (m in messages) {
            if (m !is ChatMessage.AssistantMessage) continue
            aIdx++
            val bi = m.blocks.indexOfLast {
                it is AssistantBlock.ToolCallBlock && it.toolCallId == stepBlock.toolCallId
            }
            if (bi >= 0) {
                foundAIdx = aIdx
                foundBIdx = bi
            }
        }
        val hint = req.fields
            .firstOrNull { !isOtherFreeformField(it) }
            ?.title?.trim().orEmpty()
            .ifBlank { if (isBoilerplateElicitationMessage(req.message)) "" else req.message.trim() }
            .take(60)
        prefs.appendSessionElicitationStep(
            sid,
            PersistedElicitationStep(
                toolCallId = stepBlock.toolCallId,
                title = stepBlock.title,
                status = stepBlock.status,
                input = stepBlock.input,
                output = stepBlock.output,
                assistantIndex = foundAIdx,
                blockIndex = foundBIdx,
                afterAskToolHint = hint,
                timestampMs = System.currentTimeMillis()
            )
        )
    }

    private fun mergePersistedElicitationSteps(
        messages: List<ChatMessage>,
        savedSteps: List<PersistedElicitationStep>
    ): List<ChatMessage> {
        val mutable = messages.toMutableList()
        val assistantListIndices = mutable.indices.filter { mutable[it] is ChatMessage.AssistantMessage }
        if (assistantListIndices.isEmpty()) return messages

        val existingIds = mutable.flatMap { msg ->
            (msg as? ChatMessage.AssistantMessage)?.blocks.orEmpty()
                .filterIsInstance<AssistantBlock.ToolCallBlock>()
                .map { it.toolCallId }
        }.toMutableSet()

        savedSteps.sortedBy { it.timestampMs }.forEach { step ->
            if (!existingIds.add(step.toolCallId)) return@forEach
            // Keep replayed timestamps at 0L so ActivityTimelineGroup falls back to saved turn durationMs
            val restoredBlock = AssistantBlock.ToolCallBlock(
                toolCallId = step.toolCallId,
                title = step.title,
                kind = "elicitation",
                status = step.status,
                input = step.input,
                output = step.output,
                startedAtMs = 0L,
                durationMs = 0L
            )

            var targetListIdx = -1
            var insertBlockIdx = -1
            val normHint = step.afterAskToolHint.replace(Regex("""\s+"""), " ").trim()
            if (normHint.isNotEmpty()) {
                val orderedSearch = buildList {
                    assistantListIndices.getOrNull(step.assistantIndex)?.let { add(it) }
                    assistantListIndices.forEach { if (it !in this) add(it) }
                }
                for (mi in orderedSearch) {
                    val m = mutable[mi] as? ChatMessage.AssistantMessage ?: continue
                    val matchBi = m.blocks.indexOfLast { b ->
                        if (b !is AssistantBlock.ToolCallBlock || b.kind.equals("elicitation", ignoreCase = true)) {
                            false
                        } else {
                            val hay = "${b.title}\n${b.input}\n${b.output}".replace(Regex("""\s+"""), " ")
                            val isAsk = hay.contains("ask_question", ignoreCase = true)
                            isAsk && hay.contains(normHint, ignoreCase = true)
                        }
                    }
                    if (matchBi >= 0) {
                        var pos = matchBi + 1
                        while (pos < m.blocks.size &&
                            (m.blocks[pos] as? AssistantBlock.ToolCallBlock)?.kind.equals("elicitation", ignoreCase = true)
                        ) {
                            pos++
                        }
                        targetListIdx = mi
                        insertBlockIdx = pos
                        break
                    }
                }
                // Fallback match without requiring "ask_question" token if CLI replay renamed the tool title
                if (targetListIdx < 0) {
                    for (mi in orderedSearch) {
                        val m = mutable[mi] as? ChatMessage.AssistantMessage ?: continue
                        val matchBi = m.blocks.indexOfLast { b ->
                            if (b !is AssistantBlock.ToolCallBlock || b.kind.equals("elicitation", ignoreCase = true)) {
                                false
                            } else {
                                val hay = "${b.title}\n${b.input}".replace(Regex("""\s+"""), " ")
                                hay.contains(normHint, ignoreCase = true)
                            }
                        }
                        if (matchBi >= 0) {
                            var pos = matchBi + 1
                            while (pos < m.blocks.size &&
                                (m.blocks[pos] as? AssistantBlock.ToolCallBlock)?.kind.equals("elicitation", ignoreCase = true)
                            ) {
                                pos++
                            }
                            targetListIdx = mi
                            insertBlockIdx = pos
                            break
                        }
                    }
                }
            }

            if (targetListIdx < 0) {
                targetListIdx = assistantListIndices.getOrNull(step.assistantIndex)
                    ?: assistantListIndices.last()
                val targetMsg = mutable[targetListIdx] as ChatMessage.AssistantMessage
                insertBlockIdx = if (step.blockIndex >= 0) {
                    step.blockIndex.coerceIn(0, targetMsg.blocks.size)
                } else {
                    targetMsg.blocks.size
                }
            }

            val targetMsg = mutable[targetListIdx] as ChatMessage.AssistantMessage
            val updatedBlocks = targetMsg.blocks.toMutableList().apply {
                add(insertBlockIdx.coerceIn(0, size), restoredBlock)
            }
            mutable[targetListIdx] = targetMsg.copy(blocks = updatedBlocks)
        }
        return mutable
    }

    fun syncRootAuth() {
        viewModelScope.launch {
            _uiState.update { it.copy(bannerMessage = AppI18n.tr("正在从 Root 同步账号凭据...", "Syncing account credentials from Root...")) }
            val res = client.syncRootAuthToNormal()
            res.onSuccess { msg ->
                lastQuotaRefreshMs = 0L
                accountQuotaJob?.cancel()
                _uiState.update { it.copy(bannerMessage = msg) }
                _settingsState.update { it.copy(feedbackMessage = msg) }
                refreshAccountAndQuota(force = true)
                connectAndReady(force = true)
            }.onFailure { e ->
                val errMsg = AppI18n.tr("同步失败: ${e.message}", "Sync failed: ${e.message}")
                _uiState.update { it.copy(bannerMessage = errMsg) }
                _settingsState.update { it.copy(feedbackMessage = errMsg) }
            }
        }
    }

    fun syncNormalAuthToRoot() {
        viewModelScope.launch {
            val res = client.syncNormalAuthToRoot()
            res.onSuccess { msg ->
                _settingsState.update { it.copy(feedbackMessage = msg) }
                if (_uiState.value.mode == ExecutionMode.ROOT) {
                    lastQuotaRefreshMs = 0L
                    accountQuotaJob?.cancel()
                    refreshAccountAndQuota(force = true)
                    connectAndReady(force = true)
                }
            }.onFailure { e ->
                _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("同步失败: ${e.message}", "Sync failed: ${e.message}")) }
            }
        }
    }

    fun clearSettingsToast() {
        _settingsState.update { it.copy(feedbackMessage = null) }
    }

    fun loadSettingsCenter() {
        viewModelScope.launch {
            val st = _uiState.value
            _settingsState.update { it.copy(isLoading = true, defaultAgent = prefs.defaultAgent) }
            if (_settingsState.value.availableModels.isEmpty()) {
                launch {
                    cliManager.listModels(st.mode, st.proxyUrl, st.apiKey).onSuccess { list ->
                        if (list.isNotEmpty()) {
                            _settingsState.update { cur -> cur.copy(availableModels = list) }
                        }
                    }
                }
            }
            val cliDef = async(Dispatchers.IO) { cliManager.loadCliSettings(st.mode) }
            val pluginsDef = async(Dispatchers.IO) { cliManager.listPlugins(st.mode, st.proxyUrl, st.apiKey) }
            val mcpDef = async(Dispatchers.IO) { cliManager.listMcpServers(st.mode, st.proxyUrl, st.apiKey) }
            val skillsDef = async(Dispatchers.IO) { cliManager.listSkills(st.mode) }
            val rulesDef = async(Dispatchers.IO) { cliManager.readGlobalRules(st.mode) }
            val hooksDef = async(Dispatchers.IO) { cliManager.readHooksJson(st.mode) }
            val cliRes = cliDef.await()
            val pluginsRes = pluginsDef.await()
            val mcpRes = mcpDef.await()
            val skillsRes = skillsDef.await()
            val rules = rulesDef.await()
            val hooks = hooksDef.await()
            val cliLoaded = cliRes.getOrNull()
            if (cliLoaded != null) {
                _uiState.update {
                    it.copy(
                        orchestratorPlanner = cliLoaded.orchestratorPlanner,
                        orchestratorExecutor = cliLoaded.orchestratorExecutor
                    )
                }
            }
            _settingsState.update { cur ->
                cur.copy(
                    isLoading = false,
                    cliSettings = cliLoaded ?: cur.cliSettings,
                    plugins = pluginsRes.getOrDefault(cur.plugins),
                    mcpServers = mcpRes.getOrDefault(cur.mcpServers),
                    skills = skillsRes.getOrDefault(cur.skills),
                    globalRules = rules,
                    hooksJson = hooks
                )
            }
        }
    }

    fun saveAllCliSettings(
        cliSettings: CliSettingsModel,
        autoApprove: Boolean,
        proxyUrl: String,
        apiKey: String,
        themeMode: ThemeMode,
        defaultAgent: String
    ) {
        if (_settingsState.value.isSavingAndRestarting ||
            _uiState.value.connectionState == ConnectionState.CONNECTING
        ) return

        viewModelScope.launch {
            _settingsState.update { it.copy(isSavingAndRestarting = true) }
            try {
                val mode = _uiState.value.mode
                val res = cliManager.saveCliSettings(mode, cliSettings)
                prefs.autoApprovePermissions = autoApprove
                prefs.enableTerminalSandbox = cliSettings.enableTerminalSandbox
                prefs.proxyUrl = proxyUrl
                prefs.apiKey = apiKey
                prefs.themeMode = themeMode
                prefs.defaultAgent = defaultAgent
                _uiState.update {
                    it.copy(
                        autoApprove = autoApprove,
                        proxyUrl = proxyUrl.trim(),
                        apiKey = apiKey.trim(),
                        themeMode = themeMode,
                        orchestratorPlanner = cliSettings.orchestratorPlanner.trim(),
                        orchestratorExecutor = cliSettings.orchestratorExecutor.trim()
                    )
                }
                _settingsState.update {
                    it.copy(
                        cliSettings = cliSettings,
                        defaultAgent = defaultAgent
                    )
                }
                if (res.isFailure) {
                    _settingsState.update {
                        it.copy(feedbackMessage = AppI18n.tr("保存失败: ${res.exceptionOrNull()?.message}", "Save failed: ${res.exceptionOrNull()?.message}"))
                    }
                    return@launch
                }
                connectAndReady(force = true)
                connectJob?.join()
                val doneMsg = when (_uiState.value.connectionState) {
                    ConnectionState.READY -> AppI18n.tr("设置已保存，引擎已重启就绪", "Settings saved. Engine restarted and ready.")
                    ConnectionState.AUTH_REQUIRED -> AppI18n.tr("设置已保存，请完成账号登录", "Settings saved. Please sign in to continue.")
                    else -> {
                        val reason = _uiState.value.bannerMessage ?: _uiState.value.statusText
                        AppI18n.tr("设置已保存，但引擎启动异常：$reason", "Settings saved, but engine failed to start: $reason")
                    }
                }
                _settingsState.update { it.copy(feedbackMessage = doneMsg) }
            } finally {
                _settingsState.update { it.copy(isSavingAndRestarting = false) }
            }
        }
    }

    fun fetchAvailableModels() {
        viewModelScope.launch {
            val st = _uiState.value
            _settingsState.update { it.copy(isLoading = true) }
            val res = cliManager.listModels(st.mode, st.proxyUrl, st.apiKey)
            _settingsState.update { cur ->
                cur.copy(
                    isLoading = false,
                    availableModels = res.getOrDefault(cur.availableModels),
                    feedbackMessage = res.exceptionOrNull()?.let { AppI18n.tr("拉取模型失败: ${it.message}", "Failed to load models: ${it.message}") }
                )
            }
        }
    }

    fun scanGeminiModels(
        apiKey: String,
        baseUrl: String,
        proxyUrl: String,
        onResult: (Result<List<ScannedGeminiModel>>) -> Unit
    ) {
        viewModelScope.launch {
            val res = cliManager.scanGeminiModels(
                apiKey = apiKey,
                baseUrlOrEndpoint = baseUrl,
                proxyUrl = proxyUrl
            )
            onResult(res)
        }
    }

    fun fetchAvailableAgents() {
        viewModelScope.launch {
            val st = _uiState.value
            _settingsState.update { it.copy(isLoading = true) }
            val res = cliManager.listAgents(st.mode, st.proxyUrl, st.apiKey)
            _settingsState.update { cur ->
                cur.copy(
                    isLoading = false,
                    availableAgents = res.getOrDefault(cur.availableAgents),
                    feedbackMessage = res.exceptionOrNull()?.let { AppI18n.tr("拉取 Agent 失败: ${it.message}", "Failed to load agents: ${it.message}") }
                        ?: if (res.getOrNull()?.isEmpty() == true) {
                            AppI18n.tr("当前未定义自定义 Agent", "No custom agents defined")
                        } else {
                            AppI18n.tr("已刷新 Agent 列表", "Agent list refreshed")
                        }
                )
            }
        }
    }

    fun refreshPlugins() {
        viewModelScope.launch {
            val st = _uiState.value
            val res = cliManager.listPlugins(st.mode, st.proxyUrl, st.apiKey)
            _settingsState.update { cur ->
                cur.copy(
                    plugins = res.getOrDefault(cur.plugins),
                    feedbackMessage = res.exceptionOrNull()?.let { AppI18n.tr("刷新插件失败: ${it.message}", "Failed to refresh plugins: ${it.message}") }
                )
            }
        }
    }

    fun togglePlugin(name: String, enable: Boolean) {
        viewModelScope.launch {
            val st = _uiState.value
            val res = cliManager.togglePlugin(st.mode, name, enable, st.proxyUrl, st.apiKey)
            _settingsState.update {
                it.copy(
                    feedbackMessage = res.getOrElse { e -> AppI18n.tr("操作失败: ${e.message}", "Action failed: ${e.message}") }
                        .ifBlank { if (enable) AppI18n.tr("插件已启用", "Plugin enabled") else AppI18n.tr("插件已禁用", "Plugin disabled") }
                )
            }
            refreshPlugins()
        }
    }

    fun installPlugin(target: String) {
        viewModelScope.launch {
            val st = _uiState.value
            val pluginKey = target.trim().substringBefore('@')
            _settingsState.update { it.copy(isLoading = true, installingPluginId = pluginKey) }
            val res = cliManager.installPlugin(st.mode, target, st.proxyUrl, st.apiKey)
            _settingsState.update {
                it.copy(
                    isLoading = false,
                    installingPluginId = null,
                    feedbackMessage = res.getOrElse { e -> AppI18n.tr("安装失败: ${e.message}", "Install failed: ${e.message}") }
                        .ifBlank { AppI18n.tr("插件安装完成", "Plugin installed") }
                )
            }
            refreshPlugins()
        }
    }

    fun uninstallPlugin(name: String) {
        viewModelScope.launch {
            val st = _uiState.value
            val res = cliManager.uninstallPlugin(st.mode, name, st.proxyUrl, st.apiKey)
            _settingsState.update {
                it.copy(
                    feedbackMessage = res.getOrElse { e -> AppI18n.tr("卸载失败: ${e.message}", "Uninstall failed: ${e.message}") }
                        .ifBlank { AppI18n.tr("已卸载插件 $name", "Uninstalled plugin $name") }
                )
            }
            refreshPlugins()
        }
    }

    fun importPlugins(source: String) {
        viewModelScope.launch {
            val st = _uiState.value
            _settingsState.update { it.copy(isLoading = true) }
            val res = cliManager.importPlugins(st.mode, source, st.proxyUrl, st.apiKey)
            _settingsState.update {
                it.copy(
                    isLoading = false,
                    feedbackMessage = res.getOrElse { e -> AppI18n.tr("导入失败: ${e.message}", "Import failed: ${e.message}") }
                        .ifBlank { AppI18n.tr("插件导入完成", "Plugins imported") }
                )
            }
            refreshPlugins()
        }
    }

    fun refreshMcpServers() {
        viewModelScope.launch {
            val st = _uiState.value
            val res = cliManager.listMcpServers(st.mode, st.proxyUrl, st.apiKey)
            _settingsState.update { cur ->
                cur.copy(
                    mcpServers = res.getOrDefault(cur.mcpServers),
                    feedbackMessage = res.exceptionOrNull()?.let { AppI18n.tr("刷新 MCP 失败: ${it.message}", "Failed to refresh MCP: ${it.message}") }
                )
            }
        }
    }

    fun addMcpServer(name: String, type: String, target: String, args: String, envs: String, headers: String) {
        viewModelScope.launch {
            val st = _uiState.value
            val res = cliManager.addMcpServer(st.mode, name, type, target, args, envs, headers, st.proxyUrl, st.apiKey)
            _settingsState.update {
                it.copy(
                    feedbackMessage = res.getOrElse { e -> AppI18n.tr("添加失败: ${e.message}", "Add failed: ${e.message}") }
                        .ifBlank { AppI18n.tr("已添加 MCP 服务 $name", "Added MCP server $name") }
                )
            }
            refreshMcpServers()
        }
    }

    fun toggleMcpServer(name: String, enable: Boolean) {
        viewModelScope.launch {
            val st = _uiState.value
            val res = cliManager.toggleMcpServer(st.mode, name, enable, st.proxyUrl, st.apiKey)
            _settingsState.update {
                it.copy(
                    feedbackMessage = res.getOrElse { e -> AppI18n.tr("切换失败: ${e.message}", "Toggle failed: ${e.message}") }
                        .ifBlank { if (enable) AppI18n.tr("MCP 服务已启用", "MCP server enabled") else AppI18n.tr("MCP 服务已禁用", "MCP server disabled") }
                )
            }
            refreshMcpServers()
        }
    }

    fun removeMcpServer(name: String) {
        viewModelScope.launch {
            val st = _uiState.value
            val res = cliManager.removeMcpServer(st.mode, name, st.proxyUrl, st.apiKey)
            _settingsState.update {
                it.copy(
                    feedbackMessage = res.getOrElse { e -> AppI18n.tr("删除失败: ${e.message}", "Remove failed: ${e.message}") }
                        .ifBlank { AppI18n.tr("已删除 MCP 服务 $name", "Removed MCP server $name") }
                )
            }
            refreshMcpServers()
        }
    }

    fun saveGlobalRules(content: String) {
        viewModelScope.launch {
            val res = cliManager.saveGlobalRules(_uiState.value.mode, content)
            _settingsState.update {
                it.copy(
                    globalRules = if (res.isSuccess) content else it.globalRules,
                    feedbackMessage = if (res.isSuccess) {
                        AppI18n.tr("全局规则已保存（重启引擎后对新会话生效）", "Global rules saved (restart engine for new chats).")
                    } else {
                        AppI18n.tr("保存失败: ${res.exceptionOrNull()?.message}", "Save failed: ${res.exceptionOrNull()?.message}")
                    }
                )
            }
        }
    }

    fun refreshSkills() {
        viewModelScope.launch {
            val res = cliManager.listSkills(_uiState.value.mode)
            _settingsState.update { cur ->
                cur.copy(
                    skills = res.getOrDefault(cur.skills),
                    feedbackMessage = res.exceptionOrNull()?.let { AppI18n.tr("刷新技能失败: ${it.message}", "Failed to refresh skills: ${it.message}") }
                )
            }
        }
    }

    fun toggleSkill(name: String, enable: Boolean) {
        viewModelScope.launch {
            val res = cliManager.toggleSkill(_uiState.value.mode, name, enable)
            _settingsState.update {
                it.copy(
                    feedbackMessage = if (res.isSuccess) {
                        if (enable) AppI18n.tr("技能 $name 已启用", "Skill $name enabled") else AppI18n.tr("技能 $name 已禁用", "Skill $name disabled")
                    } else {
                        AppI18n.tr("操作失败: ${res.exceptionOrNull()?.message}", "Action failed: ${res.exceptionOrNull()?.message}")
                    }
                )
            }
            refreshSkills()
        }
    }

    fun saveSkill(name: String, content: String, enabled: Boolean) {
        viewModelScope.launch {
            val res = cliManager.saveSkill(_uiState.value.mode, name, content, enabled)
            _settingsState.update {
                it.copy(
                    feedbackMessage = if (res.isSuccess) {
                        AppI18n.tr("技能 $name 已保存", "Skill $name saved")
                    } else {
                        AppI18n.tr("保存失败: ${res.exceptionOrNull()?.message}", "Save failed: ${res.exceptionOrNull()?.message}")
                    }
                )
            }
            refreshSkills()
        }
    }

    fun deleteSkill(name: String, enabled: Boolean) {
        viewModelScope.launch {
            val res = cliManager.deleteSkill(_uiState.value.mode, name, enabled)
            _settingsState.update {
                it.copy(
                    feedbackMessage = if (res.isSuccess) {
                        AppI18n.tr("已删除技能 $name", "Deleted skill $name")
                    } else {
                        AppI18n.tr("删除失败: ${res.exceptionOrNull()?.message}", "Delete failed: ${res.exceptionOrNull()?.message}")
                    }
                )
            }
            refreshSkills()
        }
    }

    fun loadRawJson(isConfigJson: Boolean, onLoaded: (String) -> Unit) {
        viewModelScope.launch {
            onLoaded(cliManager.readRawJson(_uiState.value.mode, isConfigJson))
        }
    }

    fun saveRawJson(isConfigJson: Boolean, raw: String) {
        viewModelScope.launch {
            val res = cliManager.saveRawJson(_uiState.value.mode, isConfigJson, raw)
            _settingsState.update {
                it.copy(
                    feedbackMessage = if (res.isSuccess) {
                        AppI18n.tr("JSON 已校验并保存", "JSON validated and saved")
                    } else {
                        AppI18n.tr("JSON 格式有误或写入失败: ${res.exceptionOrNull()?.message}", "Invalid JSON or write failed: ${res.exceptionOrNull()?.message}")
                    }
                )
            }
            loadSettingsCenter()
        }
    }

    fun validatePlugin(target: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val st = _uiState.value
            _settingsState.update { it.copy(isLoading = true) }
            val res = cliManager.validatePlugin(st.mode, target, st.proxyUrl, st.apiKey)
            _settingsState.update { it.copy(isLoading = false) }
            onResult(
                res.getOrElse { e -> AppI18n.tr("校验失败:\n${e.message}", "Validation failed:\n${e.message}") }
                    .ifBlank { AppI18n.tr("插件校验通过 (无异常)", "Plugin validation passed") }
            )
        }
    }

    fun loadChangelog(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val st = _uiState.value
            _settingsState.update { it.copy(isLoading = true) }
            val res = cliManager.getChangelog(st.mode, st.proxyUrl, st.apiKey)
            _settingsState.update { it.copy(isLoading = false) }
            onResult(res.getOrElse { e -> AppI18n.tr("获取更新日志失败:\n${e.message}", "Failed to load changelog:\n${e.message}") })
        }
    }

    fun saveHooksJson(raw: String) {
        viewModelScope.launch {
            val res = cliManager.saveHooksJson(_uiState.value.mode, raw)
            _settingsState.update {
                it.copy(
                    hooksJson = if (res.isSuccess) raw else it.hooksJson,
                    feedbackMessage = if (res.isSuccess) {
                        AppI18n.tr("hooks.json 已保存", "hooks.json saved")
                    } else {
                        AppI18n.tr("保存失败: ${res.exceptionOrNull()?.message}", "Save failed: ${res.exceptionOrNull()?.message}")
                    }
                )
            }
        }
    }

    fun saveGcpConfig(project: String, location: String) {
        prefs.gcpProject = project
        prefs.gcpLocation = location
        _uiState.update { it.copy(gcpProject = project.trim(), gcpLocation = location.trim().ifEmpty { "global" }) }
        _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("Vertex AI (GCP) 配置已保存", "Vertex AI (GCP) settings saved")) }
    }

    fun dismissSignInPrompt() {
        dismissedSignInPrompt = true
        _uiState.update { it.copy(showSignInPrompt = false) }
    }

    fun requestOpenSignInPrompt() {
        _uiState.update { it.copy(showSignInPrompt = true) }
    }

    fun onAppForegrounded() {
        val st = _uiState.value
        val engineDead = !client.isProcessAlive
        val isKernelMissingError = st.connectionState == ConnectionState.ERROR &&
            st.lastErrorCode == "E_KERNEL_MISSING"
        val shouldAutoReconnect = !st.manuallyStopped &&
            !isKernelMissingError &&
            connectJob?.isActive != true && (
                st.connectionState == ConnectionState.DISCONNECTED ||
                st.connectionState == ConnectionState.ERROR ||
                (st.connectionState == ConnectionState.READY && engineDead) ||
                (st.connectionState == ConnectionState.CONNECTING && engineDead)
            )
        if (stoppedForTaskRemoved || shouldAutoReconnect) {
            stoppedForTaskRemoved = false
            connectAndReady()
        }
    }

    private fun startAuthLogWatcher(
        mode: ExecutionMode,
        sinceMs: Long,
        onIneligible: () -> Unit
    ) {
        authWatcherJob?.cancel()
        authWatcherJob = viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(1200L)
                val marker = client.readLatestAuthLogMarker(mode, sinceMs)
                if (marker == "ineligible") {
                    onIneligible()
                    break
                }
            }
        }
    }

    private fun restoreAfterCanceledOrRejectedAdd(
        prevAccountId: String?,
        feedbackMsg: String,
        bannerIfNoPrev: String? = null,
        errorCodeIfNoPrev: String? = null
    ) {
        authWatcherJob?.cancel()
        authWatcherJob = null
        val activeAddJob = authFlowJob
        authFlowJob = null
        activeAddJob?.cancel()
        pendingPrevAccountId = null

        viewModelScope.launch {
            client.stop()
            if (prevAccountId != null && client.restoreSavedAuthToken(prevAccountId)) {
                val restoredMeta = prefs.savedAccounts.firstOrNull { it.id == prevAccountId }
                prefs.activeAccountId = prevAccountId
                val optimistic = restoredMeta?.let {
                    AccountProfile(
                        displayName = it.displayName,
                        email = it.email,
                        tierName = it.tierName,
                        avatarUrl = it.avatarUrl,
                        avatarBytes = prefs.loadSavedAccountAvatar(prevAccountId)
                    )
                } ?: AccountProfile()
                _uiState.update {
                    it.copy(
                        isAddingAccount = false,
                        authUrl = null,
                        activeAccountId = prevAccountId,
                        accountProfile = optimistic,
                        bannerMessage = null,
                        lastErrorCode = null
                    )
                }
                _settingsState.update { it.copy(feedbackMessage = feedbackMsg) }
                connectAndReady(force = true, forceQuotaRefresh = true)
            } else {
                client.clearMirroredAuthTokens()
                rawSessions = emptyList()
                _uiState.update {
                    it.copy(
                        isAddingAccount = false,
                        authUrl = null,
                        inAppOnboardingUrl = null,
                        activeAccountId = "",
                        sessions = emptyList(),
                        accountProfile = AccountProfile(),
                        quotaSummary = QuotaSummary(),
                        connectionState = ConnectionState.AUTH_REQUIRED,
                        lastErrorCode = errorCodeIfNoPrev,
                        bannerMessage = bannerIfNoPrev
                    )
                }
                _settingsState.update { it.copy(feedbackMessage = feedbackMsg) }
                connectAndReady(force = true)
            }
        }
    }

    fun cancelAddGoogleAccount() {
        val prevId = pendingPrevAccountId
            ?: prefs.savedAccounts.firstOrNull()?.id?.takeIf { client.hasSavedAuthToken(it) }
        restoreAfterCanceledOrRejectedAdd(
            prevAccountId = prevId,
            feedbackMsg = if (prevId != null) {
                AppI18n.tr("已取消添加，已切回原账号", "Canceled; restored previous account")
            } else {
                AppI18n.tr("已取消登录", "Sign-in canceled")
            }
        )
    }

    fun startOAuthLogin(methodId: String = "oauth-personal") {
        authFlowJob?.cancel()
        authWatcherJob?.cancel()
        val startMs = System.currentTimeMillis()
        val modeNow = _uiState.value.mode
        if (methodId == "oauth-personal") {
            startAuthLogWatcher(modeNow, startMs) {
                val msg = AppI18n.tr(
                    "该 Google 账号暂不符合 Antigravity 使用资格（ineligible，常见为地区或账号限制）",
                    "This Google account isn't eligible for Antigravity (ineligible — often a region or account restriction)"
                )
                restoreAfterCanceledOrRejectedAdd(
                    prevAccountId = null,
                    feedbackMsg = msg,
                    bannerIfNoPrev = msg,
                    errorCodeIfNoPrev = "E_AUTH_INELIGIBLE"
                )
            }
        }
        authFlowJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    authUrl = null,
                    showSignInPrompt = false,
                    bannerMessage = AppI18n.tr("正在发起登录 ($methodId)...", "Starting sign-in ($methodId)...")
                )
            }
            _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("正在发起登录，即将跳转浏览器...", "Starting sign-in, opening browser...")) }
            if (!AgyEngineService.isServiceAlive) {
                AgyEngineService.startOrUpdate(
                    getApplication(),
                    AppI18n.tr("正在登录...", "Signing in...")
                )
            }
            val res = client.authenticate(methodId)
            authWatcherJob?.cancel()
            authWatcherJob = null
            res.onSuccess {
                client.mirrorAuthToken(_uiState.value.mode)
                lastQuotaRefreshMs = 0L
                accountQuotaJob?.cancel()
                dismissedSignInPrompt = false
                _uiState.update {
                    it.copy(
                        authUrl = null,
                        inAppOnboardingUrl = null,
                        lastErrorCode = null,
                        showSignInPrompt = false,
                        isAddingAccount = false,
                        bannerMessage = AppI18n.tr("登录成功，正在初始化会话...", "Signed in. Initializing session...")
                    )
                }
                AgyEngineService.cancelAuthContinueNotification(getApplication())
                _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("登录成功", "Signed in")) }
                connectAndReady(force = true, forceQuotaRefresh = true)
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) return@onFailure
                AgyEngineService.cancelAuthContinueNotification(getApplication())
                val raw = e.message.orEmpty()
                val code = when {
                    raw.contains("Timed out", ignoreCase = true) -> "E_AUTH_TIMEOUT"
                    e is AcpRpcException -> "E_AUTH_RPC_${e.code}"
                    else -> "E_AUTH_FAILED"
                }
                _uiState.update {
                    it.copy(
                        inAppOnboardingUrl = null,
                        lastErrorCode = code,
                        bannerMessage = AppI18n.tr("登录未完成: ${e.message}", "Sign-in incomplete: ${e.message}")
                    )
                }
                _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("登录失败: ${e.message}", "Sign-in failed: ${e.message}")) }
            }
        }
    }

    fun addGoogleAccount() {
        authFlowJob?.cancel()
        authWatcherJob?.cancel()
        authFlowJob = viewModelScope.launch {
            val st = _uiState.value
            val prevProfile = st.accountProfile
            if (prevProfile.email.isNotBlank()) {
                recordSavedAccount(st.mode, prevProfile)
            }
            val prevAccountId = prefs.activeAccountId.takeIf { it.isNotBlank() && client.hasSavedAuthToken(it) }
                ?: prefs.savedAccounts.firstOrNull()?.id?.takeIf { client.hasSavedAuthToken(it) }
            if (prevAccountId == null && st.connectionState == ConnectionState.AUTH_REQUIRED) {
                startOAuthLogin("oauth-personal")
                return@launch
            }

            pendingPrevAccountId = prevAccountId
            connectJob?.cancel()
            accountQuotaJob?.cancel()
            _uiState.update {
                it.copy(
                    isAddingAccount = true,
                    activeAccountId = "",
                    accountProfile = AccountProfile(),
                    quotaSummary = QuotaSummary(),
                    authUrl = null,
                    showSignInPrompt = false,
                    bannerMessage = AppI18n.tr("正在准备添加 Google 账号...", "Preparing to add Google account...")
                )
            }
            _settingsState.update {
                it.copy(feedbackMessage = AppI18n.tr("正在发起新账号登录，即将跳转浏览器...", "Starting new account sign-in..."))
            }

            // Restart ACP cleanly without active token so agy-bin prompts browser login without revoking prior account
            client.stop()
            client.clearMirroredAuthTokens()
            val startRes = client.start(
                mode = st.mode,
                autoApprove = st.autoApprove,
                proxyUrl = st.proxyUrl,
                apiKey = st.apiKey,
                agentName = prefs.defaultAgent,
                additionalDirs = st.additionalDirs,
                gcpProject = st.gcpProject,
                gcpLocation = st.gcpLocation,
                enableSandbox = prefs.enableTerminalSandbox
            )
            val authStartMs = System.currentTimeMillis()
            if (startRes.isSuccess) {
                startAuthLogWatcher(st.mode, authStartMs) {
                    val msg = if (prevAccountId != null) {
                        AppI18n.tr(
                            "该 Google 账号暂不符合 Antigravity 使用资格（ineligible），已自动切回原账号",
                            "This Google account isn't eligible for Antigravity (ineligible); restored previous account"
                        )
                    } else {
                        AppI18n.tr(
                            "该 Google 账号暂不符合 Antigravity 使用资格（ineligible，常见为地区或账号限制）",
                            "This Google account isn't eligible for Antigravity (ineligible)"
                        )
                    }
                    restoreAfterCanceledOrRejectedAdd(
                        prevAccountId = prevAccountId,
                        feedbackMsg = msg,
                        bannerIfNoPrev = if (prevAccountId == null) msg else null,
                        errorCodeIfNoPrev = if (prevAccountId == null) "E_AUTH_INELIGIBLE" else null
                    )
                }
            }
            val authRes = if (startRes.isSuccess) {
                if (!AgyEngineService.isServiceAlive) {
                    AgyEngineService.startOrUpdate(
                        getApplication(),
                        AppI18n.tr("正在登录...", "Signing in...")
                    )
                }
                client.authenticate("oauth-personal")
            } else {
                Result.failure(startRes.exceptionOrNull() ?: IllegalStateException("Engine start failed"))
            }
            authWatcherJob?.cancel()
            authWatcherJob = null

            authRes.onSuccess {
                pendingPrevAccountId = null
                client.mirrorAuthToken(st.mode)
                lastQuotaRefreshMs = 0L
                accountQuotaJob?.cancel()
                prefs.clearAccountQuotaCache(ExecutionMode.NORMAL)
                prefs.clearAccountQuotaCache(ExecutionMode.ROOT)
                prefs.activeAccountId = ""
                dismissedSignInPrompt = false
                _uiState.update {
                    it.copy(
                        isAddingAccount = false,
                        authUrl = null,
                        inAppOnboardingUrl = null,
                        lastErrorCode = null,
                        showSignInPrompt = false,
                        activeAccountId = "",
                        accountProfile = AccountProfile(),
                        quotaSummary = QuotaSummary(),
                        bannerMessage = AppI18n.tr("登录成功，正在加载新账号...", "Signed in. Loading new account...")
                    )
                }
                AgyEngineService.cancelAuthContinueNotification(getApplication())
                _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("已添加并切换到新账号", "Added and switched to new account")) }
                connectAndReady(force = true, forceQuotaRefresh = true)
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) return@onFailure
                AgyEngineService.cancelAuthContinueNotification(getApplication())
                pendingPrevAccountId = null
                if (prevAccountId != null && client.restoreSavedAuthToken(prevAccountId)) {
                    val restoredMeta = prefs.savedAccounts.firstOrNull { it.id == prevAccountId }
                    prefs.activeAccountId = prevAccountId
                    val optimistic = restoredMeta?.let {
                        AccountProfile(
                            displayName = it.displayName,
                            email = it.email,
                            tierName = it.tierName,
                            avatarUrl = it.avatarUrl,
                            avatarBytes = prefs.loadSavedAccountAvatar(prevAccountId)
                        )
                    } ?: AccountProfile()
                    _uiState.update {
                        it.copy(
                            isAddingAccount = false,
                            activeAccountId = prevAccountId,
                            accountProfile = optimistic,
                            authUrl = null,
                            inAppOnboardingUrl = null,
                            bannerMessage = null
                        )
                    }
                    _settingsState.update {
                        it.copy(
                            feedbackMessage = AppI18n.tr(
                                "未完成添加账号，已保留原账号",
                                "Account addition canceled; kept previous account"
                            )
                        )
                    }
                    connectAndReady(force = true, forceQuotaRefresh = true)
                } else {
                    val raw = e.message.orEmpty()
                    val code = when {
                        raw.contains("Timed out", ignoreCase = true) -> "E_AUTH_TIMEOUT"
                        e is AcpRpcException -> "E_AUTH_RPC_${e.code}"
                        else -> "E_AUTH_FAILED"
                    }
                    _uiState.update {
                        it.copy(
                            isAddingAccount = false,
                            inAppOnboardingUrl = null,
                            connectionState = ConnectionState.AUTH_REQUIRED,
                            lastErrorCode = code,
                            bannerMessage = AppI18n.tr("登录未完成: ${e.message}", "Sign-in incomplete: ${e.message}")
                        )
                    }
                    _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("登录失败: ${e.message}", "Sign-in failed: ${e.message}")) }
                }
            }
        }
    }

    fun switchToSavedAccount(accountId: String) {
        authFlowJob?.cancel()
        authFlowJob = null
        authWatcherJob?.cancel()
        authWatcherJob = null
        pendingPrevAccountId = null
        viewModelScope.launch {
            val target = _uiState.value.savedAccounts.firstOrNull { it.id == accountId } ?: return@launch
            if (!_uiState.value.isAddingAccount &&
                accountId == _uiState.value.activeAccountId &&
                _uiState.value.connectionState == ConnectionState.READY &&
                _uiState.value.accountProfile.email.equals(target.email, ignoreCase = true)
            ) {
                return@launch
            }
            val prevProfile = _uiState.value.accountProfile
            if (prevProfile.email.isNotBlank() && prevProfile.email != target.email) {
                recordSavedAccount(_uiState.value.mode, prevProfile)
            }
            val restored = client.restoreSavedAuthToken(accountId)
            if (!restored) {
                _uiState.update { it.copy(isAddingAccount = false) }
                _settingsState.update {
                    it.copy(
                        feedbackMessage = AppI18n.tr(
                            "该账号本地凭据缺失，请删除后重新登录",
                            "Saved credentials missing for this account. Remove it and sign in again."
                        )
                    )
                }
                return@launch
            }
            prefs.upsertSavedAccount(target.copy(lastUsedMs = System.currentTimeMillis()))
            prefs.activeAccountId = accountId
            prefs.clearAccountQuotaCache(ExecutionMode.NORMAL)
            prefs.clearAccountQuotaCache(ExecutionMode.ROOT)
            lastQuotaRefreshMs = 0L
            accountQuotaJob?.cancel()
            dismissedSignInPrompt = false
            val optimisticProfile = AccountProfile(
                displayName = target.displayName,
                email = target.email,
                tierName = target.tierName,
                avatarUrl = target.avatarUrl,
                avatarBytes = prefs.loadSavedAccountAvatar(accountId)
            )
            _uiState.update {
                it.copy(
                    isAddingAccount = false,
                    savedAccounts = prefs.savedAccounts,
                    activeAccountId = accountId,
                    accountProfile = optimisticProfile,
                    quotaSummary = QuotaSummary(),
                    bannerMessage = null,
                    lastErrorCode = null
                )
            }
            _settingsState.update {
                it.copy(feedbackMessage = AppI18n.tr("正在切换到 ${target.email}...", "Switching to ${target.email}..."))
            }
            connectAndReady(force = true, forceQuotaRefresh = true)
        }
    }

    fun deleteSavedAccount(accountId: String) {
        viewModelScope.launch {
            val wasActive = accountId == _uiState.value.activeAccountId ||
                _uiState.value.savedAccounts.firstOrNull { it.id == accountId }?.email
                    ?.equals(_uiState.value.accountProfile.email, ignoreCase = true) == true
            client.deleteSavedAuthToken(accountId)
            prefs.removeSavedAccount(accountId)
            val remaining = prefs.savedAccounts
            if (!wasActive) {
                _uiState.update { it.copy(savedAccounts = remaining) }
                _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("已移除该账号", "Account removed")) }
                return@launch
            }
            if (remaining.isNotEmpty()) {
                val next = remaining.maxByOrNull { it.lastUsedMs } ?: remaining.first()
                _uiState.update { it.copy(savedAccounts = remaining, activeAccountId = "") }
                _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("已移除当前账号，正在切回 ${next.email}", "Removed active account, switching to ${next.email}")) }
                switchToSavedAccount(next.id)
            } else {
                connectJob?.cancel()
                accountQuotaJob?.cancel()
                client.stop()
                client.clearMirroredAuthTokens()
                prefs.clearAccountQuotaCache(ExecutionMode.NORMAL)
                prefs.clearAccountQuotaCache(ExecutionMode.ROOT)
                prefs.activeAccountId = ""
                lastQuotaRefreshMs = 0L
                dismissedSignInPrompt = false
                rawSessions = emptyList()
                _uiState.update {
                    it.copy(
                        savedAccounts = emptyList(),
                        activeAccountId = "",
                        sessions = emptyList(),
                        currentSessionId = null,
                        messages = emptyList(),
                        accountProfile = AccountProfile(),
                        quotaSummary = QuotaSummary(),
                        bannerMessage = null
                    )
                }
                _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("已移除该账号", "Account removed")) }
                connectAndReady(force = true)
            }
        }
    }

    fun logoutAccount() {
        authFlowJob?.cancel()
        authFlowJob = null
        authWatcherJob?.cancel()
        authWatcherJob = null
        pendingPrevAccountId = null
        viewModelScope.launch {
            val st = _uiState.value
            val curEmail = st.accountProfile.email.trim()
            val toRemoveIds = buildSet {
                if (st.activeAccountId.isNotBlank()) add(st.activeAccountId)
                if (curEmail.isNotEmpty()) {
                    add(accountIdForEmail(curEmail))
                    prefs.savedAccounts
                        .filter { it.email.equals(curEmail, ignoreCase = true) }
                        .forEach { add(it.id) }
                }
            }
            toRemoveIds.forEach { id ->
                client.deleteSavedAuthToken(id)
                prefs.removeSavedAccount(id)
            }
            connectJob?.cancel()
            accountQuotaJob?.cancel()
            client.stop()
            client.clearMirroredAuthTokens()
            lastQuotaRefreshMs = 0L
            prefs.clearAccountQuotaCache(ExecutionMode.NORMAL)
            prefs.clearAccountQuotaCache(ExecutionMode.ROOT)
            prefs.activeAccountId = ""
            dismissedSignInPrompt = false
            rawSessions = emptyList()
            val remaining = prefs.savedAccounts
            _uiState.update {
                it.copy(
                    isAddingAccount = false,
                    savedAccounts = remaining,
                    activeAccountId = "",
                    sessions = emptyList(),
                    currentSessionId = null,
                    messages = emptyList(),
                    focusText = "",
                    currentModeId = "",
                    pendingPlanApproval = null,
                    accountProfile = AccountProfile(),
                    quotaSummary = QuotaSummary(),
                    authUrl = null,
                    inAppOnboardingUrl = null,
                    bannerMessage = null
                )
            }
            AgyEngineService.cancelAuthContinueNotification(getApplication())
            _settingsState.update {
                it.copy(
                    feedbackMessage = AppI18n.tr(
                        "已退出登录并移除该账号凭据",
                        "Signed out and removed saved credentials"
                    )
                )
            }
            connectAndReady(force = true)
        }
    }

    fun dismissInAppOnboarding() {
        _uiState.update { it.copy(inAppOnboardingUrl = null) }
    }

    fun openExternalUrl(url: String) {
        if (PhoneControlServer.shouldSkipDuplicateExternalLaunch(url)) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { getApplication<Application>().startActivity(intent) }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        prefs.useDynamicColor = enabled
        _uiState.update { it.copy(useDynamicColor = enabled) }
    }

    fun setAlwaysShowSuperIsland(enabled: Boolean) {
        prefs.alwaysShowSuperIsland = enabled
        _uiState.update { it.copy(alwaysShowSuperIsland = enabled) }
        AgyEngineService.setAlwaysShowSuperIsland(getApplication(), enabled)
    }

    fun setAlwaysShowFloatingCapsule(enabled: Boolean) {
        prefs.alwaysShowFloatingCapsule = enabled
        _uiState.update { it.copy(alwaysShowFloatingCapsule = enabled) }
        AgyEngineService.setAlwaysShowFloatingCapsule(getApplication(), enabled)
    }

    fun setFastControlUseDirectApi(enabled: Boolean) {
        prefs.fastControlUseDirectApi = enabled
        _uiState.update { it.copy(fastControlUseDirectApi = enabled) }
    }

    fun setShowControlPointer(enabled: Boolean) {
        prefs.showControlPointer = enabled
        if (!enabled) ControlPointerOverlay.hideImmediately()
        _uiState.update { it.copy(showControlPointer = enabled) }
    }

    fun setPreferBackgroundVd(enabled: Boolean) {
        prefs.preferBackgroundVd = enabled
        _uiState.update { it.copy(preferBackgroundVd = enabled) }
    }

    fun setFastControlModel(modelId: String) {
        val clean = modelId.trim()
        prefs.fastControlModel = clean
        _uiState.update { it.copy(fastControlModel = clean) }
    }

    fun setFastControlDirectApiModel(modelId: String) {
        val clean = modelId.trim()
        prefs.fastControlDirectApiModel = clean
        _uiState.update { it.copy(fastControlDirectApiModel = clean) }
    }

    private fun resolveActiveSessionVoiceModel(st: MainUiState = _uiState.value): String {
        val modelOpt = st.configOptions.firstOrNull(::isModelConfigOpt)
        val rawModel = modelOpt?.currentValue?.trim().orEmpty()
        if (rawModel.isNotEmpty()) {
            val isOrch = OrchestratorModelCatalog.isOrchestratorModel(rawModel, modelOpt?.name.orEmpty())
            if (isOrch) {
                val plannerBase = OrchestratorModelCatalog.resolvePlannerBase(rawModel, st.orchestratorPlanner)
                val plannerEffort = OrchestratorModelCatalog.resolvePlannerEffort(
                    configuredPlanner = st.orchestratorPlanner,
                    baseId = plannerBase,
                    availableModels = _settingsState.value.availableModels
                )
                val plannerId = if (plannerEffort.isNotBlank()) "$plannerBase-$plannerEffort" else plannerBase
                if (plannerId.startsWith("gemini", ignoreCase = true)) {
                    return plannerId
                }
            } else if (rawModel.startsWith("gemini", ignoreCase = true)) {
                val (base, existingEffort) = OrchestratorModelCatalog.splitModelEffort(rawModel)
                val thoughtEffort = st.configOptions.firstOrNull(::isThoughtConfigOpt)
                    ?.currentValue?.trim()?.lowercase()
                    ?.let { if (it == "extra") "xhigh" else it }
                    .orEmpty()
                val effort = thoughtEffort.ifBlank { existingEffort }
                return if (effort.isNotBlank() && !base.endsWith("-$effort", ignoreCase = true)) {
                    "$base-$effort"
                } else {
                    rawModel
                }
            }
        }
        return prefs.fastControlModel.ifBlank { "gemini-4-hydrogen-low" }
    }

    fun setLiveVoiceFullDuplex(enabled: Boolean) {
        prefs.liveVoiceFullDuplex = enabled
        _uiState.update { it.copy(liveVoiceFullDuplex = enabled) }
        LiveVoiceSessionManager.notifySettingsChanged(
            getApplication(),
            _uiState.value.mode,
            resolveActiveSessionVoiceModel(_uiState.value)
        )
    }

    fun setLiveVoicePrewarm(enabled: Boolean) {
        prefs.liveVoicePrewarm = enabled
        _uiState.update { it.copy(liveVoicePrewarm = enabled) }
        if (enabled && _uiState.value.connectionState == ConnectionState.READY) {
            LiveVoiceSessionManager.prewarmStandby(
                getApplication(),
                _uiState.value.mode,
                resolveActiveSessionVoiceModel(_uiState.value)
            )
        } else if (!enabled) {
            LiveVoiceSessionManager.shutdownStandby(getApplication())
        }
    }

    fun setLiveVoiceSpeaker(speaker: String) {
        val clean = speaker.trim().ifEmpty { "Fola" }
        prefs.liveVoiceSpeaker = clean
        _uiState.update { it.copy(liveVoiceSpeaker = clean) }
        LiveVoiceSessionManager.notifySettingsChanged(
            getApplication(),
            _uiState.value.mode,
            resolveActiveSessionVoiceModel(_uiState.value)
        )
    }

    fun startLiveVoice() {
        val st = _uiState.value
        val resumeId = if (st.messages.isNotEmpty()) st.currentSessionId else null
        LiveVoiceSessionManager.startSession(
            context = getApplication(),
            mode = st.mode,
            resumeSessionId = resumeId,
            isAcpStreaming = st.isStreaming,
            preferredModel = resolveActiveSessionVoiceModel(st)
        )
    }

    fun focusActiveLiveVoiceSession() {
        val lv = LiveVoiceSessionManager.state.value
        if (!lv.isActive) return
        val primaryId = activeLiveVoicePrimaryId() ?: return
        if (_uiState.value.currentSessionId in activeLiveVoiceSessionIds()) return
        val target = _uiState.value.sessions.firstOrNull { it.sessionId == primaryId }
            ?: SessionSummary(
                sessionId = primaryId,
                title = lv.transcriptLines
                    .firstOrNull { it.role.equals("ROLE_USER", ignoreCase = true) && it.text.isNotBlank() }
                    ?.text
                    ?.let(::cleanLiveVoiceText)
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    ?.take(36)
                    ?.takeIf { it.isNotBlank() }
                    ?: AppI18n.tr("实时语音", "Live voice"),
                cwd = _uiState.value.workspaceCwd.ifBlank { normalizeWorkspacePath(prefs.workspaceCwd.ifBlank { "/sdcard" }) },
                updatedAt = java.time.Instant.now().toString()
            )
        openSession(target)
    }

    fun stopLiveVoice() {
        LiveVoiceSessionManager.stopSession(getApplication())
    }

    fun toggleLiveVoiceMute() {
        LiveVoiceSessionManager.toggleMute()
    }

    fun toggleLiveVoiceSpeaker() {
        LiveVoiceSessionManager.toggleSpeaker()
    }

    fun dismissLiveVoiceError() {
        LiveVoiceSessionManager.dismissError()
    }

    fun testFastControlLatency(
        modelOverride: String,
        useDirectApiOverride: Boolean,
        directApiModelOverride: String,
        onResult: (FastPhoneExecutor.LatencyTestResult) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = FastPhoneExecutor.testLatency(
                context = getApplication(),
                modelOverride = modelOverride,
                useDirectApiOverride = useDirectApiOverride,
                directApiModelOverride = directApiModelOverride
            )
            withContext(Dispatchers.Main) { onResult(res) }
        }
    }

    fun notifyCapsuleAnchorChanged() {
        _uiState.update { it.copy(capsuleAnchorVersion = it.capsuleAnchorVersion + 1) }
    }

    fun setShowContextIndicator(enabled: Boolean) {
        prefs.showContextIndicator = enabled
        _uiState.update { it.copy(showContextIndicator = enabled) }
    }

    fun setAutoExpandThinking(enabled: Boolean) {
        prefs.autoExpandThinking = enabled
        _uiState.update { it.copy(autoExpandThinking = enabled) }
    }

    fun setOverlayConflictMode(mode: OverlayConflictMode) {
        val currentMode = _uiState.value.mode
        prefs.setOverlayConflictMode(currentMode, mode)
        _uiState.update { it.copy(overlayConflictMode = mode) }
    }

    fun setVoiceTriggerMode(mode: VoiceTriggerMode) {
        prefs.voiceTriggerMode = mode
        _uiState.update { it.copy(voiceTriggerMode = mode) }
    }

    fun setLightPalette(palette: ModeColorPalette) {
        prefs.lightPalette = palette
        if (prefs.useDynamicColor && !palette.isDefault) {
            prefs.useDynamicColor = false
        }
        _uiState.update {
            it.copy(
                lightPalette = palette,
                useDynamicColor = prefs.useDynamicColor
            )
        }
    }

    fun setDarkPalette(palette: ModeColorPalette) {
        prefs.darkPalette = palette
        if (prefs.useDynamicColor && !palette.isDefault) {
            prefs.useDynamicColor = false
        }
        _uiState.update {
            it.copy(
                darkPalette = palette,
                useDynamicColor = prefs.useDynamicColor
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setAppLanguage(lang: AppLanguage) {
        prefs.appLanguage = lang
        AppI18n.apply(lang)
        val isEn = AppI18n.resolveIsEnglish(lang)
        _uiState.update { st ->
            val modeLabel = st.mode.label(isEn)
            val localizedStatus = when (st.connectionState) {
                ConnectionState.READY -> if (st.isStreaming) {
                    if (isEn) "$modeLabel · Generating" else "$modeLabel · 生成中"
                } else {
                    if (isEn) "$modeLabel · Ready" else "$modeLabel · 就绪"
                }
                ConnectionState.CONNECTING -> if (isEn) {
                    "Starting local $modeLabel engine..."
                } else {
                    "正在启动 $modeLabel 模式本地引擎..."
                }
                ConnectionState.AUTH_REQUIRED -> if (isEn) "Google sign-in required" else "需要登录 Google 账号"
                ConnectionState.DISCONNECTED -> if (isEn) "Engine stopped" else "引擎已手动停止"
                ConnectionState.ERROR -> if (st.cliUpdate.isKernelMissing) {
                    if (isEn) "CLI kernel download required" else "需先下载 CLI 内核"
                } else {
                    st.statusText
                }
            }
            val localizedTitle = if (st.currentSessionTitle == "新对话" || st.currentSessionTitle == "New chat") {
                if (isEn) "New chat" else "新对话"
            } else {
                st.currentSessionTitle
            }
            st.copy(
                appLanguage = lang,
                slashCommands = AppI18n.localizeSlashCommands(rawSlashCommands, isEn),
                statusText = localizedStatus,
                currentSessionTitle = localizedTitle
            )
        }
    }

    fun setParticleConfig(config: ParticleBackgroundConfig) {
        prefs.particleConfig = config
        _uiState.update { it.copy(particleConfig = config) }
    }

    fun checkAppUpdate(silent: Boolean = false) {
        if (_uiState.value.appUpdate.isChecking || _uiState.value.appUpdate.isDownloading) return
        viewModelScope.launch {
            if (!silent) {
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            isChecking = true,
                            isLoadingReleases = it.appUpdate.releases.isEmpty(),
                            errorMessage = null,
                            statusMessage = AppI18n.tr("正在检查应用版本...", "Checking app updates...")
                        )
                    )
                }
            }
            val res = updater.fetchAppReleases(_uiState.value.proxyUrl)
            res.onSuccess { releases ->
                val curVer = BuildConfig.VERSION_NAME
                val latest = releases.firstOrNull()
                val newer = latest != null && AgyBinaryResolver.compareSemVer(latest.version, curVer) > 0
                _uiState.update { st ->
                    val keepDownloaded = st.appUpdate.downloadedApkPath?.takeIf { path ->
                        latest != null &&
                            path.contains("v${latest.version}.apk") &&
                            java.io.File(path).isFile
                    }
                    st.copy(
                        appUpdate = st.appUpdate.copy(
                            currentVersion = curVer,
                            latestVersion = latest?.version ?: curVer,
                            hasUpdate = newer,
                            latestHtmlUrl = latest?.htmlUrl.orEmpty(),
                            latestApkUrl = latest?.apkUrl,
                            latestApkSha256 = latest?.apkSha256,
                            latestApkSizeBytes = latest?.apkSizeBytes ?: 0L,
                            downloadedApkPath = keepDownloaded,
                            isChecking = false,
                            isLoadingReleases = false,
                            releases = releases,
                            errorMessage = null,
                            statusMessage = when {
                                newer -> AppI18n.tr("发现新版本 v${latest.version}", "Update available: v${latest.version}")
                                !silent -> AppI18n.tr("当前已是最新版本 v$curVer", "You're up to date (v$curVer)")
                                else -> st.appUpdate.statusMessage
                            }
                        )
                    )
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            isChecking = false,
                            isLoadingReleases = false,
                            errorMessage = if (silent) null else AppI18n.tr("检查应用更新失败: ${e.message}", "Failed to check app updates: ${e.message}"),
                            statusMessage = if (silent) it.appUpdate.statusMessage else ""
                        )
                    )
                }
            }
        }
    }

    fun downloadAndInstallAppUpdate() {
        val st = _uiState.value.appUpdate
        if (st.isDownloading) return
        val apkUrl = st.latestApkUrl?.takeIf { it.isNotBlank() } ?: run {
            val fallback = st.latestHtmlUrl.takeIf { it.isNotBlank() } ?: return
            runCatching {
                getApplication<Application>().startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(fallback))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return
        }
        val targetVer = st.latestVersion?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        isDownloading = true,
                        downloadProgress = 0.02f,
                        errorMessage = null,
                        statusMessage = AppI18n.tr("正在准备下载 v$targetVer...", "Preparing download v$targetVer...")
                    )
                )
            }
            val res = updater.downloadAppApk(
                url = apkUrl,
                version = targetVer,
                expectedSha256 = st.latestApkSha256,
                proxyUrl = _uiState.value.proxyUrl
            ) { frac, stage ->
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            downloadProgress = frac,
                            statusMessage = stage
                        )
                    )
                }
            }
            res.onSuccess { file ->
                val defer = hasActiveRunningSessions()
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            isDownloading = false,
                            downloadProgress = 1f,
                            downloadedApkPath = file.absolutePath,
                            pendingInstallAfterIdle = defer,
                            errorMessage = null,
                            statusMessage = if (defer) {
                                AppI18n.tr(
                                    "已下载 v$targetVer，等待当前会话结束后自动安装",
                                    "Downloaded v$targetVer. Will install once active sessions finish."
                                )
                            } else {
                                AppI18n.tr("下载并校验完成", "Download verified")
                            }
                        )
                    )
                }
                if (!defer) {
                    installDownloadedAppUpdate()
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            isDownloading = false,
                            downloadProgress = 0f,
                            errorMessage = AppI18n.tr("下载失败: ${e.message}", "Download failed: ${e.message}"),
                            statusMessage = ""
                        )
                    )
                }
            }
        }
    }

    fun installDownloadedAppUpdate() {
        val app = getApplication<Application>()
        val path = _uiState.value.appUpdate.downloadedApkPath
        val file = path?.let { java.io.File(it) }
        if (file == null || !file.isFile) {
            downloadAndInstallAppUpdate()
            return
        }
        val canInstall = runCatching { app.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        if (!canInstall) {
            _uiState.update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        statusMessage = AppI18n.tr("请先允许「安装未知应用」，返回后再点安装", "Allow \"Install unknown apps\" first, then tap Install."),
                        errorMessage = null
                    )
                )
            }
            DevicePermissionHelper.openPermissionSettings(
                context = app,
                id = DevicePermissionHelper.ID_INSTALL_PACKAGES,
                currentlyGranted = false
            )
            return
        }
        _uiState.update {
            it.copy(appUpdate = it.appUpdate.copy(pendingInstallAfterIdle = false))
        }
        updater.installDownloadedApk(file).onSuccess {
            _uiState.update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        statusMessage = AppI18n.tr("已拉起系统安装器", "System installer launched"),
                        errorMessage = null
                    )
                )
            }
        }.onFailure { e ->
            _uiState.update {
                it.copy(
                    appUpdate = it.appUpdate.copy(
                        errorMessage = AppI18n.tr("拉起安装器失败: ${e.message}", "Failed to open installer: ${e.message}")
                    )
                )
            }
        }
    }

    fun checkCliUpdate(silent: Boolean = false) {
        if (_uiState.value.cliUpdate.isChecking || _uiState.value.cliUpdate.isUpdating) return
        viewModelScope.launch {
            if (!silent) {
                _uiState.update {
                    it.copy(
                        cliUpdate = it.cliUpdate.copy(
                            isChecking = true,
                            errorMessage = null,
                            statusMessage = AppI18n.tr("正在检查官方更新清单...", "Checking official update manifest...")
                        )
                    )
                }
            }
            val proxy = _uiState.value.proxyUrl
            val res = updater.fetchManifest(proxy)
            res.onSuccess { manifest ->
                cachedManifest = manifest
                val curSpec = AgyBinaryResolver.resolve(getApplication())
                val curVer = curSpec.version
                val newer = !curSpec.isAvailable || AgyBinaryResolver.compareSemVer(manifest.version, curVer) > 0
                _uiState.update {
                    it.copy(
                        cliUpdate = it.cliUpdate.copy(
                            currentVersion = curVer,
                            isKernelMissing = !curSpec.isAvailable,
                            latestVersion = manifest.version,
                            hasUpdate = newer,
                            isChecking = false,
                            errorMessage = null,
                            statusMessage = when {
                                !curSpec.isAvailable -> AppI18n.tr("检测到官方内核 v${manifest.version}，请点击下载安装", "Official kernel v${manifest.version} available. Tap to install.")
                                newer -> AppI18n.tr("发现新版本 v${manifest.version}", "Update available: v${manifest.version}")
                                !silent -> AppI18n.tr("当前已是最新版本 v$curVer", "You're up to date (v$curVer)")
                                else -> it.cliUpdate.statusMessage
                            }
                        )
                    )
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        cliUpdate = it.cliUpdate.copy(
                            isChecking = false,
                            errorMessage = if (silent) null else AppI18n.tr("检查更新失败: ${e.message}", "Failed to check updates: ${e.message}"),
                            statusMessage = if (silent) it.cliUpdate.statusMessage else ""
                        )
                    )
                }
            }
        }
    }

    private fun hasActiveRunningSessions(
        st: MainUiState = _uiState.value,
        lv: LiveVoiceState = LiveVoiceSessionManager.state.value
    ): Boolean = shouldDeferUpdateForActiveSessions(
        isStreaming = st.isStreaming,
        runningSessionCount = st.runningSessionIds.size,
        inFlightPromptCount = inFlightPrompts.size,
        isSideQuestionStreaming = st.sideQuestion.isStreaming,
        isLiveVoiceActive = lv.isActive || st.liveVoiceSessionIds.isNotEmpty()
    )

    fun performCliUpdate(forceReinstall: Boolean = false) {
        if (_uiState.value.cliUpdate.isUpdating) return
        viewModelScope.launch {
            val proxy = _uiState.value.proxyUrl
            _uiState.update {
                it.copy(
                    cliUpdate = it.cliUpdate.copy(
                        isUpdating = true,
                        progress = 0.01f,
                        pendingApplyVersion = null,
                        errorMessage = null,
                        statusMessage = AppI18n.tr("正在获取更新清单...", "Fetching update manifest...")
                    )
                )
            }
            val manifest = updater.fetchManifest(proxy).getOrElse { e ->
                cachedManifest ?: run {
                    _uiState.update {
                        it.copy(
                            cliUpdate = it.cliUpdate.copy(
                                isUpdating = false,
                                errorMessage = AppI18n.tr("获取更新清单失败: ${e.message}", "Failed to fetch manifest: ${e.message}"),
                                statusMessage = ""
                            )
                        )
                    }
                    return@launch
                }
            }
            cachedManifest = manifest
            val curSpec = AgyBinaryResolver.resolve(getApplication())
            val curVer = curSpec.version
            if (!forceReinstall && curSpec.isAvailable && AgyBinaryResolver.compareSemVer(manifest.version, curVer) <= 0) {
                _uiState.update {
                    it.copy(
                        cliUpdate = it.cliUpdate.copy(
                            currentVersion = curVer,
                            latestVersion = manifest.version,
                            hasUpdate = false,
                            isUpdating = false,
                            progress = 0f,
                            statusMessage = AppI18n.tr("当前已是最新版本 v$curVer", "You're up to date (v$curVer)")
                        )
                    )
                }
                return@launch
            }

            val installRes = updater.downloadAndInstall(manifest, proxy, stageOnly = true) { frac, stage ->
                _uiState.update {
                    it.copy(
                        cliUpdate = it.cliUpdate.copy(
                            progress = frac,
                            statusMessage = stage
                        )
                    )
                }
            }
            installRes.onSuccess { newVer ->
                if (hasActiveRunningSessions()) {
                    _uiState.update {
                        it.copy(
                            cliUpdate = it.cliUpdate.copy(
                                latestVersion = newVer,
                                hasUpdate = true,
                                isUpdating = false,
                                progress = 1f,
                                pendingApplyVersion = newVer,
                                errorMessage = null,
                                statusMessage = AppI18n.tr(
                                    "已下载 v$newVer，等待当前会话结束后自动更新",
                                    "Downloaded v$newVer. Will apply once active sessions finish."
                                )
                            )
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            cliUpdate = it.cliUpdate.copy(
                                isUpdating = false,
                                progress = 1f,
                                pendingApplyVersion = newVer,
                                errorMessage = null
                            )
                        )
                    }
                    applyPendingCliUpdate(forceNow = false)
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        cliUpdate = it.cliUpdate.copy(
                            isUpdating = false,
                            progress = 0f,
                            errorMessage = e.message ?: AppI18n.tr("更新失败", "Update failed"),
                            statusMessage = ""
                        )
                    )
                }
            }
        }
    }

    fun applyPendingCliUpdate(forceNow: Boolean = false) {
        if (isApplyingPendingCliUpdate) return
        if (!forceNow && hasActiveRunningSessions()) return
        isApplyingPendingCliUpdate = true
        try {
            if (forceNow && hasActiveRunningSessions()) {
                if (LiveVoiceSessionManager.state.value.isActive) {
                    LiveVoiceSessionManager.stopSession(getApplication())
                }
                if (_uiState.value.sideQuestion.isStreaming) {
                    cancelSideQuestion()
                }
                cancelGeneration()
            }
            val promotedVer = AgyBinaryResolver.promoteStagedBinary(getApplication())
                ?: _uiState.value.cliUpdate.pendingApplyVersion
                ?: return
            _uiState.update {
                it.copy(
                    cliUpdate = it.cliUpdate.copy(
                        currentVersion = promotedVer,
                        previousVersion = AgyBinaryResolver.getPreviousVersion(getApplication()),
                        isHotUpdated = true,
                        isKernelMissing = false,
                        latestVersion = promotedVer,
                        hasUpdate = false,
                        isUpdating = false,
                        progress = 1f,
                        pendingApplyVersion = null,
                        errorMessage = null,
                        statusMessage = AppI18n.tr("已安装 v$promotedVer，正在重启本地引擎...", "Installed v$promotedVer. Restarting local engine...")
                    ),
                    statusText = "${it.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("正在应用新内核 v$promotedVer", "Applying kernel v$promotedVer")}"
                )
            }
            _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("CLI 内核已更新至 v$promotedVer", "CLI kernel updated to v$promotedVer")) }
            loadCliUpdateChangelog(force = true)
            connectJob?.cancel()
            connectJob = null
            client.stop()
            connectAndReady()
        } finally {
            isApplyingPendingCliUpdate = false
        }
    }

    fun resetCliToBundled() {
        if (_uiState.value.cliUpdate.isUpdating) return
        val hasPrev = AgyBinaryResolver.getPreviousVersion(getApplication()) != null
        val hasBundled = AgyBinaryResolver.hasBundledBinary(getApplication())
        if (!hasPrev && !hasBundled) {
            _settingsState.update {
                it.copy(
                    feedbackMessage = AppI18n.tr(
                        "当前为轻量包且无历史内核备份，跳过回退",
                        "Lightweight build with no previous kernel backup; rollback skipped."
                    )
                )
            }
            return
        }
        val spec = AgyBinaryResolver.rollbackToPrevious(getApplication())
        val prevAfter = AgyBinaryResolver.getPreviousVersion(getApplication())
        val hasNewer = cachedManifest?.let { AgyBinaryResolver.compareSemVer(it.version, spec.version) > 0 } ?: false
        val msg = if (spec.isHotUpdated) {
            AppI18n.tr("已回退至上一个安装的版本 v${spec.version}", "Rolled back to previous version v${spec.version}")
        } else {
            AppI18n.tr("已回退至内置版本 v${spec.version}", "Rolled back to bundled version v${spec.version}")
        }
        _uiState.update {
            it.copy(
                cliUpdate = it.cliUpdate.copy(
                    currentVersion = spec.version,
                    previousVersion = prevAfter,
                    isHotUpdated = spec.isHotUpdated,
                    hasUpdate = hasNewer,
                    errorMessage = null,
                    statusMessage = msg
                )
            )
        }
        _settingsState.update { it.copy(feedbackMessage = msg) }
        loadCliUpdateChangelog(force = true)
        connectJob?.cancel()
        connectJob = null
        client.stop()
        connectAndReady()
    }

    fun loadCliUpdateChangelog(force: Boolean = false) {
        val spec = AgyBinaryResolver.resolve(getApplication())
        if (!spec.isAvailable) {
            changelogJob?.cancel()
            _uiState.update {
                it.copy(
                    cliUpdate = it.cliUpdate.copy(
                        isLoadingChangelog = false,
                        changelogError = null
                    )
                )
            }
            return
        }
        val curVer = spec.version
        val curState = _uiState.value.cliUpdate
        if (!force && changelogLoadedForVersion == curVer && curState.changelogSections.isNotEmpty()) {
            return
        }
        changelogJob?.cancel()
        changelogJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    cliUpdate = it.cliUpdate.copy(
                        isLoadingChangelog = true,
                        changelogError = null
                    )
                )
            }
            val st = _uiState.value
            val res = cliManager.getChangelog(st.mode, st.proxyUrl, st.apiKey)
            res.onSuccess { raw ->
                val initialSections = parseCliChangelog(raw, maxVersions = 5).map { sec ->
                    val cachedZh = prefs.getCachedZhChangelog(sec.version).orEmpty()
                    val condensedEn = sec.items.map { item ->
                        val (tag, core) = condenseChangelogBullet(item)
                        "$tag: $core"
                    }
                    sec.copy(items = condensedEn, zhItems = cachedZh)
                }
                changelogLoadedForVersion = curVer
                val needTranslate = initialSections.take(2).any { it.zhItems.isEmpty() }
                _uiState.update {
                    it.copy(
                        cliUpdate = it.cliUpdate.copy(
                            changelogSections = initialSections,
                            isLoadingChangelog = needTranslate,
                            changelogError = if (initialSections.isEmpty()) AppI18n.tr("暂未解析到版本变更记录", "No changelog entries found") else null
                        )
                    )
                }
                if (needTranslate) {
                    var updatedList = initialSections
                    val targets = initialSections.take(2).filter { it.zhItems.isEmpty() }
                    for (sec in targets) {
                        val rawParsed = parseCliChangelog(raw, maxVersions = 5)
                            .firstOrNull { it.version == sec.version }
                            ?.items
                            ?.take(10)
                            ?: sec.items.take(10)
                        val zhRes = updater.translateChangelogItemsToZh(rawParsed, st.proxyUrl)
                        val zhBullets = zhRes.getOrNull().orEmpty()
                        if (zhBullets.isNotEmpty()) {
                            prefs.saveCachedZhChangelog(sec.version, zhBullets)
                            updatedList = updatedList.map { cur ->
                                if (cur.version == sec.version) cur.copy(zhItems = zhBullets) else cur
                            }
                            _uiState.update {
                                it.copy(
                                    cliUpdate = it.cliUpdate.copy(
                                        changelogSections = updatedList
                                    )
                                )
                            }
                        }
                    }
                    _uiState.update {
                        it.copy(
                            cliUpdate = it.cliUpdate.copy(isLoadingChangelog = false)
                        )
                    }
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        cliUpdate = it.cliUpdate.copy(
                            isLoadingChangelog = false,
                            changelogError = AppI18n.tr("读取更新日志失败: ${e.message}", "Failed to load changelog: ${e.message}")
                        )
                    )
                }
            }
        }
    }

    fun saveSettings(autoApprove: Boolean, proxyUrl: String, apiKey: String, themeMode: ThemeMode) {
        prefs.autoApprovePermissions = autoApprove
        prefs.proxyUrl = proxyUrl
        prefs.apiKey = apiKey
        prefs.themeMode = themeMode
        _uiState.update {
            it.copy(
                autoApprove = autoApprove,
                proxyUrl = proxyUrl.trim(),
                apiKey = apiKey.trim(),
                themeMode = themeMode
            )
        }
        connectAndReady()
    }

    private fun shutdownForTaskRemoved() {
        stoppedForTaskRemoved = true
        LiveVoiceSessionManager.shutdownStandby(getApplication())
        connectJob?.cancel()
        connectJob = null
        client.stop(releaseWakeLock = true, immediateKill = true)
        LiveTaskStateHolder.clear()
        ++replayGeneration
        backgroundSessions.clear()
        pendingElicitationsBySession.clear()
        pendingPlanApprovalsBySession.clear()
        dismissedPlanApprovalSessionTurns.clear()
        sessionTurnTokens.clear()
        inFlightPrompts.clear()
        activeAssistantId = null
        pendingSteeringQueue.clear()
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTED,
                manuallyStopped = false,
                isStreaming = false,
                runningSessionIds = emptySet(),
                unreadCompletedSessionIds = emptySet(),
                liveVoiceSessionIds = emptySet(),
                isSwitchingMode = false,
                pendingElicitation = null,
                focusText = "",
                currentModeId = "",
                pendingPlanApproval = null,
                bannerMessage = null,
                lastErrorCode = null,
                statusText = AppI18n.tr("唤醒引擎", "Waking engine")
            )
        }
    }

    fun stopEngine() {
        stoppedForTaskRemoved = false
        LiveVoiceSessionManager.shutdownStandby(getApplication())
        connectJob?.cancel()
        connectJob = null
        client.stop()
        LiveTaskStateHolder.clear()
        AgyEngineService.dismissLiveTask(getApplication())
        AgyEngineService.stop(getApplication())
        ++replayGeneration
        backgroundSessions.clear()
        pendingElicitationsBySession.clear()
        pendingPlanApprovalsBySession.clear()
        dismissedPlanApprovalSessionTurns.clear()
        sessionTurnTokens.clear()
        inFlightPrompts.clear()
        activeAssistantId = null
        pendingSteeringQueue.clear()
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTED,
                manuallyStopped = true,
                isStreaming = false,
                runningSessionIds = emptySet(),
                unreadCompletedSessionIds = emptySet(),
                liveVoiceSessionIds = emptySet(),
                isSwitchingMode = false,
                contextUsedTokens = 0L,
                contextMaxTokens = 0L,
                pendingElicitation = null,
                focusText = "",
                currentModeId = "",
                pendingPlanApproval = null,
                statusText = AppI18n.tr("引擎已手动停止", "Engine stopped"),
                currentSessionId = null
            )
        }
    }

    suspend fun measureStorageBreakdown(): StorageBreakdown {
        return StorageCleanupHelper.measure(
            context = getApplication(),
            checkRoot = _uiState.value.mode == ExecutionMode.ROOT
        )
    }

    fun clearSelectedStorage(
        selected: Set<CleanupCategory>,
        onRestartApp: () -> Unit,
        onComplete: (CleanupResult) -> Unit
    ) {
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val checkRoot = _uiState.value.mode == ExecutionMode.ROOT
            val needsStop = selected.any {
                it == CleanupCategory.SESSIONS_AND_LOGS ||
                    it == CleanupCategory.ACCOUNTS_AND_PREFS ||
                    it == CleanupCategory.ROOT_ENV ||
                    it == CleanupCategory.CLI_KERNEL
            }
            if (needsStop) {
                connectJob?.cancel()
                accountQuotaJob?.cancel()
                authFlowJob?.cancel()
                authWatcherJob?.cancel()
                client.stop()
                AgyEngineService.dismissLiveTask(getApplication())
                AgyEngineService.stop(getApplication())
            }
            val result = StorageCleanupHelper.execute(
                context = getApplication(),
                selected = selected,
                checkRoot = checkRoot
            )
            onComplete(result)
            if (result.requiresRestart) {
                onRestartApp()
            } else {
                if (CleanupCategory.SESSIONS_AND_LOGS in selected) {
                    rawSessions = emptyList()
                    _uiState.update {
                        it.copy(
                            sessions = emptyList(),
                            currentSessionId = null,
                            messages = emptyList(),
                            focusText = "",
                            currentModeId = "",
                            pendingPlanApproval = null
                        )
                    }
                }
                val freedStr = StorageCleanupHelper.formatBytes(result.freedBytes)
                _settingsState.update {
                    it.copy(
                        feedbackMessage = AppI18n.tr("已清理，释放 $freedStr", "Cleared $freedStr")
                    )
                }
                if (needsStop) {
                    connectAndReady(force = true)
                }
            }
        }
    }

    private inline fun updateActiveMessages(transform: (List<ChatMessage>) -> List<ChatMessage>) {
        if (replayingHistory) {
            replayBuffer = transform(replayBuffer).toMutableList()
        } else {
            _uiState.update { st -> st.copy(messages = transform(st.messages)) }
        }
    }

    private fun appendReplayedUserText(text: String) {
        updateActiveMessages { msgs ->
            val last = msgs.lastOrNull()
            if (last is ChatMessage.UserMessage) {
                msgs.dropLast(1) + last.copy(text = last.text + text)
            } else {
                activeAssistantId = null
                msgs + ChatMessage.UserMessage(UUID.randomUUID().toString(), text, timestamp = 0L)
            }
        }
    }

    suspend fun resolvePreviewFile(path: String, isVideo: Boolean): Result<java.io.File> {
        val maxBytes = if (isVideo) 120L * 1024L * 1024L else 20L * 1024L * 1024L
        return cliManager.stageFileForPreview(_uiState.value.mode, path, maxBytes)
    }

    private fun appendReplayedUserImage(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        updateActiveMessages { msgs ->
            val last = msgs.lastOrNull()
            if (last is ChatMessage.UserMessage) {
                val baseFlags = if (last.imageFromGallery.size == last.imagePreviews.size) {
                    last.imageFromGallery
                } else {
                    List(last.imagePreviews.size) { true }
                }
                msgs.dropLast(1) + last.copy(
                    imagePreviews = last.imagePreviews + bytes,
                    imageFromGallery = baseFlags + true
                )
            } else {
                activeAssistantId = null
                msgs + ChatMessage.UserMessage(
                    id = UUID.randomUUID().toString(),
                    text = "",
                    imagePreviews = listOf(bytes),
                    imageFromGallery = listOf(true),
                    timestamp = 0L
                )
            }
        }
    }

    private fun appendReplayedUserVideo(uri: String, mimeType: String) {
        val clean = uri.removePrefix("file://").trim()
        if (clean.isEmpty()) return
        val item = VideoAttachmentPreview(
            uri = clean,
            mimeType = mimeType.ifBlank { "video/mp4" },
            displayName = clean.substringAfterLast('/').ifBlank { "video.mp4" },
            requiresRootCopy = _uiState.value.mode == ExecutionMode.ROOT && !java.io.File(clean).canRead(),
            fromGallery = true
        )
        updateActiveMessages { msgs ->
            val last = msgs.lastOrNull()
            if (last is ChatMessage.UserMessage) {
                msgs.dropLast(1) + last.copy(videoPreviews = last.videoPreviews + item)
            } else {
                activeAssistantId = null
                msgs + ChatMessage.UserMessage(
                    id = UUID.randomUUID().toString(),
                    text = "",
                    videoPreviews = listOf(item),
                    timestamp = 0L
                )
            }
        }
    }

    private fun appendReplayedUserAudio(bytes: ByteArray, mimeType: String) {
        if (bytes.isEmpty()) return
        val ext = when {
            mimeType.contains("mp4") || mimeType.contains("m4a") -> "m4a"
            mimeType.contains("aac") -> "aac"
            mimeType.contains("ogg") -> "ogg"
            mimeType.contains("mp3") || mimeType.contains("mpeg") -> "mp3"
            else -> "wav"
        }
        val dir = java.io.File(getApplication<Application>().cacheDir, "audio_replay").apply { mkdirs() }
        val file = java.io.File(dir, "replay_${System.nanoTime()}.$ext")
        runCatching { file.writeBytes(bytes) }
        val wavDurationMs = if (ext == "wav" && bytes.size > 44) {
            val isRiff = bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
            val byteRate = if (isRiff) {
                java.nio.ByteBuffer.wrap(bytes, 28, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            } else 0L
            val effRate = if (byteRate > 0L) byteRate else 32_000L
            ((bytes.size - 44).toLong() * 1000L / effRate).coerceAtLeast(1000L)
        } else 0L
        val item = AudioAttachmentPreview(
            localPath = if (file.isFile) file.absolutePath else "",
            mimeType = mimeType.ifBlank { "audio/wav" },
            durationMs = wavDurationMs
        )
        updateActiveMessages { msgs ->
            val last = msgs.lastOrNull()
            if (last is ChatMessage.UserMessage) {
                msgs.dropLast(1) + last.copy(audioPreviews = last.audioPreviews + item)
            } else {
                activeAssistantId = null
                msgs + ChatMessage.UserMessage(
                    id = UUID.randomUUID().toString(),
                    text = "",
                    audioPreviews = listOf(item),
                    timestamp = 0L
                )
            }
        }
    }

    private fun appendReplayedUserAudioPlaceholder(uri: String, mimeType: String) {
        val clean = uri.removePrefix("file://").trim()
        if (clean.isEmpty()) return
        val item = AudioAttachmentPreview(
            localPath = clean,
            mimeType = mimeType.ifBlank { "audio/wav" },
            durationMs = 0L
        )
        updateActiveMessages { msgs ->
            val last = msgs.lastOrNull()
            if (last is ChatMessage.UserMessage) {
                msgs.dropLast(1) + last.copy(audioPreviews = last.audioPreviews + item)
            } else {
                activeAssistantId = null
                msgs + ChatMessage.UserMessage(
                    id = UUID.randomUUID().toString(),
                    text = "",
                    audioPreviews = listOf(item),
                    timestamp = 0L
                )
            }
        }
    }

    private fun isTerminalToolStatus(status: String): Boolean {
        val s = status.trim().lowercase()
        return s.isNotEmpty() && s != "pending" && s != "in_progress" && s != "running"
    }

    private fun closeOpenThoughts(blocks: List<AssistantBlock>, nowMs: Long): List<AssistantBlock> {
        var changed = false
        val out = blocks.map { b ->
            if (b is AssistantBlock.ThoughtBlock && b.startedAtMs > 0L && b.durationMs == 0L) {
                changed = true
                b.copy(durationMs = (nowMs - b.startedAtMs).coerceAtLeast(1000L))
            } else b
        }
        return if (changed) out else blocks
    }

    private fun closeOpenActivities(blocks: List<AssistantBlock>, nowMs: Long): List<AssistantBlock> {
        var changed = false
        val out = blocks.map { b ->
            when {
                b is AssistantBlock.ThoughtBlock && b.startedAtMs > 0L && b.durationMs == 0L -> {
                    changed = true
                    b.copy(durationMs = (nowMs - b.startedAtMs).coerceAtLeast(1000L))
                }
                b is AssistantBlock.ToolCallBlock && b.startedAtMs > 0L && b.durationMs == 0L -> {
                    changed = true
                    b.copy(durationMs = (nowMs - b.startedAtMs).coerceAtLeast(1L))
                }
                else -> b
            }
        }
        return if (changed) out else blocks
    }

    private fun ensureActiveAssistantMessageFor(
        list: List<ChatMessage>,
        currentAid: String?,
        replaying: Boolean,
        now: Long
    ): Triple<List<ChatMessage>, ChatMessage.AssistantMessage, String> {
        val existing = list.lastOrNull()
        if (existing is ChatMessage.AssistantMessage && existing.id == currentAid) {
            return Triple(list, existing, existing.id)
        }
        val newId = UUID.randomUUID().toString()
        val fresh = ChatMessage.AssistantMessage(
            id = newId,
            blocks = emptyList(),
            isStreaming = !replaying,
            startedAtMs = if (replaying) 0L else now,
            timestamp = if (replaying) 0L else now
        )
        return Triple(list + fresh, fresh, newId)
    }

    private fun appendAssistantTextTo(
        msgs: List<ChatMessage>,
        currentAid: String?,
        chunk: String,
        replaying: Boolean,
        now: Long
    ): Pair<List<ChatMessage>, String> {
        val (base, target, nextAid) = ensureActiveAssistantMessageFor(msgs, currentAid, replaying, now)
        val blocks = (if (!replaying) closeOpenActivities(target.blocks, now) else target.blocks).toMutableList()
        val last = blocks.lastOrNull()
        if (last is AssistantBlock.TextBlock) {
            blocks[blocks.lastIndex] = last.copy(text = last.text + chunk)
        } else {
            blocks.add(AssistantBlock.TextBlock(chunk))
        }
        return (base.dropLast(1) + target.copy(blocks = blocks)) to nextAid
    }

    private fun appendAssistantThoughtTo(
        msgs: List<ChatMessage>,
        currentAid: String?,
        chunk: String,
        replaying: Boolean,
        now: Long
    ): Pair<List<ChatMessage>, String> {
        val (base, target, nextAid) = ensureActiveAssistantMessageFor(msgs, currentAid, replaying, now)
        val blocks = target.blocks.toMutableList()
        val last = blocks.lastOrNull()
        if (last is AssistantBlock.ThoughtBlock) {
            blocks[blocks.lastIndex] = last.copy(text = last.text + chunk)
        } else {
            blocks.add(
                AssistantBlock.ThoughtBlock(
                    text = chunk,
                    startedAtMs = if (replaying) 0L else now
                )
            )
        }
        return (base.dropLast(1) + target.copy(blocks = blocks)) to nextAid
    }

    private fun upsertToolCallIn(
        msgs: List<ChatMessage>,
        currentAid: String?,
        tc: AssistantBlock.ToolCallBlock,
        replaying: Boolean,
        now: Long
    ): Pair<List<ChatMessage>, String> {
        val (base, target, nextAid) = ensureActiveAssistantMessageFor(msgs, currentAid, replaying, now)
        val blocks = (if (!replaying) closeOpenThoughts(target.blocks, now) else target.blocks).toMutableList()
        val idx = blocks.indexOfLast { it is AssistantBlock.ToolCallBlock && it.toolCallId == tc.toolCallId }
        if (idx >= 0) {
            val prev = blocks[idx] as AssistantBlock.ToolCallBlock
            val newStatus = tc.status.ifEmpty { prev.status }
            val newStart = if (prev.startedAtMs > 0L) prev.startedAtMs else if (!replaying) now else 0L
            val newDur = when {
                prev.durationMs > 0L -> prev.durationMs
                !replaying && newStart > 0L && isTerminalToolStatus(newStatus) -> (now - newStart).coerceAtLeast(1L)
                else -> 0L
            }
            blocks[idx] = prev.copy(
                title = tc.title.ifEmpty { prev.title },
                kind = tc.kind.ifEmpty { prev.kind },
                status = newStatus,
                input = tc.input.ifEmpty { prev.input },
                output = tc.output.ifEmpty { prev.output },
                diffPath = tc.diffPath.ifEmpty { prev.diffPath },
                diffOld = tc.diffOld.ifEmpty { prev.diffOld },
                diffNew = tc.diffNew.ifEmpty { prev.diffNew },
                locationPath = tc.locationPath.ifEmpty { prev.locationPath },
                locationLine = if (tc.locationLine > 0) tc.locationLine else prev.locationLine,
                startedAtMs = newStart,
                durationMs = newDur
            )
        } else {
            val stamped = if (!replaying) {
                tc.copy(
                    startedAtMs = now,
                    durationMs = if (isTerminalToolStatus(tc.status)) 1L else 0L
                )
            } else tc
            blocks.add(stamped)
        }
        return (base.dropLast(1) + target.copy(blocks = blocks)) to nextAid
    }

    private fun upsertPlanIn(
        msgs: List<ChatMessage>,
        currentAid: String?,
        items: List<PlanItem>,
        replaying: Boolean,
        now: Long
    ): Pair<List<ChatMessage>, String> {
        val (base, target, nextAid) = ensureActiveAssistantMessageFor(msgs, currentAid, replaying, now)
        val closedBase = if (!replaying) closeOpenThoughts(target.blocks, now) else target.blocks
        val blocks = upsertPlanBlockInBlocks(closedBase, items)
        return (base.dropLast(1) + target.copy(blocks = blocks)) to nextAid
    }

    private fun appendAssistantText(chunk: String) {
        val now = System.currentTimeMillis()
        updateActiveMessages { msgs ->
            val (nextMsgs, nextAid) = appendAssistantTextTo(msgs, activeAssistantId, chunk, replayingHistory, now)
            activeAssistantId = nextAid
            nextMsgs
        }
    }

    private fun appendAssistantThought(chunk: String) {
        val now = System.currentTimeMillis()
        updateActiveMessages { msgs ->
            val (nextMsgs, nextAid) = appendAssistantThoughtTo(msgs, activeAssistantId, chunk, replayingHistory, now)
            activeAssistantId = nextAid
            nextMsgs
        }
    }

    private fun upsertToolCall(tc: AssistantBlock.ToolCallBlock) {
        val now = System.currentTimeMillis()
        updateActiveMessages { msgs ->
            val (nextMsgs, nextAid) = upsertToolCallIn(msgs, activeAssistantId, tc, replayingHistory, now)
            activeAssistantId = nextAid
            nextMsgs
        }
    }

    private fun upsertPlan(items: List<PlanItem>) {
        val now = System.currentTimeMillis()
        updateActiveMessages { msgs ->
            val (nextMsgs, nextAid) = upsertPlanIn(msgs, activeAssistantId, items, replayingHistory, now)
            activeAssistantId = nextAid
            nextMsgs
        }
    }

    override fun onCleared() {
        super.onCleared()
        FastPhoneExecutor.activeAcpClient = null
        AppSelfBridge.handler = null
        PhoneControlServer.onLocalOnboardingUrl = null
        PhoneControlServer.onExternalAuthUrl = null
        client.stop()
    }

    private fun registerSelfBridge() {
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        fun parseBoolLocal(raw: String): Boolean? = when (raw.trim().lowercase()) {
            "1", "true", "yes", "on" -> true
            "0", "false", "no", "off" -> false
            else -> null
        }
        fun okJson(block: org.json.JSONObject.() -> Unit = {}): Pair<Int, org.json.JSONObject> =
            200 to org.json.JSONObject().apply {
                put("ok", true)
                block()
            }
        fun errJson(code: Int, msg: String): Pair<Int, org.json.JSONObject> =
            code to org.json.JSONObject().apply {
                put("ok", false)
                put("error", msg)
            }
        AppSelfBridge.handler = object : AppSelfBridge.Handler {
            override fun snapshotJson(): org.json.JSONObject {
                val st = _uiState.value
                val flavor = if (BuildConfig.INCLUDES_BUNDLED_CLI) "full" else "lite"
                val ov = LiveTaskStateHolder.overlayVisibility.value
                val modelOpt = st.configOptions.firstOrNull {
                    it.category == "model" || it.id.contains("model", ignoreCase = true)
                }
                val effortOpt = st.configOptions.firstOrNull {
                    it.category == "thought_level" || it.id.contains("effort", ignoreCase = true) || it.id.contains("reasoning", ignoreCase = true)
                }
                return org.json.JSONObject().apply {
                    put("appVersion", BuildConfig.VERSION_NAME)
                    put("appCode", BuildConfig.VERSION_CODE)
                    put("flavor", flavor)
                    put("kernelVersion", st.engineVersion.ifBlank { st.cliUpdate.currentVersion })
                    put("mode", st.mode.name.lowercase())
                    put("connectionState", st.connectionState.name.lowercase())
                    put("isStreaming", st.isStreaming)
                    put("activeSessionId", st.currentSessionId ?: "")
                    put("activeSessionTitle", st.currentSessionTitle)
                    put("sessionsCount", st.sessions.size)
                    put("activeModel", modelOpt?.currentValue ?: "")
                    put("availableModels", org.json.JSONArray(modelOpt?.choices?.map { it.value }.orEmpty()))
                    put("activeEffort", effortOpt?.currentValue ?: "")
                    put("availableEfforts", org.json.JSONArray(effortOpt?.choices?.map { it.value }.orEmpty()))
                    put("accessibilityEnabled", AgyAccessibilityService.instance != null)
                    put("overlayVisible", ov.visible)
                    put("settings", AppSelfBridge.buildPrefsJson(prefs, st.mode))
                    put("apiKeys", AppSelfBridge.buildMaskedApiKeysJson(prefs))
                    put("accountsCount", st.savedAccounts.size)
                    put("activeAccountId", st.activeAccountId)
                    put("hasCrashReport", st.hasPendingCrash)
                }
            }

            override fun doctorMetricsJson(): org.json.JSONObject {
                val st = _uiState.value
                return org.json.JSONObject().apply {
                    put("engineAlive", client.isProcessAlive)
                    put("connectionState", st.connectionState.name.lowercase())
                    put("lastConnectMs", lastConnectDurationMs)
                    put("recentErrorCount", recentErrorCount)
                }
            }

            override fun sessionTitleForId(id: String): String {
                return _uiState.value.sessions.firstOrNull { it.sessionId == id }?.title
                    ?: prefs.sessionCustomTitles[id].orEmpty()
            }

            override fun currentSettingValue(key: String): String? {
                val st = _uiState.value
                return when (key) {
                    "theme" -> prefs.themeMode.name.lowercase()
                    "language" -> prefs.appLanguage.code
                    "workspace" -> prefs.workspaceCwd
                    "add_dirs" -> prefs.additionalDirectories.joinToString("\n")
                    "auto_approve" -> prefs.autoApprovePermissions.toString()
                    "sandbox" -> prefs.enableTerminalSandbox.toString()
                    "proxy" -> prefs.proxyUrl
                    "default_agent" -> prefs.defaultAgent
                    "gcp_project" -> prefs.gcpProject
                    "gcp_location" -> prefs.gcpLocation
                    "dynamic_color" -> prefs.useDynamicColor.toString()
                    "super_island" -> prefs.alwaysShowSuperIsland.toString()
                    "floating_capsule" -> prefs.alwaysShowFloatingCapsule.toString()
                    "fast_control_direct_api" -> prefs.fastControlUseDirectApi.toString()
                    "fast_control_model" -> prefs.fastControlModel
                    "fast_control_direct_api_model" -> prefs.fastControlDirectApiModel
                    "context_indicator" -> prefs.showContextIndicator.toString()
                    "auto_expand_thinking" -> prefs.autoExpandThinking.toString()
                    "auto_keep_accessibility" -> prefs.autoKeepAccessibility.toString()
                    "overlay_conflict" -> "${st.mode.name.lowercase()}:${prefs.getOverlayConflictMode(st.mode).name.lowercase()}"
                    "voice_trigger" -> prefs.voiceTriggerMode.name.lowercase()
                    "group_sessions" -> prefs.groupSessionsByWorkspace.toString()
                    "particle" -> {
                        val pc = prefs.particleConfig
                        org.json.JSONObject().apply {
                            put("scope", pc.scope.name.lowercase())
                            put("presetId", pc.presetId)
                            put("chatAlpha", pc.chatAlpha.toDouble())
                            put("showInOverlay", pc.showInOverlay)
                        }.toString()
                    }
                    "palette" -> {
                        val isDarkTarget = st.themeMode != ThemeMode.LIGHT
                        val p = if (isDarkTarget) prefs.darkPalette else prefs.lightPalette
                        "${if (isDarkTarget) "dark" else "light"}:${p.presetId}"
                    }
                    else -> null
                }
            }

            override fun setSetting(key: String, value: String, confirm: Boolean): Pair<Int, org.json.JSONObject> {
                val st = _uiState.value
                return when (key) {
                    "theme" -> {
                        val m = ThemeMode.entries.firstOrNull { it.name.equals(value.trim(), true) }
                            ?: return errJson(400, "theme must be dark|light|system")
                        mainHandler.post { setThemeMode(m) }
                        okJson { put("key", key); put("value", m.name.lowercase()) }
                    }
                    "language" -> {
                        val l = AppLanguage.fromCode(value.trim().lowercase())
                        mainHandler.post { setAppLanguage(l) }
                        okJson { put("key", key); put("value", l.code) }
                    }
                    "workspace" -> {
                        val cwd = value.trim()
                        if (cwd.isEmpty()) return errJson(400, "workspace path cannot be empty")
                        mainHandler.post { updateWorkspaceAndDirs(cwd, st.additionalDirs) }
                        okJson { put("key", key); put("value", cwd) }
                    }
                    "add_dirs" -> {
                        val dirs = value.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                        mainHandler.post { updateWorkspaceAndDirs(st.workspaceCwd, dirs) }
                        okJson { put("key", key); put("value", org.json.JSONArray(dirs)) }
                    }
                    "auto_approve" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        prefs.autoApprovePermissions = b
                        _uiState.update { it.copy(autoApprove = b) }
                        okJson { put("key", key); put("value", b); put("restartRequired", true) }
                    }
                    "sandbox" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        prefs.enableTerminalSandbox = b
                        okJson { put("key", key); put("value", b); put("restartRequired", true) }
                    }
                    "proxy" -> {
                        val p = value.trim()
                        prefs.proxyUrl = p
                        _uiState.update { it.copy(proxyUrl = p) }
                        okJson { put("key", key); put("value", p); put("restartRequired", true) }
                    }
                    "default_agent" -> {
                        val a = value.trim()
                        prefs.defaultAgent = a
                        _settingsState.update { it.copy(defaultAgent = a) }
                        okJson { put("key", key); put("value", a); put("restartRequired", true) }
                    }
                    "gcp_project" -> {
                        val g = value.trim()
                        prefs.gcpProject = g
                        _uiState.update { it.copy(gcpProject = g) }
                        okJson { put("key", key); put("value", g); put("restartRequired", true) }
                    }
                    "gcp_location" -> {
                        val g = value.trim().ifEmpty { "global" }
                        prefs.gcpLocation = g
                        _uiState.update { it.copy(gcpLocation = g) }
                        okJson { put("key", key); put("value", g); put("restartRequired", true) }
                    }
                    "dynamic_color" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        mainHandler.post { setUseDynamicColor(b) }
                        okJson { put("key", key); put("value", b) }
                    }
                    "super_island" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        mainHandler.post { setAlwaysShowSuperIsland(b) }
                        okJson { put("key", key); put("value", b) }
                    }
                    "floating_capsule" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        mainHandler.post { setAlwaysShowFloatingCapsule(b) }
                        okJson { put("key", key); put("value", b) }
                    }
                    "fast_control_direct_api" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        mainHandler.post { setFastControlUseDirectApi(b) }
                        okJson { put("key", key); put("value", b) }
                    }
                    "fast_control_model" -> {
                        val clean = value.trim()
                        mainHandler.post { setFastControlModel(clean) }
                        okJson { put("key", key); put("value", clean) }
                    }
                    "fast_control_direct_api_model" -> {
                        val clean = value.trim()
                        mainHandler.post { setFastControlDirectApiModel(clean) }
                        okJson { put("key", key); put("value", clean) }
                    }
                    "context_indicator" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        mainHandler.post { setShowContextIndicator(b) }
                        okJson { put("key", key); put("value", b) }
                    }
                    "auto_expand_thinking" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        mainHandler.post { setAutoExpandThinking(b) }
                        okJson { put("key", key); put("value", b) }
                    }
                    "auto_keep_accessibility" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        prefs.autoKeepAccessibility = b
                        okJson { put("key", key); put("value", b) }
                    }
                    "overlay_conflict" -> {
                        okJson {
                            put("key", key)
                            put("value", "passthrough")
                            put("note", "Overlay always uses transparent passthrough in both Standard and Root modes.")
                        }
                    }
                    "voice_trigger" -> {
                        val vm = VoiceTriggerMode.entries.firstOrNull { it.name.equals(value.trim(), true) }
                            ?: return errJson(400, "voice_trigger must be hold_to_talk|tap_to_toggle")
                        mainHandler.post { setVoiceTriggerMode(vm) }
                        okJson { put("key", key); put("value", vm.name.lowercase()) }
                    }
                    "group_sessions" -> {
                        val b = parseBoolLocal(value) ?: return errJson(400, "Expected true|false")
                        prefs.groupSessionsByWorkspace = b
                        _uiState.update { it.copy(groupSessionsByWorkspace = b) }
                        okJson { put("key", key); put("value", b) }
                    }
                    "particle" -> {
                        val next = AppSelfBridge.applyParticlePatch(prefs.particleConfig, value)
                        mainHandler.post { setParticleConfig(next) }
                        okJson { put("key", key); put("scope", next.scope.name.lowercase()); put("presetId", next.presetId) }
                    }
                    "palette" -> {
                        val raw = value.trim()
                        val isDarkTarget = when {
                            raw.startsWith("light:", true) -> false
                            raw.startsWith("dark:", true) -> true
                            raw.startsWith("{") -> runCatching { org.json.JSONObject(raw).optString("mode") }.getOrDefault("").equals("dark", true)
                            else -> st.themeMode != ThemeMode.LIGHT
                        }
                        val payload = if (raw.startsWith("light:", true) || raw.startsWith("dark:", true)) {
                            raw.substringAfter(':')
                        } else raw
                        val curPal = if (isDarkTarget) prefs.darkPalette else prefs.lightPalette
                        val nextPal = AppSelfBridge.parsePalettePatch(curPal, payload)
                        mainHandler.post {
                            if (isDarkTarget) setDarkPalette(nextPal) else setLightPalette(nextPal)
                        }
                        okJson { put("key", key); put("mode", if (isDarkTarget) "dark" else "light"); put("presetId", nextPal.presetId) }
                    }
                    "model" -> {
                        val opt = st.configOptions.firstOrNull {
                            it.category == "model" || it.id.contains("model", ignoreCase = true)
                        } ?: return errJson(400, "No active model config option available")
                        val target = value.trim()
                        if (target.isEmpty()) return errJson(400, "Missing model value")
                        mainHandler.post { setConfigOption(opt.id, target) }
                        okJson { put("key", key); put("optionId", opt.id); put("value", target) }
                    }
                    "effort" -> {
                        val opt = st.configOptions.firstOrNull {
                            it.category == "thought_level" || it.id.contains("effort", ignoreCase = true) || it.id.contains("reasoning", ignoreCase = true)
                        } ?: return errJson(400, "No active effort config option available")
                        val target = value.trim().lowercase()
                        mainHandler.post { setConfigOption(opt.id, target) }
                        okJson { put("key", key); put("optionId", opt.id); put("value", target) }
                    }
                    "api_key_add" -> {
                        val obj = runCatching { org.json.JSONObject(value) }.getOrNull()
                            ?: return errJson(400, "api_key_add expects JSON {\"name\":\"...\",\"key\":\"...\",\"select\":true}")
                        val name = obj.optString("name", "").trim()
                        val rawKey = obj.optString("key", "").trim()
                        val select = obj.optBoolean("select", false)
                        if (rawKey.isEmpty()) return errJson(400, "Missing key field")
                        mainHandler.post {
                            addSavedApiKey(name, rawKey)
                            if (select) {
                                prefs.apiKey = rawKey
                                _uiState.update { it.copy(apiKey = rawKey) }
                            }
                        }
                        okJson {
                            put("key", key)
                            put("name", name)
                            put("masked", AppSelfBridge.maskSecret(rawKey))
                            put("selected", select)
                            if (select) put("restartRequired", true)
                        }
                    }
                    "api_key_select" -> {
                        val id = value.trim()
                        if (id.equals("clear", true) || id.isEmpty()) {
                            prefs.apiKey = ""
                            _uiState.update { it.copy(apiKey = "") }
                            return okJson { put("key", key); put("cleared", true); put("restartRequired", true) }
                        }
                        val found = prefs.savedApiKeys.firstOrNull { it.id == id || it.name == id }
                            ?: return errJson(404, "Saved API key not found: $id")
                        prefs.apiKey = found.key
                        _uiState.update { it.copy(apiKey = found.key) }
                        okJson {
                            put("key", key)
                            put("id", found.id)
                            put("name", found.name)
                            put("masked", AppSelfBridge.maskSecret(found.key))
                            put("restartRequired", true)
                        }
                    }
                    "api_key_delete" -> {
                        if (!confirm) return errJson(400, "CONFIRM_REQUIRED: api_key_delete requires confirm=true.")
                        val id = value.trim()
                        val found = prefs.savedApiKeys.firstOrNull { it.id == id }
                            ?: return errJson(404, "Saved API key not found: $id")
                        mainHandler.post { deleteSavedApiKey(found.id) }
                        okJson { put("key", key); put("deletedId", found.id); put("name", found.name) }
                    }
                    else -> errJson(400, "Unknown setting key: $key")
                }
            }

            override fun listAccountsJson(): org.json.JSONObject {
                val st = _uiState.value
                val arr = org.json.JSONArray()
                st.savedAccounts.forEach { a ->
                    arr.put(org.json.JSONObject().apply {
                        put("id", a.id)
                        put("displayName", a.displayName)
                        put("email", a.email)
                        put("tierName", a.tierName)
                        put("active", a.id == st.activeAccountId)
                        put("lastUsedMs", a.lastUsedMs)
                    })
                }
                return org.json.JSONObject().apply {
                    put("activeAccountId", st.activeAccountId)
                    put("accounts", arr)
                }
            }

            override fun accountAction(sub: String, id: String, confirm: Boolean): Pair<Int, org.json.JSONObject> {
                return when (sub) {
                    "switch" -> {
                        val found = prefs.savedAccounts.firstOrNull { it.id == id || it.email.equals(id, true) }
                            ?: return errJson(404, "Saved account not found: $id")
                        mainHandler.post { switchToSavedAccount(found.id) }
                        okJson { put("switchedTo", found.id); put("email", found.email) }
                    }
                    "delete" -> {
                        val found = prefs.savedAccounts.firstOrNull { it.id == id || it.email.equals(id, true) }
                            ?: return errJson(404, "Saved account not found: $id")
                        mainHandler.post { deleteSavedAccount(found.id) }
                        okJson { put("deleted", found.id); put("email", found.email) }
                    }
                    "logout" -> {
                        mainHandler.post { logoutAccount() }
                        okJson { put("loggedOut", true) }
                    }
                    else -> errJson(400, "Unknown account sub-action: $sub")
                }
            }

            override fun listSessionsJson(): org.json.JSONObject {
                val st = _uiState.value
                val arr = org.json.JSONArray()
                st.sessions.take(50).forEach { s ->
                    arr.put(org.json.JSONObject().apply {
                        put("sessionId", s.sessionId)
                        put("title", s.title)
                        put("cwd", s.cwd)
                        put("pinned", s.isPinned)
                        put("isCurrent", s.sessionId == st.currentSessionId)
                        put("updatedAt", s.updatedAt ?: "")
                    })
                }
                return org.json.JSONObject().apply {
                    put("total", st.sessions.size)
                    put("sessions", arr)
                }
            }

            override fun sessionAction(
                sub: String,
                id: String,
                title: String,
                pinned: Boolean?,
                confirm: Boolean
            ): Pair<Int, org.json.JSONObject> {
                if (id.isEmpty()) return errJson(400, "Missing session id")
                return when (sub) {
                    "pin" -> {
                        val curPinned = id in prefs.pinnedSessionIds
                        val want = pinned ?: !curPinned
                        mainHandler.post {
                            if (want != (id in prefs.pinnedSessionIds)) {
                                togglePinSession(id)
                            }
                        }
                        okJson { put("sessionId", id); put("pinned", want) }
                    }
                    "rename" -> {
                        mainHandler.post { renameSession(id, title) }
                        okJson { put("sessionId", id); put("title", title.trim()) }
                    }
                    "delete" -> {
                        mainHandler.post { deleteSession(id) }
                        okJson { put("deletedSessionId", id) }
                    }
                    else -> errJson(400, "Unknown session sub-action: $sub")
                }
            }

            override fun cleanStorage(selected: Set<CleanupCategory>, onResult: (CleanupResult) -> Unit) {
                clearSelectedStorage(
                    selected = selected,
                    onRestartApp = {},
                    onComplete = onResult
                )
            }

            override fun engineAction(sub: String, targetMode: ExecutionMode?) {
                when (sub) {
                    "restart" -> connectAndReady(force = true)
                    "connect" -> connectAndReady()
                    "stop" -> stopEngine()
                    "mode" -> if (targetMode != null) switchMode(targetMode)
                }
            }

            override fun logsJson(tail: Int): org.json.JSONObject {
                val redactedLogs = client.logs.value.takeLast(tail).map { DiagnosticsHelper.redact(it) }
                return org.json.JSONObject().apply {
                    put("lastCrash", DiagnosticsHelper.redact(DiagnosticsHelper.readPendingCrash(getApplication())))
                    put("runtimeLogs", org.json.JSONArray(redactedLogs))
                }
            }
        }
    }
}
