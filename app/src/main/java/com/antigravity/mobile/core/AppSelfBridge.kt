package com.antigravity.mobile.core

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Debug
import android.os.Handler as AndroidHandler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.widget.Toast
import com.antigravity.mobile.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * Unified self-control bridge letting the agent inspect and control Antigravity itself
 * via PhoneControlServer (/self/...), phone-ctl self, and MCP tool app_self.
 * Never echoes raw OAuth tokens or API key secrets.
 */
object AppSelfBridge {

    data class UndoEntry(
        val key: String,
        val prevValue: String,
        val timestampMs: Long
    )

    interface Handler {
        fun snapshotJson(): JSONObject
        fun doctorMetricsJson(): JSONObject
        fun currentSettingValue(key: String): String?
        fun setSetting(key: String, value: String, confirm: Boolean): Pair<Int, JSONObject>
        fun listAccountsJson(): JSONObject
        fun accountAction(sub: String, id: String, confirm: Boolean): Pair<Int, JSONObject>
        fun listSessionsJson(): JSONObject
        fun sessionTitleForId(id: String): String
        fun sessionAction(sub: String, id: String, title: String, pinned: Boolean?, confirm: Boolean): Pair<Int, JSONObject>
        fun cleanStorage(selected: Set<CleanupCategory>, onResult: (CleanupResult) -> Unit)
        fun engineAction(sub: String, targetMode: ExecutionMode?)
        fun logsJson(tail: Int): JSONObject
    }

    @Volatile
    var handler: Handler? = null

    @Volatile
    private var lastUndo: UndoEntry? = null

    private val mainHandler = AndroidHandler(Looper.getMainLooper())
    private val _pendingOpenSettingsTab = MutableStateFlow<Int?>(null)
    val pendingOpenSettingsTab: StateFlow<Int?> = _pendingOpenSettingsTab.asStateFlow()

    fun consumePendingOpenSettingsTab() {
        _pendingOpenSettingsTab.value = null
    }

    fun maskSecret(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        return if (t.length <= 6) "****" else "****${t.takeLast(4)}"
    }

    private fun defaultValueForKey(key: String, mode: ExecutionMode): String? = when (key) {
        "theme" -> "system"
        "language" -> "system"
        "workspace" -> "/sdcard"
        "add_dirs" -> ""
        "auto_approve" -> "true"
        "sandbox" -> "false"
        "proxy" -> ""
        "default_agent" -> ""
        "gcp_project" -> ""
        "gcp_location" -> "global"
        "dynamic_color" -> "false"
        "super_island" -> "false"
        "fast_control_direct_api" -> "false"
        "fast_control_model" -> ""
        "fast_control_direct_api_model" -> ""
        "context_indicator" -> "true"
        "auto_expand_thinking" -> "false"
        "auto_keep_accessibility" -> "true"
        "overlay_conflict" -> "passthrough"
        "voice_trigger" -> "hold_to_talk"
        "group_sessions" -> "true"
        "particle" -> """{"scope":"welcome_only","presetId":"official","chatAlpha":0.42,"showInOverlay":false}"""
        "palette" -> if (mode == ExecutionMode.ROOT) "dark:default" else "light:default"
        else -> null
    }

