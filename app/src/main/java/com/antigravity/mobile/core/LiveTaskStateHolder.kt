package com.antigravity.mobile.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

data class LiveToolStep(
    val id: String,
    val label: String,
    val rawDetail: String,
    val isDone: Boolean
)

data class LiveTaskSnapshot(
    val isRunning: Boolean = false,
    val hasAnyRunningTask: Boolean = false,
    val shortStatus: String = AppI18n.tr("就绪", "Ready"),
    val startedAtMs: Long = 0L,
    val thoughtText: String = "",
    val toolSteps: List<LiveToolStep> = emptyList(),
    val steeringNotes: List<String> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val attachedImages: List<AttachedImage> = emptyList(),
    val attachedFiles: List<AttachedFile> = emptyList(),
    val summaryText: String = "",
    val progress: Int = 0,
    val executionMode: ExecutionMode = ExecutionMode.NORMAL,
    val overlayConflictMode: OverlayConflictMode = OverlayConflictMode.PASSTHROUGH,
    val voiceTriggerMode: VoiceTriggerMode = VoiceTriggerMode.HOLD_TO_TALK,
    val autoExpandThinking: Boolean = false,
    val activeModelName: String = "",
    val overlayFeedback: String = "",
    val sessions: List<SessionSummary> = emptyList(),
    val currentSessionId: String? = null,
    val isLoadingSession: Boolean = false,
    val runningSessionIds: Set<String> = emptySet(),
    val unreadCompletedSessionIds: Set<String> = emptySet(),
    val liveVoiceSessionIds: Set<String> = emptySet(),
    val focusText: String = "",
    val planItems: List<PlanItem> = emptyList(),
    val currentModeId: String = "",
    val pendingElicitation: ElicitationRequest? = null,
    val pendingPlanApproval: PlanApprovalState? = null,
    val slashCommands: List<SlashCommand> = emptyList(),
    val quotedSnippets: List<QuotedSnippet> = emptyList()
)

data class OverlayVisibilityState(
    val visible: Boolean = false,
    val isTrueOverlay: Boolean = false,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0
)

object LiveTaskStateHolder {

    private val _state = MutableStateFlow(LiveTaskSnapshot())
    val state: StateFlow<LiveTaskSnapshot> = _state.asStateFlow()

    private val _overlayVisibility = MutableStateFlow(OverlayVisibilityState())
    val overlayVisibility: StateFlow<OverlayVisibilityState> = _overlayVisibility.asStateFlow()

    fun setOverlayVisibility(
        visible: Boolean,
        isTrueOverlay: Boolean,
        left: Int = 0,
        top: Int = 0,
        right: Int = 0,
        bottom: Int = 0
    ) {
        _overlayVisibility.value = OverlayVisibilityState(
            visible = visible,
            isTrueOverlay = isTrueOverlay,
            left = left,
            top = top,
            right = right,
            bottom = bottom
        )
    }

    fun updateOverlayPrefs(
        executionMode: ExecutionMode,
        conflictMode: OverlayConflictMode,
        voiceTriggerMode: VoiceTriggerMode,
        activeModelName: String = _state.value.activeModelName,
        autoExpandThinking: Boolean = _state.value.autoExpandThinking
    ) {
        _state.update { cur ->
            if (cur.executionMode == executionMode &&
                cur.overlayConflictMode == conflictMode &&
                cur.voiceTriggerMode == voiceTriggerMode &&
                cur.activeModelName == activeModelName &&
                cur.autoExpandThinking == autoExpandThinking
            ) {
                cur
            } else {
                cur.copy(
                    executionMode = executionMode,
                    overlayConflictMode = conflictMode,
                    voiceTriggerMode = voiceTriggerMode,
                    activeModelName = activeModelName,
                    autoExpandThinking = autoExpandThinking
                )
            }
        }
    }

    fun setOverlayFeedback(msg: String) {
        _state.update { it.copy(overlayFeedback = msg) }
    }

