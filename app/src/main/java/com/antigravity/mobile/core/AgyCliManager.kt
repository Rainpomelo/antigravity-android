package com.antigravity.mobile.core

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class CustomModelEntry(
    val key: String,
    val label: String,
    val modelName: String,
    val maxTokens: Int = 128000
)

data class ScannedGeminiModel(
    val id: String,
    val displayName: String,
    val endpointUrl: String,
    val inputTokenLimit: Int,
    val outputTokenLimit: Int = 0
)

data class CliSettingsModel(
    val agentMode: String = "auto",
    val toolPermission: String = "always-proceed",
    val allowNonWorkspaceAccess: Boolean = true,
    val enableTerminalSandbox: Boolean = false,
    val artifactReviewPolicy: String = "asks-for-review",
    val queuedMessages: String = "queue",
    val verbosity: String = "medium",
    val model: String = "",
    val modelProvider: String = "",
    val useG1Credits: Boolean = false,
    val notifications: Boolean = false,
    val historySize: Int = 2000,
    val allowRules: List<String> = emptyList(),
    val askRules: List<String> = emptyList(),
    val denyRules: List<String> = emptyList(),
    val trustedWorkspaces: List<String> = emptyList(),
    val customModels: List<CustomModelEntry> = emptyList(),
    val remoteHostname: String = "",
    val orchestratorPlanner: String = "",
    val orchestratorExecutor: String = ""
)

data class PluginItem(
    val name: String,
    val version: String = "",
    val description: String = "",
    val enabled: Boolean = true,
    val source: String = ""
)

data class McpServerItem(
    val name: String,
    val type: String,
    val enabled: Boolean,
    val target: String
)

data class ModelOption(
    val id: String,
    val label: String
)

data class AgentOption(
    val name: String,
    val description: String = ""
)

data class SkillItem(
    val name: String,
    val description: String,
    val enabled: Boolean,
    val content: String
)

class AgyCliManager(private val context: Context) {

    private fun shellEscape(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

    private fun ensureCertFile(): File {
        val certFile = File(context.filesDir, "cacert.pem")
        if (!certFile.exists() || certFile.length() == 0L) {
            context.assets.open("cacert.pem").use { input ->
                certFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return certFile
    }

    private fun homePath(mode: ExecutionMode): String {
        return if (mode == ExecutionMode.ROOT) {
            "/data/adb/agy-root"
        } else {
            File(context.filesDir, "home").apply { mkdirs() }.absolutePath
        }
    }

    private fun stripInitBanner(raw: String): String {
        return raw.lineSequence()
            .filterNot { it.startsWith("ERROR: logging before google.Init:") }
            .joinToString("\n")
            .trim()
    }

    suspend fun runCli(
        mode: ExecutionMode,
        args: List<String>,
        proxyUrl: String = "",
        apiKey: String = "",
        timeoutSec: Long = 25
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val binSpec = AgyBinaryResolver.resolve(context)
            if (!binSpec.isAvailable) {
                error(
                    AppI18n.tr(
                        "当前为轻量升级包，尚未检测到本地 CLI 内核，请在「版本」中下载安装官方内核",
                        "This is a lite build without a bundled CLI kernel. Download and install the official kernel under Versions."
                    )
                )
            }
            val certFile = ensureCertFile()
            val proc = if (mode == ExecutionMode.ROOT) {
                val execCmd = binSpec.commandPrefix.joinToString(" ") { shellEscape(it) }
                val joinedArgs = args.joinToString(" ") { shellEscape(it) }
                val cmd = buildString {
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
                    append("; exec ").append(execCmd).append(" ").append(joinedArgs)
                }
                ProcessBuilder("/system/bin/su", "-M", "-c", cmd).start()
            } else {
                val home = homePath(ExecutionMode.NORMAL)
                val binDir = BundledTools.ensureNormalToolsBin(context, File(home))
                val tmpDir = File(context.cacheDir, "tmp").apply { mkdirs() }
                ProcessBuilder(binSpec.commandPrefix + args).apply {
                    val env = environment()
                    env["HOME"] = home
                    env["TMPDIR"] = tmpDir.absolutePath
                    env["SSL_CERT_FILE"] = certFile.absolutePath
                    env["SHELL"] = File(binDir, "bash").absolutePath
                    env["PATH"] = "${binDir.absolutePath}:/product/bin:/system_ext/bin:/system/bin:/system/xbin:/vendor/bin"
                    env["TERM"] = "xterm-256color"
                    env["LANG"] = "en_US.UTF-8"
                    env["AGY_PHONE_CTL_EP"] = File(context.cacheDir, "phone_ctl_endpoint.json").absolutePath
                    env["AGY_BASH"] = File(binDir, "bash").absolutePath
                    env["AGY_JQ"] = File(binDir, "jq").absolutePath
                    env["AGY_PHONE_CTL_SCRIPT"] = File(binDir, "phone-ctl.sh").absolutePath
                    if (proxyUrl.isNotBlank()) {
                        env["HTTP_PROXY"] = proxyUrl
                        env["HTTPS_PROXY"] = proxyUrl
                        env["ALL_PROXY"] = proxyUrl
                    }
                    if (apiKey.isNotBlank()) {
                        env["GEMINI_API_KEY"] = apiKey
                    }
                }.start()
            }

            runCatching { proc.outputStream.close() }
            val (stdoutRaw, stderrRaw, finished) = coroutineScope {
                val outDeferred = async(Dispatchers.IO) {
                    runCatching { proc.inputStream.bufferedReader().use { it.readText() } }.getOrDefault("")
                }
                val errDeferred = async(Dispatchers.IO) {
                    runCatching { proc.errorStream.bufferedReader().use { it.readText() } }.getOrDefault("")
                }
                val ok = proc.waitFor(timeoutSec, TimeUnit.SECONDS)
                if (!ok) {
                    proc.destroyForcibly()
                    outDeferred.cancel()
                    errDeferred.cancel()
                    Triple("", "", false)
                } else {
                    Triple(outDeferred.await(), errDeferred.await(), true)
                }
            }
            if (!finished) {
                error(AppI18n.tr("命令执行超时 (${timeoutSec}s)", "Command timed out (${timeoutSec}s)"))
            }
            val stdout = stripInitBanner(stdoutRaw)
            val stderr = stripInitBanner(stderrRaw)
            val rc = proc.exitValue()
            if (rc != 0) {
                error(stderr.ifBlank { stdout.ifBlank { AppI18n.tr("执行失败 (exit=$rc)", "Execution failed (exit=$rc)") } })
            }
            stdout.ifBlank { stderr }
        }
    }

    private suspend fun readTextFile(mode: ExecutionMode, relativeUnderHome: String): String {
        return withContext(Dispatchers.IO) {
            if (mode == ExecutionMode.NORMAL) {
                val f = File(homePath(ExecutionMode.NORMAL), relativeUnderHome)
                if (f.exists()) f.readText() else ""
            } else {
                val fullPath = "/data/adb/agy-root/$relativeUnderHome"
                val p = ProcessBuilder(
                    "/system/bin/su", "-c",
                    "if [ -f ${shellEscape(fullPath)} ]; then cat ${shellEscape(fullPath)}; fi"
                ).start()
                val txt = p.inputStream.bufferedReader().readText()
                p.waitFor(8, TimeUnit.SECONDS)
                txt
            }
        }
    }

    private suspend fun writeTextFile(mode: ExecutionMode, relativeUnderHome: String, content: String): Result<Unit> {
        return withContext(Dispatchers.IO) {
            runCatching {
                if (mode == ExecutionMode.NORMAL) {
                    val f = File(homePath(ExecutionMode.NORMAL), relativeUnderHome)
                    f.parentFile?.mkdirs()
                    f.writeText(content)
                } else {
                    val fullPath = "/data/adb/agy-root/$relativeUnderHome"
                    val parent = File(fullPath).parent ?: "/data/adb/agy-root"
                    val b64 = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    val script = "mkdir -p ${shellEscape(parent)} && echo ${shellEscape(b64)} | base64 -d > ${shellEscape(fullPath)} && chown 0:0 ${shellEscape(fullPath)}"
                    val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
                    val out = p.inputStream.bufferedReader().readText()
                    val rc = p.waitFor()
                    if (rc != 0) error(out.ifBlank { AppI18n.tr("Root 写入失败 (exit=$rc)", "Root write failed (exit=$rc)") })
                }
            }
        }
    }

    suspend fun loadCliSettings(mode: ExecutionMode): Result<CliSettingsModel> = runCatching {
        val (settingsRaw, configRaw) = if (mode == ExecutionMode.ROOT) {
            withContext(Dispatchers.IO) {
                val sentinel = "___AGY_CFG_SPLIT___"
                val sPath = "/data/adb/agy-root/.gemini/antigravity-cli/settings.json"
                val cPath = "/data/adb/agy-root/.gemini/config/config.json"
                val script = "cat ${shellEscape(sPath)} 2>/dev/null; printf '\\n$sentinel\\n'; cat ${shellEscape(cPath)} 2>/dev/null"
                val p = ProcessBuilder("/system/bin/su", "-c", script).start()
                val raw = p.inputStream.bufferedReader().use { it.readText() }
                p.waitFor(8, TimeUnit.SECONDS)
                val idx = raw.indexOf(sentinel)
                if (idx >= 0) {
                    raw.substring(0, idx).trim() to raw.substring(idx + sentinel.length).trim()
                } else {
                    raw.trim() to ""
                }
            }
        } else {
            readTextFile(mode, ".gemini/antigravity-cli/settings.json").trim() to
                readTextFile(mode, ".gemini/config/config.json").trim()
        }

        val sJson = if (settingsRaw.startsWith("{")) JSONObject(settingsRaw) else JSONObject()
        val cJson = if (configRaw.startsWith("{")) JSONObject(configRaw) else JSONObject()
        val perms = sJson.optJSONObject("permissions") ?: JSONObject()

        fun JSONArray?.toList(): List<String> {
            if (this == null) return emptyList()
            return List(length()) { i -> optString(i) }.filter { it.isNotBlank() }
        }

        val defaultHostname = if (mode == ExecutionMode.ROOT) "Redmi-M098FE-root" else "Redmi-M098FE-app"
        val hostname = cJson.optJSONObject("userSettings")?.optString("cliRemoteControlHostname")
            ?.takeIf { it.isNotBlank() } ?: defaultHostname

        val cmObj = sJson.optJSONObject("customModelsConfig")?.optJSONObject("customModels")
        val customModelsList = mutableListOf<CustomModelEntry>()
        if (cmObj != null) {
            val keys = cmObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val item = cmObj.optJSONObject(k) ?: continue
                val mName = item.optString("modelName", "")
                if (mName.isNotBlank()) {
                    customModelsList.add(
                        CustomModelEntry(
                            key = k,
                            label = item.optString("label", k),
                            modelName = mName,
                            maxTokens = item.optInt("maxTokens", 128000)
                        )
                    )
                }
            }
        }

        val orchObj = sJson.optJSONObject("orchestrator")
        CliSettingsModel(
            agentMode = if (sJson.has("agentMode")) sJson.optString("agentMode", "") else "auto",
            toolPermission = sJson.optString("toolPermission", "always-proceed"),
            allowNonWorkspaceAccess = sJson.optBoolean("allowNonWorkspaceAccess", true),
            enableTerminalSandbox = sJson.optBoolean("enableTerminalSandbox", false),
            artifactReviewPolicy = sJson.optString("artifactReviewPolicy", "asks-for-review"),
            queuedMessages = sJson.optString("queuedMessages", "queue"),
            verbosity = sJson.optString("verbosity", "medium"),
            model = sJson.optString("model", ""),
            modelProvider = sJson.optString("modelProvider", ""),
            useG1Credits = sJson.optBoolean("useG1Credits", false),
            notifications = sJson.optBoolean("notifications", false),
            historySize = sJson.optInt("historySize", 2000),
            allowRules = perms.optJSONArray("allow").toList(),
            askRules = perms.optJSONArray("ask").toList(),
            denyRules = perms.optJSONArray("deny").toList(),
            trustedWorkspaces = sJson.optJSONArray("trustedWorkspaces").toList(),
            customModels = customModelsList,
            remoteHostname = hostname,
            orchestratorPlanner = orchObj?.optString("planner", "")?.trim().orEmpty(),
            orchestratorExecutor = orchObj?.optString("executor", "")?.trim().orEmpty()
        )
    }

    suspend fun saveCliSettings(mode: ExecutionMode, model: CliSettingsModel): Result<Unit> = runCatching {
        val settingsRaw = readTextFile(mode, ".gemini/antigravity-cli/settings.json").trim()
        val sJson = if (settingsRaw.startsWith("{")) JSONObject(settingsRaw) else JSONObject()

        sJson.put("agentMode", model.agentMode)
        sJson.put("toolPermission", model.toolPermission)
        sJson.put("allowNonWorkspaceAccess", model.allowNonWorkspaceAccess)
        sJson.put("enableTerminalSandbox", model.enableTerminalSandbox)
        sJson.put("artifactReviewPolicy", model.artifactReviewPolicy)
        if (model.model.isNotBlank()) sJson.put("model", model.model) else sJson.remove("model")
        if (model.modelProvider.isNotBlank()) sJson.put("modelProvider", model.modelProvider) else sJson.remove("modelProvider")
        sJson.put("useG1Credits", model.useG1Credits)

        val perms = JSONObject()
        if (model.allowRules.isNotEmpty()) perms.put("allow", JSONArray(model.allowRules))
        if (model.askRules.isNotEmpty()) perms.put("ask", JSONArray(model.askRules))
        if (model.denyRules.isNotEmpty()) perms.put("deny", JSONArray(model.denyRules))
        if (perms.length() > 0) sJson.put("permissions", perms) else sJson.remove("permissions")

        if (model.trustedWorkspaces.isNotEmpty()) {
            sJson.put("trustedWorkspaces", JSONArray(model.trustedWorkspaces))
        } else {
            sJson.remove("trustedWorkspaces")
        }

        if (model.customModels.isNotEmpty()) {
            val prevMap = sJson.optJSONObject("customModelsConfig")?.optJSONObject("customModels")
            val newMap = JSONObject()
            model.customModels.forEach { entry ->
                val obj = prevMap?.optJSONObject(entry.key)?.let { JSONObject(it.toString()) } ?: JSONObject()
                obj.put("modelName", entry.modelName)
                if (entry.label.isNotBlank()) obj.put("label", entry.label)
                if (entry.maxTokens > 0) obj.put("maxTokens", entry.maxTokens)
                newMap.put(entry.key, obj)
            }
            val cfgObj = sJson.optJSONObject("customModelsConfig") ?: JSONObject()
            cfgObj.put("customModels", newMap)
            sJson.put("customModelsConfig", cfgObj)
        } else {
            sJson.remove("customModelsConfig")
        }

        val orchObj = sJson.optJSONObject("orchestrator") ?: JSONObject()
        val plannerVal = model.orchestratorPlanner.trim()
        val executorVal = model.orchestratorExecutor.trim()
        if (plannerVal.isNotEmpty()) orchObj.put("planner", plannerVal) else orchObj.remove("planner")
        if (executorVal.isNotEmpty()) orchObj.put("executor", executorVal) else orchObj.remove("executor")
        if (orchObj.length() > 0) sJson.put("orchestrator", orchObj) else sJson.remove("orchestrator")

        writeTextFile(mode, ".gemini/antigravity-cli/settings.json", sJson.toString(2) + "\n").getOrThrow()

        if (model.remoteHostname.isNotBlank()) {
            val configRaw = readTextFile(mode, ".gemini/config/config.json").trim()
            val cJson = if (configRaw.startsWith("{")) JSONObject(configRaw) else JSONObject()
            cJson.remove("cliRemoteControlHostname")
            val us = cJson.optJSONObject("userSettings") ?: JSONObject()
            us.put("cliRemoteControlHostname", model.remoteHostname.trim())
            cJson.put("userSettings", us)
            writeTextFile(mode, ".gemini/config/config.json", cJson.toString(2) + "\n").getOrThrow()
        }
    }

    suspend fun saveOrchestratorConfig(
        mode: ExecutionMode,
        planner: String,
        executor: String
    ): Result<Unit> = runCatching {
        val settingsRaw = readTextFile(mode, ".gemini/antigravity-cli/settings.json").trim()
        val sJson = if (settingsRaw.startsWith("{")) JSONObject(settingsRaw) else JSONObject()
        val orchObj = sJson.optJSONObject("orchestrator") ?: JSONObject()
        val plannerVal = planner.trim()
        val executorVal = executor.trim()
        if (plannerVal.isNotEmpty()) orchObj.put("planner", plannerVal) else orchObj.remove("planner")
        if (executorVal.isNotEmpty()) orchObj.put("executor", executorVal) else orchObj.remove("executor")
        if (orchObj.length() > 0) sJson.put("orchestrator", orchObj) else sJson.remove("orchestrator")
        writeTextFile(mode, ".gemini/antigravity-cli/settings.json", sJson.toString(2) + "\n").getOrThrow()
    }

    suspend fun readRawJson(mode: ExecutionMode, isConfigJson: Boolean): String {
        val rel = if (isConfigJson) ".gemini/config/config.json" else ".gemini/antigravity-cli/settings.json"
        val txt = readTextFile(mode, rel).trim()
        return txt.ifEmpty { "{}" }
    }

    suspend fun saveRawJson(mode: ExecutionMode, isConfigJson: Boolean, raw: String): Result<Unit> = runCatching {
        val parsed = JSONObject(raw)
        val rel = if (isConfigJson) ".gemini/config/config.json" else ".gemini/antigravity-cli/settings.json"
        writeTextFile(mode, rel, parsed.toString(2) + "\n").getOrThrow()
    }

    suspend fun listModels(mode: ExecutionMode, proxyUrl: String, apiKey: String): Result<List<ModelOption>> =
        runCli(mode, listOf("models"), proxyUrl, apiKey, timeoutSec = 25).map { out ->
            out.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("Fetching") && it.contains('\t') }
                .map { line ->
                    val parts = line.split('\t', limit = 2)
                    ModelOption(parts[0].trim(), parts.getOrElse(1) { parts[0] }.trim())
                }
                .toList()
        }

