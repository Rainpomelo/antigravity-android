package com.antigravity.mobile.core

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    READY,
    AUTH_REQUIRED,
    ERROR
}

data class SessionSummary(
    val sessionId: String,
    val title: String,
    val cwd: String,
    val updatedAt: String? = null,
    val isPinned: Boolean = false
)

data class ConfigChoice(
    val value: String,
    val name: String,
    val description: String = "",
    val group: String = ""
)

data class ConfigOption(
    val id: String,
    val name: String,
    val category: String,
    val currentValue: String,
    val choices: List<ConfigChoice>
)

data class SlashCommand(
    val name: String,
    val description: String
)

data class PermissionOption(
    val optionId: String,
    val name: String,
    val kind: String
)

data class PermissionRequest(
    val rpcId: Long,
    val sessionId: String,
    val title: String,
    val kind: String,
    val rawInput: String,
    val options: List<PermissionOption>
)

data class PlanItem(
    val content: String,
    val status: String,
    val priority: String = ""
)

data class PlanApprovalState(
    val sessionId: String,
    val summary: String = ""
)

data class QuotedSnippet(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String,
    val sourceRole: String = "assistant"
)

data class ParsedQuotedUserMessage(
    val quotes: List<String>,
    val body: String
)

data class SideQuestionState(
    val isOpen: Boolean = false,
    val tempSessionId: String? = null,
    val selectedText: String = "",
    val surroundingContext: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val isStreaming: Boolean = false,
    val configOptions: List<ConfigOption> = emptyList(),
    val focusText: String = "",
    val errorMessage: String? = null
)

private val LEADING_QUOTED_TEXT_REGEX = Regex(
    """^\s*<quoted_text>\r?\n?([\s\S]*?)\r?\n?</quoted_text>\s*"""
)
private val LEADING_SIDE_QUESTION_REGEX = Regex(
    """^\s*<side_question_context>([\s\S]*?)</side_question_context>\s*"""
)
private val HIGHLIGHTED_EXCERPT_REGEX = Regex(
    """<highlighted_excerpt>\r?\n?([\s\S]*?)\r?\n?</highlighted_excerpt>"""
)

fun formatPromptWithQuotes(quotes: List<QuotedSnippet>, userText: String): String {
    val cleanQuotes = quotes.map { it.text.trim() }.filter { it.isNotEmpty() }
    val cleanBody = userText.trim()
    if (cleanQuotes.isEmpty()) return userText
    val quoteBlock = cleanQuotes.joinToString("\n") { q ->
        "<quoted_text>\n$q\n</quoted_text>"
    }
    return if (cleanBody.isNotEmpty()) {
        "$quoteBlock\n\n$cleanBody"
    } else {
        quoteBlock
    }
}

fun formatSideQuestionFirstPrompt(
    selectedText: String,
    surroundingContext: String,
    question: String
): String {
    val cleanSel = selectedText.trim()
    val cleanCtx = surroundingContext.trim()
    val cleanQ = question.trim()
    val sb = StringBuilder()
    sb.append("<side_question_context>\n")
    sb.append("<highlighted_excerpt>\n")
    sb.append(cleanSel)
    sb.append("\n</highlighted_excerpt>\n")
    if (cleanCtx.isNotEmpty() && cleanCtx != cleanSel) {
        sb.append("<surrounding_message>\n")
        sb.append(cleanCtx.take(2400))
        sb.append("\n</surrounding_message>\n")
    }
    sb.append("</side_question_context>")
    if (cleanQ.isNotEmpty()) {
        sb.append("\n\n")
        sb.append(cleanQ)
    }
    return sb.toString()
}

fun parseQuotedUserMessage(rawText: String): ParsedQuotedUserMessage {
    if (!rawText.contains("<quoted_text>") && !rawText.contains("<side_question_context>")) {
        return ParsedQuotedUserMessage(quotes = emptyList(), body = rawText)
    }
    var remaining = rawText
    val quotes = mutableListOf<String>()
    while (true) {
        val qm = LEADING_QUOTED_TEXT_REGEX.find(remaining)
        if (qm != null) {
            val q = qm.groupValues[1].trim()
            if (q.isNotEmpty()) quotes.add(q)
            remaining = remaining.substring(qm.range.last + 1)
            continue
        }
        val sm = LEADING_SIDE_QUESTION_REGEX.find(remaining)
        if (sm != null) {
            val inner = sm.groupValues[1]
            val em = HIGHLIGHTED_EXCERPT_REGEX.find(inner)
            val excerpt = em?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (excerpt.isNotEmpty()) quotes.add(excerpt)
            remaining = remaining.substring(sm.range.last + 1)
            continue
        }
        break
    }
    return if (quotes.isEmpty()) {
        ParsedQuotedUserMessage(quotes = emptyList(), body = rawText)
    } else {
        ParsedQuotedUserMessage(quotes = quotes, body = remaining.trim())
    }
}

