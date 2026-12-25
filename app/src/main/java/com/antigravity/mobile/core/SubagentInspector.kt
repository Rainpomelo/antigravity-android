package com.antigravity.mobile.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class SubagentRef(
    val conversationId: String,
    val role: String,
    val typeName: String,
    val prompt: String,
    val logPath: String
)

enum class SubagentStepKind {
    TASK,
    THINKING,
    TOOL,
    RESULT,
    REPLY,
    STATUS
}

data class SubagentStep(
    val id: String,
    val kind: SubagentStepKind,
    val title: String,
    val detail: String,
    val timestampMs: Long = 0L,
    val nestedSubagent: SubagentRef? = null,
    val isError: Boolean = false
)

data class SubagentImageGenItem(
    val key: String,
    val prompt: String,
    val isRunning: Boolean,
    val isError: Boolean,
    val imagePaths: List<String>
)

data class SubagentSnapshot(
    val conversationId: String,
    val role: String,
    val typeName: String,
    val prompt: String,
    val isCompleted: Boolean = false,
    val isKilled: Boolean = false,
    val stepCount: Int = 0,
    val durationMs: Long = 0L,
    val latestSummary: String = "",
    val steps: List<SubagentStep> = emptyList(),
    val imageGenItems: List<SubagentImageGenItem> = emptyList(),
    val error: String? = null
)

object SubagentInspector {

    private val CONV_ID_REGEX = Regex("""\"conversationId\"\s*:\s*\"([A-Za-z0-9_-]{8,80})\"""")
    private val LOG_URI_REGEX = Regex("""\"logAbsoluteUri\"\s*:\s*\"(?:file://)?([^\"]+)\"""")
    private val COMPLETED_AT_REGEX = Regex("""Completed At:\s*(\S+)""")
    private val SAVED_IMAGE_PATH_REGEX = Regex(
        """(?:Generated image is saved at|file://)\s*(/[A-Za-z0-9._/\-\s\u4E00-\u9FFF]+?\.(?:png|jpe?g|webp))""",
        RegexOption.IGNORE_CASE
    )
    private val ABS_IMAGE_PATH_REGEX = Regex(
        """(/[A-Za-z0-9._/\-\u4E00-\u9FFF]+?\.(?:png|jpe?g|webp))""",
        RegexOption.IGNORE_CASE
    )

    private fun isImageGenToolName(name: String): Boolean {
        val n = name.trim().lowercase()
        return n.contains("generate_image") ||
            n.contains("generateimage") ||
            n.contains("nano_banana") ||
            n.contains("imagen") ||
            n.contains("submit_image") ||
            n.contains("image_gen")
    }

