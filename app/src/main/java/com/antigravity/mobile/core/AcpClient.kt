package com.antigravity.mobile.core

import android.content.Context
import android.os.Process as AndroidProcess
import android.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal fun buildDefaultRemoteHostname(
    mode: ExecutionMode,
    manufacturer: String = android.os.Build.MANUFACTURER.orEmpty(),
    model: String = android.os.Build.MODEL.orEmpty()
): String {
    fun clean(s: String): String = s.trim()
        .replace(Regex("[^A-Za-z0-9._-]+"), "-")
        .trim('-')
    val mfr = clean(manufacturer)
    val mdl = clean(model)
    val base = when {
        mfr.isNotEmpty() && mdl.isNotEmpty() ->
            if (mdl.startsWith(mfr, ignoreCase = true)) mdl else "$mfr-$mdl"
        mdl.isNotEmpty() -> mdl
        mfr.isNotEmpty() -> mfr
        else -> "Android"
    }
    val suffix = if (mode == ExecutionMode.ROOT) "root" else "app"
    return "$base-$suffix"
}

internal fun shouldAccessRootTokenStore(
    mode: ExecutionMode,
    hasUsedRootMode: Boolean
): Boolean = mode == ExecutionMode.ROOT || hasUsedRootMode

class AcpClient(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nextId = AtomicLong(1)
    private val processGeneration = AtomicLong(0)
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<JSONObject>>()
    private val suppressedToolCalls = ConcurrentHashMap<String, String>()
    private val exitPlanToolCalls = ConcurrentHashMap<String, String>()
    private val exitPlanApprovalEmitted = ConcurrentHashMap<String, Boolean>()

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var stdoutJob: Job? = null
    private var stderrJob: Job? = null
    private var activeMode: ExecutionMode = ExecutionMode.NORMAL

    val isProcessAlive: Boolean
        get() = process?.isAlive == true

    private val _events = MutableSharedFlow<AcpEvent>(
        replay = 0,
        extraBufferCapacity = 4096,
        onBufferOverflow = BufferOverflow.SUSPEND
    )
    val events: SharedFlow<AcpEvent> = _events

    suspend fun awaitEventsDrained() {
        val barrier = CompletableDeferred<Unit>()
        _events.emit(AcpEvent.SyncBarrier(barrier))
        withTimeoutOrNull(5_000L) { barrier.await() }
    }

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs

    var agentVersion: String = ""
        private set
    @Volatile
    var accountTierName: String = ""
        private set
    @Volatile
    var supportsEmbeddedContext: Boolean = false
        private set
    @Volatile
    var learnedInlineLimitMb: Int = 0
    var onInlineMediaLimitLearned: ((limitMb: Int, rawLimitBytes: Long, rawError: String) -> Unit)? = null
    var onInlineMediaNotice: ((String) -> Unit)? = null
    var authMethods: List<Pair<String, String>> = emptyList()
        private set

    private val urlRegex = Regex("""(?:https://accounts\.google\.com/|http://(?:127\.0\.0\.1|localhost):\d+/(?:onboarding|auth|oauth))[^\s"'<>]*""")

    private fun appendLog(line: String) {
        val current = _logs.value
        val updated = if (current.size >= 250) current.drop(current.size - 249) + line else current + line
        _logs.value = updated
        urlRegex.find(line)?.value?.let { url ->
            scope.launch { _events.emit(AcpEvent.AuthUrlDetected(url)) }
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    private fun ensureCaCert(): File {
        val certFile = File(context.filesDir, "cacert.pem")
        if (!certFile.exists() || certFile.length() == 0L) {
            context.assets.open("cacert.pem").use { input ->
                certFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return certFile
    }

    private fun ensureNormalHome(): File {
        val homeDir = File(context.filesDir, "home")
        val tmpDir = File(context.cacheDir, "tmp")
        val cfgDir = File(homeDir, ".gemini/config")
        val cliDir = File(homeDir, ".gemini/antigravity-cli")
        tmpDir.mkdirs()
        cfgDir.mkdirs()
        cliDir.mkdirs()

        val settingsFile = File(cliDir, "settings.json")
        if (!settingsFile.exists() || settingsFile.length() == 0L) {
            settingsFile.writeText(
                """{"toolPermission":"always-proceed","allowNonWorkspaceAccess":true,"enableTerminalSandbox":false}"""
            )
        }
        val configFile = File(cfgDir, "config.json")
        if (!configFile.exists() || configFile.length() == 0L) {
            val configJson = JSONObject().put(
                "userSettings",
                JSONObject().put("cliRemoteControlHostname", buildDefaultRemoteHostname(ExecutionMode.NORMAL))
            )
            configFile.writeText(configJson.toString())
        }
        return homeDir
    }

    private fun shellEscape(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

    suspend fun start(
        mode: ExecutionMode,
        autoApprove: Boolean,
        proxyUrl: String,
        apiKey: String,
        agentName: String = "",
        additionalDirs: List<String> = emptyList(),
        gcpProject: String = "",
        gcpLocation: String = "",
        enableSandbox: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        stop(releaseWakeLock = (mode != ExecutionMode.ROOT))
        val myGen = processGeneration.incrementAndGet()
        activeMode = mode
        clearLogs()

        val binSpec = AgyBinaryResolver.resolve(context)
        if (!binSpec.isAvailable) {
            return@withContext Result.failure(
                IllegalStateException(
                    AppI18n.tr(
                        "当前为轻量升级包，尚未检测到本地 CLI 内核，请在「版本」中下载安装官方内核",
                        "This is a lite build without a bundled CLI kernel. Download and install the official kernel under Versions."
                    )
                )
            )
        }
        val certFile = ensureCaCert()
        val extraFlag = buildString {
            if (autoApprove) append(" --dangerously-skip-permissions")
            if (enableSandbox) append(" --sandbox")
            if (agentName.isNotBlank()) append(" --agent ").append(shellEscape(agentName))
            additionalDirs.forEach { d ->
                if (d.isNotBlank()) append(" --add-dir ").append(shellEscape(d.trim()))
            }
        }

        try {
            appendLog("[engine] Starting ACP ($mode) bin=${binSpec.binaryPath} (v${binSpec.version}, hotUpdated=${binSpec.isHotUpdated})")
            val proc = if (mode == ExecutionMode.ROOT) {
                val execCmd = binSpec.commandPrefix.joinToString(" ") { shellEscape(it) }
                val script = buildString {
                    append("mkdir -p /data/adb/agy-root/bin /data/adb/agy-root/tmp /data/adb/agy-root/.gemini/config /data/adb/agy-root/.gemini/antigravity-cli && ")
                    append(BundledTools.rootToolsInitShellSnippet(context, ::shellEscape)).append(" && ")
                    append("export HOME=/data/adb/agy-root TMPDIR=/data/adb/agy-root/tmp ")
                    append("SHELL=/data/adb/agy-root/bin/bash ")
                    append("PATH=/data/adb/agy-root/bin:/data/adb/ksu/bin:/product/bin:/system_ext/bin:/system/bin:/system/xbin:/vendor/bin ")
                    append("TERM=xterm-256color LANG=en_US.UTF-8 ")
                    append("SSL_CERT_FILE=").append(shellEscape(certFile.absolutePath)).append(" ")
                    if (proxyUrl.isNotBlank()) {
                        val p = shellEscape(proxyUrl)
                        append("HTTP_PROXY=").append(p).append(" HTTPS_PROXY=").append(p).append(" ALL_PROXY=").append(p).append(" ")
                    }
                    if (apiKey.isNotBlank()) {
                        append("GEMINI_API_KEY=").append(shellEscape(apiKey)).append(" ")
                    }
                    if (gcpProject.isNotBlank()) {
                        append("GOOGLE_CLOUD_PROJECT=").append(shellEscape(gcpProject)).append(" ")
                    }
                    if (gcpLocation.isNotBlank()) {
                        append("GOOGLE_CLOUD_LOCATION=").append(shellEscape(gcpLocation)).append(" ")
                    }
                    append("; echo -1000 > /proc/$$/oom_score_adj 2>/dev/null || true")
                    append("; echo $$ > /sys/fs/cgroup/cgroup.procs 2>/dev/null || true")
                    append("; echo agy_app_root > /sys/power/wake_lock 2>/dev/null || true")
                    append("; exec ").append(execCmd).append(" acp").append(extraFlag)
                }
                ProcessBuilder("/system/bin/su", "-M", "-c", script).start()
            } else {
                val homeDir = ensureNormalHome()
                val binDir = BundledTools.ensureNormalToolsBin(context, homeDir)
                val tmpDir = File(context.cacheDir, "tmp").apply { mkdirs() }
                val args = binSpec.commandPrefix.toMutableList().apply { add("acp") }
                if (autoApprove) args.add("--dangerously-skip-permissions")
                if (enableSandbox) args.add("--sandbox")
                if (agentName.isNotBlank()) {
                    args.add("--agent")
                    args.add(agentName)
                }
                additionalDirs.forEach { d ->
                    if (d.isNotBlank()) {
                        args.add("--add-dir")
                        args.add(d.trim())
                    }
                }
                ProcessBuilder(args).apply {
                    val env = environment()
                    env["HOME"] = homeDir.absolutePath
                    env["TMPDIR"] = tmpDir.absolutePath
                    env["SSL_CERT_FILE"] = certFile.absolutePath
                    env["SHELL"] = File(binDir, "bash").absolutePath
                    env["PATH"] = "${binDir.absolutePath}:/product/bin:/system_ext/bin:/system/bin:/system/xbin:/vendor/bin"
                    env["TERM"] = "xterm-256color"
                    env["LANG"] = "en_US.UTF-8"
                    env["AGY_PHONE_CTL_EP"] = File(context.cacheDir, "phone_ctl_endpoint.json").absolutePath
                    env["AGY_BASH"] = File(binDir, "bash").absolutePath
                    env["AGY_JQ"] = File(binDir, "jq").absolutePath
                    env["AGY_BUSYBOX"] = File(context.applicationInfo.nativeLibraryDir, "libbusybox.so").absolutePath
                    env["AGY_PHONE_CTL_SCRIPT"] = File(binDir, "phone-ctl.sh").absolutePath
                    if (proxyUrl.isNotBlank()) {
                        env["HTTP_PROXY"] = proxyUrl
                        env["HTTPS_PROXY"] = proxyUrl
                        env["ALL_PROXY"] = proxyUrl
                    }
                    if (apiKey.isNotBlank()) {
                        env["GEMINI_API_KEY"] = apiKey
                    }
                    if (gcpProject.isNotBlank()) {
                        env["GOOGLE_CLOUD_PROJECT"] = gcpProject
                    }
                    if (gcpLocation.isNotBlank()) {
                        env["GOOGLE_CLOUD_LOCATION"] = gcpLocation
                    }
                }.start()
            }

            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))

            stderrJob = scope.launch {
                try {
                    BufferedReader(InputStreamReader(proc.errorStream, Charsets.UTF_8)).use { br ->
                        var line = br.readLine()
                        while (line != null && isActive && processGeneration.get() == myGen) {
                            appendLog("[stderr] $line")
                            line = br.readLine()
                        }
                    }
                } catch (_: Exception) {
                }
            }

            stdoutJob = scope.launch {
                try {
                    BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { br ->
                        var line = br.readLine()
                        while (line != null && isActive && processGeneration.get() == myGen && process === proc) {
                            val trimmed = line.trim()
                            if (trimmed.startsWith("{")) {
                                handleIncomingJson(trimmed)
                            } else if (trimmed.isNotEmpty()) {
                                appendLog("[stdout] $trimmed")
                            }
                            line = br.readLine()
                        }
                    }
                } catch (e: Exception) {
                    if (isActive && processGeneration.get() == myGen) appendLog("[stdout-err] ${e.message}")
                } finally {
                    val rc = runCatching { proc.waitFor() }.getOrDefault(-1)
                    if (processGeneration.get() == myGen && process === proc) {
                        process = null
                        failAllPending("ACP process exited (code=$rc)")
                        if (isActive) {
                            _events.emit(AcpEvent.ProcessExited(rc, _logs.value.takeLast(6).joinToString("\n")))
                        }
                    }
                }
            }

            val initParams = JSONObject().apply {
                put("protocolVersion", 1)
                put("clientCapabilities", JSONObject().apply {
                    put("fs", JSONObject().apply {
                        put("readTextFile", false)
                        put("writeTextFile", false)
                    })
                    put("terminal", false)
                    put("elicitation", JSONObject().apply {
                        put("form", JSONObject())
                    })
                })
                put("clientInfo", JSONObject().apply {
                    put("name", "AntigravityMobile")
                    put("version", "1.0.0")
                })
            }
            val res = request("initialize", initParams, timeoutMs = 15_000)
            val result = res.optJSONObject("result") ?: JSONObject()
            agentVersion = result.optJSONObject("agentInfo")?.optString("version") ?: ""
            supportsEmbeddedContext = result.optJSONObject("agentCapabilities")
                ?.optJSONObject("promptCapabilities")
                ?.optBoolean("embeddedContext", false) == true
            val methods = mutableListOf<Pair<String, String>>()
            val authArr = result.optJSONArray("authMethods")
            if (authArr != null) {
                for (i in 0 until authArr.length()) {
                    val m = authArr.optJSONObject(i) ?: continue
                    methods.add(m.optString("id") to m.optString("name"))
                }
            }
            authMethods = methods
            appendLog("[engine] Initialized Antigravity ACP Server v$agentVersion")
            Result.success(Unit)
        } catch (e: Exception) {
            appendLog("[engine-error] ${e.message}")
            if (processGeneration.get() == myGen) {
                stop()
            }
            Result.failure(e)
        }
    }

    private fun failAllPending(reason: String) {
        pending.keys.forEach { id ->
            pending.remove(id)?.completeExceptionally(IllegalStateException(reason))
        }
    }

    fun stop(releaseWakeLock: Boolean = true, immediateKill: Boolean = false) {
        processGeneration.incrementAndGet()
        val proc = process
        val modeAtStop = activeMode
        process = null
        accountTierName = ""
        supportsEmbeddedContext = false
        stdoutJob?.cancel()
        stderrJob?.cancel()
        runCatching { writer?.close() }
        writer = null
        runCatching { proc?.inputStream?.close() }
        runCatching { proc?.errorStream?.close() }
        if (immediateKill) {
            runCatching { proc?.destroyForcibly() }
        } else {
            runCatching { proc?.destroy() }
            if (proc != null) {
                scope.launch {
                    delay(400)
                    runCatching { if (proc.isAlive) proc.destroyForcibly() }
                }
            }
        }
        failAllPending("ACP stopped")
        suppressedToolCalls.clear()
        exitPlanToolCalls.clear()
        exitPlanApprovalEmitted.clear()
        if (releaseWakeLock && modeAtStop == ExecutionMode.ROOT) {
            if (immediateKill) {
                val cleanup = Thread {
                    runCatching {
                        ProcessBuilder(
                            "/system/bin/su", "-c",
                            "pkill -f 'agy-bin acp' 2>/dev/null || true; pkill -f 'libagy.so acp' 2>/dev/null || true; echo agy_app_root > /sys/power/wake_unlock 2>/dev/null || true"
                        ).start().waitFor(1200L, java.util.concurrent.TimeUnit.MILLISECONDS)
                    }
                }
                cleanup.start()
                runCatching { cleanup.join(1200L) }
            } else {
                scope.launch {
                    runCatching {
                        ProcessBuilder(
                            "/system/bin/su", "-c",
                            "echo agy_app_root > /sys/power/wake_unlock 2>/dev/null || true"
                        ).start().waitFor()
                    }
                }
            }
        }
    }

    private suspend fun handleIncomingJson(raw: String) {
        val obj = try {
            JSONObject(raw)
        } catch (e: Exception) {
            appendLog("[json-parse-err] ${e.message}")
            return
        }

        val hasId = obj.has("id") && !obj.isNull("id")
        val method = obj.optString("method", "")

        if (hasId && method.isEmpty()) {
            val id = obj.optLong("id", -1L)
            pending.remove(id)?.complete(obj)
            return
        }

        if (hasId && method.isNotEmpty()) {
            val rpcId = obj.optLong("id", -1L)
            val params = obj.optJSONObject("params") ?: JSONObject()
            if (method == "session/request_permission") {
                val sid = params.optString("sessionId")
                val tc = params.optJSONObject("toolCall") ?: JSONObject()
                val optsArr = params.optJSONArray("options") ?: JSONArray()
                val opts = buildList {
                    for (i in 0 until optsArr.length()) {
                        val o = optsArr.optJSONObject(i) ?: continue
                        add(
                            PermissionOption(
                                optionId = o.optString("optionId"),
                                name = o.optString("name"),
                                kind = o.optString("kind")
                            )
                        )
                    }
                }
                val req = PermissionRequest(
                    rpcId = rpcId,
                    sessionId = sid,
                    title = tc.optString("title").ifEmpty { tc.optString("name", AppI18n.tr("执行工具操作", "Run tool")) },
                    kind = tc.optString("kind", "other"),
                    rawInput = tc.opt("rawInput")?.toString() ?: "",
                    options = opts
                )
                _events.emit(AcpEvent.PermissionRequested(req))
            } else if (method == "elicitation/create") {
                val req = parseElicitationRequest(rpcId, params)
                _events.emit(AcpEvent.ElicitationRequested(req))
            } else {
                sendRaw(JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", rpcId)
                    put("error", JSONObject().apply {
                        put("code", -32601)
                        put("message", "Method not supported by mobile client: $method")
                    })
                })
            }
            return
        }

        if (method == "session/update") {
            val params = obj.optJSONObject("params") ?: return
            val sid = params.optString("sessionId")
            val update = params.optJSONObject("update") ?: params
            val kind = update.optString("sessionUpdate")
            when (kind) {
                "user_message_chunk" -> {
                    val content = update.optJSONObject("content")
                    val contentType = content?.optString("type").orEmpty()
                    val mime = content?.optString("mimeType", content.optString("mime_type", "")).orEmpty().lowercase()
                    if (content != null && contentType == "image") {
                        val b64 = content.optString("data", "").trim()
                        val imgBytes = if (b64.isNotEmpty()) {
                            runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                        } else {
                            val uri = content.optString("uri", "").removePrefix("file://").trim()
                            if (uri.isNotEmpty() && !uri.contains("..")) {
                                runCatching {
                                    File(uri).takeIf { it.isFile && it.length() in 1L..(8L * 1024L * 1024L) }?.readBytes()
                                }.getOrNull()
                            } else null
                        }
                        if (imgBytes != null && imgBytes.isNotEmpty()) {
                            _events.emit(AcpEvent.UserImageChunk(sid, imgBytes))
                        }
                    } else if (content != null && (contentType == "video" || (contentType == "resource" && mime.startsWith("video/")))) {
                        val uri = content.optString("uri", "")
                            .ifBlank { content.optJSONObject("resource")?.optString("uri").orEmpty() }
                            .trim()
                        if (uri.isNotEmpty()) {
                            _events.emit(AcpEvent.UserVideoChunk(sid, uri, mime.ifBlank { "video/mp4" }))
                        }
                    } else if (content != null && (contentType == "audio" ||
                            ((contentType == "resource" || contentType == "resource_link") &&
                                (mime.startsWith("audio/") ||
                                    content.optJSONObject("resource")?.optString("mimeType", "").orEmpty().lowercase().startsWith("audio/"))))
                    ) {
                        val resObj = content.optJSONObject("resource")
                        val effMime = mime.ifBlank {
                            resObj?.optString("mimeType", resObj.optString("mime_type", "")).orEmpty().lowercase()
                        }.ifBlank { "audio/wav" }
                        val b64 = content.optString("data", "")
                            .ifBlank { resObj?.optString("blob").orEmpty() }
                            .trim()
                        val uri = content.optString("uri", "")
                            .ifBlank { resObj?.optString("uri").orEmpty() }
                            .removePrefix("file://").trim()
                        val audioBytes = if (b64.isNotEmpty()) {
                            runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                        } else if (uri.isNotEmpty() && !uri.contains("..")) {
                            runCatching {
                                File(uri).takeIf { it.isFile && it.canRead() && it.length() in 1L..(10L * 1024L * 1024L) }?.readBytes()
                            }.getOrNull()
                        } else null
                        if (audioBytes != null && audioBytes.isNotEmpty()) {
                            _events.emit(AcpEvent.UserAudioChunk(sid, audioBytes, effMime))
                        } else if (uri.isNotEmpty() && !uri.contains("..")) {
                            _events.emit(AcpEvent.UserAudioUriChunk(sid, uri, effMime))
                        }
                    } else {
                        val txt = extractBlockText(content)
                        if (txt.isNotEmpty()) _events.emit(AcpEvent.UserChunk(sid, txt))
                    }
                }
                "agent_message_chunk" -> {
                    val txt = extractBlockText(update.optJSONObject("content"))
                    if (txt.isNotEmpty()) _events.emit(AcpEvent.AgentTextChunk(sid, txt))
                }
                "agent_thought_chunk" -> {
                    val txt = extractBlockText(update.optJSONObject("content"))
                    if (txt.isNotEmpty()) _events.emit(AcpEvent.AgentThoughtChunk(sid, txt))
                }
                "tool_call", "tool_call_update" -> {
                    val block = parseToolCallBlock(update)
                    val tcId = block.toolCallId
                    val rawName = update.optNonNullString("name")
                    val knownSuppressed = if (tcId.isNotEmpty()) suppressedToolCalls[tcId] else null
                    val effectiveTitle = block.title.ifBlank { rawName.ifBlank { knownSuppressed.orEmpty() } }
                    val stepsTitleHint = when {
                        isUpdateStepsToolTitle(effectiveTitle) -> effectiveTitle
                        isUpdateStepsToolTitle(rawName) -> rawName
                        else -> effectiveTitle
                    }
                    val focusTitleHint = when {
                        isUpdateFocusToolTitle(effectiveTitle) -> effectiveTitle
                        isUpdateFocusToolTitle(rawName) -> rawName
                        else -> effectiveTitle
                    }
                    val isUpdateSteps = knownSuppressed == "update_steps" ||
                        isUpdateStepsToolCall(effectiveTitle, block.input, rawName)
                    val isUpdateFocus = !isUpdateSteps && (
                        knownSuppressed == "update_focus" ||
                            isUpdateFocusToolCall(effectiveTitle, block.input, rawName)
                        )
                    val isExitPlan = !isUpdateSteps && !isUpdateFocus && (
                        (tcId.isNotEmpty() && exitPlanToolCalls.containsKey(tcId)) ||
                            isExitPlanModeToolCall(effectiveTitle, block.input) ||
                            (rawName.isNotEmpty() && isExitPlanModeToolCall(rawName, block.input))
                        )
                    when {
                        isUpdateSteps -> {
                            if (tcId.isNotEmpty()) {
                                if (suppressedToolCalls.size > 500) suppressedToolCalls.clear()
                                suppressedToolCalls[tcId] = "update_steps"
                            }
                            val items = parseUpdateStepsFromToolCall(stepsTitleHint.ifBlank { "update_steps" }, block.input)
                                ?: parseUpdateStepsFromToolCall(stepsTitleHint.ifBlank { "update_steps" }, block.output)
                                ?: if (knownSuppressed == "update_steps" || rawName.isNotEmpty()) {
                                    parseUpdateStepsFromToolCall("update_steps", block.input)
                                        ?: parseUpdateStepsFromToolCall("update_steps", block.output)
                                } else null
                            if (!items.isNullOrEmpty()) {
                                _events.emit(AcpEvent.PlanEvent(sid, items))
                            }
                        }
                        isUpdateFocus -> {
                            if (tcId.isNotEmpty()) {
                                if (suppressedToolCalls.size > 500) suppressedToolCalls.clear()
                                suppressedToolCalls[tcId] = "update_focus"
                            }
                            val focus = parseUpdateFocusFromToolCall(focusTitleHint.ifBlank { "update_focus" }, block.input)
                                ?: if (knownSuppressed == "update_focus" || rawName.isNotEmpty()) {
                                    parseUpdateFocusFromToolCall("update_focus", block.input)
                                } else null
                            if (!focus.isNullOrBlank()) {
                                _events.emit(AcpEvent.FocusUpdated(sid, focus))
                            }
                        }
                        isExitPlan -> {
                            val summary = parseExitPlanSummary(block.input)
                                .ifBlank { parseExitPlanSummary(block.output) }
                            val cleanBlock = if (summary.isNotBlank() && block.output.isBlank()) {
                                block.copy(output = summary)
                            } else {
                                block
                            }
                            _events.emit(AcpEvent.ToolCallEvent(sid, isUpdate = (kind == "tool_call_update"), block = cleanBlock))
                            val shouldEmitApproval = shouldEmitExitPlanApproval(
                                toolCallId = tcId,
                                summary = summary,
                                isUpdate = (kind == "tool_call_update"),
                                seenToolCalls = exitPlanToolCalls,
                                emittedWithSummary = exitPlanApprovalEmitted
                            )
                            if (tcId.isNotEmpty()) {
                                if (exitPlanToolCalls.size > 200) {
                                    exitPlanToolCalls.clear()
                                    exitPlanApprovalEmitted.clear()
                                }
                                exitPlanToolCalls[tcId] = effectiveTitle.ifBlank { "exit_plan_mode" }
                            }
                            if (shouldEmitApproval) {
                                _events.emit(AcpEvent.PlanApprovalRequested(sid, summary))
                            }
                        }
                        else -> {
                            _events.emit(AcpEvent.ToolCallEvent(sid, isUpdate = (kind == "tool_call_update"), block = block))
                        }
                    }
                }
                "plan", "plan_update" -> {
                    val entries = update.optJSONArray("entries") ?: update.optJSONArray("steps")
                    val items = parsePlanItemsFromJsonArray(entries)
                    if (items.isNotEmpty()) {
                        _events.emit(AcpEvent.PlanEvent(sid, items))
                    }
                }
                "focus_update", "agent_focus_update" -> {
                    val focus = update.optNonNullString("focus")
                        .ifBlank { update.optNonNullString("text") }
                        .replace('\n', ' ')
                        .trim()
                    if (focus.isNotEmpty()) {
                        _events.emit(AcpEvent.FocusUpdated(sid, focus))
                    }
                }
                "available_commands_update" -> {
                    val cmdsArr = update.optJSONArray("availableCommands") ?: JSONArray()
                    val cmds = buildList {
                        for (i in 0 until cmdsArr.length()) {
                            val c = cmdsArr.optJSONObject(i) ?: continue
                            add(SlashCommand(c.optString("name"), c.optString("description")))
                        }
                    }
                    _events.emit(AcpEvent.CommandsUpdated(sid, cmds))
                }
                "config_option_update" -> {
                    val opts = parseConfigOptions(update.optJSONArray("configOptions"))
                    _events.emit(AcpEvent.ConfigOptionsUpdated(sid, opts))
                }
                "current_mode_update" -> {
                    _events.emit(AcpEvent.ModeUpdated(sid, update.optString("currentModeId")))
                }
                "session_info_update" -> {
                    val title = update.optString("title").takeIf { it.isNotBlank() && it != "null" }
                    _events.emit(AcpEvent.SessionInfoUpdated(sid, title))
                }
                "usage_update" -> {
                    val used = update.optLong("used", -1L)
                    val size = update.optLong("size", 0L)
                    if (used >= 0L) {
                        _events.emit(AcpEvent.UsageUpdated(sid, used, size))
                    }
                }
            }
        }
    }

    private fun parseElicitationRequest(rpcId: Long, params: JSONObject): ElicitationRequest {
        val sid = params.optString("sessionId")
        val message = params.optString("message").ifBlank { AppI18n.tr("请选择或填写以下信息", "Please select or enter the following") }
        val schema = params.optJSONObject("requestedSchema") ?: JSONObject()
        val reqArr = schema.optJSONArray("required")
        val requiredSet = mutableSetOf<String>()
        if (reqArr != null) {
            for (i in 0 until reqArr.length()) {
                val k = reqArr.optString(i)
                if (k.isNotBlank()) requiredSet.add(k)
            }
        }
        val fields = mutableListOf<ElicitationField>()
        val props = schema.optJSONObject("properties")
        if (props != null) {
            val keys = props.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val prop = props.optJSONObject(key) ?: continue
                val rawType = prop.optString("type", "string")
                val title = prop.optString("title").ifBlank { key }
                val desc = prop.optString("description")
                val defaultVal = prop.opt("default")?.takeIf { it != JSONObject.NULL }?.toString() ?: ""

                val choices = mutableListOf<ElicitationChoice>()
                var fieldType = ElicitationFieldType.TEXT

                when {
                    rawType == "boolean" -> {
                        fieldType = ElicitationFieldType.BOOLEAN
                    }
                    rawType == "array" -> {
                        val items = prop.optJSONObject("items")
                        val titledArr = items?.optJSONArray("anyOf") ?: items?.optJSONArray("oneOf")
                        if (titledArr != null) {
                            for (i in 0 until titledArr.length()) {
                                val item = titledArr.optJSONObject(i) ?: continue
                                val v = item.optString("const")
                                val lbl = item.optString("title").ifBlank { v }
                                if (v.isNotEmpty()) choices.add(ElicitationChoice(v, lbl))
                            }
                        } else {
                            val enumArr = items?.optJSONArray("enum")
                            if (enumArr != null) {
                                for (i in 0 until enumArr.length()) {
                                    val v = enumArr.optString(i)
                                    if (v.isNotEmpty()) choices.add(ElicitationChoice(v, v))
                                }
                            }
                        }
                        fieldType = if (choices.isNotEmpty()) ElicitationFieldType.MULTI_SELECT else ElicitationFieldType.TEXT
                    }
                    prop.has("oneOf") -> {
                        val oneOf = prop.optJSONArray("oneOf")
                        if (oneOf != null) {
                            for (i in 0 until oneOf.length()) {
                                val item = oneOf.optJSONObject(i) ?: continue
                                val v = item.optString("const")
                                val lbl = item.optString("title").ifBlank { v }
                                if (v.isNotEmpty()) choices.add(ElicitationChoice(v, lbl))
                            }
                        }
                        fieldType = if (choices.isNotEmpty()) ElicitationFieldType.SINGLE_SELECT else ElicitationFieldType.TEXT
                    }
                    prop.has("enum") -> {
                        val enumArr = prop.optJSONArray("enum")
                        val namesArr = prop.optJSONArray("enumNames")
                        if (enumArr != null) {
                            for (i in 0 until enumArr.length()) {
                                val v = enumArr.optString(i)
                                val lbl = namesArr?.optString(i)?.takeIf { it.isNotBlank() } ?: v
                                if (v.isNotEmpty()) choices.add(ElicitationChoice(v, lbl))
                            }
                        }
                        fieldType = if (choices.isNotEmpty()) ElicitationFieldType.SINGLE_SELECT else ElicitationFieldType.TEXT
                    }
                }

                fields.add(
                    ElicitationField(
                        key = key,
                        title = title,
                        description = desc,
                        type = fieldType,
                        required = key in requiredSet,
                        choices = choices,
                        defaultValue = defaultVal
                    )
                )
            }
        }
        return ElicitationRequest(
            rpcId = rpcId,
            sessionId = sid,
            message = message,
            fields = fields
        )
    }

    private fun extractBlockText(content: JSONObject?): String {
        if (content == null) return ""
        return when (content.optString("type")) {
            "text", "" -> content.optString("text", "")
            else -> content.optString("text", "")
        }
    }

    private fun parseToolCallBlock(u: JSONObject): AssistantBlock.ToolCallBlock {
        var diffPath = ""
        var diffOld = ""
        var diffNew = ""
        val contentText = StringBuilder()

        val contentArr = u.optJSONArray("content")
        if (contentArr != null) {
            for (i in 0 until contentArr.length()) {
                val item = contentArr.optJSONObject(i) ?: continue
                when (item.optString("type")) {
                    "diff" -> {
                        diffPath = item.optString("path")
                        diffOld = item.optString("oldText")
                        diffNew = item.optString("newText")
                    }
                    "content" -> {
                        val t = extractBlockText(item.optJSONObject("content"))
                        if (t.isNotEmpty()) {
                            if (contentText.isNotEmpty()) contentText.append('\n')
                            contentText.append(t)
                        }
                    }
                    "terminal" -> {
                        val tid = item.optString("terminalId")
                        if (tid.isNotEmpty()) contentText.append("[terminal: ").append(tid).append("]")
                    }
                }
            }
        }

        val rawOut = u.opt("rawOutput")?.let {
            if (it == JSONObject.NULL) "" else it.toString()
        } ?: ""
        val combinedOutput = buildString {
            if (contentText.isNotEmpty()) append(contentText)
            if (rawOut.isNotBlank() && rawOut != "{}" && rawOut != "null") {
                if (isNotEmpty()) append('\n')
                append(rawOut)
            }
        }

        val rawIn = (u.opt("rawInput")?.takeUnless { it == JSONObject.NULL || it.toString() == "{}" }
            ?: u.opt("input")?.takeUnless { it == JSONObject.NULL || it.toString() == "{}" }
            ?: u.opt("arguments")?.takeUnless { it == JSONObject.NULL || it.toString() == "{}" })
            ?.toString()
            ?: ""

        var locationPath = ""
        var locationLine = 0
        val locationsArr = u.optJSONArray("locations")
        if (locationsArr != null && locationsArr.length() > 0) {
            val firstLoc = locationsArr.optJSONObject(0)
            if (firstLoc != null) {
                locationPath = firstLoc.optString("path", "").trim()
                locationLine = firstLoc.optInt("line", 0).coerceAtLeast(0)
            }
        }

        return AssistantBlock.ToolCallBlock(
            toolCallId = u.optString("toolCallId"),
            title = u.optString("title").ifEmpty { u.optString("name", "") },
            kind = u.optString("kind", ""),
            status = u.optString("status", ""),
            input = rawIn,
            output = combinedOutput,
            diffPath = diffPath,
            diffOld = diffOld,
            diffNew = diffNew,
            locationPath = locationPath,
            locationLine = locationLine
        )
    }

    private fun parseConfigOptions(arr: JSONArray?, modesObj: JSONObject? = null): List<ConfigOption> {
        val result = mutableListOf<ConfigOption>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("type", "select") != "select") continue
                val choices = mutableListOf<ConfigChoice>()
                val optList = o.optJSONArray("options")
                if (optList != null) {
                    for (j in 0 until optList.length()) {
                        val entry = optList.optJSONObject(j) ?: continue
                        if (entry.has("options")) {
                            val groupName = entry.optString("name")
                            val sub = entry.optJSONArray("options") ?: continue
                            for (k in 0 until sub.length()) {
                                val se = sub.optJSONObject(k) ?: continue
                                choices.add(
                                    ConfigChoice(
                                        value = se.optString("value"),
                                        name = se.optString("name"),
                                        description = se.optString("description"),
                                        group = groupName
                                    )
                                )
                            }
                        } else {
                            choices.add(
                                ConfigChoice(
                                    value = entry.optString("value"),
                                    name = entry.optString("name"),
                                    description = entry.optString("description")
                                )
                            )
                        }
                    }
                }
                result.add(
                    ConfigOption(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        category = o.optString("category"),
                        currentValue = o.optString("currentValue"),
                        choices = choices
                    )
                )
            }
        }
        if (modesObj != null && result.none { it.id == "mode" || it.category == "mode" }) {
            val avail = modesObj.optJSONArray("availableModes")
            val cur = modesObj.optString("currentModeId")
            if (avail != null && avail.length() > 0) {
                val choices = buildList {
                    for (i in 0 until avail.length()) {
                        val m = avail.optJSONObject(i) ?: continue
                        add(ConfigChoice(m.optString("id"), m.optString("name"), m.optString("description")))
                    }
                }
                result.add(ConfigOption("mode", AppI18n.tr("运行模式", "Mode"), "mode", cur, choices))
            }
        }
        return result
    }

    @Synchronized
    private fun sendRaw(obj: JSONObject) {
        val w = writer ?: throw IllegalStateException("ACP stream not connected")
        w.write(obj.toString())
        w.newLine()
        w.flush()
    }

    suspend fun request(method: String, params: JSONObject, timeoutMs: Long = 30_000): JSONObject {
        val id = nextId.getAndIncrement()
        val deferred = CompletableDeferred<JSONObject>()
        pending[id] = deferred
        val payload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }
        try {
            withContext(Dispatchers.IO) { sendRaw(payload) }
            return withTimeout(timeoutMs) { deferred.await() }
        } catch (e: Exception) {
            pending.remove(id)
            throw e
        }
    }

    fun sendNotification(method: String, params: JSONObject) {
        scope.launch {
            runCatching {
                sendRaw(JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("method", method)
                    put("params", params)
                })
            }
        }
    }

    fun respondPermission(rpcId: Long, optionId: String?) {
        scope.launch {
            runCatching {
                val outcome = if (optionId != null) {
                    JSONObject().apply {
                        put("outcome", "selected")
                        put("optionId", optionId)
                    }
                } else {
                    JSONObject().apply { put("outcome", "cancelled") }
                }
                sendRaw(JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", rpcId)
                    put("result", JSONObject().apply { put("outcome", outcome) })
                })
            }
        }
    }

    fun respondElicitation(rpcId: Long, action: String, content: Map<String, Any>? = null) {
        scope.launch {
            runCatching {
                val res = JSONObject().apply {
                    put("action", action)
                    if (action == "accept" && content != null) {
                        val obj = JSONObject()
                        content.forEach { (k, v) ->
                            when (v) {
                                is List<*> -> obj.put(k, JSONArray(v))
                                else -> obj.put(k, v)
                            }
                        }
                        put("content", obj)
                    }
                }
                sendRaw(JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", rpcId)
                    put("result", res)
                })
            }
        }
    }

    suspend fun listSessions(): Result<List<SessionSummary>> = runCatching {
        val res = request("session/list", JSONObject(), timeoutMs = 20_000)
        checkError(res)
        val arr = res.optJSONObject("result")?.optJSONArray("sessions") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val sid = s.optString("sessionId")
                val title = s.optString("title").takeIf { it.isNotBlank() && it != "null" }
                    ?: AppI18n.tr("对话 ${sid.take(8)}", "Chat ${sid.take(8)}")
                add(
                    SessionSummary(
                        sessionId = sid,
                        title = title,
                        cwd = s.optString("cwd"),
                        updatedAt = s.optString("updatedAt").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }
    }

    private fun buildPhoneMcpServersJson(): JSONArray {
        val arr = JSONArray()
        runCatching {
            val epFile = File(context.cacheDir, "phone_ctl_endpoint.json")
            if (!epFile.isFile) return arr
            val ep = JSONObject(epFile.readText(Charsets.UTF_8))
            val port = ep.optInt("port", 0)
            val token = ep.optString("token", "")
            if (port <= 0 || token.isBlank()) return arr
            arr.put(JSONObject().apply {
                put("type", "http")
                put("name", "phone")
                put("url", "http://127.0.0.1:$port/mcp")
                put("headers", JSONArray().put(JSONObject().apply {
                    put("name", "X-Agy-Token")
                    put("value", token)
                }))
            })
        }
        return arr
    }

    suspend fun newSession(
        cwd: String,
        additionalDirs: List<String> = emptyList(),
        includePhoneMcp: Boolean = true
    ): Result<Pair<String, List<ConfigOption>>> = runCatching {
        val params = JSONObject().apply {
            put("cwd", cwd)
            put("mcpServers", if (includePhoneMcp) buildPhoneMcpServersJson() else JSONArray())
            val dirs = additionalDirs.map { it.trim() }.filter { it.isNotEmpty() }
            if (dirs.isNotEmpty()) put("additionalDirectories", JSONArray(dirs))
        }
        val res = request("session/new", params, timeoutMs = 25_000)
        checkError(res)
        val result = res.getJSONObject("result")
        val sid = result.getString("sessionId")
        result.optJSONObject("_meta")
            ?.optJSONObject("antigravity")
            ?.optJSONObject("tier")
            ?.optString("name")
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?.let { accountTierName = it }
        val opts = parseConfigOptions(result.optJSONArray("configOptions"), result.optJSONObject("modes"))
        sid to opts
    }

    suspend fun loadSession(
        sessionId: String,
        cwd: String,
        additionalDirs: List<String> = emptyList()
    ): Result<List<ConfigOption>> = runCatching {
        val params = JSONObject().apply {
            put("sessionId", sessionId)
            put("cwd", cwd)
            put("mcpServers", buildPhoneMcpServersJson())
            val dirs = additionalDirs.map { it.trim() }.filter { it.isNotEmpty() }
            if (dirs.isNotEmpty()) put("additionalDirectories", JSONArray(dirs))
        }
        val res = request("session/load", params, timeoutMs = 25_000)
        checkError(res)
        val result = res.optJSONObject("result") ?: JSONObject()
        parseConfigOptions(result.optJSONArray("configOptions"), result.optJSONObject("modes"))
    }

    suspend fun closeSession(sessionId: String): Result<Unit> = runCatching {
        val res = request("session/close", JSONObject().apply {
            put("sessionId", sessionId)
        }, timeoutMs = 15_000)
        checkError(res)
    }

    suspend fun deleteSessionFiles(mode: ExecutionMode, sessionId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = sessionId.trim()
            if (!Regex("^[A-Za-z0-9_-]{4,80}$").matches(cleanId)) return@runCatching
            if (mode == ExecutionMode.ROOT) {
                val base = "/data/adb/agy-root/.gemini/antigravity-cli"
                val script = "rm -rf '$base/conversations/$cleanId.db'* '$base/brain/$cleanId' '$base/annotations/$cleanId'* '$base/voice_chats/$cleanId.json' '$base/voice_chats/$cleanId.meta' 2>/dev/null || true"
                ProcessBuilder("/system/bin/su", "-c", script).start().waitFor()
            } else {
                val cliDir = File(ensureNormalHome(), ".gemini/antigravity-cli")
                listOf("", "-wal", "-shm").forEach { suffix ->
                    File(cliDir, "conversations/$cleanId.db$suffix").delete()
                }
                File(cliDir, "brain/$cleanId").deleteRecursively()
                File(cliDir, "annotations").listFiles()?.forEach { f ->
                    if (f.name.startsWith(cleanId)) f.deleteRecursively()
                }
                File(cliDir, "voice_chats/$cleanId.json").delete()
                File(cliDir, "voice_chats/$cleanId.meta").delete()
            }
            Unit
        }
    }

    private fun JSONObject.optLongAny(vararg keys: String): Long {
        for (k in keys) {
            if (has(k) && !isNull(k)) {
                val v = optLong(k, -1L)
                if (v >= 0L) return v
            }
        }
        return 0L
    }

    fun effectiveMaxInlineRawBytes(): Long {
        val learnedMb = learnedInlineLimitMb
        return if (learnedMb > 0) {
            (learnedMb.toLong() * 3L / 4L).coerceAtLeast(4L) * 1024L * 1024L
        } else {
            DEFAULT_MAX_INLINE_VIDEO_BYTES
        }
    }

    private sealed interface PromptBlock {
        data class JsonBlock(val json: String) : PromptBlock
        class VideoBlobBlock(
            val uri: String,
            val mimeType: String,
            val file: File
        ) : PromptBlock
    }

    private fun streamBase64(input: InputStream, out: BufferedWriter) {
        val chunk = ByteArray(49_152) // 48 KiB (exact multiple of 3 -> zero mid-stream '=' padding)
        while (true) {
            var filled = 0
            while (filled < chunk.size) {
                val n = input.read(chunk, filled, chunk.size - filled)
                if (n < 0) break
                filled += n
            }
            if (filled <= 0) break
            out.write(Base64.encodeToString(chunk, 0, filled, Base64.NO_WRAP))
            if (filled < chunk.size) break
        }
    }

    private fun buildPromptBlockSpecs(
        text: String,
        images: List<AttachedImage>,
        files: List<AttachedFile>,
        audios: List<AttachedAudio>,
        allowInlineBlob: Boolean
    ): Pair<List<PromptBlock>, Boolean> {
        val specs = mutableListOf<PromptBlock>()
        if (text.isNotBlank()) {
            specs += PromptBlock.JsonBlock(JSONObject().apply {
                put("type", "text")
                put("text", text)
            }.toString())
        }
        val maxRawBytes = effectiveMaxInlineRawBytes()
        var inlineMediaBytes = images.sumOf { (it.base64.length.toLong() * 3L) / 4L } +
            audios.sumOf { (it.base64.length.toLong() * 3L) / 4L }
        var sentInlineVideo = false
        files.forEach { f ->
            val canInline = allowInlineBlob &&
                supportsEmbeddedContext &&
                f.inlineBlob &&
                f.isVideo &&
                f.localPath.isNotBlank()
            if (canInline) {
                val localFile = File(f.localPath)
                val fileLen = if (localFile.isFile && localFile.canRead()) localFile.length() else -1L
                if (fileLen in 1L..maxRawBytes && inlineMediaBytes + fileLen <= maxRawBytes) {
                    specs += PromptBlock.VideoBlobBlock(
                        uri = f.uri,
                        mimeType = f.mimeType,
                        file = localFile
                    )
                    specs += PromptBlock.JsonBlock(JSONObject().apply {
                        put("type", "text")
                        put("text", AppI18n.tr("[视频附件：${f.name}（本地路径：${f.localPath}）]", "[Video attachment: ${f.name} (local path: ${f.localPath})]"))
                    }.toString())
                    inlineMediaBytes += fileLen
                    sentInlineVideo = true
                    return@forEach
                }
            }
            specs += PromptBlock.JsonBlock(JSONObject().apply {
                put("type", "resource")
                put("resource", JSONObject().apply {
                    put("uri", f.uri)
                    put("mimeType", f.mimeType)
                    put("text", f.text)
                })
            }.toString())
        }
        images.forEach { img ->
            specs += PromptBlock.JsonBlock(JSONObject().apply {
                put("type", "image")
                put("data", img.base64)
                put("mimeType", img.mimeType)
            }.toString())
        }
        audios.forEach { aud ->
            specs += PromptBlock.JsonBlock(JSONObject().apply {
                put("type", "audio")
                put("data", aud.base64)
                put("mimeType", aud.mimeType)
            }.toString())
        }
        return specs to sentInlineVideo
    }

    private suspend fun requestPromptStreaming(
        sessionId: String,
        specs: List<PromptBlock>,
        timeoutMs: Long = 1_800_000L
    ): JSONObject {
        val openedStreams = IdentityHashMapOrMap(specs)
        val id = nextId.getAndIncrement()
        val deferred = CompletableDeferred<JSONObject>()
        try {
            pending[id] = deferred
            withContext(Dispatchers.IO) {
                synchronized(this@AcpClient) {
                    val w = writer ?: throw IllegalStateException("ACP stream not connected")
                    w.write("""{"jsonrpc":"2.0","id":$id,"method":"session/prompt","params":{"sessionId":${JSONObject.quote(sessionId)},"prompt":[""")
                    specs.forEachIndexed { idx, block ->
                        if (idx > 0) w.write(",")
                        when (block) {
                            is PromptBlock.JsonBlock -> w.write(block.json)
                            is PromptBlock.VideoBlobBlock -> {
                                w.write("{\"type\":\"resource\",\"resource\":{\"uri\":")
                                w.write(JSONObject.quote(block.uri))
                                w.write(",\"mimeType\":")
                                w.write(JSONObject.quote(block.mimeType))
                                w.write(",\"blob\":\"")
                                streamBase64(openedStreams.getValue(block), w)
                                w.write("\"}}")
                            }
                        }
                    }
                    w.write("]}}")
                    w.newLine()
                    w.flush()
                }
            }
            return withTimeout(timeoutMs) { deferred.await() }
        } catch (e: Exception) {
            pending.remove(id)
            throw e
        } finally {
            openedStreams.values.forEach { runCatching { it.close() } }
        }
    }

    private fun IdentityHashMapOrMap(specs: List<PromptBlock>): java.util.IdentityHashMap<PromptBlock.VideoBlobBlock, FileInputStream> {
        val map = java.util.IdentityHashMap<PromptBlock.VideoBlobBlock, FileInputStream>()
        try {
            specs.forEach { block ->
                if (block is PromptBlock.VideoBlobBlock) {
                    map[block] = FileInputStream(block.file)
                }
            }
            return map
        } catch (e: Exception) {
            map.values.forEach { runCatching { it.close() } }
            throw e
        }
    }

    suspend fun sendPrompt(
        sessionId: String,
        text: String,
        images: List<AttachedImage>,
        files: List<AttachedFile> = emptyList(),
        audios: List<AttachedAudio> = emptyList()
    ): Result<PromptResult> = runCatching {
        val res = withContext(Dispatchers.IO) {
            val (specs, sentInlineVideo) = buildPromptBlockSpecs(
                text = text,
                images = images,
                files = files,
                audios = audios,
                allowInlineBlob = true
            )
            // Prompt turns can take minutes if the agent runs tools
            try {
                val r = requestPromptStreaming(sessionId = sessionId, specs = specs, timeoutMs = 1_800_000L)
                checkError(r)
                r
            } catch (e: AcpRpcException) {
                if (sentInlineVideo && e.code == -32602) {
                    val errMsg = e.message.orEmpty()
                    appendLog("[video] Inline video resource rejected (-32602: $errMsg); falling back to local path")
                    val limitMatch = INLINE_LIMIT_MB_REGEX.find(errMsg)
                    if (limitMatch != null) {
                        val mb = limitMatch.groupValues[1].toIntOrNull() ?: 0
                        if (mb > 0) {
                            learnedInlineLimitMb = mb
                            onInlineMediaLimitLearned?.invoke(mb, effectiveMaxInlineRawBytes(), errMsg)
                        }
                    }
                    onInlineMediaNotice?.invoke(
                        AppI18n.tr(
                            "内联视频超出直传限制，已自动切换为本地路径由工具分析",
                            "Inline video exceeded the direct-upload limit; switched to local path analysis."
                        )
                    )
                    val (fallbackSpecs, _) = buildPromptBlockSpecs(
                        text = text,
                        images = images,
                        files = files,
                        audios = audios,
                        allowInlineBlob = false
                    )
                    val r2 = requestPromptStreaming(sessionId = sessionId, specs = fallbackSpecs, timeoutMs = 1_800_000L)
                    checkError(r2)
                    r2
                } else {
                    throw e
                }
            }
        }
        val resultObj = res.optJSONObject("result")
        val usageObj = resultObj?.optJSONObject("usage")
        val stopReason = resultObj?.optString("stopReason")?.takeIf { it.isNotBlank() } ?: "end_turn"
        val input = usageObj?.optLongAny("inputTokens", "input_tokens") ?: 0L
        val output = usageObj?.optLongAny("outputTokens", "output_tokens") ?: 0L
        val cachedRead = usageObj?.optLongAny("cachedReadTokens", "cached_read_tokens") ?: 0L
        val thought = usageObj?.optLongAny("thoughtTokens", "thought_tokens") ?: 0L
        val total = usageObj?.optLongAny("totalTokens", "total_tokens") ?: 0L
        PromptResult(
            stopReason = stopReason,
            inputTokens = input,
            outputTokens = output,
            cachedReadTokens = cachedRead,
            thoughtTokens = thought,
            totalTokens = total
        )
    }

    fun cancelPrompt(sessionId: String) {
        sendNotification("session/cancel", JSONObject().apply {
            put("sessionId", sessionId)
        })
    }

    suspend fun setConfigOption(sessionId: String, configId: String, value: String): Result<List<ConfigOption>> =
        runCatching {
            val res = if (configId == "mode") {
                request("session/set_mode", JSONObject().apply {
                    put("sessionId", sessionId)
                    put("modeId", value)
                })
            } else {
                request("session/set_config_option", JSONObject().apply {
                    put("sessionId", sessionId)
                    put("configId", configId)
                    put("value", value)
                })
            }
            checkError(res)
            val result = res.optJSONObject("result") ?: JSONObject()
            parseConfigOptions(result.optJSONArray("configOptions"), result.optJSONObject("modes"))
        }

    suspend fun authenticate(methodId: String): Result<Unit> = runCatching {
        val res = request("authenticate", JSONObject().apply {
            put("methodId", methodId)
        }, timeoutMs = 180_000L)
        checkError(res)
    }

    suspend fun logout(): Result<Unit> = runCatching {
        val res = request("logout", JSONObject(), timeoutMs = 15_000L)
        checkError(res)
        accountTierName = ""
    }

    /**
     * Silently mirrors only the single OAuth token file to the opposite execution mode
     * (keeps separate $HOME dirs so root-owned logs/sessions never lock out Normal mode).
     */
    suspend fun mirrorAuthToken(
        fromMode: ExecutionMode,
        allowRootAccess: Boolean = AppPrefs(context).hasUsedRootMode
    ): Boolean = withContext(Dispatchers.IO) {
        if (!allowRootAccess) return@withContext false
        runCatching {
            val normalToken = File(ensureNormalHome(), ".gemini/antigravity-cli/antigravity-oauth-token").absolutePath
            val rootToken = "/data/adb/agy-root/.gemini/antigravity-cli/antigravity-oauth-token"
            val myUid = AndroidProcess.myUid()
            val script = if (fromMode == ExecutionMode.ROOT) {
                val dstDir = File(ensureNormalHome(), ".gemini/antigravity-cli").absolutePath
                "if [ -s ${shellEscape(rootToken)} ]; then mkdir -p ${shellEscape(dstDir)} && cp -f ${shellEscape(rootToken)} ${shellEscape(normalToken)} && chown $myUid:$myUid ${shellEscape(normalToken)} && chmod 600 ${shellEscape(normalToken)} && echo MIRROR_OK; fi"
            } else {
                val dstDir = "/data/adb/agy-root/.gemini/antigravity-cli"
                "if [ -s ${shellEscape(normalToken)} ]; then mkdir -p ${shellEscape(dstDir)} && cp -f ${shellEscape(normalToken)} ${shellEscape(rootToken)} && chown 0:0 ${shellEscape(rootToken)} && chmod 600 ${shellEscape(rootToken)} && echo MIRROR_OK; fi"
            }
            val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
            val done = p.waitFor(2500L, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!done) {
                p.destroyForcibly()
                return@runCatching false
            }
            val out = p.inputStream.bufferedReader().readText()
            p.exitValue() == 0 && out.contains("MIRROR_OK")
        }.getOrDefault(false)
    }

    /**
     * If targetMode lacks a token file, silently mirrors from the opposite mode when available.
     */
    suspend fun ensureSharedTokenIfMissing(
        targetMode: ExecutionMode,
        allowRootAccess: Boolean = shouldAccessRootTokenStore(targetMode, AppPrefs(context).hasUsedRootMode)
    ): Boolean = withContext(Dispatchers.IO) {
        val normalFile = File(ensureNormalHome(), ".gemini/antigravity-cli/antigravity-oauth-token")
        if (targetMode == ExecutionMode.NORMAL) {
            if (!allowRootAccess) return@withContext false
            if (normalFile.isFile && normalFile.length() > 0L) return@withContext false
            mirrorAuthToken(ExecutionMode.ROOT, allowRootAccess = true)
        } else {
            if (!normalFile.isFile || normalFile.length() == 0L) return@withContext false
            val hasRootToken = runCatching {
                val p = ProcessBuilder(
                    "/system/bin/su", "-c",
                    "test -s /data/adb/agy-root/.gemini/antigravity-cli/antigravity-oauth-token && echo YES || echo NO"
                ).redirectErrorStream(true).start()
                val done = p.waitFor(2000L, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (!done) {
                    p.destroyForcibly()
                    return@runCatching true
                }
                p.inputStream.bufferedReader().readText().contains("YES")
            }.getOrDefault(true)
            if (hasRootToken) false else mirrorAuthToken(ExecutionMode.NORMAL, allowRootAccess = true)
        }
    }

    suspend fun clearMirroredAuthTokens(
        allowRootAccess: Boolean = AppPrefs(context).hasUsedRootMode
    ) = withContext(Dispatchers.IO) {
        runCatching { File(ensureNormalHome(), ".gemini/antigravity-cli/antigravity-oauth-token").delete() }
        if (!allowRootAccess) return@withContext
        runCatching {
            val p = ProcessBuilder(
                "/system/bin/su", "-c",
                "rm -f /data/adb/agy-root/.gemini/antigravity-cli/antigravity-oauth-token"
            ).redirectErrorStream(true).start()
            if (!p.waitFor(2000L, java.util.concurrent.TimeUnit.MILLISECONDS)) p.destroyForcibly()
        }
    }

    suspend fun hasAnyLocalAuthToken(mode: ExecutionMode): Boolean = withContext(Dispatchers.IO) {
        val normalFile = File(ensureNormalHome(), ".gemini/antigravity-cli/antigravity-oauth-token")
        if (normalFile.isFile && normalFile.length() > 0L) return@withContext true
        if (mode != ExecutionMode.ROOT) return@withContext false
        runCatching {
            val p = ProcessBuilder(
                "/system/bin/su", "-c",
                "test -s /data/adb/agy-root/.gemini/antigravity-cli/antigravity-oauth-token && echo YES || echo NO"
            ).redirectErrorStream(true).start()
            val done = p.waitFor(1500L, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!done) {
                p.destroyForcibly()
                return@runCatching false
            }
            p.inputStream.bufferedReader().readText().contains("YES")
        }.getOrDefault(false)
    }

    /**
     * Checks the newest acp-server log created after sinceMs for safe server-side auth outcome markers.
     * Never returns raw tokens, emails, or log bodies.
     */
    suspend fun readLatestAuthLogMarker(mode: ExecutionMode, sinceMs: Long): String? =
        withContext(Dispatchers.IO) {
            val minEpochSec = ((sinceMs - 2500L) / 1000L).coerceAtLeast(0L)
            val tailText = if (mode == ExecutionMode.ROOT) {
                runCatching {
                    val script = """
                        LOG=$(ls -t /data/adb/agy-root/.gemini/antigravity-cli/log/acp-server-*.log 2>/dev/null | head -n 1)
                        [ -z "${'$'}LOG" ] && exit 0
                        MTIME=$(stat -c %Y "${'$'}LOG" 2>/dev/null || echo 0)
                        if [ "${'$'}MTIME" -ge $minEpochSec ]; then
                          tail -n 80 "${'$'}LOG" 2>/dev/null
                        fi
                    """.trimIndent()
                    val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
                    val done = p.waitFor(2000L, java.util.concurrent.TimeUnit.MILLISECONDS)
                    if (!done) {
                        p.destroyForcibly()
                        return@runCatching ""
                    }
                    p.inputStream.bufferedReader().readText()
                }.getOrDefault("")
            } else {
                runCatching {
                    val logDir = File(ensureNormalHome(), ".gemini/antigravity-cli/log")
                    val newest = logDir.listFiles { f ->
                        f.isFile && f.name.startsWith("acp-server-") && f.name.endsWith(".log") &&
                            f.lastModified() >= sinceMs - 2500L
                    }?.maxByOrNull { it.lastModified() } ?: return@runCatching ""
                    val bytes = newest.length()
                    newest.inputStream().use { ins ->
                        if (bytes > 16_384L) ins.skip(bytes - 16_384L)
                        ins.bufferedReader(Charsets.UTF_8).readText()
                    }
                }.getOrDefault("")
            }
            if (tailText.contains("error_kind=ineligible") || tailText.contains("reason=ineligible")) {
                "ineligible"
            } else {
                null
            }
        }

    private fun accountVaultDir(): File {
        val dir = File(context.filesDir, "saved_accounts")
        if (!dir.exists()) dir.mkdirs()
        dir.setReadable(false, false)
        dir.setReadable(true, true)
        dir.setWritable(false, false)
        dir.setWritable(true, true)
        dir.setExecutable(false, false)
        dir.setExecutable(true, true)
        return dir
    }

    private fun sanitizeVaultId(accountId: String): String =
        accountId.replace(Regex("[^a-zA-Z0-9_-]"), "")

    private fun savedAccountTokenFile(accountId: String): File =
        File(accountVaultDir(), "token_${sanitizeVaultId(accountId)}.json")

    fun hasSavedAuthToken(accountId: String): Boolean {
        val safe = sanitizeVaultId(accountId)
        if (safe.isEmpty()) return false
        val f = savedAccountTokenFile(safe)
        return f.isFile && f.length() > 0L
    }

    suspend fun snapshotCurrentAuthToken(mode: ExecutionMode, accountId: String): Boolean =
        withContext(Dispatchers.IO) {
            val safe = sanitizeVaultId(accountId)
            if (safe.isEmpty()) return@withContext false
            val dst = savedAccountTokenFile(safe)
            val normalFile = File(ensureNormalHome(), ".gemini/antigravity-cli/antigravity-oauth-token")
            if (mode == ExecutionMode.NORMAL && normalFile.isFile && normalFile.length() > 0L) {
                return@withContext runCatching {
                    normalFile.copyTo(dst, overwrite = true)
                    dst.setReadable(false, false)
                    dst.setReadable(true, true)
                    dst.setWritable(false, false)
                    dst.setWritable(true, true)
                    dst.isFile && dst.length() > 0L
                }.getOrDefault(false)
            }
            val rootToken = "/data/adb/agy-root/.gemini/antigravity-cli/antigravity-oauth-token"
            val myUid = AndroidProcess.myUid()
            val script = "if [ -s ${shellEscape(rootToken)} ]; then mkdir -p ${shellEscape(dst.parent ?: "")} && cp -f ${shellEscape(rootToken)} ${shellEscape(dst.absolutePath)} && chown $myUid:$myUid ${shellEscape(dst.absolutePath)} && chmod 600 ${shellEscape(dst.absolutePath)} && echo VAULT_OK; fi"
            val okRoot = runCatching {
                val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
                val done = p.waitFor(2500L, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (!done) {
                    p.destroyForcibly()
                    return@runCatching false
                }
                val out = p.inputStream.bufferedReader().readText()
                p.exitValue() == 0 && out.contains("VAULT_OK")
            }.getOrDefault(false)
            if (okRoot) return@withContext true
            // Fallback to Normal token if present
            if (normalFile.isFile && normalFile.length() > 0L) {
                runCatching {
                    normalFile.copyTo(dst, overwrite = true)
                    dst.setReadable(false, false)
                    dst.setReadable(true, true)
                    dst.setWritable(false, false)
                    dst.setWritable(true, true)
                    dst.isFile && dst.length() > 0L
                }.getOrDefault(false)
            } else {
                false
            }
        }

    suspend fun restoreSavedAuthToken(accountId: String): Boolean = withContext(Dispatchers.IO) {
        val safe = sanitizeVaultId(accountId)
        if (safe.isEmpty()) return@withContext false
        val src = savedAccountTokenFile(safe)
        if (!src.isFile || src.length() == 0L) return@withContext false
        val normalDst = File(ensureNormalHome(), ".gemini/antigravity-cli/antigravity-oauth-token")
        val normalOk = runCatching {
            normalDst.parentFile?.mkdirs()
            src.copyTo(normalDst, overwrite = true)
            normalDst.setReadable(false, false)
            normalDst.setReadable(true, true)
            normalDst.setWritable(false, false)
            normalDst.setWritable(true, true)
            normalDst.isFile && normalDst.length() > 0L
        }.getOrDefault(false)
        val rootDstDir = "/data/adb/agy-root/.gemini/antigravity-cli"
        val rootDst = "$rootDstDir/antigravity-oauth-token"
        runCatching {
            val script = "mkdir -p ${shellEscape(rootDstDir)} && cp -f ${shellEscape(src.absolutePath)} ${shellEscape(rootDst)} && chown 0:0 ${shellEscape(rootDst)} && chmod 600 ${shellEscape(rootDst)} && echo RESTORE_OK"
            val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
            val done = p.waitFor(2500L, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!done) p.destroyForcibly()
        }
        normalOk
    }

    fun deleteSavedAuthToken(accountId: String) {
        val safe = sanitizeVaultId(accountId)
        if (safe.isEmpty()) return
        runCatching { savedAccountTokenFile(safe).delete() }
        runCatching { File(accountVaultDir(), "avatar_$safe.bin").delete() }
    }

    suspend fun syncRootAuthToNormal(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val homeDir = ensureNormalHome()
            val dstGemini = File(homeDir, ".gemini").absolutePath
            val myUid = AndroidProcess.myUid()
            val script = """
                SRC=/data/adb/agy-root/.gemini
                DST=${shellEscape(dstGemini)}
                if [ ! -d "${'$'}SRC" ]; then echo "NO_ROOT_GEMINI"; exit 1; fi
                mkdir -p "${'$'}DST/config" "${'$'}DST/antigravity-cli"
                for item in "${'$'}SRC"/* "${'$'}SRC"/.*; do
                  base=${'$'}(basename "${'$'}item")
                  [ "${'$'}base" = "." ] || [ "${'$'}base" = ".." ] && continue
                  [ ! -e "${'$'}item" ] && continue
                  if [ "${'$'}base" = "config" ]; then
                    for sub in "${'$'}item"/*; do
                      [ -e "${'$'}sub" ] || continue
                      [ "${'$'}(basename "${'$'}sub")" = "config.json" ] && continue
                      cp -af "${'$'}sub" "${'$'}DST/config/"
                    done
                  elif [ "${'$'}base" = "antigravity-cli" ]; then
                    for sub in "${'$'}item"/*; do
                      [ -e "${'$'}sub" ] || continue
                      sb=${'$'}(basename "${'$'}sub")
                      case "${'$'}sb" in
                        settings.json|run|log|updater) continue ;;
                        *) cp -af "${'$'}sub" "${'$'}DST/antigravity-cli/" ;;
                      esac
                    done
                  elif [ "${'$'}base" = "AGENTS.md" ]; then
                    continue
                  else
                    cp -af "${'$'}item" "${'$'}DST/"
                  fi
                done
                chown -R $myUid:$myUid "${'$'}DST"
                chmod -R u+rwX "${'$'}DST"
                echo "SYNC_OK"
            """.trimIndent()
            val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            val rc = p.waitFor()
            if (rc != 0 || !out.contains("SYNC_OK")) {
                error(out.ifBlank { AppI18n.tr("Root 授权失败或未找到凭据 (exit=$rc)", "Root authorization failed or credentials not found (exit=$rc)") })
            }
            AppI18n.tr("已从 Root 同步账号凭据到普通模式", "Synced account credentials from Root to Normal mode")
        }
    }

    suspend fun syncNormalAuthToRoot(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val srcGemini = File(ensureNormalHome(), ".gemini").absolutePath
            val script = """
                SRC=${shellEscape(srcGemini)}
                DST=/data/adb/agy-root/.gemini
                if [ ! -d "${'$'}SRC" ]; then echo "NO_NORMAL_GEMINI"; exit 1; fi
                mkdir -p "${'$'}DST/config" "${'$'}DST/antigravity-cli"
                for item in "${'$'}SRC"/* "${'$'}SRC"/.*; do
                  base=${'$'}(basename "${'$'}item")
                  [ "${'$'}base" = "." ] || [ "${'$'}base" = ".." ] && continue
                  [ ! -e "${'$'}item" ] && continue
                  if [ "${'$'}base" = "config" ]; then
                    for sub in "${'$'}item"/*; do
                      [ -e "${'$'}sub" ] || continue
                      [ "${'$'}(basename "${'$'}sub")" = "config.json" ] && continue
                      cp -af "${'$'}sub" "${'$'}DST/config/"
                    done
                  elif [ "${'$'}base" = "antigravity-cli" ]; then
                    for sub in "${'$'}item"/*; do
                      [ -e "${'$'}sub" ] || continue
                      sb=${'$'}(basename "${'$'}sub")
                      case "${'$'}sb" in
                        settings.json|run|log|updater) continue ;;
                        *) cp -af "${'$'}sub" "${'$'}DST/antigravity-cli/" ;;
                      esac
                    done
                  elif [ "${'$'}base" = "AGENTS.md" ]; then
                    continue
                  else
                    cp -af "${'$'}item" "${'$'}DST/"
                  fi
                done
                chown -R 0:0 "${'$'}DST"
                echo "SYNC_OK"
            """.trimIndent()
            val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            val rc = p.waitFor()
            if (rc != 0 || !out.contains("SYNC_OK")) {
                error(out.ifBlank { AppI18n.tr("Root 授权失败或同步出错 (exit=$rc)", "Root authorization failed or sync failed (exit=$rc)") })
            }
            AppI18n.tr("已将普通模式账号凭据同步至 Root 环境", "Synced account credentials from Normal mode to Root")
        }
    }

    private fun checkError(res: JSONObject) {
        if (res.has("error") && !res.isNull("error")) {
            val err = res.getJSONObject("error")
            val code = err.optInt("code", -1)
            val msg = err.optString("message", "Unknown ACP error")
            throw AcpRpcException(code, msg)
        }
    }

    companion object {
        // agy acp v1.6.4 rejects inline resources over 20 MB; 15 MiB raw stays safely within 20 MiB even with base64 overhead
        const val DEFAULT_MAX_INLINE_VIDEO_BYTES = 15L * 1024L * 1024L
        private val INLINE_LIMIT_MB_REGEX = Regex("""exceeds\s+(\d+)\s*MB""", RegexOption.IGNORE_CASE)
    }
}

