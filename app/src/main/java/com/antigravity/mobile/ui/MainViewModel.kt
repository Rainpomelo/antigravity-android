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

private val DEFAULT_SLASH_COMMANDS = listOf(
    SlashCommand("clear", ""),
    SlashCommand("compact", ""),
    SlashCommand("diff", ""),
    SlashCommand("usage", ""),
    SlashCommand("context", ""),
    SlashCommand("credits", ""),
    SlashCommand("model", "")
)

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
    val configOptions: List<ConfigOption> = emptyList(),
    val slashCommands: List<SlashCommand> = AppI18n.localizeSlashCommands(DEFAULT_SLASH_COMMANDS),
    val attachedImages: List<AttachedImage> = emptyList(),
    val attachedFiles: List<AttachedFile> = emptyList(),
    val pendingPermission: PermissionRequest? = null,
    val pendingElicitation: ElicitationRequest? = null,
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
    private val initialSpec = AgyBinaryResolver.resolve(application)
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

    val logs: StateFlow<List<String>> = client.logs

    private var activeAssistantId: String? = null
    private var replayingHistory = false
    private var replayBuffer: MutableList<ChatMessage> = mutableListOf()
    private var openSessionJob: Job? = null
    private var replayGeneration: Long = 0L
    private val sessionTurnTokens = mutableMapOf<String, Long>()
    private val inFlightPrompts = mutableMapOf<String, Int>()
    private val backgroundSessions = mutableMapOf<String, BackgroundSession>()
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
        val turnHadToolCall: Boolean
    )

    private fun nextTurnToken(sessionId: String): Long {
        val next = (sessionTurnTokens[sessionId] ?: 0L) + 1L
        sessionTurnTokens[sessionId] = next
        return next
    }

    private fun detachCurrentSessionIfStreaming() {
        val st = _uiState.value
        val sid = st.currentSessionId ?: return
        if (!st.isStreaming) return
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
            turnHadToolCall = turnHadToolCall
        )
        _uiState.update { st ->
            st.copy(
                runningSessionIds = st.runningSessionIds + sid,
                unreadCompletedSessionIds = st.unreadCompletedSessionIds - sid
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
        _uiState.update { st ->
            st.copy(
                currentSessionId = bg.sessionId,
                currentSessionTitle = bg.title,
                workspaceCwd = bg.cwd.ifEmpty { st.workspaceCwd },
                messages = bg.messages,
                configOptions = bg.configOptions.ifEmpty { st.configOptions },
                isLoadingSession = false,
                isStreaming = true,
                runningSessionIds = st.runningSessionIds - bg.sessionId,
                unreadCompletedSessionIds = st.unreadCompletedSessionIds - bg.sessionId,
                bannerMessage = null,
                contextUsedTokens = bg.contextUsedTokens,
                contextMaxTokens = bg.contextMaxTokens,
                usageStats = bg.usageStats,
                pendingElicitation = null,
                sessionLoadedVersion = st.sessionLoadedVersion + 1,
                statusText = "${st.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("生成中", "Generating")}"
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
                    hasAnyRunningTask = st.isStreaming || st.runningSessionIds.isNotEmpty()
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
                    is AcpEvent.CommandsUpdated -> {
                        if (ev.sessionId == _uiState.value.currentSessionId) {
                            rawSlashCommands = (ev.commands + DEFAULT_SLASH_COMMANDS)
                                .filterNot { it.name.equals("rewind", ignoreCase = true) }
                                .distinctBy { it.name }
                            _uiState.update { it.copy(slashCommands = AppI18n.localizeSlashCommands(rawSlashCommands)) }
                        }
                    }
                    is AcpEvent.ConfigOptionsUpdated -> {
                        if (ev.sessionId == _uiState.value.currentSessionId && activeConfigOptionSwitchCount == 0) {
                            _uiState.update { it.copy(configOptions = ev.options) }
                        }
                    }
                    is AcpEvent.ModeUpdated -> {
                        if (ev.sessionId == _uiState.value.currentSessionId) {
                            _uiState.update { st ->
                                val updatedOpts = st.configOptions.map { o ->
                                    if (o.id == "mode") o.copy(currentValue = ev.modeId) else o
                                }
                                st.copy(configOptions = updatedOpts)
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
                        _uiState.update { it.copy(pendingElicitation = ev.request) }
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
                        sessionTurnTokens.clear()
                        inFlightPrompts.clear()
                        LiveTaskStateHolder.clear()
                        AgyEngineService.dismissLiveTask(getApplication())
                        _uiState.update {
                            it.copy(
                                connectionState = ConnectionState.ERROR,
                                isStreaming = false,
                                runningSessionIds = emptySet(),
                                unreadCompletedSessionIds = emptySet(),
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
                            bannerMessage = friendly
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
                        it.copy(
                            connectionState = ConnectionState.READY,
                            accountProfile = patchedProfile,
                            currentSessionId = sid,
                            currentSessionTitle = AppI18n.tr("新对话", "New chat"),
                            messages = emptyList(),
                            configOptions = appliedOpts,
                            contextUsedTokens = 0L,
                            contextMaxTokens = 0L,
                            usageStats = TurnUsageStats(),
                            pendingElicitation = null,
                            cliUpdate = it.cliUpdate.copy(
                                currentVersion = client.agentVersion.ifBlank { specNow.version },
                                isHotUpdated = specNow.isHotUpdated,
                                isKernelMissing = !specNow.isAvailable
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
                    // Defer /usage & /credits CLI spawns until after session/list settles so cold start isn't competing with 2 extra agy-bin processes
                    viewModelScope.launch {
                        kotlinx.coroutines.delay(if (forceQuotaRefresh) 350L else 1200L)
                        if (_uiState.value.connectionState == ConnectionState.READY && _uiState.value.mode == st.mode) {
                            refreshAccountAndQuota(force = forceQuotaRefresh)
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
                                bannerMessage = null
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
                                bannerMessage = friendlyErr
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
        sessionTurnTokens.clear()
        inFlightPrompts.clear()
        val cachedProfile = prefs.loadCachedAccountProfile(target)
        val cachedQuota = prefs.loadCachedQuotaSummary(target)
        _uiState.update {
            it.copy(
                mode = target,
                runningSessionIds = emptySet(),
                unreadCompletedSessionIds = emptySet(),
                overlayConflictMode = prefs.getOverlayConflictMode(target),
                isSwitchingMode = true,
                accountProfile = cachedProfile,
                quotaSummary = cachedQuota,
                connectionState = ConnectionState.CONNECTING,
                workspaceCwd = suggestedCwd,
                currentSessionId = null,
                messages = emptyList()
            )
        }
        connectAndReady()
    }

    fun updateWorkspaceAndDirs(cwd: String, additionalDirs: List<String>) {
        val clean = cwd.trim().ifEmpty { "/sdcard" }
        val cleanDirs = additionalDirs.map { it.trim() }.filter { it.isNotEmpty() && it != clean }.distinct()
        val dirsChanged = cleanDirs != _uiState.value.additionalDirs
        prefs.workspaceCwd = clean
        prefs.additionalDirectories = cleanDirs
        _uiState.update { it.copy(workspaceCwd = clean, additionalDirs = cleanDirs) }
        if (dirsChanged) {
            connectAndReady()
        } else {
            newConversation()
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
            _uiState.update {
                it.copy(
                    currentSessionId = null,
                    currentSessionTitle = AppI18n.tr("新对话", "New chat"),
                    statusText = AppI18n.tr("正在新建对话...", "Creating new chat..."),
                    messages = emptyList(),
                    isLoadingSession = false,
                    isStreaming = false,
                    contextUsedTokens = 0L,
                    contextMaxTokens = 0L,
                    usageStats = TurnUsageStats(),
                    pendingElicitation = null,
                    bannerMessage = null
                )
            }
            val res = client.newSession(_uiState.value.workspaceCwd, _uiState.value.additionalDirs)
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
        return raw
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
        sessionTurnTokens.remove(sessionId)
        inFlightPrompts.remove(sessionId)
        _uiState.update {
            it.copy(
                runningSessionIds = it.runningSessionIds - sessionId,
                unreadCompletedSessionIds = it.unreadCompletedSessionIds - sessionId
            )
        }
        if (wasCurrent) {
            openSessionJob?.cancel()
            ++replayGeneration
            replayingHistory = false
            replayBuffer.clear()
            activeAssistantId = null
            pendingSteeringQueue.clear()
            _uiState.update {
                it.copy(
                    sessions = applySessionMetadata(rawSessions),
                    currentSessionId = null,
                    currentSessionTitle = AppI18n.tr("新对话", "New chat"),
                    messages = emptyList(),
                    attachedImages = emptyList(),
                    attachedFiles = emptyList(),
                    isLoadingSession = false,
                    isStreaming = false,
                    contextUsedTokens = 0L,
                    contextMaxTokens = 0L,
                    usageStats = TurnUsageStats(),
                    pendingElicitation = null,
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
            client.listSessions().onSuccess { list ->
                rawSessions = list
                _uiState.update { it.copy(sessions = applySessionMetadata(list)) }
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
                    matchedUserIds += msgs[uIdx].id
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
                matchedUserIds += msgs[alreadyIdx].id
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
                audioPreviews = turn.audios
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
                        msgs[splitMsgIdx - 1] = prev.copy(audioPreviews = turn.audios)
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

    fun openSession(session: SessionSummary) {
        if (session.sessionId == _uiState.value.currentSessionId && !_uiState.value.isLoadingSession) {
            return
        }
        openSessionJob?.cancel()
        val gen = ++replayGeneration
        // Preserve the outgoing session if it is still streaming so returning does not interrupt or reload it
        detachCurrentSessionIfStreaming()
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
            _uiState.update {
                it.copy(
                    currentSessionId = session.sessionId,
                    currentSessionTitle = session.title,
                    workspaceCwd = session.cwd.ifEmpty { it.workspaceCwd },
                    messages = emptyList(),
                    isLoadingSession = true,
                    isStreaming = false,
                    unreadCompletedSessionIds = it.unreadCompletedSessionIds - session.sessionId,
                    contextUsedTokens = 0L,
                    contextMaxTokens = 0L,
                    usageStats = prefs.loadSessionUsageStats(session.sessionId),
                    pendingElicitation = null,
                    bannerMessage = null,
                    statusText = AppI18n.tr("正在加载历史消息...", "Loading history...")
                )
            }
            try {
                val res = client.loadSession(
                    session.sessionId,
                    session.cwd.ifEmpty { _uiState.value.workspaceCwd },
                    _uiState.value.additionalDirs
                )
                client.awaitEventsDrained()
                if (replayGeneration == gen) {
                    res.onSuccess { opts ->
                        val activeMode = _uiState.value.mode
                        val transcriptMeta = cliManager.loadSessionTranscriptMeta(activeMode, session.sessionId)
                        val turnMedia = transcriptMeta.turns
                        val savedDurs = prefs.loadSessionTurnDurations(session.sessionId)
                        val baseOpts = opts.ifEmpty { _uiState.value.configOptions }
                        val restoredOpts = restoreSessionConfig(
                            sid = session.sessionId,
                            initialOpts = baseOpts,
                            fallbackLastModel = transcriptMeta.lastModel
                        )
                        val replayed = replayBuffer.toList()
                        val replayedUserCount = replayed.count { it is ChatMessage.UserMessage }
                        val userCountsAligned = replayedUserCount == turnMedia.size
                        val hasMedia = turnMedia.any {
                            it.images.isNotEmpty() || it.videos.isNotEmpty() || it.audios.isNotEmpty()
                        }
                        val hasDurations = savedDurs.any { it > 0L } || turnMedia.any { it.durationMs > 0L }
                        val mappedMessages = if (hasMedia || hasDurations) {
                            var uIdx = 0
                            var lastUserIdx = -1
                            var aIdx = 0
                            replayed.map { m ->
                                when (m) {
                                    is ChatMessage.UserMessage -> {
                                        val curIdx = uIdx++
                                        lastUserIdx = curIdx
                                        if (hasMedia) {
                                            val needsAudioRestore = m.audioPreviews.isEmpty() || m.audioPreviews.any {
                                                it.localPath.isBlank() || !java.io.File(it.localPath).canRead()
                                            }
                                            val needsImgOrVid = m.imagePreviews.isEmpty() || m.videoPreviews.isEmpty()
                                            if (needsImgOrVid || needsAudioRestore) {
                                                // Only match by positional index when agy acp did not drop pure-audio user turns
                                                val byIdx = if (userCountsAligned) {
                                                    turnMedia.getOrNull(curIdx)?.takeIf {
                                                        it.images.isNotEmpty() || it.videos.isNotEmpty() || it.audios.isNotEmpty()
                                                    }
                                                } else null
                                                val matched = byIdx ?: turnMedia.firstOrNull { tm ->
                                                    (tm.images.isNotEmpty() || tm.videos.isNotEmpty() || tm.audios.isNotEmpty()) &&
                                                        tm.userText.isNotBlank() &&
                                                        tm.userText == m.text.trim()
                                                }
                                                if (matched != null) {
                                                    val nextAudios = when {
                                                        matched.audios.isEmpty() -> m.audioPreviews
                                                        m.audioPreviews.isEmpty() -> matched.audios
                                                        m.audioPreviews.any { it.localPath.isBlank() || !java.io.File(it.localPath).canRead() } -> matched.audios
                                                        else -> m.audioPreviews
                                                    }
                                                    m.copy(
                                                        imagePreviews = m.imagePreviews.ifEmpty { matched.images },
                                                        videoPreviews = m.videoPreviews.ifEmpty { matched.videos },
                                                        audioPreviews = nextAudios
                                                    )
                                                } else m
                                            } else m
                                        } else m
                                    }
                                    is ChatMessage.AssistantMessage -> {
                                        val curAIdx = aIdx++
                                        if (m.durationMs <= 0L) {
                                            val restoredDur = savedDurs.getOrNull(curAIdx)?.takeIf { it > 0L }
                                                ?: turnMedia.getOrNull(lastUserIdx)?.durationMs?.takeIf { it > 0L }
                                                ?: 0L
                                            if (restoredDur > 0L) m.copy(durationMs = restoredDur) else m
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
                        val savedElicitations = prefs.loadSessionElicitationSteps(session.sessionId)
                        val nextMessages = if (savedElicitations.isNotEmpty()) {
                            mergePersistedElicitationSteps(hydratedMessages, savedElicitations)
                        } else {
                            hydratedMessages
                        }
                        if (replayGeneration == gen) {
                            replayingHistory = false
                            _uiState.update { st ->
                                st.copy(
                                    messages = nextMessages,
                                    configOptions = restoredOpts,
                                    isLoadingSession = false,
                                    sessionLoadedVersion = st.sessionLoadedVersion + 1,
                                    statusText = "${st.mode.label(AppI18n.isEnglish)} · ${AppI18n.tr("就绪", "Ready")}"
                                )
                            }
                        }
                    }.onFailure { e ->
                        _uiState.update {
                            it.copy(
                                isLoadingSession = false,
                                bannerMessage = AppI18n.tr("加载会话失败: ${e.message}", "Failed to load chat: ${e.message}")
                            )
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
        if (text.isBlank() && imgs.isEmpty() && files.isEmpty()) return
        val sid = st.currentSessionId ?: run {
            _uiState.update {
                it.copy(bannerMessage = AppI18n.tr("尚未建立会话，请先登录或重启引擎", "No active session. Sign in or restart the engine first."))
            }
            return
        }
        persistSessionConfig(sid, st.configOptions)
        dispatchPromptTurn(sid, text, imgs, files, appendUserMessage = true)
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
                        if (backgroundSessions.isEmpty()) {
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
                        if (backgroundSessions.isEmpty() && !_uiState.value.isStreaming) {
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

    fun sendSteeringMessage(text: String) {
        val clean = text.trim()
        val st = _uiState.value
        val imgs = st.attachedImages
        val files = st.attachedFiles
        if (clean.isEmpty() && imgs.isEmpty() && files.isEmpty()) return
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
        sendSteeringInternal(sid = sid, clean = clean, imgs = imgs, files = files, audios = emptyList())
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
        finishStreaming(activeAssistantId)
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

    private fun finishStreaming(targetId: String?) {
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
            st.copy(
                isStreaming = false,
                messages = updatedMessages
            )
        }
        persistTurnDurations(savedSid, savedMessages)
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
                    if (configId != "mode") {
                        persistSessionConfig(sid, finalOpts)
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
        _uiState.update { it.copy(pendingElicitation = null) }
        val stepBlock = buildElicitationToolCallBlock(req, action, content)
        upsertToolCall(stepBlock)
        val st = _uiState.value
        persistElicitationStep(st.currentSessionId, st.messages, req, stepBlock)
        client.respondElicitation(req.rpcId, action, content)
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
                _uiState.update {
                    it.copy(
                        appUpdate = it.appUpdate.copy(
                            isDownloading = false,
                            downloadProgress = 1f,
                            downloadedApkPath = file.absolutePath,
                            errorMessage = null,
                            statusMessage = AppI18n.tr("下载并校验完成", "Download verified")
                        )
                    )
                }
                installDownloadedAppUpdate()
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

    fun performCliUpdate(forceReinstall: Boolean = false) {
        if (_uiState.value.cliUpdate.isUpdating) return
        viewModelScope.launch {
            val proxy = _uiState.value.proxyUrl
            _uiState.update {
                it.copy(
                    cliUpdate = it.cliUpdate.copy(
                        isUpdating = true,
                        progress = 0.01f,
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

            val installRes = updater.downloadAndInstall(manifest, proxy) { frac, stage ->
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
                _uiState.update {
                    it.copy(
                        cliUpdate = it.cliUpdate.copy(
                            currentVersion = newVer,
                            previousVersion = AgyBinaryResolver.getPreviousVersion(getApplication()),
                            isHotUpdated = true,
                            isKernelMissing = false,
                            latestVersion = newVer,
                            hasUpdate = false,
                            isUpdating = false,
                            progress = 1f,
                            errorMessage = null,
                            statusMessage = AppI18n.tr("已安装 v$newVer，正在重启本地引擎...", "Installed v$newVer. Restarting local engine...")
                        )
                    )
                }
                _settingsState.update { it.copy(feedbackMessage = AppI18n.tr("CLI 内核已更新至 v$newVer", "CLI kernel updated to v$newVer")) }
                loadCliUpdateChangelog(force = true)
                connectJob?.cancel()
                connectJob = null
                client.stop()
                connectAndReady()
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
        val curVer = AgyBinaryResolver.resolve(getApplication()).version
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
        connectJob?.cancel()
        connectJob = null
        client.stop(releaseWakeLock = true, immediateKill = true)
        LiveTaskStateHolder.clear()
        ++replayGeneration
        backgroundSessions.clear()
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
                isSwitchingMode = false,
                pendingElicitation = null,
                bannerMessage = null,
                lastErrorCode = null,
                statusText = AppI18n.tr("唤醒引擎", "Waking engine")
            )
        }
    }

    fun stopEngine() {
        stoppedForTaskRemoved = false
        connectJob?.cancel()
        connectJob = null
        client.stop()
        LiveTaskStateHolder.clear()
        AgyEngineService.dismissLiveTask(getApplication())
        AgyEngineService.stop(getApplication())
        ++replayGeneration
        backgroundSessions.clear()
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
                isSwitchingMode = false,
                contextUsedTokens = 0L,
                contextMaxTokens = 0L,
                pendingElicitation = null,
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
                            messages = emptyList()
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
                msgs + ChatMessage.UserMessage(UUID.randomUUID().toString(), text)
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
                    imageFromGallery = listOf(true)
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
                    videoPreviews = listOf(item)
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
                    audioPreviews = listOf(item)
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
                    audioPreviews = listOf(item)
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
            startedAtMs = if (replaying) 0L else now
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
        val blocks = (if (!replaying) closeOpenThoughts(target.blocks, now) else target.blocks).toMutableList()
        val idx = blocks.indexOfLast { it is AssistantBlock.PlanBlock }
        if (idx >= 0) {
            blocks[idx] = AssistantBlock.PlanBlock(items)
        } else {
            blocks.add(AssistantBlock.PlanBlock(items))
        }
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
