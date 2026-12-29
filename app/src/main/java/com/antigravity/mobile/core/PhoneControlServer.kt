package com.antigravity.mobile.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioManager
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.WindowManager
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.min

class PhoneControlServer(
    private val context: Context,
    private val onIslandUpdate: (shortStatus: String, detail: String, progress: Int) -> Unit
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mcpHandler by lazy { PhoneMcpHandler(context, this) }
    private val authTokenBytes: ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private val authTokenHex: String = authTokenBytes.joinToString("") { "%02x".format(it) }
    private val tokenBytesUtf8: ByteArray = authTokenHex.toByteArray(StandardCharsets.UTF_8)

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null
    @Volatile
    private var running = false

    private val vdLock = Any()
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var vdHandlerThread: HandlerThread? = null
    private var latestVdBitmap: Bitmap? = null
    private var vdDaemonProc: Process? = null
    private var vdDaemonWriter: java.io.BufferedWriter? = null
    private var vdDaemonReader: java.io.BufferedReader? = null
    @Volatile
    private var vdDisplayId: Int = -1
    @Volatile
    private var vdTrusted: Boolean = false
    @Volatile
    private var vdMuteAudioEnabled: Boolean = true

    private val vdMuteLock = Any()
    private val vdMutedPackages = linkedSetOf<String>()

    fun hasActiveVirtualDisplay(): Boolean = synchronized(vdLock) {
        vdDisplayId > 0 && (isVdDaemonAliveLocked() || virtualDisplay != null)
    }

    internal fun activeVirtualDisplayId(): Int = synchronized(vdLock) {
        if (vdDisplayId > 0 && (isVdDaemonAliveLocked() || virtualDisplay != null)) vdDisplayId else -1
    }

    internal fun isVirtualDisplayTrusted(): Boolean = vdTrusted

    internal fun isVdMuteEnabled(): Boolean = vdMuteAudioEnabled

    internal fun mutedPackageCount(): Int = synchronized(vdMuteLock) {
        vdMutedPackages.size
    }

    private fun isVdDaemonAliveLocked(): Boolean {
        val p = vdDaemonProc ?: return false
        return p.isAlive && vdDaemonWriter != null && vdDaemonReader != null
    }

    fun start() {
        if (running) return
        runCatching {
            val ss = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
            serverSocket = ss
            workerPool = Executors.newCachedThreadPool()
            running = true

            val epFile = endpointFile()
            val payload = JSONObject().apply {
                put("port", ss.localPort)
                put("token", authTokenHex)
            }.toString()
            epFile.writeText(payload, Charsets.UTF_8)
            epFile.setReadable(false, false)
            epFile.setReadable(true, true)

            acceptThread = Thread({
                while (running) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    workerPool?.execute { handleClient(client) }
                }
            }, "AgyPhoneCtlAccept").apply {
                isDaemon = true
                start()
            }
            AgyAccessibilityService.onMainDisplayPackageChanged = { pkg ->
                if (isPackageMutedForVd(pkg)) {
                    workerPool?.execute {
                        unmutePackageFromVd(pkg)
                    }
                }
            }
            val staleMuted = AppPrefs(context).vdMutedPackages
            if (staleMuted.isNotEmpty() && !hasActiveVirtualDisplay()) {
                synchronized(vdMuteLock) {
                    vdMutedPackages.addAll(staleMuted)
                }
                workerPool?.execute { unmuteAllVdPackages() }
            }
            Log.i(TAG, "PhoneControlServer started on 127.0.0.1:${ss.localPort}")
        }.onFailure { e ->
            Log.e(TAG, "Failed to start PhoneControlServer: ${e.message}")
            stop()
        }
    }

    fun stop() {
        running = false
        AgyAccessibilityService.onMainDisplayPackageChanged = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        workerPool?.shutdownNow()
        workerPool = null
        stopVirtualDisplay()
        synchronized(tlcLock) { closeTlcLocked() }
        synchronized(suLock) { closeSuLocked() }
        runCatching { endpointFile().delete() }
    }

    private fun endpointFile(): File = File(context.cacheDir, ENDPOINT_FILE_NAME)

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 25_000
            val input = BufferedInputStream(sock.getInputStream())
            val out = sock.getOutputStream()

            val headerBytes = ByteArrayOutputStream()
            var prev3 = 0
            var prev2 = 0
            var prev1 = 0
            var b: Int
            while (headerBytes.size() < 16_384) {
                b = input.read()
                if (b < 0) break
                headerBytes.write(b)
                if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                    break
                }
                prev3 = prev2
                prev2 = prev1
                prev1 = b
            }

            val headerText = headerBytes.toString(StandardCharsets.UTF_8.name())
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull()?.trim().orEmpty()
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                writeResponse(out, 400, "application/json", """{"ok":false,"error":"bad request"}""")
                return
            }
            val method = parts[0].uppercase()
            val rawTarget = parts[1]

            var contentLength = 0
            var providedToken = ""
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                val key = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                if (key == "content-length") {
                    contentLength = value.toIntOrNull()?.coerceIn(0, 262_144) ?: 0
                } else if (key == "x-agy-token") {
                    providedToken = value
                }
            }

            val providedBytes = providedToken.toByteArray(StandardCharsets.UTF_8)
            if (!MessageDigest.isEqual(tokenBytesUtf8, providedBytes)) {
                writeResponse(out, 403, "application/json", """{"ok":false,"error":"forbidden"}""")
                return
            }

            val bodyBytes = if (contentLength > 0) {
                val buf = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = input.read(buf, readTotal, contentLength - readTotal)
                    if (n < 0) break
                    readTotal += n
                }
                if (readTotal == contentLength) buf else buf.copyOf(readTotal)
            } else {
                ByteArray(0)
            }

            val qIdx = rawTarget.indexOf('?')
            val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val queryParams = parseQuery(if (qIdx >= 0) rawTarget.substring(qIdx + 1) else "")

            dispatch(method, path, queryParams, bodyBytes, out)
        }
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        rawQuery.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val eq = pair.indexOf('=')
            val k = if (eq >= 0) pair.substring(0, eq) else pair
            val v = if (eq >= 0) pair.substring(eq + 1) else ""
            runCatching {
                val dk = URLDecoder.decode(k, StandardCharsets.UTF_8.name())
                val dv = URLDecoder.decode(v, StandardCharsets.UTF_8.name())
                map[dk] = dv
            }
        }
        return map
    }

    private fun dispatch(
        method: String,
        path: String,
        query: Map<String, String>,
        body: ByteArray,
        out: java.io.OutputStream
    ) {
        when {
            path == "/mcp" -> {
                mcpHandler.handle(method, body) { status, contentType, respBody, extraHeaders ->
                    writeResponse(out, status, contentType, respBody, extraHeaders)
                }
            }
            path == "/self" || path.startsWith("/self/") -> {
                val (code, json) = AppSelfBridge.handleHttp(context, path, query, body)
                writeResponse(out, code, "application/json; charset=utf-8", json.toString())
            }
            method == "GET" && path == "/health" -> {
                val vdId = activeVirtualDisplayId()
                val acc = AgyAccessibilityService.instance
                val (sw, sh) = getMainDisplaySize()
                val prefs = AppPrefs(context)
                val json = JSONObject().apply {
                    put("ok", true)
                    put("accessibility", acc != null)
                    put("vdDisplayId", vdId)
                    put("vdTrusted", vdId > 0 && vdTrusted)
                    put("vdMutedCount", mutedPackageCount())
                    put("preferBackgroundVd", prefs.preferBackgroundVd)
                    put("screenWidth", sw)
                    put("screenHeight", sh)
                    put("focusPackage", acc?.currentFocusPackage(0).orEmpty())
                }.toString()
                writeResponse(out, 200, "application/json", json)
            }
            method == "GET" && path == "/apps" -> {
                val q = query["q"]?.trim().orEmpty()
                val text = queryApps(q)
                writeResponse(out, 200, "text/plain; charset=utf-8", text)
            }
            method == "GET" && path == "/overlay/state" -> {
                val ov = LiveTaskStateHolder.overlayVisibility.value
                val prefs = AppPrefs(context)
                val mode = prefs.executionMode
                val policy = prefs.getOverlayConflictMode(mode)
                val json = JSONObject().apply {
                    put("ok", true)
                    put("visible", ov.visible)
                    put("isTrueOverlay", ov.isTrueOverlay)
                    put("mode", if (mode == ExecutionMode.ROOT) "root" else "normal")
                    put("policy", if (policy == OverlayConflictMode.PASSTHROUGH) "passthrough" else "warn_close")
                    put("left", ov.left)
                    put("top", ov.top)
                    put("right", ov.right)
                    put("bottom", ov.bottom)
                }.toString()
                writeResponse(out, 200, "application/json", json)
            }
            method == "POST" && path == "/overlay/passthrough" -> {
                val enable = query["enable"] == "1" || query["enable"].equals("true", ignoreCase = true)
                val hide = query["hide"] == "1" || query["hide"].equals("true", ignoreCase = true)
                val applied = AgyAccessibilityService.instance?.setOverlayPassthrough(enable, hide) ?: false
                val json = JSONObject().apply {
                    put("ok", true)
                    put("applied", applied)
                    put("enable", enable)
                    put("hide", hide)
                }.toString()
                writeResponse(out, 200, "application/json", json)
            }
            method == "GET" && path == "/tree" -> {
                val displayId = query["display"]?.toIntOrNull() ?: 0
                val includeAll = query["all"] == "1"
                val acc = requireAccessibility(out) ?: return
                val tree = runCatching { acc.dumpTree(displayId, includeOverlay = includeAll) }.getOrDefault("")
                val ov = LiveTaskStateHolder.overlayVisibility.value
                val prefs = AppPrefs(context)
                val policy = prefs.getOverlayConflictMode(prefs.executionMode)
                val body = if (displayId == 0 && ov.visible && policy == OverlayConflictMode.WARN_CLOSE) {
                    AppI18n.tr(
                        "[提示: 悬浮窗当前已打开；控件树已过滤浮窗，但截图或坐标点击会被遮挡，请提示用户关闭浮窗]\n",
                        "[Note: The floating overlay is open; it is filtered from the UI tree, but screenshots and coordinate taps will be blocked. Ask the user to close the overlay.]\n"
                    ) + tree.ifEmpty { "(empty tree)" }
                } else {
                    tree.ifEmpty { "(empty tree)" }
                }
                writeResponse(out, 200, "text/plain; charset=utf-8", body)
            }
            method == "POST" && path == "/click" -> {
                val id = query["id"]?.toIntOrNull()
                val displayId = query["display"]?.toIntOrNull() ?: 0
                if (id == null || id < 0) {
                    writeResponse(out, 400, "application/json", """{"ok":false,"error":"Usage: phone-ctl click <node_id>"}""")
                    return
                }
                val acc = requireAccessibility(out) ?: return
                if (displayId == 0) {
                    val preCenter = acc.getNodeCenter(id, displayId)
                    if (preCenter != null) {
                        ControlPointerOverlay.showTap(context, preCenter.first.toFloat(), preCenter.second.toFloat())
                    }
                }
                val (ok, detail) = acc.clickNode(id, displayId)
                val json = JSONObject().apply {
                    put("ok", ok)
                    put("id", id)
                    put("displayId", displayId)
                    if (ok) put("detail", detail) else put("error", detail)
                }.toString()
                writeResponse(out, if (ok) 200 else 400, "application/json", json)
            }
            method == "POST" && path == "/scroll-node" -> {
                val id = query["id"]?.toIntOrNull() ?: -1
                val displayId = query["display"]?.toIntOrNull() ?: 0
                val dir = query["dir"]?.trim()?.lowercase().orEmpty()
                val forward = dir != "up"
                val acc = requireAccessibility(out) ?: return
                val (ok, detail) = acc.scrollNode(id, forward, displayId)
                val json = JSONObject().apply {
                    put("ok", ok)
                    put("displayId", displayId)
                    if (ok) put("detail", detail) else put("error", detail)
                }.toString()
                writeResponse(out, if (ok) 200 else 400, "application/json", json)
            }
            method == "POST" && path == "/open" -> {
                val target = query["target"]?.trim().orEmpty()
                val comp = query["comp"]?.trim().orEmpty()
                if (target.isEmpty() && comp.isEmpty()) {
                    writeResponse(out, 400, "application/json", """{"ok":false,"error":"missing target"}""")
                    return
                }
                val (ok, infoOrErr, code) = launchTargetApp(target, comp)
                val json = JSONObject().apply {
                    put("ok", ok)
                    if (ok) put("target", infoOrErr) else put("error", infoOrErr)
                }.toString()
                writeResponse(out, code, "application/json", json)
            }
            method == "POST" && path == "/auto" -> {
                val goal = query["goal"]?.trim()?.ifEmpty { null }
                    ?: body.toString(StandardCharsets.UTF_8).trim()
                val maxSteps = (query["max_steps"]?.toIntOrNull() ?: 8).coerceIn(1, 12)
                val mode = query["mode"]?.trim().orEmpty().ifBlank { "auto" }
                val report = mcpHandler.runAutoForHttp(goal, maxSteps, mode)
                writeResponse(out, 200, "text/plain; charset=utf-8", report)
            }
            method == "POST" && path == "/shortcut" -> {
                val name = query["name"]?.trim().orEmpty()
                val arg = query["arg"]?.trim()?.ifEmpty { null }
                    ?: body.toString(StandardCharsets.UTF_8).trim()
                val res = AppShortcutBridge.execute(context, name, arg, ::launchIntentSmart)
                val json = JSONObject().apply {
                    put("ok", res.ok)
                    if (res.ok) put("result", res.message) else put("error", res.message)
                }.toString()
                writeResponse(out, res.code, "application/json; charset=utf-8", json)
            }
            method == "POST" && path == "/app-shot" -> {
                val isRoot = AppPrefs(context).executionMode == ExecutionMode.ROOT
                if (!isRoot) {
                    writeResponse(out, 403, "application/json", """{"ok":false,"error":"app-shot is only available in ROOT mode"}""")
                    return
                }
                val maxW = (query["maxW"]?.toIntOrNull() ?: 600).coerceIn(240, 1200)
                val requestedOut = query["out"]?.trim().orEmpty()
                val targetFile = if (requestedOut.isNotEmpty()) {
                    val f = File(requestedOut)
                    val canon = runCatching { f.canonicalPath }.getOrDefault("")
                    val allowedCache = context.cacheDir.canonicalPath + File.separator
                    val allowedFiles = context.filesDir.canonicalPath + File.separator
                    val allowedRootTmp = "/data/adb/agy-root/tmp/"
                    if (canon.startsWith(allowedCache) || canon.startsWith(allowedFiles) || canon.startsWith(allowedRootTmp)) {
                        f
                    } else {
                        writeResponse(out, 400, "application/json", """{"ok":false,"error":"invalid output path"}""")
                        return
                    }
                } else {
                    File(context.cacheDir, "mcp_app_shot.jpg")
                }
                val t0 = System.nanoTime()
                val res = captureTaskLayerToFile(targetFile, maxW)
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                res.onSuccess { meta ->
                    val json = JSONObject().apply {
                        put("ok", true)
                        put("path", targetFile.absolutePath)
                        put("meta", meta)
                        put("elapsedMs", elapsedMs)
                    }.toString()
                    writeResponse(out, 200, "application/json; charset=utf-8", json)
                }.onFailure { e ->
                    val json = JSONObject().apply {
                        put("ok", false)
                        put("error", e.message ?: "app-shot failed")
                        put("elapsedMs", elapsedMs)
                    }.toString()
                    writeResponse(out, 500, "application/json; charset=utf-8", json)
                }
            }
            method == "POST" && path == "/url" -> {
                val uriStr = query["uri"]?.trim().orEmpty()
                if (uriStr.isEmpty()) {
                    writeResponse(out, 400, "application/json", """{"ok":false,"error":"missing uri"}""")
                    return
                }
                val uri = runCatching { Uri.parse(uriStr) }.getOrNull()
                if (uri == null || uri.scheme.isNullOrBlank()) {
                    writeResponse(out, 400, "application/json", """{"ok":false,"error":"invalid uri"}""")
                    return
                }
                val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val (ok, err) = launchIntentSmart(intent)
                val json = JSONObject().apply {
                    put("ok", ok)
                    if (ok) put("uri", uriStr) else put("error", err ?: "open url failed")
                }.toString()
                writeResponse(out, if (ok) 200 else 500, "application/json", json)
            }
            method == "POST" && path == "/shot" -> {
                val maxW = (query["maxW"]?.toIntOrNull() ?: 600).coerceIn(240, 1200)
                val acc = requireAccessibility(out) ?: return
                if (checkOverlayBlocked(AppI18n.tr("截屏", "screenshot"), out, isKey = false)) return
                val usedPassthrough = enterPassthroughIfNeeded(acc, hideVisual = true)
                ControlPointerOverlay.setSuppressedForCapture(true)
                val res = try {
                    acc.takeScreenshotJpeg(File(context.cacheDir, "main_shot.jpg"), maxW)
                } finally {
                    ControlPointerOverlay.setSuppressedForCapture(false)
                    if (usedPassthrough) acc.setOverlayPassthrough(false, false)
                }
                res.onSuccess { info ->
                    val json = JSONObject().apply {
                        put("ok", true)
                        put("path", info.outFile.absolutePath)
                        put("imgW", info.imgW)
                        put("imgH", info.imgH)
                        put("origW", info.origW)
                        put("origH", info.origH)
                    }.toString()
                    writeResponse(out, 200, "application/json", json)
                }.onFailure { e ->
                    val json = JSONObject().apply {
                        put("ok", false)
                        put("error", e.message ?: "shot failed")
                    }.toString()
                    writeResponse(out, 500, "application/json", json)
                }
            }
            method == "POST" && path == "/tap" -> {
                val x = query["x"]?.toFloatOrNull()
                val y = query["y"]?.toFloatOrNull()
                if (x == null || y == null) {
                    writeResponse(out, 400, "application/json", """{"ok":false,"error":"invalid coordinates"}""")
                    return
                }
                val acc = requireAccessibility(out) ?: return
                if (checkOverlayBlocked(AppI18n.tr("坐标点击", "tap"), out, isKey = false)) return
                ControlPointerOverlay.showTap(context, x, y)
                val usedPassthrough = enterPassthroughIfNeeded(acc, hideVisual = false)
                val ok = try {
                    acc.tap(x, y)
                } finally {
                    if (usedPassthrough) acc.setOverlayPassthrough(false, false)
                }
                val json = JSONObject().apply {
                    put("ok", ok)
                    if (!ok) put("error", "tap gesture failed")
                }.toString()
                writeResponse(out, if (ok) 200 else 500, "application/json", json)
            }
            method == "POST" && path == "/swipe" -> {
                val x1 = query["x1"]?.toFloatOrNull()
                val y1 = query["y1"]?.toFloatOrNull()
                val x2 = query["x2"]?.toFloatOrNull()
                val y2 = query["y2"]?.toFloatOrNull()
                val ms = query["ms"]?.toLongOrNull() ?: 350L
                if (x1 == null || y1 == null || x2 == null || y2 == null) {
                    writeResponse(out, 400, "application/json", """{"ok":false,"error":"invalid swipe coordinates"}""")
                    return
                }
                val acc = requireAccessibility(out) ?: return
                if (checkOverlayBlocked(AppI18n.tr("滑动", "swipe"), out, isKey = false)) return
                ControlPointerOverlay.showSwipe(context, x1, y1, x2, y2, ms)
                val usedPassthrough = enterPassthroughIfNeeded(acc, hideVisual = false)
                val ok = try {
                    acc.swipe(x1, y1, x2, y2, ms)
                } finally {
                    if (usedPassthrough) acc.setOverlayPassthrough(false, false)
                }
                val json = JSONObject().apply {
                    put("ok", ok)
                    if (!ok) put("error", "swipe gesture failed")
                }.toString()
                writeResponse(out, if (ok) 200 else 500, "application/json", json)
            }
            method == "POST" && path == "/key" -> {
                val k = query["k"]?.trim()?.lowercase().orEmpty()
                if (k == "wakeup") {
                    val wakeRes = runCatching {
                        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                        @Suppress("DEPRECATION")
                        val wl = pm.newWakeLock(
                            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                            "Agy:PhoneCtlWakeup"
                        )
                        wl.acquire(1000L)
                        if (wl.isHeld) wl.release()
                    }
                    val ok = wakeRes.isSuccess
                    val json = JSONObject().apply {
                        put("ok", ok)
                        if (ok) put("key", "wakeup") else put("error", wakeRes.exceptionOrNull()?.message ?: "wakeup failed")
                    }.toString()
                    writeResponse(out, if (ok) 200 else 500, "application/json", json)
                    return
                }
                val acc = requireAccessibility(out) ?: return
                if (checkOverlayBlocked(AppI18n.tr("按键 $k", "key $k"), out, isKey = true)) return
                val (ok, msg) = acc.performKey(k)
                val json = JSONObject().apply {
                    put("ok", ok)
                    if (ok) put("key", k) else put("error", msg)
                }.toString()
                writeResponse(out, if (ok) 200 else 400, "application/json", json)
            }
            method == "POST" && path == "/sys" -> {
                val (code, json) = SystemControlBridge.handleHttp(context, query, body)
                writeResponse(out, code, "application/json", json)
            }
            method == "POST" && path == "/type" -> {
                val displayId = query["display"]?.toIntOrNull() ?: 0
                val nodeId = query["id"]?.toIntOrNull()
                val text = body.toString(StandardCharsets.UTF_8)
                val acc = AgyAccessibilityService.instance
                val typedByAcc = acc?.let {
                    if (nodeId != null) {
                        runCatching { it.inputTextToNode(nodeId, text).first }.getOrDefault(false)
                    } else {
                        false
                    } || runCatching { it.inputText(displayId, text) }.getOrDefault(false)
                } ?: false
                if (typedByAcc) {
                    writeResponse(out, 200, "application/json", """{"ok":true,"method":"accessibility"}""")
                } else {
                    val clipOk = setClipboardOnMain(text)
                    val json = JSONObject().apply {
                        put("ok", clipOk)
                        put("method", "clipboard")
                    }.toString()
                    writeResponse(out, if (clipOk) 200 else 500, "application/json", json)
                }
            }
            method == "POST" && path == "/vd/start" -> {
                val muteParam = query["mute"]?.trim()?.lowercase()
                val muteAudio = muteParam != "0" && muteParam != "false"
                val (ok, displayId, errMsg) = startOrReuseVirtualDisplay(muteAudio = muteAudio)
                if (ok) {
                    val json = JSONObject().apply {
                        put("ok", true)
                        put("displayId", displayId)
                        put("width", VD_WIDTH)
                        put("height", VD_HEIGHT)
                        put("trusted", vdTrusted)
                        put("muted", vdMuteAudioEnabled)
                    }.toString()
                    writeResponse(out, 200, "application/json", json)
                } else {
                    val json = JSONObject().apply {
                        put("ok", false)
                        put("error", errMsg ?: "virtual display create failed")
                    }.toString()
                    writeResponse(out, 500, "application/json", json)
                }
            }
            method == "POST" && path == "/vd/shot" -> {
                val maxW = (query["maxW"]?.toIntOrNull() ?: VD_WIDTH).coerceIn(240, 1200)
                val quality = (query["q"]?.toIntOrNull() ?: 80).coerceIn(45, 95)
                val res = captureVirtualDisplayJpeg(maxW = maxW, quality = quality)
                res.onSuccess { (shotFile, displayId) ->
                    val json = JSONObject().apply {
                        put("ok", true)
                        put("path", shotFile.absolutePath)
                        put("displayId", displayId)
                        put("width", VD_WIDTH)
                        put("height", VD_HEIGHT)
                    }.toString()
                    writeResponse(out, 200, "application/json", json)
                }.onFailure { e ->
                    val json = JSONObject().apply {
                        put("ok", false)
                        put("error", e.message ?: "vd shot failed")
                    }.toString()
                    writeResponse(out, 500, "application/json", json)
                }
            }
            method == "POST" && path == "/vd/stop" -> {
                stopVirtualDisplay()
                writeResponse(out, 200, "application/json", """{"ok":true,"unmuted":true}""")
            }
            method == "POST" && path == "/vd/to-front" -> {
                val stopParam = query["stop"]?.trim()?.lowercase()
                val stopVd = stopParam != "0" && stopParam != "false"
                val (ok, detail) = moveVdToFront(stopVd = stopVd)
                val json = JSONObject().apply {
                    put("ok", ok)
                    if (ok) put("result", detail) else put("error", detail)
                }.toString()
                writeResponse(out, if (ok) 200 else 400, "application/json", json)
            }
            method == "POST" && path == "/vd/mute" -> {
                val pkg = query["pkg"]?.trim().orEmpty()
                val muteParam = query["mute"]?.trim()?.lowercase()
                val mute = muteParam != "0" && muteParam != "false"
                if (pkg.isEmpty()) {
                    writeResponse(out, 400, "application/json", """{"ok":false,"error":"missing pkg"}""")
                } else {
                    if (mute) {
                        mutePackageForVdIfEnabled(pkg, force = true)
                    } else {
                        unmutePackageFromVd(pkg)
                    }
                    val json = JSONObject().apply {
                        put("ok", true)
                        put("pkg", pkg)
                        put("muted", mute)
                    }.toString()
                    writeResponse(out, 200, "application/json", json)
                }
            }
            method == "POST" && path == "/compress" -> {
                val src = query["src"]?.trim().orEmpty()
                val maxW = (query["maxW"]?.toIntOrNull() ?: 600).coerceIn(240, 1200)
                val quality = (query["q"]?.toIntOrNull() ?: 78).coerceIn(45, 95)
                val res = compressMainScreenshot(src, maxW, quality)
                res.onSuccess { info ->
                    val json = JSONObject().apply {
                        put("ok", true)
                        put("path", info.outFile.absolutePath)
                        put("imgW", info.imgW)
                        put("imgH", info.imgH)
                        put("origW", info.origW)
                        put("origH", info.origH)
                    }.toString()
                    writeResponse(out, 200, "application/json", json)
                }.onFailure { e ->
                    val json = JSONObject().apply {
                        put("ok", false)
                        put("error", e.message ?: "compress failed")
                    }.toString()
                    writeResponse(out, 400, "application/json", json)
                }
            }
            method == "POST" && path == "/island" -> {
                val status = query["status"]?.ifBlank { null } ?: AppI18n.tr("执行中", "Running")
                val detail = query["detail"]?.ifBlank { null } ?: AppI18n.tr("正在操控手机...", "Controlling device...")
                val progress = query["progress"]?.toIntOrNull() ?: 55
                mainHandler.post { onIslandUpdate(status, detail, progress) }
                writeResponse(out, 200, "application/json", """{"ok":true}""")
            }
            else -> {
                writeResponse(out, 404, "application/json", """{"ok":false,"error":"not found"}""")
            }
        }
    }

    private fun queryApps(q: String): String {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        val queryLower = q.lowercase()
        return resolved.asSequence()
            .mapNotNull { ri ->
                val ai = ri.activityInfo ?: return@mapNotNull null
                val label = ri.loadLabel(pm).toString()
                    .replace('\t', ' ')
                    .replace('\n', ' ')
                    .replace('\r', ' ')
                    .trim()
                val pkg = ai.packageName
                val comp = "$pkg/${ai.name}"
                Triple(label.ifEmpty { pkg }, pkg, comp)
            }
            .distinctBy { it.third }
            .filter { (label, pkg, _) ->
                queryLower.isEmpty() ||
                    label.lowercase().contains(queryLower) ||
                    pkg.lowercase().contains(queryLower)
            }
            .sortedBy { it.first.lowercase() }
            .take(30)
            .joinToString("\n") { (label, pkg, comp) -> "$label\t$pkg\t$comp" }
    }

    private fun checkOverlayBlocked(
        actionLabel: String,
        out: java.io.OutputStream,
        isKey: Boolean
    ): Boolean {
        val ov = LiveTaskStateHolder.overlayVisibility.value
        if (!ov.visible) return false
        val prefs = AppPrefs(context)
        val policy = prefs.getOverlayConflictMode(prefs.executionMode)
        if (policy != OverlayConflictMode.WARN_CLOSE) return false
        // Zero-focus true overlay lets global hardware/IME keys hit the underlying app cleanly
        if (isKey && ov.isTrueOverlay) return false
        val msg = AppI18n.tr(
            "OVERLAY_OPEN: 悬浮窗当前已打开，画面与操作会被遮挡，请提示用户先关闭悬浮窗后再执行$actionLabel。",
            "OVERLAY_OPEN: The floating overlay is open and blocks screen capture and touch input. Ask the user to close the overlay before running $actionLabel."
        )
        val json = JSONObject().apply {
            put("ok", false)
            put("error", msg)
            put("code", "OVERLAY_OPEN")
        }.toString()
        writeResponse(out, 423, "application/json", json)
        return true
    }

    private fun enterPassthroughIfNeeded(acc: AgyAccessibilityService, hideVisual: Boolean): Boolean {
        val ov = LiveTaskStateHolder.overlayVisibility.value
        if (!ov.visible || !ov.isTrueOverlay) return false
        val prefs = AppPrefs(context)
        val policy = prefs.getOverlayConflictMode(prefs.executionMode)
        if (policy != OverlayConflictMode.PASSTHROUGH) return false
        return acc.setOverlayPassthrough(true, hideVisual)
    }

    private fun requireAccessibility(out: java.io.OutputStream): AgyAccessibilityService? {
        val acc = AgyAccessibilityService.instance
        if (acc == null) {
            writeResponse(
                out,
                412,
                "text/plain; charset=utf-8",
                AppI18n.tr(
                    "ACCESSIBILITY_DISABLED: 请在系统设置 -> 无障碍 -> 已下载的应用 中开启「Antigravity 手机操控助手」（或在应用 设置 -> 常规 中一键跳转开启）。",
                    "ACCESSIBILITY_DISABLED: Enable \"Antigravity Phone Control\" in Settings -> Accessibility -> Downloaded apps (or open it from app Settings -> General)."
                )
            )
        }
        return acc
    }

    private fun getMainDisplaySize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val bounds = wm?.maximumWindowMetrics?.bounds
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                return bounds.width() to bounds.height()
            }
        }
        val dm = context.resources.displayMetrics
        return dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

    /**
     * Launch an Intent as root (`uid=0`) via `/system/bin/am start --display <displayId>`.
     * Completely bypasses HyperOS per-app chain-start authorization prompts (`MIUIOP(10033)`).
     */
    private fun startActivityAsRoot(intent: Intent, displayId: Int = 0): Pair<Boolean, String?> {
        val sb = StringBuilder("/system/bin/am start --display $displayId -f 0x10000000")
        intent.action?.takeIf { it.isNotBlank() }?.let {
            sb.append(" -a ").append(shellQuote(it))
        }
        intent.dataString?.takeIf { it.isNotBlank() }?.let {
            sb.append(" -d ").append(shellQuote(it))
        }
        val comp = intent.component
        if (comp != null) {
            sb.append(" -n ").append(shellQuote(comp.flattenToShortString()))
        } else {
            intent.`package`?.takeIf { it.isNotBlank() }?.let {
                sb.append(" -p ").append(shellQuote(it))
            }
        }
        intent.categories?.forEach { cat ->
            if (!cat.isNullOrBlank()) {
                sb.append(" -c ").append(shellQuote(cat))
            }
        }
        val extras = intent.extras
        if (extras != null) {
            @Suppress("DEPRECATION")
            for (k in extras.keySet()) {
                val v = extras.get(k) ?: continue
                when (v) {
                    is Boolean -> sb.append(" --ez ").append(shellQuote(k)).append(' ').append(if (v) "true" else "false")
                    is Int -> sb.append(" --ei ").append(shellQuote(k)).append(' ').append(v)
                    is String -> sb.append(" --es ").append(shellQuote(k)).append(' ').append(shellQuote(v))
                }
            }
        }
        val (rc, out) = runSuCmd(sb.toString())
        val failed = rc != 0 ||
            out.contains("Error:", ignoreCase = true) ||
            out.contains("Exception", ignoreCase = true)
        return if (!failed) {
            true to null
        } else {
            false to out.ifBlank { "am start failed (rc=$rc)" }
        }
    }

    private fun resolveIntentPackage(intent: Intent): String? {
        intent.component?.packageName?.takeIf { it.isNotBlank() }?.let { return it }
        intent.`package`?.takeIf { it.isNotBlank() }?.let { return it }
        return runCatching {
            val pm = context.packageManager
            val ri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, 0)
            }
            ri?.activityInfo?.packageName
        }.getOrNull()
    }

    private fun launchIntentSmart(intent: Intent, displayId: Int = 0, muteVd: Boolean = true): Pair<Boolean, String?> {
        if (displayId > 0 && muteVd) {
            mutePackageForVdIfEnabled(resolveIntentPackage(intent))
        }
        if (AppPrefs(context).executionMode == ExecutionMode.ROOT) {
            val (ok, err) = startActivityAsRoot(intent, displayId = displayId)
            if (ok) return true to null
            if (displayId > 0) return false to (err ?: "am start --display $displayId failed")
            Log.w(TAG, "Root am start failed ($err); falling back to startActivityOnMain")
        }
        return startActivityOnMain(intent)
    }

    private fun startActivityOnMain(intent: Intent): Pair<Boolean, String?> {
        val latch = CountDownLatch(1)
        var ok = false
        var errMsg: String? = null
        mainHandler.post {
            runCatching {
                context.startActivity(intent)
                ok = true
            }.onFailure { e ->
                ok = false
                errMsg = e.message ?: e.javaClass.simpleName
            }
            latch.countDown()
        }
        if (!latch.await(2, TimeUnit.SECONDS)) {
            return false to "launch timeout"
        }
        return ok to errMsg
    }

    private fun launchTargetApp(
        target: String,
        explicitComp: String,
        displayId: Int = 0,
        muteVd: Boolean = true
    ): Triple<Boolean, String, Int> {
        val pm = context.packageManager
        val compCandidate = when {
            explicitComp.contains('/') -> explicitComp
            target.contains('/') -> target
            else -> ""
        }

        val resolvedIntent: Intent?
        val displayTarget: String
        if (compCandidate.isNotEmpty()) {
            val cn = ComponentName.unflattenFromString(compCandidate)
                ?: return Triple(false, "invalid component: $compCandidate", 400)
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn)
            val altIntent = Intent().setComponent(cn)
            resolvedIntent = if (mainIntent.resolveActivity(pm) != null) mainIntent else altIntent
            displayTarget = compCandidate
        } else {
            val matches = queryApps(target).lines().mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size == 3) Triple(parts[0], parts[1], parts[2]) else null
            }
            val matched = matches.firstOrNull { it.first.equals(target, ignoreCase = true) }
                ?: matches.firstOrNull { it.second.equals(target, ignoreCase = true) }
                ?: matches.firstOrNull()
            val pkg = matched?.second ?: target.takeIf { it.contains('.') }
            val fallbackComp = matched?.third
            val launchByPkg = pkg?.let { pm.getLaunchIntentForPackage(it) }
            resolvedIntent = when {
                launchByPkg != null -> launchByPkg
                !fallbackComp.isNullOrBlank() -> ComponentName.unflattenFromString(fallbackComp)?.let { cn ->
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn)
                }
                else -> null
            }
            displayTarget = fallbackComp ?: pkg ?: target
        }

        if (resolvedIntent == null) {
            return Triple(false, "App not found: ${target.ifEmpty { explicitComp }}", 404)
        }
        resolvedIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val (ok, err) = launchIntentSmart(resolvedIntent, displayId = displayId, muteVd = muteVd)
        return if (ok) {
            Triple(true, displayTarget, 200)
        } else {
            Triple(false, err ?: "failed to launch $displayTarget", 500)
        }
    }

    private fun setClipboardOnMain(text: String): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        mainHandler.post {
            ok = runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("agy", text))
                true
            }.getOrDefault(false)
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
        return ok
    }

    private fun isMuteablePackage(pkg: String?): Boolean {
        val clean = pkg?.trim().orEmpty()
        if (clean.isEmpty() || !PKG_NAME_REGEX.matches(clean)) return false
        return clean !in PROTECTED_AUDIO_PACKAGES
    }

    private fun isPackageMutedForVd(pkg: String): Boolean = synchronized(vdMuteLock) {
        pkg in vdMutedPackages
    }

    internal fun mutePackageForVdIfEnabled(pkg: String?, force: Boolean = false) {
        if ((!force && !vdMuteAudioEnabled) || AppPrefs(context).executionMode != ExecutionMode.ROOT) return
        val clean = pkg?.trim().orEmpty()
        if (!isMuteablePackage(clean)) return
        val newlyAdded = synchronized(vdMuteLock) {
            val added = vdMutedPackages.add(clean)
            if (added) {
                AppPrefs(context).vdMutedPackages = vdMutedPackages
            }
            added
        }
        val qPkg = shellQuote(clean)
        val (rc, out) = runSuCmd(
            "/system/bin/cmd appops set $qPkg PLAY_AUDIO ignore; /system/bin/cmd appops set $qPkg TAKE_AUDIO_FOCUS ignore"
        )
        if (rc == 0) {
            if (newlyAdded) Log.i(TAG, "Muted VD package audio & focus: $clean")
        } else {
            Log.w(TAG, "Failed to mute VD package $clean (rc=$rc): $out")
        }
    }

    internal fun unmutePackageFromVd(pkg: String) {
        val clean = pkg.trim()
        if (!isMuteablePackage(clean)) return
        val shouldRestore = synchronized(vdMuteLock) {
            val inMem = vdMutedPackages.remove(clean)
            val persisted = AppPrefs(context).vdMutedPackages
            val inDisk = clean in persisted
            if (inMem || inDisk) {
                AppPrefs(context).vdMutedPackages = (persisted - clean) + vdMutedPackages
                true
            } else false
        }
        if (!shouldRestore) return
        val qPkg = shellQuote(clean)
        val (rc, out) = runSuCmd(
            "/system/bin/cmd appops set $qPkg PLAY_AUDIO default; /system/bin/cmd appops set $qPkg TAKE_AUDIO_FOCUS default"
        )
        Log.i(TAG, "Unmuted VD package $clean (rc=$rc)${if (out.isNotBlank()) " out=$out" else ""}")
    }

    internal fun unmuteAllVdPackages() {
        val toRestore = synchronized(vdMuteLock) {
            val union = LinkedHashSet<String>()
            union.addAll(vdMutedPackages)
            union.addAll(AppPrefs(context).vdMutedPackages)
            vdMutedPackages.clear()
            AppPrefs(context).vdMutedPackages = emptySet()
            union.filter { isMuteablePackage(it) }
        }
        if (toRestore.isEmpty()) return
        val cmd = toRestore.joinToString("; ") { pkg ->
            val qPkg = shellQuote(pkg)
            "/system/bin/cmd appops set $qPkg PLAY_AUDIO default; /system/bin/cmd appops set $qPkg TAKE_AUDIO_FOCUS default"
        }
        val (rc, out) = runSuCmd(cmd)
        Log.i(TAG, "Unmuted all VD packages (${toRestore.size}, rc=$rc)${if (out.isNotBlank()) " out=$out" else ""}")
    }

    internal fun syncActiveVdPackageMute() {
        if (!vdMuteAudioEnabled || AppPrefs(context).executionMode != ExecutionMode.ROOT) return
        val did = activeVirtualDisplayId()
        if (did <= 0) return
        val pkg = AgyAccessibilityService.instance?.currentFocusPackage(did)?.takeIf { it.isNotBlank() }
            ?: resolveTopComponentOnVd(did)?.substringBefore('/')
        if (!pkg.isNullOrBlank()) {
            mutePackageForVdIfEnabled(pkg)
        }
    }

    private fun resolveTopComponentOnVd(displayId: Int): String? {
        if (displayId <= 0) return null
        val script =
            "comp=$(/system/bin/dumpsys activity containers 2>/dev/null | awk -v d=\"#$displayId \" 'index($0,d)>0{f=1;next} f&&/#[0-9]+ /{f=0} f&&/ActivityRecord/{print}' | grep -oE '[a-zA-Z0-9_.]+/[a-zA-Z0-9_.$]+' | head -n 1); " +
            "if [ -z \"\$comp\" ]; then " +
            "comp=$(/system/bin/dumpsys activity activities 2>/dev/null | awk -v d=\"displayId=$displayId\" 'index($0,d)>0{f=1} f&&/topResumedActivity=|mResumedActivity:/{print;exit}' | grep -oE '[a-zA-Z0-9_.]+/[a-zA-Z0-9_.$]+' | head -n 1); " +
            "fi; " +
            "printf '%s' \"\$comp\""
        val (rc, out) = runSuCmd(script)
        if (rc == 0 && out.isNotBlank()) {
            return out.trim().takeIf { it.contains('/') }
        }
        return null
    }

    internal fun moveVdToFront(stopVd: Boolean = true): Pair<Boolean, String> {
        val did = activeVirtualDisplayId()
        if (did <= 0) {
            if (stopVd) unmuteAllVdPackages()
            return false to "VirtualDisplay is not active"
        }
        val comp = resolveTopComponentOnVd(did)
        val pkg = comp?.substringBefore('/')
            ?: AgyAccessibilityService.instance?.currentFocusPackage(did)?.takeIf { it.isNotBlank() }
        if (!pkg.isNullOrBlank()) {
            unmutePackageFromVd(pkg)
        }
        val launchResult = when {
            !comp.isNullOrBlank() -> {
                runSuCmd("/system/bin/input keyevent 224 2>/dev/null || true; /system/bin/am start --display 0 -f 0x10000000 -n ${shellQuote(comp)}")
                true to "MOVED_TO_FRONT component=$comp"
            }
            !pkg.isNullOrBlank() -> {
                val (ok, info, _) = launchTargetApp(pkg, "", displayId = 0, muteVd = false)
                ok to if (ok) "MOVED_TO_FRONT package=$info" else info
            }
            else -> false to "No active activity found on display $did"
        }
        if (stopVd) {
            stopVirtualDisplay()
        }
        return launchResult
    }

    private fun tryStartVdDaemonLocked(): Triple<Boolean, Int, String?> {
        if (AppPrefs(context).executionMode != ExecutionMode.ROOT) {
            return Triple(false, -1, "ROOT mode required")
        }
        val apkPath = context.applicationInfo.sourceDir
        val cmd = "CLASSPATH=${shellQuote(apkPath)} /system/bin/app_process /system/bin com.antigravity.mobile.core.RootVirtualDisplayDaemon $VD_WIDTH $VD_HEIGHT $VD_DPI"
        return runCatching {
            val p = ProcessBuilder("/system/bin/su", "-c", cmd).redirectErrorStream(true).start()
            val w = java.io.BufferedWriter(java.io.OutputStreamWriter(p.outputStream, StandardCharsets.UTF_8))
            val r = java.io.BufferedReader(java.io.InputStreamReader(p.inputStream, StandardCharsets.UTF_8))
            // Read READY line with timeout via a helper thread so a hung daemon never blocks forever
            var lineResult: String? = null
            val latch = CountDownLatch(1)
            Thread({
                lineResult = runCatching { r.readLine() }.getOrNull()
                latch.countDown()
            }, "AgyVdReadyWait").apply { isDaemon = true; start() }
            if (!latch.await(3500L, TimeUnit.MILLISECONDS)) {
                runCatching { p.destroyForcibly() }
                error("RootVirtualDisplayDaemon startup timeout")
            }
            val readyLine = lineResult ?: error("RootVirtualDisplayDaemon exited before READY")
            if (!readyLine.startsWith("READY ")) {
                runCatching { p.destroyForcibly() }
                error("RootVirtualDisplayDaemon failed: $readyLine")
            }
            val parts = readyLine.split(' ')
            val did = parts.getOrNull(1)?.toIntOrNull() ?: error("invalid displayId in: $readyLine")
            val trusted = parts.getOrNull(4)?.equals("true", ignoreCase = true) == true
            vdDaemonProc = p
            vdDaemonWriter = w
            vdDaemonReader = r
            vdDisplayId = did
            vdTrusted = trusted
            Log.i(TAG, "RootVirtualDisplayDaemon started displayId=$did trusted=$trusted")
            Triple(true, did, null)
        }.getOrElse { e ->
            Log.w(TAG, "RootVirtualDisplayDaemon start failed, falling back to in-process VD: ${e.message}")
            closeVdDaemonLocked()
            Triple(false, -1, e.message)
        }
    }

    private fun closeVdDaemonLocked() {
        runCatching { vdDaemonWriter?.write("QUIT\n"); vdDaemonWriter?.flush() }
        runCatching { vdDaemonWriter?.close() }
        runCatching { vdDaemonReader?.close() }
        runCatching { vdDaemonProc?.destroyForcibly() }
        vdDaemonWriter = null
        vdDaemonReader = null
        vdDaemonProc = null
    }

    internal fun startOrReuseVirtualDisplay(muteAudio: Boolean = true): Triple<Boolean, Int, String?> {
        var shouldUnmuteNow = false
        val result = synchronized(vdLock) {
            vdMuteAudioEnabled = muteAudio
            if (!muteAudio) shouldUnmuteNow = true
            if (vdDisplayId > 0 && isVdDaemonAliveLocked()) {
                val pingOk = runCatching {
                    val w = vdDaemonWriter!!
                    val r = vdDaemonReader!!
                    w.write("PING\n")
                    w.flush()
                    r.readLine()?.trim() == "PONG"
                }.getOrDefault(false)
                if (pingOk) {
                    return@synchronized Triple(true, vdDisplayId, null)
                }
                closeVdDaemonLocked()
                vdDisplayId = -1
                vdTrusted = false
            }
            virtualDisplay?.let { existing ->
                val did = existing.display.displayId
                vdDisplayId = did
                return@synchronized Triple(true, did, null)
            }

            if (AppPrefs(context).executionMode == ExecutionMode.ROOT) {
                val daemonRes = tryStartVdDaemonLocked()
                if (daemonRes.first) return@synchronized daemonRes
            }

            return@synchronized runCatching {
                val ht = HandlerThread("AgyVdFrame").apply { start() }
                val vdHandler = Handler(ht.looper)
                val reader = ImageReader.newInstance(VD_WIDTH, VD_HEIGHT, PixelFormat.RGBA_8888, 2)
                reader.setOnImageAvailableListener({ r ->
                    val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                    try {
                        val plane = img.planes[0]
                        val rowStride = plane.rowStride
                        val pixelStride = plane.pixelStride
                        val rowPad = rowStride - pixelStride * VD_WIDTH
                        val rawBmp = Bitmap.createBitmap(
                            VD_WIDTH + rowPad / pixelStride,
                            VD_HEIGHT,
                            Bitmap.Config.ARGB_8888
                        )
                        rawBmp.copyPixelsFromBuffer(plane.buffer)
                        val cropped = Bitmap.createBitmap(rawBmp, 0, 0, VD_WIDTH, VD_HEIGHT)
                        rawBmp.recycle()
                        synchronized(vdLock) {
                            latestVdBitmap?.recycle()
                            latestVdBitmap = cropped
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "vd frame copy error: ${e.message}")
                    } finally {
                        img.close()
                    }
                }, vdHandler)

                val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                val vd = dm.createVirtualDisplay(
                    "AgyAgentVD",
                    VD_WIDTH,
                    VD_HEIGHT,
                    VD_DPI,
                    reader.surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                )
                vdHandlerThread = ht
                imageReader = reader
                virtualDisplay = vd
                vdDisplayId = vd.display.displayId
                vdTrusted = false
                Triple(true, vdDisplayId, null)
            }.getOrElse { e ->
                stopVirtualDisplayLocked()
                Triple(false, -1, e.message)
            }
        }
        if (shouldUnmuteNow) {
            unmuteAllVdPackages()
        }
        return result
    }

    internal fun captureVirtualDisplayJpeg(maxW: Int = VD_WIDTH, quality: Int = 80): Result<Pair<File, Int>> = runCatching {
        val outFile = File(context.cacheDir, "vd_shot.jpg")
        val safeW = maxW.coerceIn(240, 1200)
        val safeQ = quality.coerceIn(45, 95)

        val daemonRes: Pair<Boolean, String>? = synchronized(vdLock) {
            if (!isVdDaemonAliveLocked()) return@synchronized null
            val did = vdDisplayId
            val w = vdDaemonWriter ?: return@synchronized null
            val r = vdDaemonReader ?: return@synchronized null
            val resp = runCatching {
                w.write("SHOT ${outFile.absolutePath} $safeW $safeQ\n")
                w.flush()
                r.readLine() ?: error("vd daemon EOF")
            }.getOrElse { e ->
                closeVdDaemonLocked()
                return@synchronized false to (e.message ?: "vd daemon I/O error")
            }
            if (resp.startsWith("OK ")) {
                true to did.toString()
            } else {
                false to resp.removePrefix("ERR ").trim()
            }
        }
        if (daemonRes != null) {
            if (daemonRes.first && outFile.isFile && outFile.length() > 0L) {
                return@runCatching outFile to daemonRes.second.toInt()
            }
            error(daemonRes.second)
        }

        val displayId: Int
        synchronized(vdLock) {
            val vd = virtualDisplay ?: error("virtual display not started")
            displayId = vd.display.displayId
        }

        var copy: Bitmap? = null
        val deadline = System.currentTimeMillis() + 1200L
        while (System.currentTimeMillis() < deadline) {
            synchronized(vdLock) {
                val cur = latestVdBitmap
                if (cur != null && !cur.isRecycled) {
                    copy = cur.copy(Bitmap.Config.ARGB_8888, false)
                }
            }
            if (copy != null) break
            Thread.sleep(60L)
        }
        val bmp = copy ?: error("no frame rendered yet on virtual display $displayId")
        val targetW = min(safeW, VD_WIDTH).coerceAtLeast(1)
        val targetH = ((VD_HEIGHT.toDouble() / VD_WIDTH.toDouble()) * targetW).toInt().coerceAtLeast(1)
        val scaled = if (bmp.width != targetW || bmp.height != targetH) {
            try {
                Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
            } finally {
                bmp.recycle()
            }
        } else {
            bmp
        }
        try {
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, safeQ, fos)
            }
            outFile.setReadable(true, false)
        } finally {
            scaled.recycle()
        }
        outFile to displayId
    }

    internal fun stopVirtualDisplay() {
        synchronized(vdLock) {
            stopVirtualDisplayLocked()
        }
        unmuteAllVdPackages()
    }

    private fun stopVirtualDisplayLocked() {
        closeVdDaemonLocked()
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { vdHandlerThread?.quitSafely() }
        vdHandlerThread = null
        runCatching { latestVdBitmap?.recycle() }
        latestVdBitmap = null
        vdDisplayId = -1
        vdTrusted = false
    }

    private class CompressedInfo(
        val outFile: File,
        val imgW: Int,
        val imgH: Int,
        val origW: Int,
        val origH: Int
    )

    private fun compressMainScreenshot(srcPath: String, maxW: Int, quality: Int = 78): Result<CompressedInfo> = runCatching {
        val cacheRoot = context.cacheDir.canonicalPath + File.separator
        val srcFile = File(srcPath)
        val canonicalSrc = srcFile.canonicalPath
        require(canonicalSrc.startsWith(cacheRoot) && srcFile.isFile) {
            "invalid source path"
        }

        val origW: Int
        val origH: Int
        val decoded: Bitmap
        if (canonicalSrc.endsWith(".raw", ignoreCase = true)) {
            val raw = decodeRawScreencap(srcFile)
            origW = raw.first
            origH = raw.second
            decoded = raw.third
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(canonicalSrc, bounds)
            origW = bounds.outWidth
            origH = bounds.outHeight
            require(origW > 0 && origH > 0) { "unreadable screenshot image" }

            var sample = 1
            while ((origW / (sample * 2)) >= maxW) {
                sample *= 2
            }
            decoded = BitmapFactory.decodeFile(
                canonicalSrc,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: error("decode screenshot failed")
        }

        val targetW = min(maxW, origW)
        val targetH = ((origH.toDouble() / origW.toDouble()) * targetW).toInt().coerceAtLeast(1)
        val scaled = if (decoded.width != targetW || decoded.height != targetH) {
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val outFile = File(context.cacheDir, "main_shot.jpg")
        try {
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, fos)
            }
            outFile.setReadable(true, false)
        } finally {
            scaled.recycle()
        }
        CompressedInfo(outFile, targetW, targetH, origW, origH)
    }

    private fun decodeRawScreencap(srcFile: File): Triple<Int, Int, Bitmap> {
        val totalLen = srcFile.length()
        require(totalLen > 16L) { "raw screencap too small" }
        java.io.FileInputStream(srcFile).use { fis ->
            val hdr = ByteArray(16)
            var hRead = 0
            while (hRead < 16) {
                val n = fis.read(hdr, hRead, 16 - hRead)
                if (n <= 0) break
                hRead += n
            }
            require(hRead >= 12) { "truncated raw header" }
            val hb = java.nio.ByteBuffer.wrap(hdr).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val w = hb.int
            val h = hb.int
            val fmt = hb.int
            require(w in 1..8192 && h in 1..8192 && fmt == 1) {
                "unsupported raw screencap format: ${w}x${h} fmt=$fmt"
            }
            val expectedPixels = w.toLong() * h.toLong() * 4L
            val headerLen = when {
                totalLen - 16L == expectedPixels -> 16L
                totalLen - 12L == expectedPixels -> 12L
                else -> error("unexpected raw screencap size: len=$totalLen expected=${expectedPixels + 16L}")
            }
            val buf = java.nio.ByteBuffer.allocateDirect(expectedPixels.toInt())
            // If header is 12 bytes, the last 4 bytes already read into hdr belong to the pixel payload
            if (headerLen == 12L) {
                buf.put(hdr, 12, 4)
            }
            val ch = fis.channel
            while (buf.hasRemaining()) {
                val n = ch.read(buf)
                if (n <= 0) break
            }
            require(!buf.hasRemaining()) { "truncated raw pixel payload" }
            buf.flip()
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(buf)
            return Triple(w, h, bmp)
        }
    }

    internal fun getMainDisplaySizeForMcp(): Pair<Int, Int> = getMainDisplaySize()

    internal fun getDisplaySizeForMcp(displayId: Int): Pair<Int, Int> =
        if (displayId > 0) VD_WIDTH to VD_HEIGHT else getMainDisplaySize()

    internal fun checkOverlayWarnCloseMsg(): String? {
        val ov = LiveTaskStateHolder.overlayVisibility.value
        if (!ov.visible) return null
        val prefs = AppPrefs(context)
        return if (prefs.getOverlayConflictMode(prefs.executionMode) == OverlayConflictMode.WARN_CLOSE) {
            AppI18n.tr(
                "OVERLAY_OPEN: 悬浮窗当前已打开，画面与操作会被遮挡，请提示用户先关闭悬浮窗后再继续。",
                "OVERLAY_OPEN: The floating overlay is open and blocks screen capture and touch input. Ask the user to close the overlay before continuing."
            )
        } else null
    }

    internal fun rectOverlapsOverlay(x1: Int, y1: Int, x2: Int, y2: Int): Boolean {
        val ov = LiveTaskStateHolder.overlayVisibility.value
        if (!ov.visible || !ov.isTrueOverlay) return false
        if (ov.right <= ov.left || ov.bottom <= ov.top) return true
        val pad = 36
        val minX = min(x1, x2)
        val maxX = maxOf(x1, x2)
        val minY = min(y1, y2)
        val maxY = maxOf(y1, y2)
        return !(maxX < ov.left - pad || minX > ov.right + pad || maxY < ov.top - pad || minY > ov.bottom + pad)
    }

    internal fun dumpTreeForMcp(includeAll: Boolean, displayId: Int = 0): String {
        val acc = AgyAccessibilityService.instance
            ?: error(
                AppI18n.tr(
                    "ACCESSIBILITY_DISABLED: 请先在系统设置开启「Antigravity 手机操控助手」无障碍服务",
                    "ACCESSIBILITY_DISABLED: Enable \"Antigravity Phone Control\" in system Accessibility settings first"
                )
            )
        val tree = runCatching { acc.dumpTree(displayId, includeOverlay = includeAll) }.getOrDefault("")
        return tree.ifEmpty { "(empty tree)" }
    }

    internal fun updateIslandForMcp(status: String, detail: String, progress: Int) {
        onIslandUpdate(status, detail, progress)
    }

    internal fun execTapForMcp(isRoot: Boolean, x: Float, y: Float, displayId: Int = 0) {
        if (displayId > 0) {
            val (rc, out) = runSuCmd("/system/bin/input -d $displayId tap ${x.toInt()} ${y.toInt()}")
            if (rc != 0) error("input -d $displayId tap failed: $out")
        } else if (isRoot) {
            val (rc, out) = runSuCmd("/system/bin/input tap ${x.toInt()} ${y.toInt()}")
            if (rc != 0) error("input tap failed: $out")
        } else {
            val acc = AgyAccessibilityService.instance ?: error("Accessibility disabled")
            if (!acc.tap(x, y)) error("tap gesture failed")
        }
    }

    internal fun execSwipeForMcp(isRoot: Boolean, x1: Float, y1: Float, x2: Float, y2: Float, ms: Long, displayId: Int = 0) {
        if (displayId > 0) {
            val (rc, out) = runSuCmd("/system/bin/input -d $displayId swipe ${x1.toInt()} ${y1.toInt()} ${x2.toInt()} ${y2.toInt()} $ms")
            if (rc != 0) error("input -d $displayId swipe failed: $out")
        } else if (isRoot) {
            val (rc, out) = runSuCmd("/system/bin/input swipe ${x1.toInt()} ${y1.toInt()} ${x2.toInt()} ${y2.toInt()} $ms")
            if (rc != 0) error("input swipe failed: $out")
        } else {
            val acc = AgyAccessibilityService.instance ?: error("Accessibility disabled")
            if (!acc.swipe(x1, y1, x2, y2, ms)) error("swipe gesture failed")
        }
    }

    internal fun execKeyForMcp(isRoot: Boolean, keyName: String, displayId: Int = 0) {
        if ((displayId > 0 || isRoot) && keyName != "wakeup") {
            val code = when (keyName) {
                "back" -> 4
                "home" -> 3
                "enter" -> 66
                "recents" -> 187
                "del" -> 67
                else -> error("Unknown key: $keyName")
            }
            val dFlag = if (displayId > 0) "-d $displayId " else ""
            val (rc, out) = runSuCmd("/system/bin/input ${dFlag}keyevent $code")
            if (rc != 0) error("input keyevent failed: $out")
        } else {
            val acc = AgyAccessibilityService.instance ?: error("Accessibility disabled")
            val (okKey, detailKey) = acc.performKey(keyName, displayId)
            if (!okKey) error("key failed: $keyName ($detailKey)")
        }
    }

    internal fun execTypeForMcp(isRoot: Boolean, text: String, displayId: Int = 0) {
        val acc = AgyAccessibilityService.instance
        if (acc != null && acc.inputText(displayId = displayId, text = text)) {
            return
        }
        val latch = CountDownLatch(1)
        mainHandler.post {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("agy", text))
            }
            latch.countDown()
        }
        latch.await(1500L, TimeUnit.MILLISECONDS)
        if (isRoot || displayId > 0) {
            Thread.sleep(100L)
            val dFlag = if (displayId > 0) "-d $displayId " else ""
            runSuCmd("/system/bin/input ${dFlag}keyevent 279")
        }
    }

    internal fun execOpenForMcp(target: String, displayId: Int = 0, muteVd: Boolean = true): Pair<Boolean, String> {
        val apps = queryApps(target)
        val lines = apps.lineSequence().filter { it.isNotBlank() }.toList()
        val exact = lines.firstOrNull { it.substringBefore('\t') == target }
            ?: lines.firstOrNull { it.split('\t').getOrNull(1) == target }
            ?: lines.firstOrNull()
        val comp = when {
            target.contains('/') -> target
            exact != null -> exact.split('\t').getOrNull(2).orEmpty()
            else -> ""
        }
        val (ok, info, _) = launchTargetApp(target, comp, displayId = displayId, muteVd = muteVd)
        return ok to info
    }

    internal fun execOpenUrlForMcp(uriStr: String, displayId: Int = 0, muteVd: Boolean = true): Pair<Boolean, String> {
        val uri = runCatching { Uri.parse(uriStr.trim()) }.getOrNull()
        if (uri == null || uri.scheme.isNullOrBlank()) {
            return false to "invalid uri: $uriStr"
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val (ok, err) = launchIntentSmart(intent, displayId = displayId, muteVd = muteVd)
        return if (ok) true to uriStr else false to (err ?: "open url failed")
    }

    internal fun execShortcutForMcp(name: String, arg: String, displayId: Int = 0, muteVd: Boolean = true): Pair<Boolean, String> {
        val res = AppShortcutBridge.execute(context, name, arg) { intent ->
            launchIntentSmart(intent, displayId = displayId, muteVd = muteVd)
        }
        return res.ok to res.message
    }

    private val tlcLock = Any()
    private var tlcProc: Process? = null
    private var tlcWriter: java.io.BufferedWriter? = null
    private var tlcReader: java.io.BufferedReader? = null

    private fun closeTlcLocked() {
        runCatching { tlcWriter?.write("QUIT\n"); tlcWriter?.flush() }
        runCatching { tlcWriter?.close() }
        runCatching { tlcReader?.close() }
        runCatching { tlcProc?.destroyForcibly() }
        tlcWriter = null
        tlcReader = null
        tlcProc = null
    }

    private fun ensureTlcDaemonLocked(): Boolean {
        val existing = tlcProc
        if (existing != null && existing.isAlive && tlcWriter != null && tlcReader != null) {
            return true
        }
        closeTlcLocked()
        val apkPath = context.applicationInfo.sourceDir
        val cmd = "CLASSPATH='${apkPath.replace("'", "'\"'\"'")}' /system/bin/app_process /system/bin com.antigravity.mobile.core.TaskLayerCapture --daemon"
        return runCatching {
            val p = ProcessBuilder("/system/bin/su", "-c", cmd).redirectErrorStream(true).start()
            val w = java.io.BufferedWriter(java.io.OutputStreamWriter(p.outputStream, StandardCharsets.UTF_8))
            val r = java.io.BufferedReader(java.io.InputStreamReader(p.inputStream, StandardCharsets.UTF_8))
            val readyLine = r.readLine() ?: error("daemon exited before READY")
            if (!readyLine.startsWith("READY")) {
                error("unexpected daemon startup line: $readyLine")
            }
            tlcProc = p
            tlcWriter = w
            tlcReader = r
            true
        }.getOrElse { e ->
            Log.w(TAG, "TaskLayerCapture daemon start failed: ${e.message}")
            closeTlcLocked()
            false
        }
    }

    private fun captureTaskLayerToFile(outFile: File, maxW: Int): Result<String> = runCatching {
        outFile.parentFile?.mkdirs()
        val safeW = maxW.coerceIn(240, 1200)
        // Try persistent warm daemon first (~50-100ms per shot vs ~400ms cold app_process)
        for (attempt in 0..1) {
            val daemonResp = synchronized(tlcLock) {
                if (!ensureTlcDaemonLocked()) return@synchronized null
                val w = tlcWriter ?: return@synchronized null
                val r = tlcReader ?: return@synchronized null
                runCatching {
                    w.write("CAPTURE 0 $safeW ${outFile.absolutePath}\n")
                    w.flush()
                    r.readLine() ?: error("daemon EOF")
                }.getOrElse { e ->
                    Log.w(TAG, "TaskLayerCapture daemon I/O error (attempt $attempt): ${e.message}")
                    closeTlcLocked()
                    null
                }
            }
            if (daemonResp != null) {
                if (daemonResp.startsWith("OK ") && outFile.isFile && outFile.length() > 0L) {
                    return@runCatching daemonResp
                }
                if (daemonResp.startsWith("ERR ")) {
                    error(daemonResp.removePrefix("ERR ").trim())
                }
                synchronized(tlcLock) { closeTlcLocked() }
            }
        }
        // Fallback: one-shot app_process invocation
        val apkPath = context.applicationInfo.sourceDir
        val (rc, out) = runSuCmd("CLASSPATH='$apkPath' /system/bin/app_process /system/bin com.antigravity.mobile.core.TaskLayerCapture 0 '${outFile.absolutePath}' $safeW")
        require(rc == 0 && outFile.isFile && outFile.length() > 0L) { "app layer shot failed: $out" }
        out.lineSequence().firstOrNull().orEmpty().ifBlank { "OK appOnly=true" }
    }

    private fun captureTaskLayerJpeg(maxW: Int): Result<Pair<ByteArray, String>> = runCatching {
        val outFile = File(context.cacheDir, "mcp_app_shot.jpg")
        val meta = captureTaskLayerToFile(outFile, maxW).getOrThrow()
        val bytes = outFile.readBytes()
        outFile.delete()
        bytes to meta
    }

    internal fun captureMainJpegBytesForMcp(
        maxW: Int,
        appOnly: Boolean,
        forceFullScreen: Boolean = false,
        displayId: Int = 0
    ): Result<Pair<ByteArray, String>> = runCatching {
        if (displayId > 0) {
            val (shotFile, did) = captureVirtualDisplayJpeg(maxW = maxW, quality = 74).getOrThrow()
            val bytes = shotFile.readBytes()
            val targetW = min(maxW, VD_WIDTH).coerceAtLeast(1)
            val targetH = ((VD_HEIGHT.toDouble() / VD_WIDTH.toDouble()) * targetW).toInt().coerceAtLeast(1)
            return@runCatching bytes to
                "display=$did (vd) size=${VD_WIDTH}x${VD_HEIGHT} image=${targetW}x${targetH} (use tap-norm 0..1000 or VD pixels)"
        }
        val prefs = AppPrefs(context)
        val isRoot = prefs.executionMode == ExecutionMode.ROOT
        val acc = AgyAccessibilityService.instance
        val overlayVisible = LiveTaskStateHolder.overlayVisibility.value.let { it.visible && it.isTrueOverlay }
        val usePt = !appOnly && acc != null && overlayVisible &&
            prefs.getOverlayConflictMode(prefs.executionMode) == OverlayConflictMode.PASSTHROUGH

        if (isRoot && appOnly) {
            return@runCatching captureTaskLayerJpeg(maxW).getOrThrow()
        }

        // In ROOT mode with floating overlay open, prefer zero-flicker TaskLayerCapture first unless caller asks for fullScreen.
        if (isRoot && !forceFullScreen && overlayVisible) {
            val layerRes = captureTaskLayerJpeg(maxW)
            if (layerRes.isSuccess) {
                val (bytes, meta) = layerRes.getOrThrow()
                return@runCatching bytes to "$meta (auto zero-flicker app layer; pass fullScreen=true for system dialogs/IME)"
            }
        }

        val ptOn = if (usePt) acc!!.setOverlayPassthrough(true, true) else false
        ControlPointerOverlay.setSuppressedForCapture(true)
        try {
            if (!isRoot) {
                val service = acc ?: error("Accessibility disabled")
                val info = service.takeScreenshotJpeg(File(context.cacheDir, "main_shot.jpg"), maxW).getOrThrow()
                return@runCatching info.outFile.readBytes() to
                    "size=${info.origW}x${info.origH} image=${info.imgW}x${info.imgH} (use tap-norm 0..1000 or display pixels)"
            }
            val rawFile = File(context.cacheDir, "mcp_raw_shot.raw")
            val (rc, err) = runSuCmd("/system/bin/screencap '${rawFile.absolutePath}' && chmod 644 '${rawFile.absolutePath}'")
            if (rc == 0 && rawFile.isFile && rawFile.length() > 16L) {
                val info = compressMainScreenshot(rawFile.absolutePath, maxW, quality = 70).getOrThrow()
                rawFile.delete()
                val rawBytes = info.outFile.readBytes()
                val finalBytes = if (rawBytes.size > 650_000) {
                    // Re-encode at lower quality if unusually busy screen approaches MCP 1 MiB cap
                    compressMainScreenshot(info.outFile.absolutePath, maxW.coerceAtMost(540), quality = 52)
                        .getOrNull()?.outFile?.readBytes() ?: rawBytes
                } else rawBytes
                return@runCatching finalBytes to
                    "size=${info.origW}x${info.origH} image=${info.imgW}x${info.imgH} (use tap-norm 0..1000 or display pixels)"
            }
            rawFile.delete()
            val pngFile = File(context.cacheDir, "mcp_raw_shot.png")
            val (rc2, err2) = runSuCmd("/system/bin/screencap -p '${pngFile.absolutePath}' && chmod 644 '${pngFile.absolutePath}'")
            require(rc2 == 0 && pngFile.isFile) { "screencap failed: $err $err2" }
            val info = compressMainScreenshot(pngFile.absolutePath, maxW, quality = 70).getOrThrow()
            pngFile.delete()
            info.outFile.readBytes() to
                "size=${info.origW}x${info.origH} image=${info.imgW}x${info.imgH} (use tap-norm 0..1000 or display pixels)"
        } finally {
            ControlPointerOverlay.setSuppressedForCapture(false)
            if (ptOn && acc != null) acc.setOverlayPassthrough(false, false)
        }
    }

    private val suLock = Any()
    private var suProc: Process? = null
    private var suWriter: java.io.BufferedWriter? = null
    private var suReader: java.io.BufferedReader? = null
    private var suSeq = 0L

    private fun closeSuLocked() {
        runCatching { suWriter?.close() }
        runCatching { suReader?.close() }
        runCatching { suProc?.destroyForcibly() }
        suWriter = null
        suReader = null
        suProc = null
    }

    private fun runSuCmd(cmd: String): Pair<Int, String> = synchronized(suLock) {
        val proc = suProc
        if (proc == null || !proc.isAlive) {
            closeSuLocked()
            val p = runCatching {
                ProcessBuilder("/system/bin/su").redirectErrorStream(true).start()
            }.getOrElse { return@synchronized -1 to (it.message ?: "su launch failed") }
            suProc = p
            suWriter = java.io.BufferedWriter(java.io.OutputStreamWriter(p.outputStream, StandardCharsets.UTF_8))
            suReader = java.io.BufferedReader(java.io.InputStreamReader(p.inputStream, StandardCharsets.UTF_8))
        }
        val w = suWriter ?: return@synchronized -1 to "su stdin closed"
        val r = suReader ?: return@synchronized -1 to "su stdout closed"
        val marker = "__AGY_DONE_${++suSeq}__:"
        return@synchronized try {
            w.write(cmd)
            w.write("\nprintf '\\n%s%d\\n' '")
            w.write(marker)
            w.write("' \$?\n")
            w.flush()
            val out = StringBuilder()
            var rc = 0
            while (true) {
                val line = r.readLine() ?: run {
                    closeSuLocked()
                    return@synchronized -1 to out.toString().trim()
                }
                val idx = line.indexOf(marker)
                if (idx >= 0) {
                    if (idx > 0) out.append(line.substring(0, idx))
                    rc = line.substring(idx + marker.length).trim().toIntOrNull() ?: 0
                    break
                }
                if (out.isNotEmpty()) out.append('\n')
                out.append(line)
            }
            rc to out.toString().trim()
        } catch (e: Exception) {
            closeSuLocked()
            -1 to (e.message ?: "su io error")
        }
    }

    private fun writeResponse(
        out: java.io.OutputStream,
        status: Int,
        contentType: String,
        body: String,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val reason = when (status) {
            200 -> "OK"
            202 -> "Accepted"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            412 -> "Precondition Failed"
            423 -> "Locked"
            503 -> "Service Unavailable"
            else -> "Error"
        }
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val extra = buildString {
            extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
        }
        val headers = "HTTP/1.1 $status $reason\r\nContent-Type: $contentType\r\n${extra}Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(headers.toByteArray(StandardCharsets.US_ASCII))
        if (bytes.isNotEmpty()) out.write(bytes)
        out.flush()
    }

    companion object {
        private const val TAG = "PhoneControlServer"
        private const val ENDPOINT_FILE_NAME = "phone_ctl_endpoint.json"
        private const val VD_WIDTH = 720
        private const val VD_HEIGHT = 1560
        private const val VD_DPI = 320
        private val PKG_NAME_REGEX = Regex("^[a-zA-Z0-9_.]+$")
        private val PROTECTED_AUDIO_PACKAGES = setOf(
            "com.antigravity.mobile",
            "com.android.systemui",
            "android"
        )
    }
}