fun normalizePlanStepStatus(raw: String): String {
    return when (raw.trim().lowercase(java.util.Locale.ROOT).replace('-', '_').replace(' ', '_')) {
        "done", "completed" -> "completed"
        "in_progress", "inprogress", "running", "active" -> "in_progress"
        "skipped", "cancelled", "canceled" -> "skipped"
        "failed", "error" -> "failed"
        else -> "pending"
    }
}

internal fun upsertPlanBlockInBlocks(
    blocks: List<AssistantBlock>,
    items: List<PlanItem>
): List<AssistantBlock> {
    val normalized = items.map { it.copy(status = normalizePlanStepStatus(it.status)) }
    val mutable = blocks.toMutableList()
    val idx = mutable.indexOfLast { it is AssistantBlock.PlanBlock }
    if (idx >= 0) {
        mutable[idx] = AssistantBlock.PlanBlock(normalized)
    } else {
        mutable.add(AssistantBlock.PlanBlock(normalized))
    }
    return mutable
}

sealed class AssistantBlock {
    data class ThoughtBlock(
        val text: String,
        val startedAtMs: Long = 0L,
        val durationMs: Long = 0L
    ) : AssistantBlock()
    data class TextBlock(val text: String) : AssistantBlock()
    data class ToolCallBlock(
        val toolCallId: String,
        val title: String,
        val kind: String,
        val status: String,
        val input: String = "",
        val output: String = "",
        val diffPath: String = "",
        val diffOld: String = "",
        val diffNew: String = "",
        val locationPath: String = "",
        val locationLine: Int = 0,
        val startedAtMs: Long = 0L,
        val durationMs: Long = 0L
    ) : AssistantBlock()
    data class PlanBlock(val items: List<PlanItem>) : AssistantBlock()
}

enum class ElicitationFieldType { TEXT, BOOLEAN, SINGLE_SELECT, MULTI_SELECT }

data class ElicitationChoice(
    val value: String,
    val label: String
)

data class ElicitationField(
    val key: String,
    val title: String,
    val description: String = "",
    val type: ElicitationFieldType = ElicitationFieldType.TEXT,
    val required: Boolean = false,
    val choices: List<ElicitationChoice> = emptyList(),
    val defaultValue: String = ""
)

data class ElicitationRequest(
    val rpcId: Long,
    val sessionId: String,
    val message: String,
    val fields: List<ElicitationField>
)

private val ELICITATION_RECOMMENDED_PREFIX_REGEX =
    Regex("""^\s*(?:\(Recommended\)|（推荐）|\[Recommended])\s*""", RegexOption.IGNORE_CASE)

internal fun splitRecommendedOption(raw: String): Pair<Boolean, String> {
    val m = ELICITATION_RECOMMENDED_PREFIX_REGEX.find(raw)
    return if (m != null) {
        true to raw.substring(m.range.last + 1).trim().ifBlank { raw }
    } else {
        false to raw
    }
}

internal fun isOtherFreeformField(field: ElicitationField): Boolean {
    return field.type == ElicitationFieldType.TEXT && (
        field.key.equals("other", ignoreCase = true) ||
            field.title.trim().equals("other", ignoreCase = true) ||
            field.description.trim().startsWith("Optional free-form answer", ignoreCase = true)
        )
}

internal fun isBoilerplateElicitationMessage(raw: String): Boolean {
    val m = raw.trim()
    return m.isEmpty() ||
        m.equals("The agent has a question.", ignoreCase = true) ||
        m.equals("The agent has a question", ignoreCase = true)
}