    private fun parseInputObject(raw: String): JSONObject? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching { JSONObject(trimmed) }.getOrNull()
    }

    private fun unquote(raw: String): String {
        var s = raw.replace(Regex("""\n?<truncated\s+\d+\s+bytes>.*$""", RegexOption.DOT_MATCHES_ALL), "").trim()
        if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = runCatching { JSONArray("[$s]").optString(0, s) }
                .getOrDefault(s.substring(1, s.length - 1))
                .trim()
        } else {
            if (s.startsWith("\\\"")) s = s.removePrefix("\\\"")
            else if (s.startsWith("\"")) s = s.removePrefix("\"")
            if (s.endsWith("\\\"")) s = s.removeSuffix("\\\"")
            else if (s.endsWith("\"")) s = s.removeSuffix("\"")
        }
        return s.trim()
    }

    fun isInvokeSubagentTool(tc: AssistantBlock.ToolCallBlock): Boolean {
        return tc.title.contains("invoke_subagent", ignoreCase = true) ||
            tc.output.contains("Created the following subagent") ||
            (tc.input.contains("\"TypeName\"") && tc.input.contains("\"Prompt\""))
    }

    fun extractRoleFromInput(tc: AssistantBlock.ToolCallBlock): String {
        val inObj = parseInputObject(tc.input) ?: return ""
        return inObj.optString("Role", "").let(::unquote).trim()
    }

    fun extractPromptPrefix(tc: AssistantBlock.ToolCallBlock): String {
        val inObj = parseInputObject(tc.input) ?: return ""
        return inObj.optString("Prompt", "").let(::unquote).trim().take(36)
    }

    suspend fun readParentSubagents(mode: ExecutionMode, sessionId: String): List<SubagentRef> =
        withContext(Dispatchers.IO) {
            val cleanId = sessionId.trim()
            if (!Regex("^[A-Za-z0-9_-]{4,80}$").matches(cleanId)) return@withContext emptyList()
            val home = if (mode == ExecutionMode.ROOT) "/data/adb/agy-root" else "/data/user/0/com.antigravity.mobile/files"
            val path = "$home/.gemini/antigravity-cli/brain/$cleanId/.system_generated/logs/transcript.jsonl"
            val raw = readTranscriptTail(mode, path).getOrDefault("")
            if (raw.isBlank()) return@withContext emptyList()

            val out = mutableListOf<SubagentRef>()
            val pending = ArrayDeque<Triple<String, String, String>>()
            raw.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (!trimmed.startsWith("{")) return@forEach
                val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return@forEach
                when (obj.optString("type")) {
                    "PLANNER_RESPONSE" -> {
                        obj.optJSONArray("tool_calls")?.let { tcs ->
                            for (i in 0 until tcs.length()) {
                                val tcObj = tcs.optJSONObject(i) ?: continue
                                if (tcObj.optString("name", "").trim() == "invoke_subagent") {
                                    val argsObj = tcObj.optJSONObject("args")
                                    val role = argsObj?.optString("Role", "")?.let(::unquote)?.trim().orEmpty()
                                    val typeName = argsObj?.optString("TypeName", "")?.let(::unquote)?.trim().orEmpty()
                                    val prompt = argsObj?.optString("Prompt", "")?.let(::unquote)?.trim().orEmpty()
                                    pending.addLast(Triple(role, typeName, prompt))
                                }
                            }
                        }
                    }
                    "GENERIC" -> {
                        val content = obj.optString("content", "")
                        if (content.contains("Created the following subagent")) {
                            val unesc = content.replace("\\\"", "\"")
                            val cId = CONV_ID_REGEX.find(unesc)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                            if (cId.isNotEmpty()) {
                                val lPath = LOG_URI_REGEX.find(unesc)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                                val meta = if (pending.isNotEmpty()) pending.removeFirst() else Triple("", "", "")
                                out += SubagentRef(
                                    conversationId = cId,
                                    role = meta.first.ifBlank { AppI18n.tr("子智能体", "Subagent") },
                                    typeName = meta.second,
                                    prompt = meta.third,
                                    logPath = lPath
                                )
                            }
                        }
                    }
                }
            }
            out
        }

    fun parseSubagentRef(tc: AssistantBlock.ToolCallBlock): SubagentRef? {
        if (!isInvokeSubagentTool(tc)) return null
        val out = tc.output.replace("\\\"", "\"")
        val convId = CONV_ID_REGEX.find(out)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (convId.isEmpty()) return null
        val logPath = LOG_URI_REGEX.find(out)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val inObj = parseInputObject(tc.input)
        val role = inObj?.optString("Role", "")?.let(::unquote)?.trim().orEmpty()
            .ifBlank { AppI18n.tr("子智能体", "Subagent") }
        val typeName = inObj?.optString("TypeName", "")?.let(::unquote)?.trim().orEmpty()
        val prompt = inObj?.optString("Prompt", "")?.let(::unquote)?.trim().orEmpty()
        return SubagentRef(
            conversationId = convId,
            role = role,
            typeName = typeName,
            prompt = prompt,
            logPath = logPath
        )
    }

    private fun parseIsoMs(raw: String): Long {
        val s = raw.trim()
        if (s.isEmpty()) return 0L
        return runCatching { java.time.Instant.parse(s).toEpochMilli() }
            .recoverCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }
            .getOrDefault(0L)
    }

    private fun shellEscape(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

    private fun resolveLogPath(mode: ExecutionMode, ref: SubagentRef): String {
        val cleanId = ref.conversationId.trim()
        val home = if (mode == ExecutionMode.ROOT) "/data/adb/agy-root" else "/data/user/0/com.antigravity.mobile/files"
        val candidate = ref.logPath.removePrefix("file://").trim()
        return if (candidate.startsWith("/") && !candidate.contains("..") && candidate.contains(cleanId)) {
            candidate
        } else {
            "$home/.gemini/antigravity-cli/brain/$cleanId/.system_generated/logs/transcript.jsonl"
        }
    }

    private fun readTranscriptTail(mode: ExecutionMode, path: String): Result<String> = runCatching {
        require(path.startsWith("/") && !path.contains("..")) { AppI18n.tr("无效日志路径", "Invalid log path") }
        val direct = File(path)
        if (direct.isFile && direct.canRead()) {
            val len = direct.length()
            if (len <= 600_000L) return@runCatching direct.readText()
            java.io.RandomAccessFile(direct, "r").use { raf ->
                val start = (len - 500_000L).coerceAtLeast(0L)
                raf.seek(start)
                val buf = ByteArray((len - start).toInt())
                raf.readFully(buf)
                return@runCatching String(buf, Charsets.UTF_8).substringAfter('\n', "")
            }
        }
        if (mode != ExecutionMode.ROOT) {
            error(AppI18n.tr("暂无读取子智能体日志权限", "No permission to read subagent logs"))
        }
        val cmd = "if [ -f ${shellEscape(path)} ]; then tail -c 500000 ${shellEscape(path)}; else echo __MISSING__; fi"
        val p = ProcessBuilder("/system/bin/su", "-c", cmd).redirectErrorStream(false).start()
        val out = p.inputStream.bufferedReader(Charsets.UTF_8).readText()
        val ok = p.waitFor(8, TimeUnit.SECONDS)
        if (!ok) {
            p.destroyForcibly()
            error(AppI18n.tr("读取子智能体日志超时", "Timed out reading subagent logs"))
        }
        if (out.trim() == "__MISSING__") error(AppI18n.tr("日志文件尚未生成", "Log file not generated yet"))
        out
    }

    private fun summarizeToolCall(tc: JSONObject): Pair<String, String> {
        val name = tc.optString("name", "").trim()
        val argsObj = tc.optJSONObject("args")
        val rawArgs = argsObj?.toString().orEmpty()
        val title = when (name) {
            "search_web" -> AppI18n.tr("搜索网页", "Search web")
            "read_file" -> AppI18n.tr("读取文件", "Read file")
            "run_command" -> AppI18n.tr("执行命令", "Run command")
            "edit_file" -> AppI18n.tr("编辑文件", "Edit file")
            "write_file" -> AppI18n.tr("写入文件", "Write file")
            "send_message" -> AppI18n.tr("汇报结果", "Send message")
            "generate_image" -> AppI18n.tr("生成图片", "Generate image")
            "call_mcp_tool" -> {
                val tn = argsObj?.optString("ToolName", "")?.let(::unquote).orEmpty()
                if (tn.isNotBlank()) "MCP · $tn" else AppI18n.tr("调用 MCP", "Call MCP")
            }
            else -> name.ifBlank { AppI18n.tr("调用工具", "Call tool") }
        }
        val snippet = when {
            argsObj == null -> rawArgs
            argsObj.has("query") -> unquote(argsObj.optString("query", ""))
            argsObj.has("Path") -> unquote(argsObj.optString("Path", "")).substringAfterLast('/')
            argsObj.has("Prompt") -> unquote(argsObj.optString("Prompt", ""))
            argsObj.has("prompt") -> unquote(argsObj.optString("prompt", ""))
            argsObj.has("toolSummary") -> unquote(argsObj.optString("toolSummary", ""))
            argsObj.has("CommandLine") -> unquote(argsObj.optString("CommandLine", ""))
            argsObj.has("Message") -> unquote(argsObj.optString("Message", ""))
            argsObj.has("Arguments") -> unquote(argsObj.optString("Arguments", ""))
            else -> rawArgs
        }.replace(Regex("""\s+"""), " ").trim().take(360)
        return title to snippet
    }

    suspend fun readSnapshot(mode: ExecutionMode, ref: SubagentRef): SubagentSnapshot =
        withContext(Dispatchers.IO) {
            val path = resolveLogPath(mode, ref)
            val rawRes = readTranscriptTail(mode, path)
            val isImageGenSubagent = ref.typeName.contains("image-generator", ignoreCase = true) ||
                ref.typeName.contains("image_gen", ignoreCase = true)
            if (rawRes.isFailure) {
                val placeholderImgs = if (isImageGenSubagent) {
                    listOf(
                        SubagentImageGenItem(
                            key = "sub_${ref.conversationId}_init",
                            prompt = ref.prompt.take(90),
                            isRunning = true,
                            isError = false,
                            imagePaths = emptyList()
                        )
                    )
                } else emptyList()
                return@withContext SubagentSnapshot(
                    conversationId = ref.conversationId,
                    role = ref.role,
                    typeName = ref.typeName,
                    prompt = ref.prompt,
                    latestSummary = rawRes.exceptionOrNull()?.message ?: AppI18n.tr("启动中…", "Starting…"),
                    imageGenItems = placeholderImgs,
                    error = rawRes.exceptionOrNull()?.message
                )
            }
            val raw = rawRes.getOrDefault("")
            val steps = mutableListOf<SubagentStep>()
            val pendingNested = ArrayDeque<Triple<String, String, String>>()
            val imageGenItems = mutableListOf<SubagentImageGenItem>()
            val pendingImageGenIndices = ArrayDeque<Int>()
            var minStartMs = Long.MAX_VALUE
            var maxEndMs = 0L
            var completed = false
            var latestSummary = AppI18n.tr("运行中…", "Running…")
            var lastPlannerContent = ""
            var lastType = ""
            var lastStatus = ""
            var lastError = ""
            var lastIdx = -1
            var lastTs = 0L

            if (ref.prompt.isNotBlank()) {
                steps += SubagentStep(
                    id = "task-prompt",
                    kind = SubagentStepKind.TASK,
                    title = AppI18n.tr("分配任务", "Assigned task"),
                    detail = ref.prompt
                )
            }

            raw.lineSequence().forEachIndexed { lineIdx, line ->
                val trimmed = line.trim()
                if (!trimmed.startsWith("{")) return@forEachIndexed
                val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return@forEachIndexed
                val type = obj.optString("type")
                val status = obj.optString("status").uppercase()
                val errMsg = obj.optString("error", "").trim()
                val idx = obj.optInt("step_index", lineIdx)
                val ts = parseIsoMs(obj.optString("created_at", ""))
                lastType = type
                lastStatus = status
                lastError = errMsg
                lastIdx = idx
                lastTs = ts
                if (ts > 0L) {
                    minStartMs = minOf(minStartMs, ts)
                    maxEndMs = maxOf(maxEndMs, ts)
                }

                when (type) {
                    "PLANNER_RESPONSE" -> {
                        val thinking = obj.optString("thinking", "").trim()
                        if (thinking.isNotEmpty()) {
                            val firstLine = thinking.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                            steps += SubagentStep(
                                id = "think-$idx",
                                kind = SubagentStepKind.THINKING,
                                title = firstLine.take(64).ifBlank { AppI18n.tr("思考中", "Thinking") },
                                detail = thinking,
                                timestampMs = ts
                            )
                            latestSummary = AppI18n.tr("思考：${firstLine.take(36)}", "Thinking: ${firstLine.take(36)}")
                        }
                        val tcs = obj.optJSONArray("tool_calls")
                        if (tcs != null && tcs.length() > 0) {
                            for (i in 0 until tcs.length()) {
                                val tcObj = tcs.optJSONObject(i) ?: continue
                                val tcName = tcObj.optString("name", "").trim()
                                val argsObj = tcObj.optJSONObject("args")
                                if (tcName == "invoke_subagent") {
                                    val nRole = argsObj?.optString("Role", "")?.let(::unquote)?.trim().orEmpty()
                                    val nType = argsObj?.optString("TypeName", "")?.let(::unquote)?.trim().orEmpty()
                                    val nPrompt = argsObj?.optString("Prompt", "")?.let(::unquote)?.trim().orEmpty()
                                    pendingNested.addLast(Triple(nRole, nType, nPrompt))
                                }
                                if (isImageGenToolName(tcName)) {
                                    val imgPrompt = argsObj?.optString("Prompt", "")?.let(::unquote)?.trim()
                                        ?.ifBlank { null }
                                        ?: argsObj?.optString("prompt", "")?.let(::unquote)?.trim()?.ifBlank { null }
                                        ?: ref.prompt.take(90)
                                    val itemIdx = imageGenItems.size
                                    imageGenItems += SubagentImageGenItem(
                                        key = "sub_${ref.conversationId}_img_${idx}_$i",
                                        prompt = imgPrompt.take(120),
                                        isRunning = true,
                                        isError = false,
                                        imagePaths = emptyList()
                                    )
                                    pendingImageGenIndices.addLast(itemIdx)
                                }
                                val (tTitle, tDetail) = summarizeToolCall(tcObj)
                                steps += SubagentStep(
                                    id = "tool-$idx-$i",
                                    kind = SubagentStepKind.TOOL,
                                    title = tTitle,
                                    detail = tDetail,
                                    timestampMs = ts
                                )
                                latestSummary = if (tDetail.isNotBlank()) "$tTitle：${tDetail.take(30)}" else tTitle
                            }
                        }
                        val content = obj.optString("content", "").trim()
                        if (content.isNotEmpty()) {
                            lastPlannerContent = content
                            steps += SubagentStep(
                                id = "reply-$idx",
                                kind = SubagentStepKind.REPLY,
                                title = AppI18n.tr("子智能体回复", "Subagent reply"),
                                detail = content,
                                timestampMs = ts
                            )
                            latestSummary = content.lineSequence().firstOrNull { it.isNotBlank() }?.take(42).orEmpty()
                        }
                    }
                    "GENERIC" -> {
                        val content = obj.optString("content", "")
                        val compStr = COMPLETED_AT_REGEX.find(content)?.groupValues?.getOrNull(1)
                        val compMs = compStr?.let(::parseIsoMs) ?: 0L
                        if (compMs > maxEndMs) maxEndMs = compMs
                        if (content.contains("Created the following subagent")) {
                            val unesc = content.replace("\\\"", "\"")
                            val cId = CONV_ID_REGEX.find(unesc)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                            if (cId.isNotEmpty()) {
                                val lPath = LOG_URI_REGEX.find(unesc)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                                val meta = if (pendingNested.isNotEmpty()) pendingNested.removeFirst() else Triple("", "", "")
                                val nestedRef = SubagentRef(
                                    conversationId = cId,
                                    role = meta.first.ifBlank { AppI18n.tr("孙智能体", "Nested subagent") },
                                    typeName = meta.second,
                                    prompt = meta.third,
                                    logPath = lPath
                                )
                                steps += SubagentStep(
                                    id = "nested-$idx-$cId",
                                    kind = SubagentStepKind.STATUS,
                                    title = AppI18n.tr("已开启子智能体：${nestedRef.role}", "Spawned subagent: ${nestedRef.role}"),
                                    detail = "",
                                    timestampMs = if (compMs > 0L) compMs else ts,
                                    nestedSubagent = nestedRef
                                )
                                latestSummary = AppI18n.tr("已派生：${nestedRef.role}", "Spawned: ${nestedRef.role}")
                            }
                        } else if (content.contains("Message sent to \"")) {
                            completed = true
                            steps += SubagentStep(
                                id = "done-$idx",
                                kind = SubagentStepKind.STATUS,
                                title = AppI18n.tr("已将结果汇报给主对话", "Reported result to main chat"),
                                detail = "",
                                timestampMs = if (compMs > 0L) compMs else ts
                            )
                        } else {
                            val cleanBody = content
                                .replace(Regex("""^(Created At|Completed At):.*(\r?\n)?""", RegexOption.MULTILINE), "")
                                .trim()
                            val foundPaths = linkedSetOf<String>()
                            if (cleanBody.contains("Generated image is saved at", ignoreCase = true) || pendingImageGenIndices.isNotEmpty()) {
                                SAVED_IMAGE_PATH_REGEX.findAll(cleanBody).forEach { m ->
                                    foundPaths += m.groupValues[1].trim()
                                }
                                if (foundPaths.isEmpty()) {
                                    ABS_IMAGE_PATH_REGEX.findAll(cleanBody).forEach { m ->
                                        foundPaths += m.groupValues[1].trim()
                                    }
                                }
                                obj.optJSONArray("media")?.let { mArr ->
                                    for (mi in 0 until mArr.length()) {
                                        val mUri = mArr.optJSONObject(mi)?.optString("uri", "")
                                            ?.removePrefix("file://")?.trim().orEmpty()
                                        if (mUri.startsWith("/") && Regex("""\.(png|jpe?g|webp)$""", RegexOption.IGNORE_CASE).containsMatchIn(mUri)) {
                                            foundPaths += mUri
                                        }
                                    }
                                }
                            }
                            if (pendingImageGenIndices.isNotEmpty()) {
                                val targetIdx = pendingImageGenIndices.removeFirst()
                                val prev = imageGenItems[targetIdx]
                                val hasErr = status == "ERROR" || status == "FAILED" ||
                                    (foundPaths.isEmpty() && Regex("""\b(error|failed|503|429|unavailable|exhausted)\b""", RegexOption.IGNORE_CASE).containsMatchIn(cleanBody))
                                imageGenItems[targetIdx] = prev.copy(
                                    isRunning = false,
                                    isError = hasErr && foundPaths.isEmpty(),
                                    imagePaths = foundPaths.toList()
                                )
                            } else if (foundPaths.isNotEmpty()) {
                                imageGenItems += SubagentImageGenItem(
                                    key = "sub_${ref.conversationId}_res_$idx",
                                    prompt = ref.prompt.take(90),
                                    isRunning = false,
                                    isError = false,
                                    imagePaths = foundPaths.toList()
                                )
                            }
                            if (cleanBody.isNotEmpty()) {
                                steps += SubagentStep(
                                    id = "res-$idx",
                                    kind = SubagentStepKind.RESULT,
                                    title = AppI18n.tr("工具返回", "Tool output"),
                                    detail = cleanBody.take(320),
                                    timestampMs = if (compMs > 0L) compMs else ts
                                )
                            }
                        }
                    }
                }
            }

            val isCancel = lastError.contains("cancel", ignoreCase = true) ||
                lastError.contains("kill", ignoreCase = true)
            val isKilled = !completed && (
                (lastType == "PLANNER_RESPONSE" && (lastStatus == "ERROR" || lastStatus == "CANCELED")) ||
                    (lastStatus == "CANCELED") ||
                    (lastStatus == "ERROR" && isCancel)
                )
            if (isKilled) {
                val label = if (isCancel) AppI18n.tr("已 kill", "Killed") else AppI18n.tr("运行出错", "Error")
                steps += SubagentStep(
                    id = "killed-$lastIdx",
                    kind = SubagentStepKind.STATUS,
                    title = label,
                    detail = lastError.take(240),
                    timestampMs = lastTs,
                    isError = true
                )
                latestSummary = label
            } else if (completed && lastPlannerContent.isNotBlank()) {
                latestSummary = lastPlannerContent.lineSequence().firstOrNull { it.isNotBlank() }?.take(42).orEmpty()
            } else if (completed) {
                latestSummary = AppI18n.tr("已完成并汇报给主对话", "Completed and reported to main chat")
            }

            val dur = if (minStartMs != Long.MAX_VALUE && maxEndMs >= minStartMs) {
                (maxEndMs - minStartMs).coerceAtLeast(1000L)
            } else 0L

            val finalImageGenItems = when {
                imageGenItems.isNotEmpty() -> imageGenItems.map { item ->
                    if (item.isRunning && (isKilled || completed)) {
                        item.copy(
                            isRunning = false,
                            isError = item.imagePaths.isEmpty()
                        )
                    } else item
                }
                isImageGenSubagent && !completed && !isKilled -> listOf(
                    SubagentImageGenItem(
                        key = "sub_${ref.conversationId}_init",
                        prompt = ref.prompt.take(90),
                        isRunning = true,
                        isError = false,
                        imagePaths = emptyList()
                    )
                )
                isImageGenSubagent && isKilled -> listOf(
                    SubagentImageGenItem(
                        key = "sub_${ref.conversationId}_init",
                        prompt = ref.prompt.take(90),
                        isRunning = false,
                        isError = true,
                        imagePaths = emptyList()
                    )
                )
                else -> emptyList()
            }

            SubagentSnapshot(
                conversationId = ref.conversationId,
                role = ref.role,
                typeName = ref.typeName,
                prompt = ref.prompt,
                isCompleted = completed,
                isKilled = isKilled,
                stepCount = steps.count { it.kind == SubagentStepKind.TOOL || it.kind == SubagentStepKind.REPLY },
                durationMs = dur,
                latestSummary = latestSummary.ifBlank { if (completed) AppI18n.tr("已完成", "Completed") else AppI18n.tr("运行中…", "Running…") },
                steps = steps,
                imageGenItems = finalImageGenItems
            )
        }
}