class AcpRpcException(val code: Int, message: String) : Exception(message)

private val UPDATE_STEPS_TITLE_REGEX =
    Regex("""(?:^|[:.\s/])update[\s_-]*steps(?:$|[\s(:])""", RegexOption.IGNORE_CASE)
private val UPDATE_FOCUS_TITLE_REGEX =
    Regex("""(?:^|[:.\s/])update[\s_-]*focus(?:$|[\s(:])""", RegexOption.IGNORE_CASE)
private val EXIT_PLAN_MODE_TITLE_REGEX =
    Regex("""(?:^|[:.\s/])exit[\s_-]*plan[\s_-]*mode(?:$|[\s(:])""", RegexOption.IGNORE_CASE)

private fun JSONObject.optNonNullString(key: String): String {
    if (!has(key) || isNull(key)) return ""
    val v = opt(key) ?: return ""
    if (v == JSONObject.NULL || v is JSONObject || v is JSONArray) return ""
    return v.toString().trim()
}

private fun parseJsonObjectFlexible(raw: String): JSONObject? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("{")) {
        return runCatching { JSONObject(trimmed) }.getOrNull()
    }
    if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
        val unwrapped = runCatching { JSONArray("[$trimmed]").optString(0, "") }.getOrNull().orEmpty().trim()
        if (unwrapped.startsWith("{")) {
            return runCatching { JSONObject(unwrapped) }.getOrNull()
        }
    }
    return null
}