    suspend fun listAgents(mode: ExecutionMode, proxyUrl: String, apiKey: String): Result<List<AgentOption>> =
        runCli(mode, listOf("agents"), proxyUrl, apiKey, timeoutSec = 20).map { out ->
            out.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("No ") }
                .map { line ->
                    val parts = line.split(Regex("\\s{2,}|\t"), limit = 2)
                    AgentOption(parts[0].trim(), parts.getOrElse(1) { "" }.trim())
                }
                .toList()
        }

    suspend fun listPlugins(mode: ExecutionMode, proxyUrl: String, apiKey: String): Result<List<PluginItem>> =
        runCli(mode, listOf("plugin", "list", "--json"), proxyUrl, apiKey, timeoutSec = 20).map { out ->
            val trimmed = out.trim()
            val arrStart = trimmed.indexOf('[')
            if (arrStart >= 0) {
                val arr = JSONArray(trimmed.substring(arrStart))
                List(arr.length()) { i ->
                    val o = arr.optJSONObject(i) ?: JSONObject()
                    PluginItem(
                        name = o.optString("name", o.optString("id", "unknown")),
                        version = o.optString("version", ""),
                        description = o.optString("description", ""),
                        enabled = o.optBoolean("enabled", !o.optBoolean("disabled", false)),
                        source = o.optString("source", o.optString("marketplace", ""))
                    )
                }
            } else {
                emptyList()
            }
        }

    suspend fun togglePlugin(mode: ExecutionMode, name: String, enable: Boolean, proxyUrl: String, apiKey: String): Result<String> {
        val sub = if (enable) "enable" else "disable"
        return runCli(mode, listOf("plugin", sub, name), proxyUrl, apiKey)
    }

    suspend fun installPlugin(mode: ExecutionMode, target: String, proxyUrl: String, apiKey: String): Result<String> {
        return runCli(mode, listOf("plugin", "install", target.trim()), proxyUrl, apiKey, timeoutSec = 60)
    }

    suspend fun uninstallPlugin(mode: ExecutionMode, name: String, proxyUrl: String, apiKey: String): Result<String> {
        return runCli(mode, listOf("plugin", "uninstall", name), proxyUrl, apiKey)
    }

    suspend fun importPlugins(mode: ExecutionMode, source: String, proxyUrl: String, apiKey: String): Result<String> {
        val args = if (source.isBlank()) listOf("plugin", "import") else listOf("plugin", "import", source.trim())
        return runCli(mode, args, proxyUrl, apiKey, timeoutSec = 30)
    }

    suspend fun validatePlugin(mode: ExecutionMode, target: String, proxyUrl: String, apiKey: String): Result<String> {
        return runCli(mode, listOf("plugin", "validate", target.trim()), proxyUrl, apiKey, timeoutSec = 30)
    }

    suspend fun getChangelog(mode: ExecutionMode, proxyUrl: String, apiKey: String): Result<String> {
        return runCli(mode, listOf("changelog"), proxyUrl, apiKey, timeoutSec = 25)
    }

    suspend fun readHooksJson(mode: ExecutionMode): String {
        val txt = readTextFile(mode, ".gemini/config/hooks.json").trim()
        return txt.ifEmpty { "{}" }
    }

    suspend fun saveHooksJson(mode: ExecutionMode, raw: String): Result<Unit> = runCatching {
        val parsed = JSONObject(raw)
        writeTextFile(mode, ".gemini/config/hooks.json", parsed.toString(2) + "\n").getOrThrow()
    }

    suspend fun listMcpServers(mode: ExecutionMode, proxyUrl: String, apiKey: String): Result<List<McpServerItem>> =
        runCli(mode, listOf("mcp", "list"), proxyUrl, apiKey, timeoutSec = 20).map { out ->
            out.lineSequence()
                .map { it.trim() }
                .filter { line ->
                    line.isNotEmpty() &&
                        !line.startsWith("NAME") &&
                        !line.startsWith("No MCP", ignoreCase = true) &&
                        !line.startsWith("---")
                }
                .mapNotNull { line ->
                    val cols = line.split(Regex("\\s{2,}|\t"), limit = 4)
                    if (cols.size >= 3) {
                        McpServerItem(
                            name = cols[0].trim(),
                            type = cols[1].trim(),
                            enabled = cols[2].trim().equals("enabled", ignoreCase = true),
                            target = cols.getOrElse(3) { "" }.trim()
                        )
                    } else null
                }
                .filterNot { item ->
                    item.name == "phone" &&
                        item.target.startsWith("http://127.0.0.1:") &&
                        item.target.endsWith("/mcp")
                }
                .toList()
        }

    suspend fun addMcpServer(
        mode: ExecutionMode,
        name: String,
        type: String,
        target: String,
        argsLine: String,
        envLines: String,
        headerLines: String,
        proxyUrl: String,
        apiKey: String
    ): Result<String> {
        val cmd = mutableListOf("mcp", "add", "--type", type)
        envLines.lineSequence().map { it.trim() }.filter { it.contains('=') }.forEach {
            cmd.add("--env")
            cmd.add(it)
        }
        headerLines.lineSequence().map { it.trim() }.filter { it.contains(':') }.forEach {
            cmd.add("--header")
            cmd.add(it)
        }
        cmd.add(name.trim())
        cmd.add(target.trim())
        if (type == "stdio" && argsLine.isNotBlank()) {
            argsLine.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { cmd.add(it) }
        }
        return runCli(mode, cmd, proxyUrl, apiKey)
    }

    suspend fun toggleMcpServer(mode: ExecutionMode, name: String, enable: Boolean, proxyUrl: String, apiKey: String): Result<String> {
        val sub = if (enable) "enable" else "disable"
        return runCli(mode, listOf("mcp", sub, name), proxyUrl, apiKey)
    }

    suspend fun removeMcpServer(mode: ExecutionMode, name: String, proxyUrl: String, apiKey: String): Result<String> {
        return runCli(mode, listOf("mcp", "remove", name), proxyUrl, apiKey)
    }

    suspend fun readGlobalRules(mode: ExecutionMode): String {
        val primary = readTextFile(mode, ".gemini/AGENTS.md")
        if (primary.isNotBlank()) return primary
        return readTextFile(mode, ".gemini/config/AGENTS.md")
    }

    suspend fun saveGlobalRules(mode: ExecutionMode, content: String): Result<Unit> {
        return writeTextFile(mode, ".gemini/AGENTS.md", content)
    }

    private fun parseSkillDescription(md: String): String {
        val lines = md.lines()
        if (lines.firstOrNull()?.trim() == "---") {
            for (i in 1 until minOf(lines.size, 30)) {
                val ln = lines[i].trim()
                if (ln == "---") break
                if (ln.startsWith("description:", ignoreCase = true)) {
                    return ln.substringAfter(':').trim().trim('"', '\'')
                }
            }
        }
        return lines.firstOrNull { it.isNotBlank() && !it.startsWith("---") && !it.startsWith("#") }?.take(80) ?: ""
    }

    suspend fun listSkills(mode: ExecutionMode): Result<List<SkillItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val result = mutableListOf<SkillItem>()
            if (mode == ExecutionMode.NORMAL) {
                val cfg = File(homePath(ExecutionMode.NORMAL), ".gemini/config")
                listOf("skills" to true, "skills-disabled" to false).forEach { (dirName, enabled) ->
                    val dir = File(cfg, dirName)
                    dir.listFiles()?.filter { it.isDirectory }?.forEach { sub ->
                        val skillFile = File(sub, "SKILL.md")
                        if (skillFile.exists()) {
                            val txt = skillFile.readText()
                            result.add(SkillItem(sub.name, parseSkillDescription(txt), enabled, txt))
                        }
                    }
                }
            } else {
                val script = """
                    BASE=/data/adb/agy-root/.gemini/config
                    for state in skills skills-disabled; do
                      [ -d "${'$'}BASE/${'$'}state" ] || continue
                      for d in "${'$'}BASE/${'$'}state"/*; do
                        [ -f "${'$'}d/SKILL.md" ] || continue
                        name=${'$'}(basename "${'$'}d")
                        b64=${'$'}(base64 -w 0 "${'$'}d/SKILL.md" 2>/dev/null || base64 "${'$'}d/SKILL.md" | tr -d '\n')
                        echo "${'$'}state|${'$'}name|${'$'}b64"
                      done
                    done
                """.trimIndent()
                val p = ProcessBuilder("/system/bin/su", "-c", script).start()
                val out = p.inputStream.bufferedReader().readText()
                p.waitFor(10, TimeUnit.SECONDS)
                out.lineSequence().filter { it.contains('|') }.forEach { row ->
                    val parts = row.split('|', limit = 3)
                    if (parts.size == 3) {
                        val enabled = parts[0] == "skills"
                        val name = parts[1]
                        val txt = String(Base64.decode(parts[2], Base64.DEFAULT), Charsets.UTF_8)
                        result.add(SkillItem(name, parseSkillDescription(txt), enabled, txt))
                    }
                }
            }
            result.sortedBy { it.name.lowercase() }
        }
    }

    suspend fun toggleSkill(mode: ExecutionMode, name: String, enable: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val fromDir = if (enable) "skills-disabled" else "skills"
            val toDir = if (enable) "skills" else "skills-disabled"
            if (mode == ExecutionMode.NORMAL) {
                val cfg = File(homePath(ExecutionMode.NORMAL), ".gemini/config")
                val src = File(cfg, "$fromDir/$name")
                val dstParent = File(cfg, toDir).apply { mkdirs() }
                val dst = File(dstParent, name)
                if (src.exists() && !src.renameTo(dst)) {
                    src.copyRecursively(dst, overwrite = true)
                    src.deleteRecursively()
                }
            } else {
                val base = "/data/adb/agy-root/.gemini/config"
                val script = "mkdir -p ${shellEscape("$base/$toDir")} && mv ${shellEscape("$base/$fromDir/$name")} ${shellEscape("$base/$toDir/$name")}"
                val p = ProcessBuilder("/system/bin/su", "-c", script).redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText()
                if (p.waitFor() != 0) error(out.ifBlank { AppI18n.tr("切换技能状态失败", "Failed to toggle skill state") })
            }
        }
    }

    suspend fun saveSkill(mode: ExecutionMode, name: String, content: String, enabled: Boolean): Result<Unit> {
        val dir = if (enabled) "skills" else "skills-disabled"
        val cleanName = name.trim().replace(Regex("[^A-Za-z0-9_.-]"), "-")
        return writeTextFile(mode, ".gemini/config/$dir/$cleanName/SKILL.md", content)
    }

    suspend fun deleteSkill(mode: ExecutionMode, name: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = if (enabled) "skills" else "skills-disabled"
            if (mode == ExecutionMode.NORMAL) {
                File(homePath(ExecutionMode.NORMAL), ".gemini/config/$dir/$name").deleteRecursively()
            } else {
                val target = "/data/adb/agy-root/.gemini/config/$dir/$name"
                ProcessBuilder("/system/bin/su", "-c", "rm -rf ${shellEscape(target)}").start().waitFor()
            }
            Unit
        }
    }

    private fun openHttpConnection(urlStr: String, proxyUrl: String): java.net.HttpURLConnection {
        val url = java.net.URL(urlStr)
        val trimmedProxy = proxyUrl.trim()
        val conn = if (trimmedProxy.isNotEmpty()) {
            val uri = runCatching { java.net.URI(trimmedProxy) }.getOrNull()
            val host = uri?.host
            val port = uri?.port ?: -1
            if (!host.isNullOrBlank() && port > 0) {
                val pType = if (uri.scheme?.startsWith("socks", ignoreCase = true) == true) {
                    java.net.Proxy.Type.SOCKS
                } else {
                    java.net.Proxy.Type.HTTP
                }
                url.openConnection(java.net.Proxy(pType, java.net.InetSocketAddress(host, port)))
            } else {
                url.openConnection()
            }
        } else {
            url.openConnection()
        }
        return (conn as java.net.HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            instanceFollowRedirects = true
        }
    }

    suspend fun scanGeminiModels(
        apiKey: String,
        baseUrlOrEndpoint: String,
        proxyUrl: String
    ): Result<List<ScannedGeminiModel>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                error(AppI18n.tr("请先在「Gemini API Key」中配置或选中一条 API Key", "Select a Gemini API Key first"))
            }
            val rawInput = baseUrlOrEndpoint.trim()
            val scheme = if (rawInput.startsWith("http://", ignoreCase = true)) "http" else "https"
            val stripped = rawInput
                .removePrefix("gemini-api://")
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore("?")
                .substringBefore("/models/")
                .removeSuffix("/v1beta/models")
                .removeSuffix("/v1/models")
                .removeSuffix("/v1beta")
                .removeSuffix("/models")
                .trimEnd('/')
            val hostAndBase = stripped.ifBlank { "generativelanguage.googleapis.com" }
            val encKey = java.net.URLEncoder.encode(cleanKey, "UTF-8")

            val out = mutableListOf<ScannedGeminiModel>()
            var pageToken = ""
            var pages = 0
            while (pages < 3) {
                pages++
                val pageParam = if (pageToken.isNotBlank()) {
                    "&pageToken=${java.net.URLEncoder.encode(pageToken, "UTF-8")}"
                } else ""
                val urlStr = "$scheme://$hostAndBase/v1beta/models?pageSize=200&key=$encKey$pageParam"
                val conn = openHttpConnection(urlStr, proxyUrl).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/json")
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                conn.disconnect()
                if (code !in 200..299) {
                    val msg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("")
                    error(msg.ifBlank { "HTTP $code" })
                }
                val root = JSONObject(body)
                val arr = root.optJSONArray("models") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    val methods = m.optJSONArray("supportedGenerationMethods")
                    if (methods != null && methods.length() > 0) {
                        var supportsChat = false
                        for (j in 0 until methods.length()) {
                            if (methods.optString(j) == "generateContent") {
                                supportsChat = true
                                break
                            }
                        }
                        if (!supportsChat) continue
                    }
                    val fullName = m.optString("name", "").trim()
                    val id = fullName.removePrefix("models/").trim()
                    if (id.isEmpty()) continue
                    val disp = m.optString("displayName", id).trim().ifEmpty { id }
                    val inLim = m.optInt("inputTokenLimit", 128000).takeIf { it > 0 } ?: 128000
                    val outLim = m.optInt("outputTokenLimit", 0).coerceAtLeast(0)
                    out.add(
                        ScannedGeminiModel(
                            id = id,
                            displayName = disp,
                            endpointUrl = "gemini-api://$hostAndBase/models/$id",
                            inputTokenLimit = inLim,
                            outputTokenLimit = outLim
                        )
                    )
                }
                pageToken = root.optString("nextPageToken", "").trim()
                if (pageToken.isEmpty()) break
            }
            out.distinctBy { it.id }.sortedByDescending { it.id }
        }
    }

    suspend fun fetchQuotaSummary(
        mode: ExecutionMode,
        proxyUrl: String,
        apiKey: String
    ): Result<QuotaSummary> = runCatching {
        // Run /usage and /credits sequentially to avoid spawning two concurrent ~220 MB agy-bin processes
        val usageRaw = runCli(mode, listOf("-p", "/usage"), proxyUrl, apiKey, timeoutSec = 25).getOrThrow()
        val creditsRaw = runCli(mode, listOf("-p", "/credits"), proxyUrl, apiKey, timeoutSec = 15).getOrNull()
        val groupsMap = linkedMapOf<String, MutableList<QuotaBucket>>()
        usageRaw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && it.contains('\t') }
            .forEach { line ->
                val parts = line.split('\t')
                if (parts.size >= 3) {
                    val groupName = parts[0].trim()
                    val windowRaw = parts[1].trim()
                    val pct = parts[2].trim().removeSuffix("%").toIntOrNull()?.coerceIn(0, 100) ?: return@forEach
                    val resetIso = parts.getOrElse(3) { "" }.trim()
                    val wLower = windowRaw.lowercase()
                    val (wType, label) = when {
                        wLower.contains("five hour") || wLower.contains("5 hour") || wLower.contains("5h") ->
                            "five_hour" to AppI18n.tr("每5小时剩余", "5-hour remaining")
                        wLower.contains("weekly") || wLower.contains("week") ->
                            "weekly" to AppI18n.tr("每周剩余", "Weekly remaining")
                        else -> "other" to windowRaw
                    }
                    groupsMap.getOrPut(groupName) { mutableListOf() }
                        .add(QuotaBucket(wType, label, pct, resetIso))
                }
            }

        val groups = groupsMap.entries.map { (groupName, buckets) ->
            val display = when (groupName.trim().lowercase()) {
                "gemini models" -> AppI18n.tr("Gemini 模型", "Gemini models")
                "claude and gpt models" -> AppI18n.tr("Claude / GPT 模型", "Claude / GPT models")
                else -> groupName
            }
            val five = buckets.firstOrNull { it.windowType == "five_hour" }
            val week = buckets.firstOrNull { it.windowType == "weekly" }
            val extra = buckets.filter { it.windowType == "other" }
            ModelQuotaGroup(
                groupName = groupName,
                displayName = display,
                fiveHour = five,
                weekly = week,
                extraBuckets = extra
            )
        }

        val credits = creditsRaw
            ?.lineSequence()
            ?.firstOrNull { it.contains("Remaining credits", ignoreCase = true) }
            ?.substringAfter('\t')
            ?.trim()
            ?.toLongOrNull()

        QuotaSummary(
            groups = groups,
            remainingCredits = credits,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun fetchAccountProfile(
        mode: ExecutionMode,
        proxyUrl: String,
        tierName: String,
        cachedAvatarUrl: String = "",
        cachedAvatarBytes: ByteArray? = null
    ): Result<AccountProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = readTextFile(mode, ".gemini/antigravity-cli/antigravity-oauth-token").trim()
            if (raw.isEmpty() || !raw.startsWith("{")) {
                return@runCatching AccountProfile(tierName = tierName)
            }
            val json = JSONObject(raw)
            val idEmail = json.optString("id_token_email", "").trim()
            val authMethod = json.optString("auth_method", "").trim()
            val accessToken = json.optJSONObject("token")?.optString("access_token", "")?.trim().orEmpty()

            var name = ""
            var email = idEmail
            var picture = ""
            var avatarBytes: ByteArray? = null

            if (accessToken.isNotBlank()) {
                runCatching {
                    val conn = openHttpConnection("https://www.googleapis.com/oauth2/v2/userinfo", proxyUrl)
                    conn.setRequestProperty("Authorization", "Bearer $accessToken")
                    try {
                        if (conn.responseCode in 200..299) {
                            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                            val u = JSONObject(body)
                            val uName = u.optString("name", "").trim()
                            val uEmail = u.optString("email", "").trim()
                            val uPic = u.optString("picture", "").trim()
                            if (uName.isNotEmpty()) name = uName
                            if (uEmail.isNotEmpty()) email = uEmail
                            if (uPic.isNotEmpty()) picture = uPic
                        }
                    } finally {
                        conn.disconnect()
                    }
                }
            }

            if (picture.isNotBlank()) {
                if (picture == cachedAvatarUrl && cachedAvatarBytes != null) {
                    avatarBytes = cachedAvatarBytes
                } else {
                    runCatching {
                        val conn = openHttpConnection(picture, proxyUrl)
                        try {
                            if (conn.responseCode in 200..299) {
                                val bytes = conn.inputStream.readBytes()
                                if (bytes.isNotEmpty() && bytes.size <= 2 * 1024 * 1024) {
                                    avatarBytes = bytes
                                }
                            }
                        } finally {
                            conn.disconnect()
                        }
                    }
                }
            }

            val fallbackName = email.substringBefore("@").takeIf { it.isNotBlank() }.orEmpty()
            AccountProfile(
                displayName = name.ifBlank { fallbackName },
                email = email,
                avatarUrl = picture,
                avatarBytes = avatarBytes,
                tierName = tierName,
                authMethod = authMethod
            )
        }
    }

    class SessionTurnMedia(
        val userText: String,
        val images: List<ByteArray>,
        val videos: List<VideoAttachmentPreview> = emptyList(),
        val audios: List<AudioAttachmentPreview> = emptyList(),
        val durationMs: Long = 0L,
        val firstReplyKind: String = "",
        val firstReplyAnchor: String = "",
        val firstToolHint: String = "",
        val createdAtMs: Long = 0L,
        val isVoiceHandoff: Boolean = false
    )

    private fun unwrapJsonQuoted(raw: String): String = unwrapJsonQuotedCompat(raw)

    private fun extractToolCallAnchor(toolCalls: org.json.JSONArray): Pair<String, String> {
        val tc = toolCalls.optJSONObject(0) ?: return "" to ""
        val rawName = tc.optString("name", "").trim()
        val argsObj = tc.optJSONObject("args")
        val targetName = if (rawName == "call_mcp_tool" && argsObj != null) {
            unwrapJsonQuoted(argsObj.optString("ToolName", "")).trim().ifBlank { rawName }
        } else {
            rawName
        }
        val rawArgsStr = when {
            rawName == "call_mcp_tool" && argsObj != null -> {
                val inner = unwrapJsonQuoted(argsObj.optString("Arguments", ""))
                inner.ifBlank { argsObj.toString() }
            }
            argsObj != null -> argsObj.toString()
            else -> ""
        }
        val innerJson = runCatching { JSONObject(rawArgsStr) }.getOrNull()
        val preferredKeys = listOf("detail", "toolSummary", "status", "query", "CommandLine", "command", "Path", "path", "url", "text", "app")
        var hint = ""
        if (innerJson != null) {
            for (k in preferredKeys) {
                val rawVal = unwrapJsonQuoted(innerJson.optString(k, "")).trim()
                if (rawVal.length < 2) continue
                // For shell commands, pick the most distinctive token (e.g. CJK description or filename) instead of generic "phone-ctl"
                hint = if (k == "CommandLine" || k == "command") {
                    Regex("""[\u4e00-\u9fff]{3,16}""")
                        .find(rawVal)?.value
                        ?: Regex("""[A-Za-z0-9_.-]+\.(?:jpg|jpeg|png|webp|mp4|wav|json|txt|xml|apk)""")
                            .find(rawVal)?.value
                        ?: rawVal.replace(Regex("""["'\\]"""), " ")
                            .replace(Regex("""\s+"""), " ")
                            .trim()
                            .take(28)
                } else if (k == "Path" || k == "path") {
                    rawVal.replace(Regex("""["'\\]"""), "").trim().takeLast(28)
                } else {
                    rawVal.replace(Regex("""["'\\]"""), "").trim().take(24)
                }
                if (hint.length >= 2) break
            }
        }
        if (hint.isEmpty() && rawArgsStr.isNotBlank()) {
            hint = Regex("""[\u4e00-\u9fffA-Za-z0-9_./:-]{3,24}""")
                .findAll(rawArgsStr)
                .map { it.value }
                .firstOrNull {
                    it.lowercase() !in setOf(
                        "arguments", "servername", "toolname", "phone", "call_mcp_tool",
                        "detail", "status", "progress", "query", "command", "commandline",
                        "waitmsbeforeasync", "toolsummary", "path", "true", "false"
                    )
                }.orEmpty()
        }
        return targetName to hint
    }

    private fun readWavDurationMs(file: File): Long {
        if (!file.isFile || !file.canRead() || file.length() <= 44L) return 0L
        return runCatching {
            val header = ByteArray(44)
            java.io.FileInputStream(file).use { it.read(header) }
            val isRiff = header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte()
            val byteRate = if (isRiff) {
                java.nio.ByteBuffer.wrap(header, 28, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            } else 0L
            val effRate = if (byteRate > 0L) byteRate else 32_000L
            ((file.length() - 44L) * 1000L / effRate).coerceAtLeast(1000L)
        }.getOrDefault(0L)
    }

    private fun stageAudioForPlayback(mode: ExecutionMode, uri: String, ext: String): String {
        val direct = File(uri)
        if (direct.isFile && direct.canRead() && direct.length() > 0L) {
            return direct.absolutePath
        }
        if (mode != ExecutionMode.ROOT) return ""
        val cacheDir = File(context.cacheDir, "audio_replay").apply { mkdirs() }
        val hash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(uri.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(20)
        val safeExt = ext.takeIf { it.matches(Regex("^[a-z0-9]{1,8}$")) } ?: "wav"
        val target = File(cacheDir, "$hash.$safeExt")
        if (target.isFile && target.canRead() && target.length() > 0L) {
            return target.absolutePath
        }
        val ok = runCatching {
            val cpProc = ProcessBuilder(
                "/system/bin/su", "-c",
                "if [ -f ${shellEscape(uri)} ]; then cp ${shellEscape(uri)} ${shellEscape(target.absolutePath)} && chmod 644 ${shellEscape(target.absolutePath)}; fi"
            ).redirectErrorStream(true).start()
            val done = cpProc.waitFor(10, TimeUnit.SECONDS)
            done && cpProc.exitValue() == 0 && target.isFile && target.canRead() && target.length() > 0L
        }.getOrDefault(false)
        if (!ok) {
            runCatching { target.delete() }
            return ""
        }
        return target.absolutePath
    }

    private fun parseIsoTimestampMs(raw: String): Long? = parseIsoTimestampMsCompat(raw)

    suspend fun stageFileForPreview(
        mode: ExecutionMode,
        rawPath: String,
        maxBytes: Long = 100L * 1024L * 1024L
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = rawPath.removePrefix("file://").trim()
            require(clean.startsWith("/") && !clean.contains("..")) { AppI18n.tr("无效文件路径", "Invalid file path") }
            val direct = File(clean)
            if (direct.isFile && direct.canRead()) {
                val len = direct.length()
                require(len in 1L..maxBytes) { AppI18n.tr("文件大小超出预览限制", "File size exceeds preview limit") }
                return@runCatching direct
            }
            if (mode != ExecutionMode.ROOT) {
                error(AppI18n.tr("文件不存在或无读取权限：$clean", "File not found or unreadable: $clean"))
            }
            val cacheDir = File(context.cacheDir, "media_preview").apply { mkdirs() }
            // Keep cache tidy (drop files older than 24h)
            val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
            cacheDir.listFiles()?.forEach { f ->
                if (f.lastModified() < cutoff) f.delete()
            }
            val ext = clean.substringAfterLast('.', "").lowercase()
                .takeIf { it.matches(Regex("^[a-z0-9]{1,8}$")) } ?: "bin"
            val hash = java.security.MessageDigest.getInstance("SHA-256")
                .digest(clean.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(20)
            val target = File(cacheDir, "$hash.$ext")
            val sizeProc = ProcessBuilder(
                "/system/bin/su", "-c",
                "if [ -f ${shellEscape(clean)} ]; then stat -c %s ${shellEscape(clean)} 2>/dev/null || wc -c < ${shellEscape(clean)}; fi"
            ).start()
            val sizeStr = sizeProc.inputStream.bufferedReader().readText().trim()
            sizeProc.waitFor(8, TimeUnit.SECONDS)
            val fileSize = sizeStr.toLongOrNull() ?: error(AppI18n.tr("文件不存在：$clean", "File not found: $clean"))
            require(fileSize in 1L..maxBytes) {
                AppI18n.tr(
                    "文件过大（${fileSize / (1024 * 1024)} MB），请用外部播放器打开",
                    "File too large (${fileSize / (1024 * 1024)} MB); open it with an external player"
                )
            }

            if (!target.exists() || target.length() != fileSize) {
                val cpProc = ProcessBuilder(
                    "/system/bin/su", "-c",
                    "cp ${shellEscape(clean)} ${shellEscape(target.absolutePath)} && chmod 644 ${shellEscape(target.absolutePath)}"
                ).redirectErrorStream(true).start()
                val cpErr = cpProc.inputStream.bufferedReader().readText().trim()
                val ok = cpProc.waitFor(30, TimeUnit.SECONDS)
                if (!ok || cpProc.exitValue() != 0 || !target.exists() || !target.canRead()) {
                    target.delete()
                    error(AppI18n.tr("读取 Root 目录文件失败：${cpErr.ifBlank { clean }}", "Failed to read file from Root storage: ${cpErr.ifBlank { clean }}"))
                }
            }
            target
        }
    }

    class SessionTranscriptMeta(
        val turns: List<SessionTurnMedia>,
        val lastModel: String?,
        val subagents: List<SubagentRef> = emptyList()
    )

    suspend fun listVoiceChatSessions(
        mode: ExecutionMode,
        fallbackCwd: String
    ): List<SessionSummary> = withContext(Dispatchers.IO) {
        val rawById = LinkedHashMap<String, String>()
        val idRegex = Regex("""^[A-Za-z0-9_-]{4,80}$""")
        runCatching {
            if (mode == ExecutionMode.NORMAL) {
                val dir = File(homePath(mode), ".gemini/antigravity-cli/voice_chats")
                if (!dir.isDirectory) return@withContext emptyList()
                dir.listFiles()?.forEach { f ->
                    if (!f.isFile || !f.name.endsWith(".json") || f.length() <= 10L) return@forEach
                    val id = f.name.removeSuffix(".json")
                    if (!idRegex.matches(id)) return@forEach
                    runCatching { f.readText(Charsets.UTF_8) }.getOrNull()?.let { rawById[id] = it }
                }
            } else {
                val dir = "${homePath(mode)}/.gemini/antigravity-cli/voice_chats"
                val dl = "$"
                val script = buildString {
                    append("if [ -d ").append(shellEscape(dir)).append(" ]; then ")
                    append("for f in ").append(shellEscape(dir)).append("/*.json; do ")
                    append("[ -f \"${dl}f\" ] || continue; ")
                    append("sz=${dl}(wc -c < \"${dl}f\" 2>/dev/null || echo 0); ")
                    append("[ \"${dl}sz\" -gt 10 ] || continue; ")
                    append("base=${dl}(basename \"${dl}f\" .json); ")
                    append("printf '<<<VCFILE:%s>>>\\n' \"${dl}base\"; ")
                    append("cat \"${dl}f\"; ")
                    append("printf '\\n<<<VCEND>>>\\n'; ")
                    append("done; fi")
                }
                val proc = ProcessBuilder("/system/bin/su", "-c", script).start()
                val out = proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                if (!proc.waitFor(8, TimeUnit.SECONDS)) proc.destroyForcibly()
                var pos = 0
                val startTag = "<<<VCFILE:"
                val endTag = "<<<VCEND>>>"
                while (true) {
                    val s = out.indexOf(startTag, pos)
                    if (s < 0) break
                    val idEnd = out.indexOf(">>>", s + startTag.length)
                    if (idEnd < 0) break
                    val id = out.substring(s + startTag.length, idEnd).trim()
                    val bodyStart = idEnd + 3
                    val e = out.indexOf(endTag, bodyStart)
                    if (e < 0) break
                    if (idRegex.matches(id)) {
                        rawById[id] = out.substring(bodyStart, e).trim()
                    }
                    pos = e + endTag.length
                }
            }
        }
        val safeCwd = fallbackCwd.ifBlank { "/sdcard" }
        buildList {
            for ((id, raw) in rawById) {
                val trimmed = raw.trim()
                if (!trimmed.startsWith("{")) continue
                val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: continue
                val chats = root.optJSONArray("chats") ?: continue
                var summaryTitle = ""
                var firstUserText = ""
                var firstVoiceText = ""
                var latestIso = ""
                var lineCount = 0
                for (i in 0 until chats.length()) {
                    val cObj = chats.optJSONObject(i) ?: continue
                    val sm = cObj.optString("summary", "").trim()
                    if (summaryTitle.isEmpty() && sm.isNotEmpty()) summaryTitle = sm
                    val stoppedAt = cObj.optString("stoppedAt", "").trim()
                    val startedAt = cObj.optString("startedAt", "").trim()
                    if (stoppedAt.isNotEmpty() && stoppedAt > latestIso) latestIso = stoppedAt
                    else if (startedAt.isNotEmpty() && startedAt > latestIso) latestIso = startedAt
                    val lines = cObj.optJSONArray("lines") ?: continue
                    for (j in 0 until lines.length()) {
                        val ln = lines.optJSONObject(j) ?: continue
                        val role = ln.optString("role", "").trim()
                        val text = ln.optString("text", "").trim()
                        val tIso = ln.optString("time", "").trim()
                        if (tIso.isNotEmpty() && tIso > latestIso) latestIso = tIso
                        if (text.isEmpty()) continue
                        if (role.equals("ROLE_USER", ignoreCase = true)) {
                            lineCount++
                            if (firstUserText.isEmpty()) firstUserText = text
                        } else if (role.equals("ROLE_VOICE", ignoreCase = true)) {
                            lineCount++
                            if (firstVoiceText.isEmpty()) firstVoiceText = text
                        }
                    }
                }
                if (lineCount == 0) continue
                val rawTitle = summaryTitle.ifBlank { firstUserText.ifBlank { firstVoiceText } }
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(36)
                    .ifBlank { AppI18n.tr("实时语音", "Live voice") }
                add(
                    SessionSummary(
                        sessionId = id,
                        title = rawTitle,
                        cwd = safeCwd,
                        updatedAt = latestIso.ifBlank { null }
                    )
                )
            }
        }
    }

    suspend fun loadVoiceChatLines(
        mode: ExecutionMode,
        sessionId: String
    ): List<LiveVoiceTranscriptLine> = withContext(Dispatchers.IO) {
        val cleanId = sessionId.trim()
        if (!Regex("^[A-Za-z0-9_-]{4,80}$").matches(cleanId)) return@withContext emptyList()
        val raw = runCatching {
            readTextFile(mode, ".gemini/antigravity-cli/voice_chats/$cleanId.json")
        }.getOrDefault("")
        parseVoiceChatJsonWithTimestamps(raw, includeHandoff = true)
    }

    suspend fun loadTranscriptHandoffTurns(
        mode: ExecutionMode,
        sessionId: String
    ): List<Pair<ChatMessage.UserMessage, ChatMessage.AssistantMessage>> = withContext(Dispatchers.IO) {
        val cleanId = sessionId.trim()
        if (!Regex("^[A-Za-z0-9_-]{4,80}$").matches(cleanId)) return@withContext emptyList()
        val raw = runCatching {
            readTextFile(mode, ".gemini/antigravity-cli/brain/$cleanId/.system_generated/logs/transcript.jsonl")
        }.getOrDefault("")
        if (raw.isBlank()) return@withContext emptyList()
        parseTranscriptHandoffTurns(raw)
    }

    suspend fun loadSessionTranscriptMeta(
        mode: ExecutionMode,
        sessionId: String
    ): SessionTranscriptMeta = withContext(Dispatchers.IO) {
        val cleanId = sessionId.trim()
        if (!Regex("^[A-Za-z0-9_-]{4,80}$").matches(cleanId)) {
            return@withContext SessionTranscriptMeta(emptyList(), null)
        }
        val relLog = ".gemini/antigravity-cli/brain/$cleanId/.system_generated/logs/transcript.jsonl"
        val raw = runCatching { readTextFile(mode, relLog) }.getOrDefault("")
        if (raw.isBlank()) {
            return@withContext SessionTranscriptMeta(emptyList(), null)
        }

        val home = homePath(mode)
        val allowedPrefix = "$home/.gemini/antigravity-cli/brain/$cleanId/"
        val turns = mutableListOf<SessionTurnMedia>()
        val subagents = mutableListOf<SubagentRef>()
        val pendingSubagentInputs = ArrayDeque<Triple<String, String, String>>()
        val subConvIdRegex = Regex("""\"conversationId\"\s*:\s*\"([A-Za-z0-9_-]{8,80})\"""")
        val subLogUriRegex = Regex("""\"logAbsoluteUri\"\s*:\s*\"(?:file://)?([^\"]+)\"""")
        var lastModel: String? = null
        var curTurnStartMs = 0L
        var curTurnEndMs = 0L
        var curTurnHadReply = false
        var curTurnAnchorSet = false
        val completedAtRegex = Regex("""Completed At:\s*(\S+)""")

        fun finalizeCurrentTurn() {
            if (turns.isNotEmpty() && curTurnHadReply && curTurnStartMs > 0L && curTurnEndMs >= curTurnStartMs) {
                val dur = (curTurnEndMs - curTurnStartMs).coerceAtLeast(1000L)
                val last = turns[turns.lastIndex]
                turns[turns.lastIndex] = SessionTurnMedia(
                    userText = last.userText,
                    images = last.images,
                    videos = last.videos,
                    audios = last.audios,
                    durationMs = dur,
                    firstReplyKind = last.firstReplyKind,
                    firstReplyAnchor = last.firstReplyAnchor,
                    firstToolHint = last.firstToolHint,
                    createdAtMs = last.createdAtMs,
                    isVoiceHandoff = last.isVoiceHandoff
                )
            }
        }

        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("{")) return@forEach
            val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return@forEach
            val entryType = obj.optString("type")
            val entryMs = parseIsoTimestampMs(obj.optString("created_at", "")) ?: 0L
            if (entryType == "PLANNER_RESPONSE") {
                val model = obj.optString("model", "").trim()
                if (model.isNotEmpty()) lastModel = model
                obj.optJSONArray("tool_calls")?.let { tcs ->
                    for (ti in 0 until tcs.length()) {
                        val tcObj = tcs.optJSONObject(ti) ?: continue
                        if (tcObj.optString("name", "").trim() == "invoke_subagent") {
                            val argsObj = tcObj.optJSONObject("args")
                            val role = argsObj?.optString("Role", "")?.let(::unwrapJsonQuoted)?.trim().orEmpty()
                            val typeName = argsObj?.optString("TypeName", "")?.let(::unwrapJsonQuoted)?.trim().orEmpty()
                            val prompt = argsObj?.optString("Prompt", "")?.let(::unwrapJsonQuoted)?.trim().orEmpty()
                            pendingSubagentInputs.addLast(Triple(role, typeName, prompt))
                        }
                    }
                }
                if (curTurnStartMs > 0L) {
                    curTurnHadReply = true
                    if (entryMs > curTurnEndMs) curTurnEndMs = entryMs
                    if (!curTurnAnchorSet && turns.isNotEmpty()) {
                        val thinking = obj.optString("thinking", "").trim()
                        val toolCalls = obj.optJSONArray("tool_calls")
                        val replyContent = obj.optString("content", "").trim()
                        val (rKind, rAnchor, rHint) = when {
                            thinking.isNotEmpty() -> Triple("thought", thinking.take(28), "")
                            toolCalls != null && toolCalls.length() > 0 -> {
                                val (tName, tHint) = extractToolCallAnchor(toolCalls)
                                Triple("tool", tName, tHint)
                            }
                            replyContent.isNotEmpty() -> Triple("text", replyContent.take(28), "")
                            else -> Triple("", "", "")
                        }
                        if (rKind.isNotEmpty()) {
                            val last = turns[turns.lastIndex]
                            turns[turns.lastIndex] = SessionTurnMedia(
                                userText = last.userText,
                                images = last.images,
                                videos = last.videos,
                                audios = last.audios,
                                durationMs = last.durationMs,
                                firstReplyKind = rKind,
                                firstReplyAnchor = rAnchor,
                                firstToolHint = rHint,
                                createdAtMs = last.createdAtMs,
                                isVoiceHandoff = last.isVoiceHandoff
                            )
                            curTurnAnchorSet = true
                        }
                    }
                }
                return@forEach
            }
            if (entryType == "GENERIC") {
                val gContent = obj.optString("content", "")
                if (gContent.contains("Created the following subagent")) {
                    val cId = subConvIdRegex.find(gContent)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    if (cId.isNotEmpty()) {
                        val lPath = subLogUriRegex.find(gContent)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        val meta = if (pendingSubagentInputs.isNotEmpty()) pendingSubagentInputs.removeFirst() else Triple("", "", "")
                        subagents += SubagentRef(
                            conversationId = cId,
                            role = meta.first.ifBlank { AppI18n.tr("子智能体", "Subagent") },
                            typeName = meta.second,
                            prompt = meta.third,
                            logPath = lPath
                        )
                    }
                }
                if (curTurnStartMs > 0L) {
                    curTurnHadReply = true
                    if (entryMs > curTurnEndMs) curTurnEndMs = entryMs
                    val completedStr = completedAtRegex.find(gContent)?.groupValues?.getOrNull(1)
                    val completedMs = completedStr?.let { parseIsoTimestampMs(it) } ?: 0L
                    if (completedMs > curTurnEndMs) curTurnEndMs = completedMs
                }
                return@forEach
            }
            if (entryType != "USER_INPUT") return@forEach
            val source = obj.optString("source", "")
            if (source.isNotBlank() && source != "USER_EXPLICIT") return@forEach

            finalizeCurrentTurn()
            curTurnStartMs = entryMs
            curTurnEndMs = entryMs
            curTurnHadReply = false
            curTurnAnchorSet = false

            val content = obj.optString("content", "")
            val reqStart = content.indexOf("<USER_REQUEST>")
            val reqEnd = content.indexOf("</USER_REQUEST>")
            val reqText = if (reqStart >= 0 && reqEnd > reqStart) {
                content.substring(reqStart + "<USER_REQUEST>".length, reqEnd).trim()
            } else {
                content.trim()
            }
            val isVoiceHandoff = reqText.contains("<voice_instructions>") || reqText.contains("<talker_agent_context>")

            val mediaArr = obj.optJSONArray("media")
            val imgs = mutableListOf<ByteArray>()
            val vids = mutableListOf<VideoAttachmentPreview>()
            val auds = mutableListOf<AudioAttachmentPreview>()
            if (mediaArr != null) {
                for (i in 0 until mediaArr.length()) {
                    val m = mediaArr.optJSONObject(i) ?: continue
                    val mime = m.optString("mime_type", m.optString("mimeType", "")).lowercase()
                    val uri = m.optString("uri", "").removePrefix("file://").trim()
                    val ext = uri.substringAfterLast('.', "").lowercase()
                    val looksLikeImage = mime.startsWith("image/") ||
                        ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
                    val looksLikeVideo = mime.startsWith("video/") ||
                        ext in setOf("mp4", "mkv", "webm", "mov", "m4v", "3gp", "avi")
                    val looksLikeAudio = mime.startsWith("audio/") ||
                        ext in setOf("wav", "m4a", "aac", "ogg", "opus", "mp3", "flac")
                    if ((!looksLikeImage && !looksLikeVideo && !looksLikeAudio) || uri.isBlank() || uri.contains("..") || !uri.startsWith(allowedPrefix)) {
                        continue
                    }
                    if (looksLikeAudio) {
                        if (isVoiceHandoff) continue
                        val playable = stageAudioForPlayback(mode, uri, ext.ifBlank { "wav" })
                        val durMs = if (playable.isNotEmpty() && (ext == "wav" || mime.contains("wav"))) {
                            readWavDurationMs(File(playable))
                        } else 0L
                        if (playable.isNotEmpty() || uri.isNotEmpty()) {
                            auds.add(
                                AudioAttachmentPreview(
                                    localPath = playable,
                                    mimeType = mime.ifBlank { "audio/wav" },
                                    durationMs = durMs
                                )
                            )
                        }
                        continue
                    }
                    if (looksLikeVideo) {
                        val thumb = if (mode == ExecutionMode.NORMAL && File(uri).canRead()) {
                            runCatching {
                                val mmr = android.media.MediaMetadataRetriever()
                                try {
                                    mmr.setDataSource(uri)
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
                        vids.add(
                            VideoAttachmentPreview(
                                uri = uri,
                                mimeType = mime.ifBlank { "video/mp4" },
                                displayName = uri.substringAfterLast('/').ifBlank { "video.$ext" },
                                requiresRootCopy = mode == ExecutionMode.ROOT && !File(uri).canRead(),
                                thumbnailBytes = thumb,
                                fromGallery = true
                            )
                        )
                        continue
                    }
                    val bytes = if (mode == ExecutionMode.NORMAL) {
                        runCatching {
                            File(uri).takeIf { it.isFile && it.length() in 1L..(8L * 1024L * 1024L) }?.readBytes()
                        }.getOrNull()
                    } else {
                        runCatching {
                            val script = "if [ -f ${shellEscape(uri)} ]; then base64 ${shellEscape(uri)} 2>/dev/null; fi"
                            val p = ProcessBuilder("/system/bin/su", "-c", script).start()
                            val out = p.inputStream.bufferedReader().readText()
                            p.waitFor(8, TimeUnit.SECONDS)
                            if (out.isNotBlank()) Base64.decode(out, Base64.DEFAULT) else null
                        }.getOrNull()
                    }
                    if (bytes != null && bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024) {
                        imgs.add(bytes)
                    }
                }
            }
            turns.add(
                SessionTurnMedia(
                    userText = reqText,
                    images = imgs,
                    videos = vids,
                    audios = auds,
                    createdAtMs = entryMs,
                    isVoiceHandoff = isVoiceHandoff
                )
            )
        }
        finalizeCurrentTurn()
        SessionTranscriptMeta(turns = turns, lastModel = lastModel, subagents = subagents)
    }
}

private val TRANSCRIPT_CREATED_AT_REGEX = Regex("""^Created At:\s*(\S+)""", RegexOption.MULTILINE)
private val TRANSCRIPT_COMPLETED_AT_REGEX = Regex("""^Completed At:\s*(\S+)""", RegexOption.MULTILINE)
private val TRANSCRIPT_LEADING_META_REGEX = Regex("""^(?:(?:Created|Completed) At:\s*\S+\r?\n)+""")

internal fun unwrapJsonQuotedCompat(raw: String): String {
    val s = raw.trim()
    if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
        return runCatching { JSONArray("[$s]").optString(0, s) }
            .getOrDefault(s.substring(1, s.length - 1))
    }
    return s
}

internal fun parseIsoTimestampMsCompat(raw: String): Long? {
    val s = raw.trim()
    if (s.isEmpty()) return null
    return runCatching { java.time.Instant.parse(s).toEpochMilli() }
        .recoverCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }
        .getOrNull()
}