internal fun buildElicitationToolCallBlock(
    req: ElicitationRequest,
    action: String,
    content: Map<String, Any>?
): AssistantBlock.ToolCallBlock {
    val meaningfulMsg = if (isBoilerplateElicitationMessage(req.message)) "" else req.message.trim()
    val nonOtherFields = req.fields.filterNot { isOtherFreeformField(it) }

    val reqSections = mutableListOf<String>()
    if (meaningfulMsg.isNotBlank() && nonOtherFields.none { it.title.trim() == meaningfulMsg }) {
        reqSections.add(meaningfulMsg)
    }
    req.fields.forEach { field ->
        val isOther = isOtherFreeformField(field)
        if (isOther && nonOtherFields.isNotEmpty()) return@forEach
        val lines = mutableListOf<String>()
        val title = if (isOther) AppI18n.tr("其他补充", "Other") else field.title.trim()
        if (title.isNotBlank()) lines.add(title)
        val desc = if (isOther && field.description.trim().startsWith("Optional free-form answer", ignoreCase = true)) {
            ""
        } else {
            field.description.trim()
        }
        if (desc.isNotBlank()) lines.add(desc)
        field.choices.forEach { choice ->
            val (isRec, cleanLabel) = splitRecommendedOption(choice.label)
            val suffix = if (isRec) AppI18n.tr("（推荐）", " (Recommended)") else ""
            lines.add("· $cleanLabel$suffix")
        }
        if (lines.isNotEmpty()) reqSections.add(lines.joinToString("\n"))
    }
    val inputText = reqSections.joinToString("\n\n").trim()
        .ifBlank { AppI18n.tr("需要补充信息", "Additional input requested") }

    val stepId = "elicitation_${java.util.UUID.randomUUID().toString().take(8)}_${req.rpcId}"
    val isCanceled = action != "accept"
    if (isCanceled) {
        val preview = meaningfulMsg
            .ifBlank { nonOtherFields.firstOrNull()?.title?.trim().orEmpty() }
            .ifBlank { AppI18n.tr("补充信息", "Input request") }
            .replace('\n', ' ')
        return AssistantBlock.ToolCallBlock(
            toolCallId = stepId,
            title = preview,
            kind = "elicitation",
            status = "canceled",
            input = inputText,
            output = AppI18n.tr("已取消补充", "Canceled")
        )
    }

    val colon = AppI18n.tr("：", ": ")
    val answerSections = mutableListOf<String>()
    val previewParts = mutableListOf<String>()
    req.fields.forEach { field ->
        val rawVal = content?.get(field.key) ?: return@forEach
        val isOther = isOtherFreeformField(field)
        val labelTitle = if (isOther) AppI18n.tr("其他补充", "Other") else field.title.trim()
        val choiceMap = field.choices.associate { it.value to splitRecommendedOption(it.label).second }
        when (field.type) {
            ElicitationFieldType.MULTI_SELECT -> {
                val items = (rawVal as? List<*>)
                    ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                    ?.map { choiceMap[it] ?: splitRecommendedOption(it).second }
                    .orEmpty()
                if (items.isNotEmpty()) {
                    previewParts.addAll(items)
                    if (items.size == 1) {
                        answerSections.add(if (labelTitle.isNotBlank()) "$labelTitle$colon${items.first()}" else items.first())
                    } else {
                        val header = if (labelTitle.isNotBlank()) "$labelTitle\n" else ""
                        answerSections.add(header + items.joinToString("\n") { "· $it" })
                    }
                }
            }
            ElicitationFieldType.SINGLE_SELECT -> {
                val v = rawVal.toString().trim()
                if (v.isNotEmpty()) {
                    val clean = choiceMap[v] ?: splitRecommendedOption(v).second
                    previewParts.add(clean)
                    answerSections.add(if (labelTitle.isNotBlank()) "$labelTitle$colon$clean" else clean)
                }
            }
            ElicitationFieldType.BOOLEAN -> {
                if (rawVal is Boolean) {
                    val boolText = if (rawVal) AppI18n.tr("是", "Yes") else AppI18n.tr("否", "No")
                    previewParts.add(if (labelTitle.isNotBlank()) "$labelTitle$colon$boolText" else boolText)
                    answerSections.add(if (labelTitle.isNotBlank()) "$labelTitle$colon$boolText" else boolText)
                }
            }
            ElicitationFieldType.TEXT -> {
                val v = rawVal.toString().trim()
                if (v.isNotEmpty()) {
                    previewParts.add(v)
                    answerSections.add(if (labelTitle.isNotBlank()) "$labelTitle$colon$v" else v)
                }
            }
        }
    }

    val outputText = answerSections.joinToString("\n").trim()
        .ifBlank { AppI18n.tr("未填写内容", "No input provided") }
    val preview = when (previewParts.size) {
        0 -> AppI18n.tr("未填写内容", "No input provided")
        1 -> previewParts.first().replace('\n', ' ').trim()
        else -> {
            val first = previewParts.first().replace('\n', ' ').trim()
            val clipped = if (first.length > 18) first.take(18).trimEnd() + "…" else first
            AppI18n.tr("$clipped 等 ${previewParts.size} 项", "$clipped +${previewParts.size - 1}")
        }
    }
    return AssistantBlock.ToolCallBlock(
        toolCallId = stepId,
        title = preview,
        kind = "elicitation",
        status = "completed",
        input = inputText,
        output = outputText
    )
}