private fun unwrapNestedPayloadObject(obj: JSONObject): JSONObject {
    for (wrapperKey in listOf("arguments", "input", "params")) {
        val nested = obj.opt(wrapperKey) ?: continue
        when (nested) {
            is JSONObject -> return nested
            is String -> parseJsonObjectFlexible(nested)?.let { return it }
        }
    }
    return obj
}

internal fun isUpdateStepsToolTitle(title: String): Boolean =
    UPDATE_STEPS_TITLE_REGEX.containsMatchIn(title.trim())

internal fun isUpdateFocusToolTitle(title: String): Boolean =
    UPDATE_FOCUS_TITLE_REGEX.containsMatchIn(title.trim())

private fun extractToolNameFromRawInput(rawInput: String): String {
    val root = parseJsonObjectFlexible(rawInput) ?: return ""
    return root.optNonNullString("tool")
        .ifBlank { root.optNonNullString("name") }
        .ifBlank { root.optNonNullString("toolName") }
        .ifBlank { root.optNonNullString("tool_name") }
}

internal fun isUpdateStepsToolCall(title: String, rawInput: String, rawName: String = ""): Boolean {
    if (isUpdateStepsToolTitle(title) || (rawName.isNotEmpty() && isUpdateStepsToolTitle(rawName))) return true
    val embeddedTool = extractToolNameFromRawInput(rawInput)
    if (embeddedTool.isNotEmpty() && isUpdateStepsToolTitle(embeddedTool)) return true
    return false
}