private fun mapTranscriptToolCall(rawName: String, argsObj: JSONObject?): Triple<String, String, String> {
    return when (rawName) {
        "call_mcp_tool" -> {
            val serverName = argsObj?.optString("ServerName", "")?.let(::unwrapJsonQuotedCompat)?.trim().orEmpty()
            val toolName = argsObj?.optString("ToolName", "")?.let(::unwrapJsonQuotedCompat)?.trim().ifNullOrBlank(rawName)
            val rawArgs = argsObj?.optString("Arguments", "")?.let(::unwrapJsonQuotedCompat)?.trim().orEmpty()
            val innerJson = runCatching { JSONObject(rawArgs) }.getOrNull()
            val detail = when {
                innerJson == null -> ""
                innerJson.optString("goal", "").isNotBlank() -> innerJson.optString("goal", "").trim()
                innerJson.optJSONArray("steps") != null -> {
                    val arr = innerJson.optJSONArray("steps")!!
                    (0 until arr.length()).mapNotNull { arr.optString(it, "").takeIf(String::isNotBlank) }
                        .joinToString(", ")
                }
                innerJson.optString("query", "").isNotBlank() -> innerJson.optString("query", "").trim()
                innerJson.optString("text", "").isNotBlank() -> innerJson.optString("text", "").trim()
                else -> ""
            }
            val labelBase = if (serverName.isNotEmpty() && !toolName.startsWith(serverName, ignoreCase = true)) {
                "$serverName.$toolName"
            } else toolName
            val title = if (detail.isNotEmpty()) "$labelBase: ${detail.take(48)}" else labelBase
            Triple("mcp", title, rawArgs.ifBlank { argsObj?.toString().orEmpty() })
        }
        "search_web" -> {
            val query = argsObj?.optString("query", "")?.let(::unwrapJsonQuotedCompat)?.trim().orEmpty()
            Triple("search", query.ifBlank { rawName }, argsObj?.toString().orEmpty())
        }
        "run_command" -> {
            val summary = argsObj?.optString("toolSummary", "")?.let(::unwrapJsonQuotedCompat)?.trim().orEmpty()
            val cmd = argsObj?.optString("CommandLine", "")?.let(::unwrapJsonQuotedCompat)?.trim().orEmpty()
            Triple("execute", summary.ifBlank { cmd.take(48).ifBlank { rawName } }, argsObj?.toString().orEmpty())
        }
        "read_file", "view_file" -> {
            val path = argsObj?.let { it.optString("Path", "").ifBlank { it.optString("AbsolutePath", "") } }
                ?.let(::unwrapJsonQuotedCompat)?.trim().orEmpty()
            Triple("read", path.ifBlank { rawName }, argsObj?.toString().orEmpty())
        }
        "edit_file", "write_file" -> {
            val path = argsObj?.let { it.optString("Path", "").ifBlank { it.optString("TargetFile", "") } }
                ?.let(::unwrapJsonQuotedCompat)?.trim().orEmpty()
            Triple("edit", path.ifBlank { rawName }, argsObj?.toString().orEmpty())
        }
        else -> {
            val lower = rawName.lowercase()
            val kind = when {
                lower.contains("fetch") || lower.contains("open_link") -> "fetch"
                lower.contains("search") -> "search"
                else -> "other"
            }
            Triple(kind, rawName.ifBlank { "tool" }, argsObj?.toString().orEmpty())
        }
    }
}