    fun startTurn(userPrompt: String) {
        val cleanSummary = userPrompt.trim().replace('\n', ' ').ifEmpty { AppI18n.tr("处理附件中", "Processing attachments") }.take(40)
        val prev = _state.value
        _state.value = LiveTaskSnapshot(
            isRunning = true,
            hasAnyRunningTask = true,
            shortStatus = AppI18n.tr("思考中", "Thinking"),
            startedAtMs = System.currentTimeMillis(),
            thoughtText = "",
            toolSteps = emptyList(),
            summaryText = cleanSummary,
            progress = 15,
            messages = prev.messages,
            executionMode = prev.executionMode,
            overlayConflictMode = prev.overlayConflictMode,
            voiceTriggerMode = prev.voiceTriggerMode,
            autoExpandThinking = prev.autoExpandThinking,
            activeModelName = prev.activeModelName,
            sessions = prev.sessions,
            currentSessionId = prev.currentSessionId,
            isLoadingSession = prev.isLoadingSession,
            runningSessionIds = prev.runningSessionIds,
            unreadCompletedSessionIds = prev.unreadCompletedSessionIds,
            liveVoiceSessionIds = prev.liveVoiceSessionIds,
            focusText = "",
            planItems = emptyList(),
            currentModeId = prev.currentModeId,
            pendingElicitation = prev.pendingElicitation,
            pendingPlanApproval = null,
            slashCommands = prev.slashCommands,
            quotedSnippets = prev.quotedSnippets
        )
    }

    fun appendThought(chunk: String) {
        if (chunk.isEmpty()) return
        _state.update { cur ->
            val combined = (cur.thoughtText + chunk).takeLast(4000)
            cur.copy(
                shortStatus = if (cur.toolSteps.any { !it.isDone }) cur.shortStatus else AppI18n.tr("思考中", "Thinking"),
                thoughtText = combined,
                progress = cur.progress.coerceAtLeast(30)
            )
        }
    }

    fun upsertTool(id: String, title: String, kind: String, input: String, status: String) {
        val done = status.equals("completed", ignoreCase = true) ||
            status.equals("done", ignoreCase = true) ||
            status.equals("failed", ignoreCase = true) ||
            status.equals("error", ignoreCase = true)
        val friendly = formatFriendlyToolLabel(title, kind, input)
        val rawSnippet = extractRawCommandOrPath(input, title).take(72)
        val key = id.ifBlank { "$kind:$title:${_state.value.toolSteps.size}" }

        _state.update { cur ->
            val idx = cur.toolSteps.indexOfFirst { it.id == key }
            val nextStep = LiveToolStep(
                id = key,
                label = friendly,
                rawDetail = rawSnippet,
                isDone = done
            )
            val updatedList = if (idx >= 0) {
                cur.toolSteps.toMutableList().apply { set(idx, nextStep) }
            } else {
                (cur.toolSteps + nextStep).takeLast(30)
            }
            cur.copy(
                shortStatus = AppI18n.tr("执行中", "Running"),
                toolSteps = updatedList,
                summaryText = friendly,
                progress = cur.progress.coerceAtLeast(55)
            )
        }
    }

    fun updatePhase(shortStatus: String, summary: String, progress: Int) {
        _state.update { cur ->
            cur.copy(
                shortStatus = shortStatus,
                summaryText = summary.ifBlank { cur.summaryText },
                progress = progress.coerceIn(0, 100)
            )
        }
    }

    fun appendSteeringNote(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        _state.update { cur ->
            cur.copy(
                steeringNotes = (cur.steeringNotes + clean).takeLast(10)
            )
        }
    }

    fun updateFocus(focus: String) {
        val clean = focus.replace('\n', ' ').trim()
        _state.update { cur ->
            if (cur.focusText == clean) cur else cur.copy(focusText = clean)
        }
    }

    fun updatePlanItems(items: List<PlanItem>) {
        val normalized = items.map { it.copy(status = normalizePlanStepStatus(it.status)) }
        _state.update { cur ->
            if (cur.planItems == normalized) cur else cur.copy(planItems = normalized)
        }
    }

    fun updateQuotedSnippets(quotes: List<QuotedSnippet>) {
        _state.update { cur ->
            if (cur.quotedSnippets == quotes) cur else cur.copy(quotedSnippets = quotes)
        }
    }

    fun updateTaskModeState(
        focusText: String,
        planItems: List<PlanItem>,
        currentModeId: String,
        pendingElicitation: ElicitationRequest?,
        pendingPlanApproval: PlanApprovalState?,
        slashCommands: List<SlashCommand>
    ) {
        val cleanFocus = focusText.replace('\n', ' ').trim()
        _state.update { cur ->
            if (cur.focusText == cleanFocus &&
                cur.planItems == planItems &&
                cur.currentModeId == currentModeId &&
                cur.pendingElicitation == pendingElicitation &&
                cur.pendingPlanApproval == pendingPlanApproval &&
                cur.slashCommands == slashCommands
            ) {
                cur
            } else {
                cur.copy(
                    focusText = cleanFocus,
                    planItems = planItems,
                    currentModeId = currentModeId,
                    pendingElicitation = pendingElicitation,
                    pendingPlanApproval = pendingPlanApproval,
                    slashCommands = slashCommands
                )
            }
        }
    }