    private fun showFeedback(context: Context, message: String, islandDetail: String? = null) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        mainHandler.post {
            runCatching { Toast.makeText(context.applicationContext, clean, Toast.LENGTH_SHORT).show() }
        }
        val activeRunning = LiveTaskStateHolder.state.value.isRunning
        if (islandDetail != null && !activeRunning) {
            runCatching {
                AgyEngineService.updateLiveTask(
                    context = context.applicationContext,
                    shortStatus = AppI18n.tr("自控操作", "Self"),
                    title = "Antigravity",
                    detail = islandDetail,
                    progress = 100,
                    isRunning = false
                )
            }
        }
    }

    private fun scheduleRestartApp(context: Context, delayMs: Long = 1000L) {
        val appCtx = context.applicationContext
        mainHandler.postDelayed({
            runCatching {
                val launch = appCtx.packageManager.getLaunchIntentForPackage(appCtx.packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                if (launch != null) {
                    appCtx.startActivity(launch)
                }
                kotlin.system.exitProcess(0)
            }
        }, delayMs)
    }

    private fun parseBool(raw: String): Boolean? = when (raw.trim().lowercase()) {
        "1", "true", "yes", "on" -> true
        "0", "false", "no", "off" -> false
        else -> null
    }

    private fun jsonOk(extra: JSONObject.() -> Unit = {}): Pair<Int, JSONObject> =
        200 to JSONObject().apply {
            put("ok", true)
            extra()
        }

    private fun jsonErr(code: Int, message: String): Pair<Int, JSONObject> =
        code to JSONObject().apply {
            put("ok", false)
            put("error", message)
        }

    private fun probeRootGranted(): Boolean = runCatching {
        val p = ProcessBuilder("/system/bin/su", "-c", "id -u").redirectErrorStream(true).start()
        val done = p.waitFor(1500L, TimeUnit.MILLISECONDS)
        if (!done) {
            p.destroyForcibly()
            return@runCatching false
        }
        p.inputStream.bufferedReader().readText().trim() == "0"
    }.getOrDefault(false)

    private fun probeProxyReachable(proxyUrl: String): Boolean? {
        val trimmed = proxyUrl.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val uri = URI(if (trimmed.contains("://")) trimmed else "http://$trimmed")
            val host = uri.host ?: return@runCatching false
            val port = if (uri.port > 0) uri.port else when (uri.scheme?.lowercase()) {
                "https" -> 443
                "socks5", "socks5h" -> 1080
                else -> 80
            }
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), 1200)
                true
            }
        }.getOrDefault(false)
    }

    private fun buildDoctorJson(context: Context, h: Handler?): JSONObject {
        val prefs = AppPrefs(context)
        val isRootSession = prefs.executionMode == ExecutionMode.ROOT
        val appRootAvailable = probeRootGranted()
        val perms = DevicePermissionHelper.inspectSyncPermissions(
            context = context,
            rootGranted = appRootAvailable,
            autoKeepEnabled = prefs.autoKeepAccessibility
        )
        val permsArr = JSONArray()
        perms.forEach { item ->
            permsArr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("granted", item.granted ?: JSONObject.NULL)
            })
        }
        val overlayPerm = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        val ov = LiveTaskStateHolder.overlayVisibility.value
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val proxyUrl = prefs.proxyUrl
        val proxyReachable = probeProxyReachable(proxyUrl)
        val memInfo = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val rt = Runtime.getRuntime()
        val availMb = runCatching { StatFs(context.filesDir.path).availableBytes / (1024L * 1024L) }.getOrDefault(-1L)
        val metrics = h?.doctorMetricsJson() ?: JSONObject()

        return JSONObject().apply {
            put("ok", true)
            put("permissions", permsArr)
            put("overlayPermission", overlayPerm)
            put("overlayNote", "Uses TYPE_ACCESSIBILITY_OVERLAY when Accessibility is enabled; SYSTEM_ALERT_WINDOW is only a fallback.")
            put("accessibilityServiceBound", AgyAccessibilityService.instance != null)
            put("autoKeepAccessibility", prefs.autoKeepAccessibility)
            put("sessionIsRoot", isRootSession)
            put("appRootAvailable", appRootAvailable)
            put("capabilities", CapabilityIsolator.buildCapabilitiesJson(context, prefs.executionMode, appRootAvailable))
            put("overlayVisible", ov.visible)
            put("overlayPolicy", prefs.getOverlayConflictMode(prefs.executionMode).name.lowercase())
            put("network", JSONObject().apply {
                put("online", online)
                put("vpn", vpn)
                put("proxyConfigured", proxyUrl.isNotBlank())
                put("proxyReachable", proxyReachable ?: JSONObject.NULL)
            })
            put("health", JSONObject().apply {
                put("appPssMb", (memInfo.totalPss / 1024.0 * 10).toInt() / 10.0)
                put("javaHeapUsedMb", ((rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0) * 10).toInt() / 10.0)
                put("javaHeapMaxMb", (rt.maxMemory() / (1024.0 * 1024.0) * 10).toInt() / 10.0)
                put("diskFreeMb", availMb)
                put("engineAlive", metrics.optBoolean("engineAlive", false))
                put("connectionState", metrics.optString("connectionState", "unknown"))
                put("mode", prefs.executionMode.name.lowercase())
                put("lastConnectMs", metrics.optLong("lastConnectMs", -1L))
                put("recentErrorCount", metrics.optInt("recentErrorCount", 0))
                put("hasCrashReport", DiagnosticsHelper.hasPendingCrash(context))
            })
            put("undoAvailable", lastUndo != null)
            lastUndo?.let { put("lastUndoKey", it.key) }
        }
    }

    fun handleHttp(
        context: Context,
        path: String,
        query: Map<String, String>,
        body: ByteArray
    ): Pair<Int, JSONObject> {
        val bodyText = body.toString(StandardCharsets.UTF_8).trim()
        val bodyJson = if (bodyText.startsWith("{")) runCatching { JSONObject(bodyText) }.getOrNull() else null
        fun param(name: String): String =
            query[name]?.takeIf { it.isNotEmpty() }
                ?: bodyJson?.optString(name, "")?.takeIf { it.isNotEmpty() }
                ?: ""
        val confirm = parseBool(param("confirm")) == true
        val dryRun = parseBool(param("dry_run")) == true
        val subPath = path.removePrefix("/self").trimStart('/').lowercase()
        val action = when (subPath) {
            "", "status" -> "status"
            "doctor" -> "doctor"
            "set" -> "set"
            "reset" -> "reset"
            "undo" -> "undo"
            "storage" -> "storage"
            "sessions-disk" -> "sessions-disk"
            "clean" -> "clean"
            "accounts" -> "accounts"
            "account" -> "account"
            "sessions" -> "sessions"
            "session" -> "session"
            "logs" -> "logs"
            "engine" -> "engine"
            "ui" -> "ui"
            else -> return jsonErr(404, "Unknown self endpoint: $path")
        }
        val value = param("value").ifEmpty {
            if (bodyJson == null && bodyText.isNotEmpty() && action == "set") bodyText else ""
        }
        return executeAction(
            context = context,
            action = action,
            key = param("key"),
            value = value,
            sub = param("sub"),
            target = param("id").ifEmpty { param("target") },
            title = param("title"),
            pinned = parseBool(param("pinned")),
            cats = param("cats"),
            confirm = confirm,
            dryRun = dryRun,
            sort = param("sort").ifEmpty { "size" },
            limit = param("limit").toIntOrNull() ?: 20,
            tab = param("tab").toIntOrNull(),
            tail = param("tail").toIntOrNull() ?: 40,
            msg = param("msg")
        )
    }

    fun handleMcp(context: Context, args: JSONObject): JSONObject {
        val action = args.optString("action", "status").trim().lowercase()
        val pinnedObj = if (args.has("pinned") && !args.isNull("pinned")) args.optBoolean("pinned") else null
        val tabObj = if (args.has("tab") && !args.isNull("tab")) args.optInt("tab") else null
        val (code, resp) = executeAction(
            context = context,
            action = action,
            key = args.optString("key", ""),
            value = args.optString("value", ""),
            sub = args.optString("sub", ""),
            target = args.optString("id", "").ifEmpty { args.optString("target", "") },
            title = args.optString("title", ""),
            pinned = pinnedObj,
            cats = args.optString("cats", ""),
            confirm = args.optBoolean("confirm", false),
            dryRun = args.optBoolean("dry_run", false),
            sort = args.optString("sort", "size"),
            limit = args.optInt("limit", 20),
            tab = tabObj,
            tail = args.optInt("tail", 40),
            msg = args.optString("msg", "")
        )
        return JSONObject().apply {
            put("content", JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", resp.toString(2))
                })
            })
            put("isError", code >= 400)
        }
    }

    fun executeAction(
        context: Context,
        action: String,
        key: String = "",
        value: String = "",
        sub: String = "",
        target: String = "",
        title: String = "",
        pinned: Boolean? = null,
        cats: String = "",
        confirm: Boolean = false,
        dryRun: Boolean = false,
        sort: String = "size",
        limit: Int = 20,
        tab: Int? = null,
        tail: Int = 40,
        msg: String = ""
    ): Pair<Int, JSONObject> {
        val h = handler
        return when (action) {
            "status" -> {
                val base = h?.snapshotJson() ?: fallbackSnapshotJson(context)
                val prefs = AppPrefs(context)
                base.put("ok", true)
                base.put("sessionIsRoot", prefs.executionMode == ExecutionMode.ROOT)
                base.put("capabilities", CapabilityIsolator.buildCapabilitiesJson(context, prefs.executionMode, appRootAvailable = null))
                base.put("undoAvailable", lastUndo != null)
                200 to base
            }
            "doctor" -> 200 to buildDoctorJson(context, h)
            "set" -> {
                val cleanKey = key.trim().lowercase()
                if (cleanKey.isEmpty()) {
                    return jsonErr(400, "Missing setting key")
                }
                val canUndo = !cleanKey.startsWith("api_key") && cleanKey != "model" && cleanKey != "effort"
                val prevVal = if (canUndo) h?.currentSettingValue(cleanKey) else null
                val res = h?.setSetting(cleanKey, value, confirm)
                    ?: fallbackSetSetting(context, cleanKey, value, confirm)
                if (res.first == 200) {
                    if (canUndo && prevVal != null) {
                        lastUndo = UndoEntry(cleanKey, prevVal, System.currentTimeMillis())
                        res.second.put("undoAvailable", true)
                    }
                    val label = if (cleanKey.startsWith("api_key")) cleanKey else "$cleanKey=${value.take(28)}"
                    showFeedback(
                        context,
                        AppI18n.tr("已更新设置：$cleanKey", "Updated: $cleanKey"),
                        label
                    )
                }
                res
            }
            "reset" -> {
                val cleanKey = key.trim().lowercase()
                if (cleanKey.isEmpty()) return jsonErr(400, "Missing setting key to reset")
                val prefs = AppPrefs(context)
                val defVal = defaultValueForKey(cleanKey, prefs.executionMode)
                    ?: return jsonErr(400, "Setting '$cleanKey' does not support reset")
                val prevVal = h?.currentSettingValue(cleanKey)
                val res = h?.setSetting(cleanKey, defVal, false)
                    ?: fallbackSetSetting(context, cleanKey, defVal, false)
                if (res.first == 200) {
                    if (prevVal != null) {
                        lastUndo = UndoEntry(cleanKey, prevVal, System.currentTimeMillis())
                    }
                    res.second.put("reset", true)
                    res.second.put("undoAvailable", prevVal != null)
                    showFeedback(context, AppI18n.tr("已恢复默认：$cleanKey", "Reset: $cleanKey"), cleanKey)
                }
                res
            }
            "undo" -> {
                val entry = lastUndo ?: return jsonErr(404, "No recent setting change to undo")
                val res = h?.setSetting(entry.key, entry.prevValue, false)
                    ?: fallbackSetSetting(context, entry.key, entry.prevValue, false)
                if (res.first == 200) {
                    lastUndo = null
                    res.second.put("undoneKey", entry.key)
                    res.second.put("restoredValue", entry.prevValue)
                    showFeedback(context, AppI18n.tr("已撤销：${entry.key}", "Undone: ${entry.key}"), entry.key)
                }
                res
            }
            "storage" -> {
                val prefs = AppPrefs(context)
                val isRoot = prefs.executionMode == ExecutionMode.ROOT
                val bd = runBlocking { StorageCleanupHelper.measure(context, checkRoot = isRoot) }
                val catsObj = JSONObject()
                bd.bytes.forEach { (cat, bytes) ->
                    val name = catToWireName(cat)
                    catsObj.put(name, JSONObject().apply {
                        put("bytes", bytes)
                        put("formatted", StorageCleanupHelper.formatBytes(bytes))
                    })
                }
                jsonOk {
                    put("uniqueTotalBytes", bd.uniqueTotalBytes)
                    put("totalFormatted", StorageCleanupHelper.formatBytes(bd.uniqueTotalBytes))
                    put("hasRootEnv", bd.hasRootEnv)
                    put("hasHotKernel", bd.hasHotKernel)
                    put("categories", catsObj)
                    put("breakdown", JSONObject().apply {
                        put("normalCache", StorageCleanupHelper.formatBytes(bd.normalCacheBytes))
                        put("rootTmp", StorageCleanupHelper.formatBytes(bd.rootTmpBytes))
                        put("normalSessions", StorageCleanupHelper.formatBytes(bd.normalSessionBytes))
                        put("rootSessions", StorageCleanupHelper.formatBytes(bd.rootSessionBytes))
                        put("accounts", StorageCleanupHelper.formatBytes(bd.accountsBytes))
                        put("rootEnv", StorageCleanupHelper.formatBytes(bd.rootEnvBytes))
                        put("cliKernel", StorageCleanupHelper.formatBytes(bd.kernelBytes))
                    })
                    put("overlapNote", "rootTmp and rootSessions live inside /data/adb/agy-root (rootEnv); uniqueTotalBytes counts shared dirs once. Never touches /sdcard.")
                }
            }
            "sessions-disk" -> {
                val prefs = AppPrefs(context)
                val isRoot = prefs.executionMode == ExecutionMode.ROOT
                val items = runBlocking {
                    StorageCleanupHelper.listSessionsByDisk(
                        context = context,
                        checkRoot = isRoot,
                        sort = sort,
                        limit = limit
                    )
                }
                val arr = JSONArray()
                items.forEach { item ->
                    arr.put(JSONObject().apply {
                        put("sessionId", item.sessionId)
                        put("title", h?.sessionTitleForId(item.sessionId).orEmpty())
                        put("mode", item.mode)
                        put("bytes", item.sizeBytes)
                        put("formatted", StorageCleanupHelper.formatBytes(item.sizeBytes))
                        put("lastModifiedMs", item.lastModifiedMs)
                    })
                }
                jsonOk {
                    put("sort", sort)
                    put("count", items.size)
                    put("sessions", arr)
                }
            }
            "clean" -> {
                val requested = parseCleanupCategories(cats)
                if (requested.isEmpty()) {
                    return jsonErr(400, "Usage: cats=<cache,sessions,accounts,root_env,cli_kernel,all> [--dry-run] [--confirm]")
                }
                val prefs = AppPrefs(context)
                val isRoot = prefs.executionMode == ExecutionMode.ROOT
                if (!isRoot && CleanupCategory.ROOT_ENV in requested) {
                    return jsonErr(403, "root_env cleanup is only available in ROOT mode.")
                }
                val bd = runBlocking { StorageCleanupHelper.measure(context, checkRoot = isRoot || CleanupCategory.ROOT_ENV in requested) }
                val estBytes = bd.estimateFreedBytes(requested)
                val estText = StorageCleanupHelper.formatBytes(estBytes)
                val requiresRestart = requested.any {
                    it == CleanupCategory.ACCOUNTS_AND_PREFS ||
                        it == CleanupCategory.ROOT_ENV ||
                        it == CleanupCategory.CLI_KERNEL
                }
                val highImpact = requested.any { it != CleanupCategory.CACHE }
                if (dryRun) {
                    return jsonOk {
                        put("dryRun", true)
                        put("categories", JSONArray(requested.map { catToWireName(it) }))
                        put("estimatedFreedBytes", estBytes)
                        put("estimatedFreedFormatted", estText)
                        put("requiresRestart", requiresRestart)
                        put(
                            "note",
                            if (highImpact) {
                                "No files were deleted. Pass confirm=true (without dry_run) to execute."
                            } else {
                                "No files were deleted. Run again without dry_run to execute (cache does not require confirm=true)."
                            }
                        )
                    }
                }
                if (highImpact && !confirm) {
                    return jsonErr(
                        400,
                        "CONFIRM_REQUIRED: Clearing ${requested.joinToString(",") { catToWireName(it) }} requires confirm=true (estimated freed: $estText)."
                    )
                }
                if (highImpact && h != null) {
                    showFeedback(
                        context,
                        if (requiresRestart) {
                            AppI18n.tr("即将清理并重启（预计释放 $estText）", "Cleaning & restarting (~$estText)")
                        } else {
                            AppI18n.tr("即将清理（预计释放 $estText）", "Cleaning (~$estText)")
                        },
                        estText
                    )
                    // Run after HTTP response flushes so stopping AgyEngineService doesn't sever the reply socket
                    mainHandler.postDelayed({
                        h.cleanStorage(requested) { res ->
                            val freedText = StorageCleanupHelper.formatBytes(res.freedBytes)
                            showFeedback(context, AppI18n.tr("已释放 $freedText", "Freed $freedText"))
                            if (res.requiresRestart) {
                                scheduleRestartApp(context, 400L)
                            }
                        }
                    }, 500L)
                    jsonOk {
                        put("scheduled", true)
                        put("cleaned", JSONArray(requested.map { catToWireName(it) }))
                        put("estimatedFreedBytes", estBytes)
                        put("estimatedFreedFormatted", estText)
                        put("requiresRestart", requiresRestart)
                        put("delayMs", 500)
                    }
                } else {
                    val res = runBlocking { StorageCleanupHelper.execute(context, requested, isRoot) }
                    val freedText = StorageCleanupHelper.formatBytes(res.freedBytes)
                    showFeedback(context, AppI18n.tr("已释放 $freedText", "Freed $freedText"), freedText)
                    if (res.requiresRestart) scheduleRestartApp(context, 1000L)
                    jsonOk {
                        put("cleaned", JSONArray(requested.map { catToWireName(it) }))
                        put("freedBytes", res.freedBytes)
                        put("freedFormatted", freedText)
                        put("requiresRestart", res.requiresRestart)
                        if (res.requiresRestart) put("restartScheduledInMs", 1000)
                    }
                }
            }
            "accounts" -> {
                val obj = h?.listAccountsJson() ?: fallbackAccountsJson(context)
                obj.put("ok", true)
                200 to obj
            }
            "account" -> {
                val s = sub.trim().lowercase()
                if (s !in setOf("switch", "delete", "logout")) {
                    return jsonErr(400, "Usage: account sub=<switch|delete|logout> [id=<id>] [confirm=true]")
                }
                if ((s == "delete" || s == "logout") && !confirm) {
                    return jsonErr(400, "CONFIRM_REQUIRED: account $s requires confirm=true.")
                }
                val vh = h ?: return jsonErr(503, "MainViewModel not attached; open Antigravity UI first.")
                val res = vh.accountAction(s, target.trim(), confirm)
                if (res.first == 200) {
                    val note = when (s) {
                        "switch" -> AppI18n.tr("正在切换账号", "Switching account")
                        "delete" -> AppI18n.tr("已删除保存的账号", "Deleted saved account")
                        else -> AppI18n.tr("已退出当前账号", "Signed out")
                    }
                    showFeedback(context, note, note)
                }
                res
            }
            "sessions" -> {
                val obj = h?.listSessionsJson() ?: JSONObject().put("sessions", JSONArray())
                obj.put("ok", true)
                200 to obj
            }
            "session" -> {
                val s = sub.trim().lowercase()
                if (s !in setOf("pin", "rename", "delete")) {
                    return jsonErr(400, "Usage: session sub=<pin|rename|delete> id=<sessionId> [title=...] [pinned=true|false] [confirm=true]")
                }
                if (s == "delete" && !confirm) {
                    return jsonErr(400, "CONFIRM_REQUIRED: session delete requires confirm=true.")
                }
                val vh = h ?: return jsonErr(503, "MainViewModel not attached; open Antigravity UI first.")
                val res = vh.sessionAction(s, target.trim(), title, pinned, confirm)
                if (res.first == 200) {
                    val note = when (s) {
                        "pin" -> AppI18n.tr("已更新会话置顶", "Updated session pin")
                        "rename" -> AppI18n.tr("已重命名会话", "Renamed session")
                        else -> AppI18n.tr("已删除会话", "Deleted session")
                    }
                    showFeedback(context, note, note)
                }
                res
            }
            "logs" -> {
                val clamped = tail.coerceIn(5, 120)
                val obj = h?.logsJson(clamped) ?: fallbackLogsJson(context)
                obj.put("ok", true)
                200 to obj
            }
            "engine" -> {
                val s = sub.trim().lowercase()
                val vh = h ?: return jsonErr(503, "MainViewModel not attached; open Antigravity UI first.")
                when (s) {
                    "restart", "connect" -> {
                        showFeedback(context, AppI18n.tr("1 秒后重启引擎", "Restarting engine in 1s"), AppI18n.tr("重启引擎", "Restart engine"))
                        mainHandler.postDelayed({ vh.engineAction(s, null) }, 1000L)
                        jsonOk { put("scheduled", s); put("delayMs", 1000) }
                    }
                    "stop" -> {
                        showFeedback(context, AppI18n.tr("1 秒后停止引擎", "Stopping engine in 1s"), AppI18n.tr("停止引擎", "Stop engine"))
                        mainHandler.postDelayed({ vh.engineAction("stop", null) }, 1000L)
                        jsonOk { put("scheduled", "stop"); put("delayMs", 1000) }
                    }
                    "mode" -> {
                        val m = parseMode(target.ifEmpty { value }) ?: return jsonErr(400, "Usage: engine sub=mode value=<normal|root>")
                        showFeedback(context, AppI18n.tr("1 秒后切换至 ${m.label(false)} 模式", "Switching to ${m.label(true)} in 1s"), m.name)
                        mainHandler.postDelayed({ vh.engineAction("mode", m) }, 1000L)
                        jsonOk { put("scheduled", "mode"); put("mode", m.name.lowercase()); put("delayMs", 1000) }
                    }
                    else -> jsonErr(400, "Usage: engine sub=<restart|stop|connect|mode> [value=normal|root]")
                }
            }
            "ui" -> {
                when (sub.trim().lowercase()) {
                    "open-settings" -> {
                        val t = (tab ?: 0).coerceIn(0, 6)
                        _pendingOpenSettingsTab.value = t
                        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        if (launch != null) {
                            mainHandler.post { runCatching { context.startActivity(launch) } }
                        }
                        showFeedback(context, AppI18n.tr("已打开设置页", "Opened Settings"), "tab=$t")
                        jsonOk { put("tab", t) }
                    }
                    "toast" -> {
                        val text = msg.ifEmpty { value }.trim()
                        if (text.isEmpty()) return jsonErr(400, "Missing msg")
                        showFeedback(context, text)
                        jsonOk { put("msg", text) }
                    }
                    else -> jsonErr(400, "Usage: ui sub=<open-settings|toast> [tab=0..6] [msg=...]")
                }
            }
            else -> jsonErr(400, "Unknown self action: $action")
        }
    }

    private fun catToWireName(cat: CleanupCategory): String = when (cat) {
        CleanupCategory.CACHE -> "cache"
        CleanupCategory.SESSIONS_AND_LOGS -> "sessions"
        CleanupCategory.ACCOUNTS_AND_PREFS -> "accounts"
        CleanupCategory.ROOT_ENV -> "root_env"
        CleanupCategory.CLI_KERNEL -> "cli_kernel"
    }

    private fun parseCleanupCategories(raw: String): Set<CleanupCategory> {
        val tokens = raw.split(',', ' ').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptySet()
        val out = linkedSetOf<CleanupCategory>()
        tokens.forEach { t ->
            when (t) {
                "all" -> out.addAll(CleanupCategory.entries)
                "cache", "tmp" -> out.add(CleanupCategory.CACHE)
                "sessions", "logs", "sessions_and_logs" -> out.add(CleanupCategory.SESSIONS_AND_LOGS)
                "accounts", "prefs", "accounts_and_prefs" -> out.add(CleanupCategory.ACCOUNTS_AND_PREFS)
                "root", "root_env" -> out.add(CleanupCategory.ROOT_ENV)
                "kernel", "cli_kernel", "cli" -> out.add(CleanupCategory.CLI_KERNEL)
            }
        }
        return out
    }

    private fun parseMode(raw: String): ExecutionMode? = when (raw.trim().lowercase()) {
        "normal", "standard", "普通" -> ExecutionMode.NORMAL
        "root" -> ExecutionMode.ROOT
        else -> null
    }

    fun applyParticlePatch(cur: ParticleBackgroundConfig, raw: String): ParticleBackgroundConfig {
        val s = raw.trim()
        if (s.startsWith("{")) {
            val obj = runCatching { JSONObject(s) }.getOrNull() ?: return cur
            val scope = obj.optString("scope", "").takeIf { it.isNotEmpty() }?.let { parseParticleScope(it) } ?: cur.scope
            val preset = obj.optString("presetId", obj.optString("preset", "")).takeIf { it.isNotEmpty() } ?: cur.presetId
            val alpha = if (obj.has("chatAlpha") || obj.has("alpha")) {
                obj.optDouble("chatAlpha", obj.optDouble("alpha", cur.chatAlpha.toDouble())).toFloat().coerceIn(0.05f, 1f)
            } else cur.chatAlpha
            val overlay = if (obj.has("showInOverlay") || obj.has("overlay")) {
                obj.optBoolean("showInOverlay", obj.optBoolean("overlay", cur.showInOverlay))
            } else cur.showInOverlay
            return cur.copy(
                scope = scope,
                presetId = preset,
                chatAlpha = alpha,
                showInOverlay = overlay,
                color1Argb = if (obj.has("color1")) parseColorLong(obj.optString("color1")) ?: cur.color1Argb else cur.color1Argb,
                color2Argb = if (obj.has("color2")) parseColorLong(obj.optString("color2")) ?: cur.color2Argb else cur.color2Argb,
                color3Argb = if (obj.has("color3")) parseColorLong(obj.optString("color3")) ?: cur.color3Argb else cur.color3Argb
            )
        }
        parseParticleScope(s)?.let { return cur.copy(scope = it) }
        return cur
    }

    fun parseParticleScope(raw: String): ParticleScope? = when (raw.trim().lowercase()) {
        "off", "none", "0" -> ParticleScope.OFF
        "welcome", "welcome_only", "home" -> ParticleScope.WELCOME_ONLY
        "all", "all_chat", "chat" -> ParticleScope.ALL_CHAT
        else -> null
    }

    fun parseColorLong(raw: String): Long? {
        val t = raw.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        if (t.length == 6) return ("FF$t").toLongOrNull(16)
        if (t.length == 8) return t.toLongOrNull(16)
        return null
    }

    fun parsePalettePatch(cur: ModeColorPalette, raw: String): ModeColorPalette {
        val s = raw.trim()
        if (s.startsWith("{")) {
            val obj = runCatching { JSONObject(s) }.getOrNull() ?: return cur
            val preset = obj.optString("presetId", obj.optString("preset", cur.presetId)).ifBlank { "default" }
            return ModeColorPalette(
                presetId = preset,
                accentArgb = if (obj.has("accent")) parseColorLong(obj.optString("accent")) ?: cur.accentArgb else if (preset != cur.presetId) 0L else cur.accentArgb,
                bgArgb = if (obj.has("bg")) parseColorLong(obj.optString("bg")) ?: cur.bgArgb else if (preset != cur.presetId) 0L else cur.bgArgb,
                surfaceArgb = if (obj.has("surface")) parseColorLong(obj.optString("surface")) ?: cur.surfaceArgb else if (preset != cur.presetId) 0L else cur.surfaceArgb
            )
        }
        return ModeColorPalette(presetId = s.ifBlank { "default" })
    }

    private fun fallbackSnapshotJson(context: Context): JSONObject {
        val prefs = AppPrefs(context)
        val flavor = if (BuildConfig.INCLUDES_BUNDLED_CLI) "full" else "lite"
        val ov = LiveTaskStateHolder.overlayVisibility.value
        val mode = prefs.executionMode
        return JSONObject().apply {
            put("appVersion", BuildConfig.VERSION_NAME)
            put("appCode", BuildConfig.VERSION_CODE)
            put("flavor", flavor)
            put("mode", mode.name.lowercase())
            put("accessibilityEnabled", AgyAccessibilityService.instance != null)
            put("overlayVisible", ov.visible)
            put("settings", buildPrefsJson(prefs, mode))
            put("apiKeys", buildMaskedApiKeysJson(prefs))
            put("accountsCount", prefs.savedAccounts.size)
            put("activeAccountId", prefs.activeAccountId)
            put("hasCrashReport", DiagnosticsHelper.hasPendingCrash(context))
        }
    }

    fun buildPrefsJson(prefs: AppPrefs, mode: ExecutionMode): JSONObject = JSONObject().apply {
        put("theme", prefs.themeMode.name.lowercase())
        put("language", prefs.appLanguage.code)
        put("workspace", prefs.workspaceCwd)
        put("addDirs", JSONArray(prefs.additionalDirectories))
        put("autoApprove", prefs.autoApprovePermissions)
        put("sandbox", prefs.enableTerminalSandbox)
        put("proxy", prefs.proxyUrl)
        put("defaultAgent", prefs.defaultAgent)
        put("gcpProject", prefs.gcpProject)
        put("gcpLocation", prefs.gcpLocation)
        put("dynamicColor", prefs.useDynamicColor)
        put("superIsland", prefs.alwaysShowSuperIsland)
        put("floatingCapsule", prefs.alwaysShowFloatingCapsule)
        put("contextIndicator", prefs.showContextIndicator)
        put("autoExpandThinking", prefs.autoExpandThinking)
        put("autoKeepAccessibility", prefs.autoKeepAccessibility)
        put("overlayConflict", prefs.getOverlayConflictMode(mode).name.lowercase())
        put("voiceTrigger", prefs.voiceTriggerMode.name.lowercase())
        put("groupSessions", prefs.groupSessionsByWorkspace)
        put("apiKeyConfigured", prefs.apiKey.isNotBlank())
        put("apiKeyMasked", maskSecret(prefs.apiKey))
        val pc = prefs.particleConfig
        put("particle", JSONObject().apply {
            put("scope", pc.scope.name.lowercase())
            put("presetId", pc.presetId)
            put("chatAlpha", pc.chatAlpha.toDouble())
            put("showInOverlay", pc.showInOverlay)
        })
        put("lightPalettePreset", prefs.lightPalette.presetId)
        put("darkPalettePreset", prefs.darkPalette.presetId)
    }

    fun buildMaskedApiKeysJson(prefs: AppPrefs): JSONArray = JSONArray().apply {
        prefs.savedApiKeys.forEach { entry ->
            put(JSONObject().apply {
                put("id", entry.id)
                put("name", entry.name)
                put("masked", maskSecret(entry.key))
                put("active", prefs.apiKey.isNotBlank() && prefs.apiKey == entry.key)
            })
        }
    }

    private fun fallbackAccountsJson(context: Context): JSONObject {
        val prefs = AppPrefs(context)
        val activeId = prefs.activeAccountId
        val arr = JSONArray()
        prefs.savedAccounts.forEach { a ->
            arr.put(JSONObject().apply {
                put("id", a.id)
                put("displayName", a.displayName)
                put("email", a.email)
                put("tierName", a.tierName)
                put("active", a.id == activeId)
                put("lastUsedMs", a.lastUsedMs)
            })
        }
        return JSONObject().apply {
            put("activeAccountId", activeId)
            put("accounts", arr)
        }
    }

    private fun fallbackLogsJson(context: Context): JSONObject = JSONObject().apply {
        put("lastCrash", DiagnosticsHelper.redact(DiagnosticsHelper.readPendingCrash(context)))
        put("runtimeLogs", JSONArray())
    }

    private fun fallbackSetSetting(context: Context, key: String, value: String, confirm: Boolean): Pair<Int, JSONObject> {
        val prefs = AppPrefs(context)
        return when (key) {
            "theme" -> {
                val m = ThemeMode.entries.firstOrNull { it.name.equals(value.trim(), true) }
                    ?: return jsonErr(400, "theme must be dark|light|system")
                prefs.themeMode = m
                jsonOk { put("key", key); put("value", m.name.lowercase()) }
            }
            "language" -> {
                val l = AppLanguage.fromCode(value.trim().lowercase())
                prefs.appLanguage = l
                AppI18n.apply(l)
                jsonOk { put("key", key); put("value", l.code) }
            }
            "auto_approve" -> {
                val b = parseBool(value) ?: return jsonErr(400, "Expected true|false")
                prefs.autoApprovePermissions = b
                jsonOk { put("key", key); put("value", b); put("restartRequired", true) }
            }
            "sandbox" -> {
                val b = parseBool(value) ?: return jsonErr(400, "Expected true|false")
                prefs.enableTerminalSandbox = b
                jsonOk { put("key", key); put("value", b); put("restartRequired", true) }
            }
            "proxy" -> {
                prefs.proxyUrl = value.trim()
                jsonOk { put("key", key); put("value", prefs.proxyUrl); put("restartRequired", true) }
            }
            "auto_keep_accessibility" -> {
                val b = parseBool(value) ?: return jsonErr(400, "Expected true|false")
                prefs.autoKeepAccessibility = b
                jsonOk { put("key", key); put("value", b) }
            }
            "api_key_delete" -> {
                if (!confirm) return jsonErr(400, "CONFIRM_REQUIRED: api_key_delete requires confirm=true.")
                val next = prefs.savedApiKeys.filterNot { it.id == value.trim() }
                prefs.savedApiKeys = next
                jsonOk { put("key", key); put("deleted", value.trim()) }
            }
            else -> jsonErr(503, "MainViewModel not attached; open Antigravity UI to update $key live.")
        }
    }
}