private fun String?.ifNullOrBlank(fallback: String): String =
    if (this.isNullOrBlank()) fallback else this

internal fun parseTranscriptHandoffTurns(
    rawJsonl: String
): List<Pair<ChatMessage.UserMessage, ChatMessage.AssistantMessage>> {
    if (rawJsonl.isBlank()) return emptyList()
    val result = mutableListOf<Pair<ChatMessage.UserMessage, ChatMessage.AssistantMessage>>()
    var curUser: ChatMessage.UserMessage? = null
    var curStartMs = 0L
    val curBlocks = mutableListOf<AssistantBlock>()
    val pendingToolQueue = ArrayDeque<Int>()
    var pendingThoughtIdx = -1
    var pendingThoughtStartMs = 0L
    var curStepSeq = 0

    fun backfillPendingThought(endMs: Long) {
        if (pendingThoughtIdx in curBlocks.indices && pendingThoughtStartMs > 0L && endMs > pendingThoughtStartMs) {
            val prev = curBlocks[pendingThoughtIdx]
            if (prev is AssistantBlock.ThoughtBlock && prev.durationMs <= 0L) {
                curBlocks[pendingThoughtIdx] = prev.copy(durationMs = endMs - pendingThoughtStartMs)
            }
            pendingThoughtIdx = -1
            pendingThoughtStartMs = 0L
        }
    }

    fun flushCurrentTurn() {
        val u = curUser
        if (u != null && curBlocks.isNotEmpty()) {
            result.add(
                u to ChatMessage.AssistantMessage(
                    id = "disk_ha_${u.id.removePrefix("disk_hu_")}",
                    blocks = curBlocks.toList(),
                    isStreaming = false,
                    startedAtMs = curStartMs,
                    timestamp = curStartMs
                )
            )
        }
        curUser = null
        curStartMs = 0L
        curBlocks.clear()
        pendingToolQueue.clear()
        pendingThoughtIdx = -1
        pendingThoughtStartMs = 0L
    }

    rawJsonl.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return@forEach
        val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return@forEach
        val entryType = obj.optString("type")
        val entryMs = parseIsoTimestampMsCompat(obj.optString("created_at", "")) ?: 0L
        val stepIdx = if (obj.has("step_index")) obj.optInt("step_index", curStepSeq) else curStepSeq
        curStepSeq++

        when (entryType) {
            "USER_INPUT" -> {
                flushCurrentTurn()
                val content = obj.optString("content", "")
                val reqStart = content.indexOf("<USER_REQUEST>")
                val reqEnd = content.indexOf("</USER_REQUEST>")
                val reqText = if (reqStart >= 0 && reqEnd > reqStart) {
                    content.substring(reqStart + "<USER_REQUEST>".length, reqEnd).trim()
                } else {
                    content.trim()
                }
                val isVoiceHandoff = reqText.contains("<talker_agent_context>") ||
                    reqText.contains("<voice_instructions>")
                if (isVoiceHandoff) {
                    curUser = ChatMessage.UserMessage(
                        id = "disk_hu_$stepIdx",
                        text = reqText,
                        timestamp = entryMs
                    )
                    curStartMs = entryMs
                }
            }
            "PLANNER_RESPONSE" -> {
                if (curUser == null) return@forEach
                val thinking = obj.optString("thinking", "").trim()
                val toolCalls = obj.optJSONArray("tool_calls")
                val replyContent = obj.optString("content", "").trim()
                if (thinking.isNotEmpty()) {
                    backfillPendingThought(entryMs)
                    curBlocks.add(
                        AssistantBlock.ThoughtBlock(
                            text = thinking,
                            startedAtMs = entryMs,
                            durationMs = 0L
                        )
                    )
                    pendingThoughtIdx = curBlocks.lastIndex
                    pendingThoughtStartMs = entryMs
                } else if (replyContent.isNotEmpty() || (toolCalls != null && toolCalls.length() > 0)) {
                    backfillPendingThought(entryMs)
                }
                if (toolCalls != null && toolCalls.length() > 0) {
                    for (ci in 0 until toolCalls.length()) {
                        val tcObj = toolCalls.optJSONObject(ci) ?: continue
                        val rawName = tcObj.optString("name", "").trim()
                        val argsObj = tcObj.optJSONObject("args")
                        val (kind, title, inputJson) = mapTranscriptToolCall(rawName, argsObj)
                        curBlocks.add(
                            AssistantBlock.ToolCallBlock(
                                toolCallId = "disk_tc_${stepIdx}_$ci",
                                title = title,
                                kind = kind,
                                status = "completed",
                                input = inputJson,
                                startedAtMs = entryMs
                            )
                        )
                        pendingToolQueue.addLast(curBlocks.lastIndex)
                    }
                }
                if (replyContent.isNotEmpty()) {
                    curBlocks.add(AssistantBlock.TextBlock(replyContent))
                }
            }
            "GENERIC" -> {
                if (curUser == null) return@forEach
                val rawOut = obj.optString("content", "")
                val createdHeaderMs = TRANSCRIPT_CREATED_AT_REGEX.find(rawOut)
                    ?.groupValues?.getOrNull(1)?.let(::parseIsoTimestampMsCompat)
                val completedHeaderMs = TRANSCRIPT_COMPLETED_AT_REGEX.find(rawOut)
                    ?.groupValues?.getOrNull(1)?.let(::parseIsoTimestampMsCompat)
                val toolStartMs = createdHeaderMs ?: entryMs
                backfillPendingThought(if (toolStartMs > pendingThoughtStartMs) toolStartMs else entryMs)
                val durMs = if (completedHeaderMs != null && toolStartMs > 0L && completedHeaderMs >= toolStartMs) {
                    completedHeaderMs - toolStartMs
                } else 0L
                val strippedOut = rawOut.replace(TRANSCRIPT_LEADING_META_REGEX, "").trim()
                val cappedOut = if (strippedOut.length > 4000) strippedOut.take(4000) else strippedOut
                if (pendingToolQueue.isNotEmpty()) {
                    val tIdx = pendingToolQueue.removeFirst()
                    val prev = curBlocks.getOrNull(tIdx)
                    if (prev is AssistantBlock.ToolCallBlock) {
                        curBlocks[tIdx] = prev.copy(
                            output = cappedOut,
                            durationMs = durMs,
                            startedAtMs = if (toolStartMs > 0L) toolStartMs else prev.startedAtMs
                        )
                    }
                }
            }
        }
    }
    flushCurrentTurn()
    return result
}