    fun finishTurn(summary: String = AppI18n.tr("点击查看回复", "Tap to view reply")) {
        _state.update { cur ->
            cur.copy(
                isRunning = false,
                shortStatus = AppI18n.tr("回答完毕", "Done"),
                toolSteps = cur.toolSteps.map { it.copy(isDone = true) },
                summaryText = summary,
                progress = 100,
                focusText = ""
            )
        }
    }

    fun cancelTurn() {
        _state.update { cur ->
            cur.copy(
                isRunning = false,
                shortStatus = AppI18n.tr("已停止", "Stopped"),
                toolSteps = cur.toolSteps.map { it.copy(isDone = true) },
                summaryText = AppI18n.tr("已手动停止", "Stopped manually"),
                focusText = ""
            )
        }
    }

    fun syncConversation(
        messages: List<ChatMessage>,
        isStreaming: Boolean,
        attachedImages: List<AttachedImage> = _state.value.attachedImages,
        attachedFiles: List<AttachedFile> = _state.value.attachedFiles,
        sessions: List<SessionSummary> = _state.value.sessions,
        currentSessionId: String? = _state.value.currentSessionId,
        isLoadingSession: Boolean = _state.value.isLoadingSession,
        hasAnyRunningTask: Boolean = isStreaming,
        runningSessionIds: Set<String> = _state.value.runningSessionIds,
        unreadCompletedSessionIds: Set<String> = _state.value.unreadCompletedSessionIds,
        liveVoiceSessionIds: Set<String> = _state.value.liveVoiceSessionIds
    ) {
        _state.update { cur ->
            if (cur.messages === messages &&
                cur.isRunning == isStreaming &&
                cur.hasAnyRunningTask == hasAnyRunningTask &&
                cur.attachedImages === attachedImages &&
                cur.attachedFiles === attachedFiles &&
                cur.sessions === sessions &&
                cur.currentSessionId == currentSessionId &&
                cur.isLoadingSession == isLoadingSession &&
                cur.runningSessionIds == runningSessionIds &&
                cur.unreadCompletedSessionIds == unreadCompletedSessionIds &&
                cur.liveVoiceSessionIds == liveVoiceSessionIds
            ) {
                cur
            } else {
                cur.copy(
                    messages = messages,
                    isRunning = isStreaming,
                    hasAnyRunningTask = hasAnyRunningTask,
                    attachedImages = attachedImages,
                    attachedFiles = attachedFiles,
                    sessions = sessions,
                    currentSessionId = currentSessionId,
                    isLoadingSession = isLoadingSession,
                    runningSessionIds = runningSessionIds,
                    unreadCompletedSessionIds = unreadCompletedSessionIds,
                    liveVoiceSessionIds = liveVoiceSessionIds
                )
            }
        }
    }

    fun clear() {
        _state.update { cur ->
            LiveTaskSnapshot(
                hasAnyRunningTask = cur.liveVoiceSessionIds.isNotEmpty(),
                messages = cur.messages,
                executionMode = cur.executionMode,
                overlayConflictMode = cur.overlayConflictMode,
                voiceTriggerMode = cur.voiceTriggerMode,
                autoExpandThinking = cur.autoExpandThinking,
                activeModelName = cur.activeModelName,
                sessions = cur.sessions,
                currentSessionId = cur.currentSessionId,
                isLoadingSession = cur.isLoadingSession,
                liveVoiceSessionIds = cur.liveVoiceSessionIds,
                slashCommands = cur.slashCommands,
                quotedSnippets = emptyList()
            )
        }
    }

    private fun extractRawCommandOrPath(input: String, title: String): String {
        val trimmed = input.trim()
        if (trimmed.startsWith("{")) {
            runCatching {
                val obj = JSONObject(trimmed)
                for (k in listOf("command", "CommandLine", "path", "Path", "TargetFile", "query", "pattern")) {
                    val v = obj.optString(k, "").trim()
                    if (v.isNotEmpty()) return v
                }
            }
        }
        return trimmed.ifEmpty { title }
    }