internal fun isUpdateFocusToolCall(title: String, rawInput: String, rawName: String = ""): Boolean {
    if (isUpdateFocusToolTitle(title) || (rawName.isNotEmpty() && isUpdateFocusToolTitle(rawName))) return true
    val embeddedTool = extractToolNameFromRawInput(rawInput)
    if (embeddedTool.isNotEmpty() && isUpdateFocusToolTitle(embeddedTool)) return true
    return false
}

internal fun shouldEmitExitPlanApproval(
    toolCallId: String,
    summary: String,
    isUpdate: Boolean,
    seenToolCalls: Map<String, String>,
    emittedWithSummary: MutableMap<String, Boolean>
): Boolean {
    if (toolCallId.isEmpty()) return !isUpdate
    val alreadySeen = seenToolCalls.containsKey(toolCallId)
    if (!alreadySeen) {
        emittedWithSummary[toolCallId] = summary.isNotBlank()
        return true
    }
    val hadSummary = emittedWithSummary[toolCallId] == true
    if (!hadSummary && summary.isNotBlank()) {
        emittedWithSummary[toolCallId] = true
        return true
    }
    return false
}

internal fun parsePlanItemsFromJsonArray(arr: JSONArray?): List<PlanItem> {
    if (arr == null || arr.length() == 0) return emptyList()
    return buildList {
        for (i in 0 until arr.length()) {
            val rawItem = arr.opt(i) ?: continue
            when (rawItem) {
                is JSONObject -> {
                    val content = rawItem.optNonNullString("content")
                        .ifBlank { rawItem.optNonNullString("title") }
                        .ifBlank { rawItem.optNonNullString("label") }
                        .ifBlank { rawItem.optNonNullString("description") }
                    if (content.isBlank()) continue
                    val status = normalizePlanStepStatus(
                        rawItem.optNonNullString("status")
                            .ifBlank { rawItem.optNonNullString("state") }
                            .ifBlank { "pending" }
                    )
                    val priority = rawItem.optNonNullString("priority")
                    add(PlanItem(content = content, status = status, priority = priority))
                }
                is String -> {
                    val clean = rawItem.trim()
                    if (clean.isNotEmpty()) {
                        add(PlanItem(content = clean, status = "pending"))
                    }
                }
            }
        }
    }
}