internal fun parseVoiceChatJsonWithTimestamps(
    raw: String,
    includeHandoff: Boolean = true
): List<LiveVoiceTranscriptLine> {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return emptyList()
    return runCatching {
        val root = JSONObject(trimmed)
        val chats = root.optJSONArray("chats") ?: return@runCatching emptyList()
        buildList {
            for (i in 0 until chats.length()) {
                val cObj = chats.optJSONObject(i) ?: continue
                val chatFallbackTime = cObj.optString("startedAt", "").trim()
                    .ifBlank { cObj.optString("stoppedAt", "").trim() }
                val lines = cObj.optJSONArray("lines") ?: continue
                for (j in 0 until lines.length()) {
                    val ln = lines.optJSONObject(j) ?: continue
                    val role = ln.optString("role", "").trim()
                    val text = ln.optString("text", "").trim()
                    val time = ln.optString("time", "").trim().ifBlank { chatFallbackTime }
                    val isHandoff = role.equals("ROLE_HANDOFF", ignoreCase = true)
                    if (role.isNotEmpty() && (text.isNotEmpty() || (includeHandoff && isHandoff))) {
                        add(LiveVoiceTranscriptLine(role = role, text = text, timeIso = time))
                    }
                }
            }
        }
    }.getOrDefault(emptyList())
}