    fun formatFriendlyToolLabel(title: String, kind: String, input: String): String {
        val raw = extractRawCommandOrPath(input, title).replace('\n', ' ').trim()
        val combined = "$title $raw"
        val lower = combined.lowercase()

        if (lower.contains("phone-ctl")) {
            val sub = Regex("phone-ctl\\s+([a-zA-Z0-9_-]+)(?:\\s+(.*))?").find(combined)
            val action = sub?.groupValues?.getOrNull(1)?.lowercase().orEmpty()
            val rest = sub?.groupValues?.getOrNull(2).orEmpty().trim()
            return when (action) {
                "open" -> {
                    val target = rest.split(Regex("\\s+")).firstOrNull { it != "--vd" }?.trim('"', '\'').orEmpty()
                    if (target.isNotEmpty()) AppI18n.tr("打开 ${target.substringAfterLast('/')}", "Open ${target.substringAfterLast('/')}") else AppI18n.tr("打开应用", "Open app")
                }
                "url" -> AppI18n.tr("打开链接", "Open URL")
                "shot" -> if (lower.contains("--app")) AppI18n.tr("透视底层画面", "Capture app layer") else AppI18n.tr("查看屏幕画面", "Capture screen")
                "tree" -> AppI18n.tr("读取界面控件", "Read UI tree")
                "click" -> AppI18n.tr("穿透点击控件", "Click UI node")
                "scroll-node" -> AppI18n.tr("穿透滚动页面", "Scroll UI node")
                "tap", "tap-norm" -> AppI18n.tr("点击屏幕", "Tap screen")
                "type" -> {
                    val txt = rest.removeSuffix("--vd").trim().trim('"', '\'').take(16)
                    if (txt.isNotEmpty()) AppI18n.tr("输入：$txt", "Type: $txt") else AppI18n.tr("输入文字", "Type text")
                }
                "scroll", "swipe" -> AppI18n.tr("滑动页面", "Swipe screen")
                "apps" -> AppI18n.tr("查找应用", "List apps")
                "key" -> AppI18n.tr("按键操作", "Press key")
                "vd" -> if (rest.contains("to-front")) AppI18n.tr("切回主屏", "Switch to main display") else AppI18n.tr("调度后台屏", "Manage virtual display")
                "sys" -> AppI18n.tr("调节系统设置", "Adjust system setting")
                else -> AppI18n.tr("操控手机 ($action)", "Control device ($action)")
            }
        }

        if ((lower.contains("read_file") || kind.equals("read", ignoreCase = true) || title.contains("File", ignoreCase = true)) &&
            (lower.contains("screen.jpg") || lower.contains("vd_shot.jpg") || lower.contains("/tmp/"))
        ) {
            return AppI18n.tr("分析屏幕截图", "Inspect screenshot")
        }

        val cleanTitle = title
            .replace("/data/adb/agy-root/bin/", "")
            .replace("/data/adb/agy-root/tmp/", "")
            .replace("/data/adb/agy-root/", "")
            .trim()
        return cleanTitle.ifEmpty { kind.ifEmpty { AppI18n.tr("执行工具", "Run tool") } }.take(28)
    }

    fun buildCapsuleLines(snap: LiveTaskSnapshot): Pair<String, String> {
        val stepCount = snap.toolSteps.size
        if (!snap.isRunning) {
            return "Antigravity · ${snap.shortStatus}" to snap.summaryText.ifBlank { AppI18n.tr("点击查看回复", "Tap to view reply") }
        }
        val title = if (snap.isRunning && stepCount > 0) {
            AppI18n.tr("Antigravity · ${snap.shortStatus} (${stepCount}步)", "Antigravity · ${snap.shortStatus} ($stepCount steps)")
        } else {
            "Antigravity · ${snap.shortStatus}"
        }

        val lastThought = snap.thoughtText
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .lastOrNull()
            ?.take(28)
            .orEmpty()

        val recentTools = snap.toolSteps.takeLast(2).joinToString(" → ") { step ->
            val mark = if (step.isDone) "✓" else "▸"
            "$mark ${step.label}"
        }

        val focusLine = snap.focusText.trim().take(28)
        val body = when {
            focusLine.isNotEmpty() && recentTools.isNotEmpty() -> "$focusLine\n$recentTools"
            focusLine.isNotEmpty() -> focusLine
            recentTools.isNotEmpty() && lastThought.isNotEmpty() -> "$recentTools\n💭 $lastThought"
            recentTools.isNotEmpty() -> recentTools
            lastThought.isNotEmpty() -> "💭 $lastThought"
            else -> snap.summaryText.ifBlank { AppI18n.tr("点击查看实时思维与工具链", "Tap to view live thinking & tools") }
        }
        return title to body
    }
}
