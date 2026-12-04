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
    val shortStatus: String = "就绪",
    val startedAtMs: Long = 0L,
    val thoughtText: String = "",
    val toolSteps: List<LiveToolStep> = emptyList(),
    val steeringNotes: List<String> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val attachedImages: List<AttachedImage> = emptyList(),
    val attachedFiles: List<AttachedFile> = emptyList(),
    val summaryText: String = "",
    val progress: Int = 0
)

object LiveTaskStateHolder {

    private val _state = MutableStateFlow(LiveTaskSnapshot())
    val state: StateFlow<LiveTaskSnapshot> = _state.asStateFlow()

    fun startTurn(userPrompt: String) {
        val cleanSummary = userPrompt.trim().replace('\n', ' ').ifEmpty { "处理附件中" }.take(40)
        _state.value = LiveTaskSnapshot(
            isRunning = true,
            shortStatus = "思考中",
            startedAtMs = System.currentTimeMillis(),
            thoughtText = "",
            toolSteps = emptyList(),
            summaryText = cleanSummary,
            progress = 15
        )
    }

    fun appendThought(chunk: String) {
        if (chunk.isEmpty()) return
        _state.update { cur ->
            val combined = (cur.thoughtText + chunk).takeLast(4000)
            cur.copy(
                shortStatus = if (cur.toolSteps.any { !it.isDone }) cur.shortStatus else "思考中",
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
                shortStatus = "执行中",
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

    fun finishTurn(summary: String = "点击查看回复") {
        _state.update { cur ->
            cur.copy(
                isRunning = false,
                shortStatus = "回答完毕",
                toolSteps = cur.toolSteps.map { it.copy(isDone = true) },
                summaryText = summary,
                progress = 100
            )
        }
    }

    fun cancelTurn() {
        _state.update { cur ->
            cur.copy(
                isRunning = false,
                shortStatus = "已停止",
                toolSteps = cur.toolSteps.map { it.copy(isDone = true) },
                summaryText = "已手动停止"
            )
        }
    }

    fun syncConversation(
        messages: List<ChatMessage>,
        isStreaming: Boolean,
        attachedImages: List<AttachedImage> = _state.value.attachedImages,
        attachedFiles: List<AttachedFile> = _state.value.attachedFiles
    ) {
        _state.update { cur ->
            if (cur.messages === messages &&
                cur.isRunning == isStreaming &&
                cur.attachedImages === attachedImages &&
                cur.attachedFiles === attachedFiles
            ) {
                cur
            } else {
                cur.copy(
                    messages = messages,
                    isRunning = isStreaming,
                    attachedImages = attachedImages,
                    attachedFiles = attachedFiles
                )
            }
        }
    }

    fun clear() {
        _state.update { cur ->
            LiveTaskSnapshot(messages = cur.messages)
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
                    if (target.isNotEmpty()) "打开 ${target.substringAfterLast('/')}" else "打开应用"
                }
                "url" -> "打开链接"
                "shot" -> if (lower.contains("--app")) "透视底层画面" else "查看屏幕画面"
                "tree" -> "读取界面控件"
                "click" -> "穿透点击控件"
                "scroll-node" -> "穿透滚动页面"
                "tap", "tap-norm" -> "点击屏幕"
                "type" -> {
                    val txt = rest.removeSuffix("--vd").trim().trim('"', '\'').take(16)
                    if (txt.isNotEmpty()) "输入：$txt" else "输入文字"
                }
                "scroll", "swipe" -> "滑动页面"
                "apps" -> "查找应用"
                "key" -> "按键操作"
                "vd" -> if (rest.contains("to-front")) "切回主屏" else "调度后台屏"
                "sys" -> "调节系统设置"
                else -> "操控手机 ($action)"
            }
        }

        if ((lower.contains("read_file") || kind.equals("read", ignoreCase = true) || title.contains("File", ignoreCase = true)) &&
            (lower.contains("screen.jpg") || lower.contains("vd_shot.jpg") || lower.contains("/tmp/"))
        ) {
            return "分析屏幕截图"
        }

        val cleanTitle = title
            .replace("/data/adb/agy-root/bin/", "")
            .replace("/data/adb/agy-root/tmp/", "")
            .replace("/data/adb/agy-root/", "")
            .trim()
        return cleanTitle.ifEmpty { kind.ifEmpty { "执行工具" } }.take(28)
    }

    fun buildCapsuleLines(snap: LiveTaskSnapshot): Pair<String, String> {
        val stepCount = snap.toolSteps.size
        if (!snap.isRunning) {
            return "Antigravity · ${snap.shortStatus}" to snap.summaryText.ifBlank { "点击查看回复" }
        }
        val title = if (snap.isRunning && stepCount > 0) {
            "Antigravity · ${snap.shortStatus} (${stepCount}步)"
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

        val body = when {
            recentTools.isNotEmpty() && lastThought.isNotEmpty() -> "$recentTools\n💭 $lastThought"
            recentTools.isNotEmpty() -> recentTools
            lastThought.isNotEmpty() -> "💭 $lastThought"
            else -> snap.summaryText.ifBlank { "点击查看实时思维与工具链" }
        }
        return title to body
    }
}