data class AttachedImage(
    val base64: String,
    val mimeType: String,
    val previewBytes: ByteArray,
    val fromGallery: Boolean = false
)

data class AttachedFile(
    val name: String,
    val uri: String,
    val mimeType: String,
    val text: String,
    val localPath: String = "",
    val sizeBytes: Long = 0L,
    val isVideo: Boolean = false,
    val thumbnailBytes: ByteArray? = null,
    val inlineBlob: Boolean = false,
    val fromGallery: Boolean = false
)

data class AttachedAudio(
    val base64: String,
    val mimeType: String = "audio/wav",
    val durationMs: Long = 0L,
    val localPath: String = ""
)

data class AudioAttachmentPreview(
    val localPath: String,
    val mimeType: String = "audio/wav",
    val durationMs: Long = 0L
)

data class VideoAttachmentPreview(
    val uri: String,
    val mimeType: String = "video/mp4",
    val displayName: String = "",
    val requiresRootCopy: Boolean = false,
    val thumbnailBytes: ByteArray? = null,
    val fromGallery: Boolean = false
)

sealed class ChatMessage {
    abstract val id: String
    abstract val timestamp: Long

    data class UserMessage(
        override val id: String,
        val text: String,
        val imagePreviews: List<ByteArray> = emptyList(),
        val imageFromGallery: List<Boolean> = emptyList(),
        val videoPreviews: List<VideoAttachmentPreview> = emptyList(),
        val audioPreviews: List<AudioAttachmentPreview> = emptyList(),
        val attachedFileNames: List<String> = emptyList(),
        override val timestamp: Long = System.currentTimeMillis()
    ) : ChatMessage()

    data class AssistantMessage(
        override val id: String,
        val blocks: List<AssistantBlock>,
        val isStreaming: Boolean = false,
        val startedAtMs: Long = 0L,
        val durationMs: Long = 0L,
        override val timestamp: Long = System.currentTimeMillis()
    ) : ChatMessage()
}

sealed class AcpEvent {
    data class UserChunk(val sessionId: String, val text: String) : AcpEvent()
    class UserImageChunk(val sessionId: String, val bytes: ByteArray) : AcpEvent()
    data class UserVideoChunk(val sessionId: String, val uri: String, val mimeType: String) : AcpEvent()
    class UserAudioChunk(val sessionId: String, val bytes: ByteArray, val mimeType: String) : AcpEvent()
    class UserAudioUriChunk(val sessionId: String, val uri: String, val mimeType: String) : AcpEvent()
    data class AgentTextChunk(val sessionId: String, val text: String) : AcpEvent()
    data class AgentThoughtChunk(val sessionId: String, val text: String) : AcpEvent()
    data class ToolCallEvent(
        val sessionId: String,
        val isUpdate: Boolean,
        val block: AssistantBlock.ToolCallBlock
    ) : AcpEvent()
    data class PlanEvent(val sessionId: String, val items: List<PlanItem>) : AcpEvent()
    data class FocusUpdated(val sessionId: String, val focus: String) : AcpEvent()
    data class PlanApprovalRequested(val sessionId: String, val summary: String = "") : AcpEvent()
    data class CommandsUpdated(val sessionId: String, val commands: List<SlashCommand>) : AcpEvent()
    data class ConfigOptionsUpdated(val sessionId: String, val options: List<ConfigOption>) : AcpEvent()
    data class ModeUpdated(val sessionId: String, val modeId: String) : AcpEvent()
    data class SessionInfoUpdated(val sessionId: String, val title: String?) : AcpEvent()
    data class PermissionRequested(val request: PermissionRequest) : AcpEvent()
    data class ElicitationRequested(val request: ElicitationRequest) : AcpEvent()
    data class UsageUpdated(val sessionId: String, val usedTokens: Long, val maxTokens: Long) : AcpEvent()
    data class AuthUrlDetected(val url: String) : AcpEvent()
    data class ProcessExited(val exitCode: Int, val message: String) : AcpEvent()
    class SyncBarrier(val done: kotlinx.coroutines.CompletableDeferred<Unit>) : AcpEvent()
}

