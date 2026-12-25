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

data class AttachedImage(
    val base64: String,
    val mimeType: String,
    val previewBytes: ByteArray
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
    val inlineBlob: Boolean = false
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
    val thumbnailBytes: ByteArray? = null
)

sealed class ChatMessage {
    abstract val id: String
    abstract val timestamp: Long

    data class UserMessage(
        override val id: String,
        val text: String,
        val imagePreviews: List<ByteArray> = emptyList(),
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