internal fun parseUpdateStepsFromToolCall(title: String, rawInput: String): List<PlanItem>? {
    if (!isUpdateStepsToolCall(title, rawInput)) return null
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("[")) {
        val arr = runCatching { JSONArray(trimmed) }.getOrNull() ?: return null
        return parsePlanItemsFromJsonArray(arr).takeIf { it.isNotEmpty() }
    }
    val root = parseJsonObjectFlexible(trimmed) ?: return null
    val candidates = listOf(root, unwrapNestedPayloadObject(root))
    for (obj in candidates) {
        val arr = obj.optJSONArray("steps")
            ?: obj.optJSONArray("entries")
            ?: obj.optJSONArray("plan")
            ?: obj.optJSONArray("items")
        if (arr != null) {
            val parsed = parsePlanItemsFromJsonArray(arr)
            if (parsed.isNotEmpty()) return parsed
        }
    }
    return null
}

internal fun parseUpdateFocusFromToolCall(title: String, rawInput: String): String? {
    if (!isUpdateFocusToolCall(title, rawInput)) return null
    val root = parseJsonObjectFlexible(rawInput)
    if (root != null) {
        val candidates = listOf(root, unwrapNestedPayloadObject(root))
        for (obj in candidates) {
            for (k in listOf("focus", "text", "status", "message", "label", "summary")) {
                val v = obj.optNonNullString(k).replace('\n', ' ').trim()
                if (v.isNotEmpty()) return v
            }
        }
    }
    val trimmedInput = rawInput.trim()
    if (trimmedInput.isNotEmpty() && !trimmedInput.startsWith("{") && !trimmedInput.startsWith("[")) {
        return trimmedInput.replace('\n', ' ').trim().takeIf { it.isNotEmpty() }
    }
    val match = UPDATE_FOCUS_TITLE_REGEX.find(title.trim())
    if (match != null) {
        val rawTail = title.trim().substring(match.range.last + 1)
            .trimStart(':', '-', ' ', '·', '—')
            .trim()
        val tail = if (match.value.endsWith("(") && rawTail.endsWith(")")) {
            rawTail.dropLast(1).trim()
        } else {
            rawTail
        }
        if (tail.isNotEmpty()) return tail
    }
    return null
}

internal fun isExitPlanModeToolCall(title: String, rawInput: String): Boolean {
    if (EXIT_PLAN_MODE_TITLE_REGEX.containsMatchIn(title.trim())) return true
    val embeddedTool = extractToolNameFromRawInput(rawInput)
    return embeddedTool.isNotEmpty() && EXIT_PLAN_MODE_TITLE_REGEX.containsMatchIn(embeddedTool)
}

internal fun parseExitPlanSummary(rawInput: String): String {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return ""
    val root = parseJsonObjectFlexible(trimmed)
    if (root != null) {
        val candidates = listOf(root, unwrapNestedPayloadObject(root))
        for (obj in candidates) {
            for (k in listOf("summary", "planSummary", "plan_summary", "plan", "message", "reason", "description", "title")) {
                val v = obj.optNonNullString(k)
                if (v.isNotEmpty()) return v
            }
        }
        return ""
    }
    if (trimmed.startsWith("[")) return ""
    return trimmed
}