internal fun isVoiceHandoffRawTextCompat(text: String): Boolean =
    text.contains("<voice_instructions>") || text.contains("<talker_agent_context>")

internal fun cleanLiveVoiceTextCompat(raw: String): String {
    var s = raw.replace(Regex("[ \\t]+"), " ").trim()
    if (s.isEmpty()) return s
    val cjk = "[\\u4E00-\\u9FFF\\u3400-\\u4DBF]"
    s = Regex("(?<=$cjk)\\s+,\\s+(?=$cjk)").replace(s, "，")
    val betweenCjk = Regex("(?<=$cjk)\\s+(?=$cjk)")
    var prev: String
    do {
        prev = s
        s = betweenCjk.replace(s, "")
    } while (s != prev)
    s = Regex("(?<=$cjk)\\s+(?=[，。？！：；、,.?!:;])").replace(s, "")
    s = Regex("(?<=[，。？！：；、])\\s+(?=$cjk)").replace(s, "")
    return s.trim()
}

internal fun normalizeVoiceCompareKeyCompat(raw: String): String {
    val noParens = raw.replace(Regex("""（[^）]{1,24}）|\([^)]{1,24}\)"""), "")
    return noParens.lowercase().replace(Regex("""[^\p{L}\p{N}]"""), "")
}

private fun bigramOverlapCountCompat(ka: String, kb: String): Int {
    if (ka.length < 2 || kb.length < 2) return 0
    val bigramsA = HashMap<String, Int>(ka.length)
    for (i in 0 until ka.length - 1) {
        val bg = ka.substring(i, i + 2)
        bigramsA[bg] = (bigramsA[bg] ?: 0) + 1
    }
    var overlap = 0
    for (i in 0 until kb.length - 1) {
        val bg = kb.substring(i, i + 2)
        val cnt = bigramsA[bg] ?: 0
        if (cnt > 0) {
            overlap++
            bigramsA[bg] = cnt - 1
        }
    }
    return overlap
}

internal fun isNearDuplicateVoiceTextCompat(a: String, b: String): Boolean {
    val ka = normalizeVoiceCompareKeyCompat(a)
    val kb = normalizeVoiceCompareKeyCompat(b)
    if (ka.isEmpty() || kb.isEmpty()) return false
    if (ka == kb) return true
    val minLen = minOf(ka.length, kb.length)
    if (minLen >= 6 && (ka.contains(kb) || kb.contains(ka))) return true
    if (minLen >= 10) {
        val overlap = bigramOverlapCountCompat(ka, kb)
        val dice = (2.0 * overlap) / ((ka.length - 1) + (kb.length - 1))
        if (dice >= 0.78) return true
    }
    return false
}

internal fun isHandoffParaphraseMatchCompat(spoken: String, backendText: String): Boolean {
    if (isNearDuplicateVoiceTextCompat(spoken, backendText)) return true
    val ka = normalizeVoiceCompareKeyCompat(spoken)
    val kb = normalizeVoiceCompareKeyCompat(backendText)
    val minLen = minOf(ka.length, kb.length)
    if (minLen < 16) return false
    var commonPrefix = 0
    while (commonPrefix < minLen && ka[commonPrefix] == kb[commonPrefix]) commonPrefix++
    if (commonPrefix >= 16) return true
    val overlap = bigramOverlapCountCompat(ka, kb)
    val totalA = ka.length - 1
    val totalB = kb.length - 1
    val dice = (2.0 * overlap) / (totalA + totalB)
    val containment = overlap.toDouble() / minOf(totalA, totalB).coerceAtLeast(1)
    return dice >= 0.45 || (minLen >= 24 && containment >= 0.58)
}

private data class TalkerContextEntryCompat(
    val isUser: Boolean,
    val text: String,
    val hasTimestamp: Boolean
)

private fun extractTalkerContextEntriesCompat(raw: String): List<TalkerContextEntryCompat> {
    val startTag = "<talker_agent_context>"
    val endTag = "</talker_agent_context>"
    val startIdx = raw.indexOf(startTag)
    if (startIdx < 0) return emptyList()
    val bodyStart = startIdx + startTag.length
    val endIdx = raw.indexOf(endTag, startIndex = bodyStart)
    val body = if (endIdx >= 0) raw.substring(bodyStart, endIdx) else raw.substring(bodyStart)
    val lineRegex = Regex("""^(\[[^\]]+\]\s*)?(user|talker)\s*:\s*"(.*)"\s*$""", RegexOption.IGNORE_CASE)
    return buildList {
        body.lineSequence().forEach { line ->
            val m = lineRegex.matchEntire(line.trim()) ?: return@forEach
            val hasTs = m.groupValues[1].isNotBlank()
            val isUser = m.groupValues[2].equals("user", ignoreCase = true)
            val cleaned = cleanLiveVoiceTextCompat(m.groupValues[3])
            if (cleaned.isNotEmpty()) add(TalkerContextEntryCompat(isUser = isUser, text = cleaned, hasTimestamp = hasTs))
        }
    }
}

private fun extractAssistantPlainTextCompat(msg: ChatMessage.AssistantMessage): String =
    msg.blocks
        .filterIsInstance<AssistantBlock.TextBlock>()
        .joinToString("\n") { it.text }
        .trim()

internal fun mergeAssistantTurnsCompat(
    first: ChatMessage.AssistantMessage,
    second: ChatMessage.AssistantMessage,
    mergedId: String
): ChatMessage.AssistantMessage {
    val mergedBlocks = first.blocks.toMutableList()
    val firstLastTextIdx = mergedBlocks.indexOfLast { it is AssistantBlock.TextBlock }
    val secondBlocks = second.blocks
    val secondFirstTextIdx = secondBlocks.indexOfFirst { it is AssistantBlock.TextBlock }
    var skipSecondIdx = -1
    if (firstLastTextIdx >= 0 && secondFirstTextIdx == 0) {
        val firstText = (mergedBlocks[firstLastTextIdx] as AssistantBlock.TextBlock).text
        val secondText = (secondBlocks[0] as AssistantBlock.TextBlock).text
        if (isNearDuplicateVoiceTextCompat(firstText, secondText)) {
            val richer = if (secondText.length >= firstText.length) secondText else firstText
            mergedBlocks[firstLastTextIdx] = AssistantBlock.TextBlock(richer)
            skipSecondIdx = 0
        }
    }
    secondBlocks.forEachIndexed { idx, block ->
        if (idx == skipSecondIdx) return@forEachIndexed
        val last = mergedBlocks.lastOrNull()
        if (last is AssistantBlock.TextBlock && block is AssistantBlock.TextBlock) {
            val lastTrim = last.text.trim()
            val blockTrim = block.text.trim()
            if (isNearDuplicateVoiceTextCompat(lastTrim, blockTrim)) {
                val richer = if (blockTrim.length >= lastTrim.length) blockTrim else lastTrim
                mergedBlocks[mergedBlocks.lastIndex] = AssistantBlock.TextBlock(richer)
            } else {
                val combined = listOf(lastTrim, blockTrim)
                    .filter { it.isNotEmpty() }
                    .joinToString("\n\n")
                mergedBlocks[mergedBlocks.lastIndex] = AssistantBlock.TextBlock(combined)
            }
        } else {
            mergedBlocks.add(block)
        }
    }
    val mergedStartedAt = when {
        first.startedAtMs > 0L && second.startedAtMs > 0L -> minOf(first.startedAtMs, second.startedAtMs)
        first.startedAtMs > 0L -> first.startedAtMs
        else -> second.startedAtMs
    }
    val hasInProgressTool = mergedBlocks.any { it is AssistantBlock.ToolCallBlock && it.status == "in_progress" }
    val mergedStreaming = hasInProgressTool || if (secondBlocks.isNotEmpty()) second.isStreaming else first.isStreaming
    return first.copy(
        id = mergedId,
        blocks = mergedBlocks,
        isStreaming = mergedStreaming,
        startedAtMs = mergedStartedAt,
        durationMs = maxOf(first.durationMs, second.durationMs)
    )
}