enum class QuickPermissionPreset(val label: String, val subtitle: String) {
    TURBO("Turbo", "跳过全部审批，直接执行所有操作"),
    DEFAULT("默认询问", "执行敏感操作前先弹窗确认"),
    ACCEPT_EDITS("自动改文件", "自动保存代码改动，终端命令仍询问"),
    PLAN("仅规划", "只读分析并输出方案，不修改文件");

    fun label(isEn: Boolean): String = if (!isEn) label else when (this) {
        TURBO -> "Turbo"
        DEFAULT -> "Ask"
        ACCEPT_EDITS -> "Auto-Edit"
        PLAN -> "Plan Only"
    }

    fun subtitle(isEn: Boolean): String = if (!isEn) subtitle else when (this) {
        TURBO -> "Skip all approvals and run actions directly"
        DEFAULT -> "Ask before running sensitive operations"
        ACCEPT_EDITS -> "Auto-save file edits; still ask for shell commands"
        PLAN -> "Read-only analysis and planning without editing files"
    }
}

data class PromptResult(
    val stopReason: String = "end_turn",
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val cachedReadTokens: Long = 0L,
    val thoughtTokens: Long = 0L,
    val totalTokens: Long = 0L
)

data class TurnUsageStats(
    val lastInputTokens: Long = 0L,
    val lastOutputTokens: Long = 0L,
    val lastCachedReadTokens: Long = 0L,
    val lastThoughtTokens: Long = 0L,
    val lastTotalTokens: Long = 0L,
    val sessionInputTokens: Long = 0L,
    val sessionOutputTokens: Long = 0L,
    val sessionTotalTokens: Long = 0L,
    val lastTokensPerSec: Double = 0.0,
    val lastTtftMs: Long = 0L,
    val lastDurationMs: Long = 0L,
    val speedIsEstimated: Boolean = false,
    val speedSum: Double = 0.0,
    val speedCount: Int = 0,
    val weightedSpeedTokens: Double = 0.0,
    val weightedSpeedMs: Long = 0L,
    val ttftSumMs: Long = 0L,
    val ttftCount: Int = 0
) {
    val avgTokensPerSec: Double
        get() = if (weightedSpeedMs > 0L && weightedSpeedTokens > 0.0) {
            weightedSpeedTokens / (weightedSpeedMs.toDouble() / 1000.0)
        } else 0.0
    val avgTtftMs: Long
        get() = if (ttftCount > 0) ttftSumMs / ttftCount else 0L
}

data class AccountProfile(
    val displayName: String = "",
    val email: String = "",
    val avatarUrl: String = "",
    val avatarBytes: ByteArray? = null,
    val tierName: String = "",
    val authMethod: String = ""
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AccountProfile) return false
        if (displayName != other.displayName) return false
        if (email != other.email) return false
        if (avatarUrl != other.avatarUrl) return false
        if (tierName != other.tierName) return false
        if (authMethod != other.authMethod) return false
        if (avatarBytes != null) {
            if (other.avatarBytes == null || !avatarBytes.contentEquals(other.avatarBytes)) return false
        } else if (other.avatarBytes != null) return false
        return true
    }

    override fun hashCode(): Int {
        var result = displayName.hashCode()
        result = 31 * result + email.hashCode()
        result = 31 * result + avatarUrl.hashCode()
        result = 31 * result + (avatarBytes?.contentHashCode() ?: 0)
        result = 31 * result + tierName.hashCode()
        result = 31 * result + authMethod.hashCode()
        return result
    }
}

data class QuotaBucket(
    val windowType: String,
    val label: String,
    val remainingPercent: Int,
    val resetIso: String
)

data class ModelQuotaGroup(
    val groupName: String,
    val displayName: String,
    val fiveHour: QuotaBucket? = null,
    val weekly: QuotaBucket? = null,
    val extraBuckets: List<QuotaBucket> = emptyList()
)

data class QuotaSummary(
    val groups: List<ModelQuotaGroup> = emptyList(),
    val remainingCredits: Long? = null,
    val updatedAtMs: Long = 0L,
    val isLoading: Boolean = false,
    val error: String? = null
)