internal fun sanitizeVoiceHandoffMessagesCompat(messages: List<ChatMessage>): List<ChatMessage> {
    if (messages.none { it is ChatMessage.UserMessage && isVoiceHandoffRawTextCompat(it.text) }) {
        return messages
    }
    val emittedUserTexts = mutableListOf<String>()
    return buildList {
        messages.forEach { msg ->
            if (msg is ChatMessage.UserMessage && isVoiceHandoffRawTextCompat(msg.text)) {
                val entries = extractTalkerContextEntriesCompat(msg.text)
                val spokenUsers = entries.filter { it.isUser && it.hasTimestamp }.map { it.text }
                val hasOnlySyntheticUser = spokenUsers.isEmpty() && entries.any { it.isUser && !it.hasTimestamp }
                if (hasOnlySyntheticUser) return@forEach
                val newUsers = spokenUsers.filter { u ->
                    emittedUserTexts.none { prev -> isNearDuplicateVoiceTextCompat(prev, u) }
                }
                val chosenText = when {
                    newUsers.isNotEmpty() -> newUsers.last()
                    spokenUsers.isNotEmpty() -> spokenUsers.last()
                    entries.isNotEmpty() -> ""
                    else -> msg.text
                        .replace(Regex("""<voice_instructions>[\s\S]*?</voice_instructions>"""), "")
                        .replace(Regex("""</?talker_agent_context>"""), "")
                        .let(::cleanLiveVoiceTextCompat)
                }
                if (chosenText.isNotEmpty()) {
                    emittedUserTexts.add(chosenText)
                    add(msg.copy(text = chosenText, audioPreviews = emptyList()))
                }
            } else {
                if (msg is ChatMessage.UserMessage && msg.text.isNotBlank()) {
                    emittedUserTexts.add(msg.text)
                }
                add(msg)
            }
        }
    }
}

internal fun isLiveVoiceMsgIdCompat(id: String): Boolean =
    id.startsWith("voice_u_") || id.startsWith("voice_a_") || id.startsWith("voice_live_")

internal fun isCurrentLiveCallOverlayMsgIdCompat(id: String, callStartedAtMs: Long): Boolean =
    if (callStartedAtMs > 0L) {
        id.startsWith("voice_live_${callStartedAtMs}_") ||
            id.startsWith("voice_live_u_") ||
            id.startsWith("voice_live_a_")
    } else {
        id.startsWith("voice_live_")
    }

internal fun isAnyHistoricalVoiceMsgIdCompat(id: String): Boolean =
    id.startsWith("voice_u_") || id.startsWith("voice_a_") || id.startsWith("voice_h_") || id.startsWith("voice_live_")

private fun ensureUniqueMessageIdsCompat(messages: List<ChatMessage>): List<ChatMessage> {
    if (messages.size <= 1) return messages
    val seen = HashSet<String>(messages.size * 2)
    var changed = false
    val out = ArrayList<ChatMessage>(messages.size)
    for (msg in messages) {
        val id = msg.id
        if (seen.add(id)) {
            out.add(msg)
        } else {
            changed = true
            var suffix = 2
            while (!seen.add("${id}_$suffix")) suffix++
            val uniqueId = "${id}_$suffix"
            out.add(
                when (msg) {
                    is ChatMessage.UserMessage -> msg.copy(id = uniqueId)
                    is ChatMessage.AssistantMessage -> msg.copy(id = uniqueId)
                }
            )
        }
    }
    return if (changed) out else messages
}

private fun voiceLineToAssistantBlockCompat(
    line: LiveVoiceTranscriptLine,
    idx: Int,
    callStartedAtMs: Long,
    stableBlockStartMs: (key: String, callStartedAtMs: Long) -> Long
): AssistantBlock? {
    val role = line.role.uppercase()
    val clean = cleanLiveVoiceTextCompat(line.text)
    return when (role) {
        "ROLE_THOUGHT" -> {
            val stableMs = stableBlockStartMs("thought_$idx", callStartedAtMs)
            AssistantBlock.ThoughtBlock(
                text = clean,
                startedAtMs = stableMs,
                durationMs = line.durationMs
            )
        }
        "ROLE_TOOL" -> {
            val stableMs = stableBlockStartMs("tool_$idx", callStartedAtMs)
            val kind = line.toolKind.ifBlank { "other" }
            val inputJson = if (kind == "search" && clean.isNotEmpty()) {
                JSONObject().put("query", clean).toString()
            } else ""
            AssistantBlock.ToolCallBlock(
                toolCallId = "voice_tool_${callStartedAtMs}_$idx",
                title = clean,
                kind = kind,
                status = if (line.isActive) "in_progress" else "completed",
                input = inputJson,
                startedAtMs = stableMs
            )
        }
        "ROLE_VOICE" -> {
            val text = if (line.isBackendWritten) line.text.trim() else clean
            if (text.isNotEmpty()) AssistantBlock.TextBlock(text) else null
        }
        else -> null
    }
}

private data class BaseConversationTurnCompat(
    val originalIndex: Int,
    val user: ChatMessage.UserMessage?,
    val assistants: List<ChatMessage.AssistantMessage>,
    val isVoiceHandoff: Boolean,
    val timestampMs: Long
)

private fun combineAssistantListCompat(list: List<ChatMessage.AssistantMessage>): ChatMessage.AssistantMessage? {
    if (list.isEmpty()) return null
    var acc = list.first()
    for (i in 1 until list.size) {
        acc = mergeAssistantTurnsCompat(acc, list[i], mergedId = acc.id)
    }
    return acc
}

private data class ScheduledHandoffCompat(
    val baseOriginalIndex: Int,
    val handoffLineIdx: Int,
    val assistant: ChatMessage.AssistantMessage
)

private data class VoiceTimelineSegmentCompat(
    val messages: MutableList<ChatMessage> = mutableListOf(),
    var startTimeMs: Long = 0L,
    var endTimeMs: Long = 0L
)

private data class NonHandoffInsertItem(
    val originalIndex: Int,
    val timestampMs: Long,
    val messages: List<ChatMessage>
)

internal fun mergeVoiceHistoryMessages(
    baseMessages: List<ChatMessage>,
    voiceLines: List<LiveVoiceTranscriptLine>,
    replaceLivePrefix: Boolean = false,
    callStartedAtMs: Long = 0L,
    stableBlockStartMs: (key: String, callStartedAtMs: Long) -> Long = { _, start -> start }
): List<ChatMessage> {
    if (voiceLines.isEmpty()) return sanitizeVoiceHandoffMessagesCompat(baseMessages)

    // Incremental live-call overlay path: preserve all prior history (including mixed normal + casual voice turns)
    if (replaceLivePrefix) {
        val baseHadHandoff = baseMessages.any { it is ChatMessage.UserMessage && isVoiceHandoffRawTextCompat(it.text) }
        val prefix = sanitizeVoiceHandoffMessagesCompat(
            baseMessages.filterNot { isCurrentLiveCallOverlayMsgIdCompat(it.id, callStartedAtMs) }
        )
        val prefixHasVoice = baseHadHandoff || prefix.any { isAnyHistoricalVoiceMsgIdCompat(it.id) }
        var cutIdx = -1
        if (prefix.isNotEmpty() && prefixHasVoice) {
            val lineTimes = LongArray(voiceLines.size) { parseIsoTimestampMsCompat(voiceLines[it].timeIso) ?: 0L }
            val anyTimestamped = lineTimes.any { it > 0L }
            if (callStartedAtMs > 0L && anyTimestamped) {
                val cutoffMs = callStartedAtMs - 5_000L
                for (idx in voiceLines.indices) {
                    if (lineTimes[idx] in 1L until cutoffMs) {
                        cutIdx = idx
                    }
                }
            }
            if (cutIdx < 0) {
                val prefixVoiceTexts = prefix.mapNotNull { msg ->
                    if (!baseHadHandoff && !isAnyHistoricalVoiceMsgIdCompat(msg.id)) return@mapNotNull null
                    when (msg) {
                        is ChatMessage.UserMessage -> msg.text.takeIf { it.isNotBlank() }
                        is ChatMessage.AssistantMessage -> extractAssistantPlainTextCompat(msg).takeIf { it.isNotBlank() }
                    }
                }
                if (prefixVoiceTexts.isNotEmpty()) {
                    var pCursor = 0
                    for (idx in voiceLines.indices) {
                        val r = voiceLines[idx].role.uppercase()
                        if (r == "ROLE_HANDOFF" || r == "ROLE_THOUGHT" || r == "ROLE_TOOL") {
                            if (cutIdx >= 0) cutIdx = idx
                            continue
                        }
                        val clean = cleanLiveVoiceTextCompat(voiceLines[idx].text)
                        if (clean.isEmpty()) continue
                        var matchedAt = -1
                        for (p in pCursor until prefixVoiceTexts.size) {
                            val pt = prefixVoiceTexts[p]
                            if (isNearDuplicateVoiceTextCompat(pt, clean) || isHandoffParaphraseMatchCompat(clean, pt)) {
                                matchedAt = p
                                break
                            }
                        }
                        if (matchedAt >= 0) {
                            cutIdx = idx
                            pCursor = matchedAt + 1
                        } else {
                            break
                        }
                    }
                }
            }
        }
        val liveIdPrefix = if (callStartedAtMs > 0L) "voice_live_${callStartedAtMs}" else "voice_live"
        val tailMsgs = mutableListOf<ChatMessage>()
        for (i in (cutIdx + 1) until voiceLines.size) {
            val line = voiceLines[i]
            val role = line.role.uppercase()
            if (role == "ROLE_HANDOFF") continue
            val lineTs = parseIsoTimestampMsCompat(line.timeIso) ?: 0L
            if (role == "ROLE_USER") {
                val clean = cleanLiveVoiceTextCompat(line.text)
                if (clean.isNotEmpty()) {
                    tailMsgs.add(
                        ChatMessage.UserMessage(
                            id = "${liveIdPrefix}_u_$i",
                            text = clean,
                            timestamp = if (lineTs > 0L) lineTs else callStartedAtMs
                        )
                    )
                }
            } else {
                val block = voiceLineToAssistantBlockCompat(line, i, callStartedAtMs, stableBlockStartMs) ?: continue
                val isBlockStreaming = line.isActive && (role == "ROLE_THOUGHT" || role == "ROLE_TOOL")
                val nextA = ChatMessage.AssistantMessage(
                    id = "${liveIdPrefix}_a_$i",
                    blocks = listOf(block),
                    isStreaming = isBlockStreaming,
                    timestamp = if (lineTs > 0L) lineTs else callStartedAtMs
                )
                val prev = tailMsgs.lastOrNull()
                if (prev is ChatMessage.AssistantMessage) {
                    tailMsgs[tailMsgs.lastIndex] = mergeAssistantTurnsCompat(prev, nextA, mergedId = prev.id)
                } else {
                    tailMsgs.add(nextA)
                }
            }
        }
        return ensureUniqueMessageIdsCompat(if (tailMsgs.isEmpty()) prefix else prefix + tailMsgs)
    }

    // Full chronological history merge path
    val baseTurns = mutableListOf<BaseConversationTurnCompat>()
    var curUser: ChatMessage.UserMessage? = null
    val curAssistants = mutableListOf<ChatMessage.AssistantMessage>()
    fun flushBaseTurn() {
        if (curUser != null || curAssistants.isNotEmpty()) {
            val u = curUser
            val assts = curAssistants.toList()
            val isHandoff = u != null && isVoiceHandoffRawTextCompat(u.text)
            val ts = u?.timestamp?.takeIf { it > 0L }
                ?: assts.firstOrNull { it.startedAtMs > 0L }?.startedAtMs
                ?: assts.firstOrNull { it.timestamp > 0L }?.timestamp
                ?: 0L
            baseTurns.add(
                BaseConversationTurnCompat(
                    originalIndex = baseTurns.size,
                    user = u,
                    assistants = assts,
                    isVoiceHandoff = isHandoff,
                    timestampMs = ts
                )
            )
            curUser = null
            curAssistants.clear()
        }
    }
    baseMessages.forEach { msg ->
        when (msg) {
            is ChatMessage.UserMessage -> {
                flushBaseTurn()
                curUser = msg
            }
            is ChatMessage.AssistantMessage -> curAssistants.add(msg)
        }
    }
    flushBaseTurn()

    val lineTimesMs = LongArray(voiceLines.size) { i ->
        parseIsoTimestampMsCompat(voiceLines[i].timeIso) ?: 0L
    }

    val handoffTurns = baseTurns.filter { it.isVoiceHandoff }
    val handoffLineIndices = voiceLines.indices.filter {
        voiceLines[it].role.equals("ROLE_HANDOFF", ignoreCase = true)
    }

    val pairedHandoffs = mutableListOf<Pair<Int, BaseConversationTurnCompat>>()
    val unmatchedHandoffs = mutableListOf<BaseConversationTurnCompat>()
    if (handoffTurns.size == handoffLineIndices.size) {
        for (k in handoffTurns.indices) {
            pairedHandoffs.add(handoffLineIndices[k] to handoffTurns[k])
        }
    } else {
        val anyHandoffLineTs = handoffLineIndices.any { lineTimesMs[it] > 0L }
        var hLinePos = 0
        for (hTurn in handoffTurns) {
            if (hLinePos >= handoffLineIndices.size) {
                unmatchedHandoffs.add(hTurn)
                continue
            }
            if (hTurn.timestampMs > 0L && anyHandoffLineTs) {
                var bestPos = -1
                var bestDiff = Long.MAX_VALUE
                for (j in hLinePos until handoffLineIndices.size) {
                    val lTs = lineTimesMs[handoffLineIndices[j]]
                    if (lTs <= 0L) continue
                    val diff = kotlin.math.abs(lTs - hTurn.timestampMs)
                    if (diff <= 120_000L && diff < bestDiff) {
                        bestDiff = diff
                        bestPos = j
                    }
                }
                if (bestPos >= 0) {
                    pairedHandoffs.add(handoffLineIndices[bestPos] to hTurn)
                    hLinePos = bestPos + 1
                } else if (lineTimesMs[handoffLineIndices[hLinePos]] <= 0L) {
                    pairedHandoffs.add(handoffLineIndices[hLinePos] to hTurn)
                    hLinePos++
                } else {
                    unmatchedHandoffs.add(hTurn)
                }
            } else {
                pairedHandoffs.add(handoffLineIndices[hLinePos] to hTurn)
                hLinePos++
            }
        }
    }

    val scheduledByLineIdx = mutableMapOf<Int, MutableList<ScheduledHandoffCompat>>()
    val handoffLineToBaseIdx = mutableMapOf<Int, Int>()
    for ((hIdx, hTurn) in pairedHandoffs) {
        handoffLineToBaseIdx[hIdx] = hTurn.originalIndex
        val hAsst = combineAssistantListCompat(hTurn.assistants) ?: continue
        val backendText = extractAssistantPlainTextCompat(hAsst)
        val hTimeMs = lineTimesMs[hIdx]
        var matchIdx = -1
        if (backendText.isNotBlank()) {
            for (k in (hIdx + 1) until voiceLines.size) {
                val cand = voiceLines[k]
                if (cand.role.equals("ROLE_HANDOFF", ignoreCase = true)) break
                val candTs = lineTimesMs[k]
                if (hTimeMs > 0L && candTs > 0L && (candTs - hTimeMs) > 5 * 60_000L) break
                if (cand.role.equals("ROLE_VOICE", ignoreCase = true) &&
                    isHandoffParaphraseMatchCompat(cand.text, backendText)
                ) {
                    matchIdx = k
                    break
                }
            }
        }
        val targetIdx = if (matchIdx >= 0) matchIdx else hIdx
        scheduledByLineIdx.getOrPut(targetIdx) { mutableListOf() }.add(
            ScheduledHandoffCompat(
                baseOriginalIndex = hTurn.originalIndex,
                handoffLineIdx = hIdx,
                assistant = hAsst
            )
        )
    }

    val segments = mutableListOf<VoiceTimelineSegmentCompat>()
    val handoffStartSegIdx = mutableMapOf<Int, Int>()
    val handoffEndSegIdx = mutableMapOf<Int, Int>()
    val consumedBackendTexts = mutableListOf<String>()
    var consumedHandoffInTurn = false

    fun touchSegTime(seg: VoiceTimelineSegmentCompat, ts: Long) {
        if (ts <= 0L) return
        if (seg.startTimeMs <= 0L || ts < seg.startTimeMs) seg.startTimeMs = ts
        if (ts > seg.endTimeMs) seg.endTimeMs = ts
    }

    fun startNewSegment(ts: Long): VoiceTimelineSegmentCompat {
        val seg = VoiceTimelineSegmentCompat()
        touchSegTime(seg, ts)
        segments.add(seg)
        return seg
    }

    fun ensureCurrentSegment(ts: Long): VoiceTimelineSegmentCompat {
        val cur = segments.lastOrNull()
        if (cur != null) {
            touchSegTime(cur, ts)
            return cur
        }
        return startNewSegment(ts)
    }

    fun appendOrMergeAssistant(a: ChatMessage.AssistantMessage, id: String, ts: Long) {
        val seg = ensureCurrentSegment(ts)
        val prev = seg.messages.lastOrNull()
        if (prev is ChatMessage.AssistantMessage) {
            seg.messages[seg.messages.lastIndex] = mergeAssistantTurnsCompat(prev, a, mergedId = id)
        } else {
            seg.messages.add(a.copy(id = id))
        }
    }

    voiceLines.forEachIndexed { i, line ->
        val role = line.role.uppercase()
        val ts = lineTimesMs[i]
        if (role == "ROLE_HANDOFF") {
            val baseIdx = handoffLineToBaseIdx[i]
            val scheduled = scheduledByLineIdx[i]
            if (baseIdx != null) {
                val seg = ensureCurrentSegment(ts)
                touchSegTime(seg, ts)
                handoffStartSegIdx[baseIdx] = segments.lastIndex
            }
            scheduled?.forEach { sh ->
                appendOrMergeAssistant(sh.assistant, "voice_h_${i}_${sh.assistant.id}", ts)
                handoffEndSegIdx[sh.baseOriginalIndex] = segments.lastIndex
                val bt = extractAssistantPlainTextCompat(sh.assistant)
                if (bt.isNotBlank()) {
                    consumedBackendTexts.add(bt)
                    consumedHandoffInTurn = true
                }
            }
            return@forEachIndexed
        }
        if (role == "ROLE_USER") {
            consumedHandoffInTurn = false
            val clean = cleanLiveVoiceTextCompat(line.text)
            if (clean.isNotEmpty()) {
                val seg = startNewSegment(ts)
                seg.messages.add(ChatMessage.UserMessage(id = "voice_u_$i", text = clean, timestamp = ts))
            }
            return@forEachIndexed
        }
        val scheduled = scheduledByLineIdx[i]
        if (!scheduled.isNullOrEmpty()) {
            scheduled.forEach { sh ->
                appendOrMergeAssistant(sh.assistant, "voice_h_${i}_${sh.assistant.id}", ts)
                handoffEndSegIdx[sh.baseOriginalIndex] = segments.lastIndex
                val bt = extractAssistantPlainTextCompat(sh.assistant)
                if (bt.isNotBlank()) {
                    consumedBackendTexts.add(bt)
                    consumedHandoffInTurn = true
                }
            }
            return@forEachIndexed
        }
        val clean = if (line.isBackendWritten) line.text.trim() else cleanLiveVoiceTextCompat(line.text)
        if (clean.isEmpty()) return@forEachIndexed
        if (role == "ROLE_VOICE") {
            if (consumedHandoffInTurn) return@forEachIndexed
            if (consumedBackendTexts.any { isNearDuplicateVoiceTextCompat(it, clean) }) return@forEachIndexed
            val plainA = ChatMessage.AssistantMessage(
                id = "voice_a_$i",
                blocks = listOf(AssistantBlock.TextBlock(clean)),
                isStreaming = false,
                timestamp = ts
            )
            appendOrMergeAssistant(plainA, "voice_a_$i", ts)
        } else {
            val block = voiceLineToAssistantBlockCompat(line, i, callStartedAtMs, stableBlockStartMs)
                ?: return@forEachIndexed
            val isBlockStreaming = line.isActive && (role == "ROLE_THOUGHT" || role == "ROLE_TOOL")
            val nextA = ChatMessage.AssistantMessage(
                id = "voice_a_$i",
                blocks = listOf(block),
                isStreaming = isBlockStreaming,
                timestamp = ts
            )
            appendOrMergeAssistant(nextA, "voice_a_$i", ts)
        }
    }

    // Re-index segments if any empty placeholder segment slipped in
    val nonEmptySegments = mutableListOf<VoiceTimelineSegmentCompat>()
    val oldToNewSegIdx = IntArray(segments.size) { -1 }
    for (idx in segments.indices) {
        if (segments[idx].messages.isNotEmpty()) {
            oldToNewSegIdx[idx] = nonEmptySegments.size
            nonEmptySegments.add(segments[idx])
        }
    }
    if (nonEmptySegments.isEmpty()) {
        return ensureUniqueMessageIdsCompat(sanitizeVoiceHandoffMessagesCompat(baseMessages))
    }

    fun remapSegIdx(oldIdx: Int?): Int? {
        if (oldIdx == null || oldIdx !in oldToNewSegIdx.indices) return null
        if (oldToNewSegIdx[oldIdx] >= 0) return oldToNewSegIdx[oldIdx]
        for (k in oldIdx downTo 0) if (oldToNewSegIdx[k] >= 0) return oldToNewSegIdx[k]
        for (k in oldIdx until oldToNewSegIdx.size) if (oldToNewSegIdx[k] >= 0) return oldToNewSegIdx[k]
        return null
    }

    val remappedStart = mutableMapOf<Int, Int>()
    val remappedEnd = mutableMapOf<Int, Int>()
    handoffStartSegIdx.forEach { (bIdx, sIdx) -> remapSegIdx(sIdx)?.let { remappedStart[bIdx] = it } }
    handoffEndSegIdx.forEach { (bIdx, sIdx) -> remapSegIdx(sIdx)?.let { remappedEnd[bIdx] = it } }
    // Ensure every paired handoff with a start has an end (and vice versa)
    for (bIdx in (remappedStart.keys + remappedEnd.keys)) {
        val s = remappedStart[bIdx] ?: remappedEnd[bIdx]!!
        val e = (remappedEnd[bIdx] ?: s).coerceAtLeast(s)
        remappedStart[bIdx] = s
        remappedEnd[bIdx] = e
    }

    // Propagate missing timestamps inside nonEmptySegments so sparse missing line timestamps remain ordered
    val hasAnyVoiceTimestamp = nonEmptySegments.any { it.startTimeMs > 0L || it.endTimeMs > 0L }
    if (hasAnyVoiceTimestamp) {
        var lastKnown = 0L
        for (seg in nonEmptySegments) {
            if (seg.startTimeMs > 0L) {
                lastKnown = seg.endTimeMs.takeIf { it > 0L } ?: seg.startTimeMs
            } else if (lastKnown > 0L) {
                seg.startTimeMs = lastKnown
                seg.endTimeMs = lastKnown
            }
        }
        var nextKnown = 0L
        for (idx in nonEmptySegments.lastIndex downTo 0) {
            val seg = nonEmptySegments[idx]
            if (seg.startTimeMs > 0L) {
                nextKnown = seg.startTimeMs
            } else if (nextKnown > 0L) {
                seg.startTimeMs = nextKnown
                seg.endTimeMs = nextKnown
            }
        }
    }

    // Collect non-handoff base turns + any unmatched leftover handoff turns in original base order
    val turnsToInsert = mutableListOf<NonHandoffInsertItem>()
    for (turn in baseTurns) {
        if (!turn.isVoiceHandoff) {
            val msgs = buildList<ChatMessage> {
                turn.user?.let(::add)
                addAll(turn.assistants)
            }
            if (msgs.isNotEmpty()) {
                turnsToInsert.add(NonHandoffInsertItem(turn.originalIndex, turn.timestampMs, msgs))
            }
        }
    }
    for (hTurn in unmatchedHandoffs) {
        val rawMsgs = buildList<ChatMessage> {
            hTurn.user?.let(::add)
            addAll(hTurn.assistants)
        }
        val cleaned = sanitizeVoiceHandoffMessagesCompat(rawMsgs)
        if (cleaned.isNotEmpty()) {
            turnsToInsert.add(NonHandoffInsertItem(hTurn.originalIndex, hTurn.timestampMs, cleaned))
        }
    }
    turnsToInsert.sortBy { it.originalIndex }

    val slots = Array(nonEmptySegments.size + 1) { mutableListOf<ChatMessage>() }
    var cursor = 0
    for (item in turnsToInsert) {
        val prevAnchorEnd = remappedEnd.entries
            .filter { it.key < item.originalIndex }
            .maxOfOrNull { it.value }
        val nextAnchorStart = remappedStart.entries
            .filter { it.key > item.originalIndex }
            .minOfOrNull { it.value }

        val minSlot = maxOf(cursor, if (prevAnchorEnd != null) prevAnchorEnd + 1 else 0)
            .coerceAtMost(nonEmptySegments.size)
        val maxSlot = (nextAnchorStart ?: nonEmptySegments.size)
            .coerceIn(minSlot, nonEmptySegments.size)

        val chosenSlot = if (item.timestampMs > 0L && hasAnyVoiceTimestamp) {
            var pos = minSlot
            while (pos < maxSlot) {
                val segTs = nonEmptySegments[pos].startTimeMs.takeIf { it > 0L }
                    ?: nonEmptySegments[pos].endTimeMs
                if (segTs > 0L && segTs > item.timestampMs) {
                    break
                }
                pos++
            }
            pos
        } else {
            when {
                prevAnchorEnd == null && nextAnchorStart != null -> minSlot
                prevAnchorEnd != null && nextAnchorStart == null -> maxSlot
                prevAnchorEnd != null && nextAnchorStart != null -> minSlot
                else -> minSlot
            }
        }

        cursor = chosenSlot
        slots[chosenSlot].addAll(item.messages)
    }

    val merged = buildList<ChatMessage> {
        for (sIdx in nonEmptySegments.indices) {
            addAll(slots[sIdx])
            addAll(nonEmptySegments[sIdx].messages)
        }
        addAll(slots[nonEmptySegments.size])
    }
    return ensureUniqueMessageIdsCompat(merged)
}

internal fun matchReplayUserTurnIndex(
    userMsg: ChatMessage.UserMessage,
    turnMedia: List<AgyCliManager.SessionTurnMedia>,
    startCursor: Int
): Int {
    if (startCursor !in turnMedia.indices) return -1
    val trimmedText = userMsg.text.trim()
    val mIsHandoff = isVoiceHandoffRawTextCompat(userMsg.text)

    if (trimmedText.isNotEmpty()) {
        for (ti in startCursor until turnMedia.size) {
            if (turnMedia[ti].userText == trimmedText) return ti
        }
    }
    if (trimmedText.isEmpty() && userMsg.audioPreviews.isNotEmpty()) {
        for (ti in startCursor until turnMedia.size) {
            if (turnMedia[ti].audios.isNotEmpty() && turnMedia[ti].userText.isBlank()) return ti
        }
    }
    if (trimmedText.isEmpty() && (userMsg.imagePreviews.isNotEmpty() || userMsg.videoPreviews.isNotEmpty())) {
        for (ti in startCursor until turnMedia.size) {
            if (turnMedia[ti].userText.isBlank() &&
                (turnMedia[ti].images.isNotEmpty() || turnMedia[ti].videos.isNotEmpty())
            ) {
                return ti
            }
        }
    }
    if (!mIsHandoff && trimmedText.isNotEmpty()) {
        val collapseWs = Regex("\\s+")
        val normM = collapseWs.replace(trimmedText, " ").trim()
        for (ti in startCursor until turnMedia.size) {
            val tm = turnMedia[ti]
            if (tm.isVoiceHandoff || tm.userText.isBlank()) continue
            val normTm = collapseWs.replace(tm.userText, " ").trim()
            val minLen = minOf(normM.length, normTm.length)
            if (normTm == normM || (minLen >= 8 && (normTm.contains(normM) || normM.contains(normTm)))) {
                return ti
            }
        }
        for (ti in startCursor until turnMedia.size) {
            val tm = turnMedia[ti]
            if (!tm.isVoiceHandoff && tm.userText.isNotBlank()) return ti
        }
    }
    if (mIsHandoff) {
        for (ti in startCursor until turnMedia.size) {
            if (turnMedia[ti].isVoiceHandoff) return ti
        }
    }
    return -1
}
