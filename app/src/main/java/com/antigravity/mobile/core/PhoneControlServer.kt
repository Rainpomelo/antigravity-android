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

    fun hasActiveVirtualDisplay(): Boolean = synchronized(vdLock) {
        virtualDisplay != null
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
            Log.i(TAG, "PhoneControlServer started on 127.0.0.1:${ss.localPort}")
        }.onFailure { e ->
            Log.e(TAG, "Failed to start PhoneControlServer: ${e.message}")
            stop()
        }
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        workerPool?.shutdownNow()
        workerPool = null
        stopVirtualDisplay()
        runCatching { endpointFile().delete() }
    }

    private fun endpointFile(): File = File(context.cacheDir, ENDPOINT_FILE_NAME)

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 10_000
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
            method == "GET" && path == "/health" -> {
                val vdId = synchronized(vdLock) { virtualDisplay?.display?.displayId ?: -1 }
                val acc = AgyAccessibilityService.instance
                val (sw, sh) = getMainDisplaySize()
                val json = JSONObject().apply {
                    put("ok", true)
                    put("accessibility", acc != null)
                    put("vdDisplayId", vdId)
                    put("screenWidth", sw)
                    put("screenHeight", sh)
                    put("focusPackage", acc?.currentFocusPackage().orEmpty())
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
                    "[提示: 悬浮窗当前已打开；控件树已过滤浮窗，但截图或坐标点击会被遮挡，请提示用户关闭浮窗]\n" + tree.ifEmpty { "(empty tree)" }
                } else {
                    tree.ifEmpty { "(empty tree)" }
                }
                writeResponse(out, 200, "text/plain; charset=utf-8", body)
            }
            method == "POST" && path == "/click" -> {
                val id = query["id"]?.toIntOrNull()
                if (id == null || id < 0) {
                    writeResponse(out, 400, "application/json", """{"ok":false,"error":"Usage: phone-ctl click <node_id>"}""")
                    return
                }
                val acc = requireAccessibility(out) ?: return
                val (ok, detail) = acc.clickNode(id)
                val json = JSONObject().apply {
                    put("ok", ok)
                    put("id", id)
                    if (ok) put("detail", detail) else put("error", detail)
                }.toString()
                writeResponse(out, if (ok) 200 else 400, "application/json", json)
            }
            method == "POST" && path == "/scroll-node" -> {
                val id = query["id"]?.toIntOrNull() ?: -1
                val dir = query["dir"]?.trim()?.lowercase().orEmpty()
                val forward = dir != "up"
                val acc = requireAccessibility(out) ?: return
                val (ok, detail) = acc.scrollNode(id, forward)
                val json = JSONObject().apply {
                    put("ok", ok)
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
                val (ok, err) = startActivityOnMain(intent)
                val json = JSONObject().apply {
                    put("ok", ok)
                    if (ok) put("uri", uriStr) else put("error", err ?: "open url failed")
                }.toString()
                writeResponse(out, if (ok) 200 else 500, "application/json", json)
            }
            method == "POST" && path == "/shot" -> {
                val maxW = (query["maxW"]?.toIntOrNull() ?: 600).coerceIn(240, 1200)
                val acc = requireAccessibility(out) ?: return
                if (checkOverlayBlocked("截屏", out, isKey = false)) return
                val usedPassthrough = enterPassthroughIfNeeded(acc, hideVisual = true)
                val res = try {
                    acc.takeScreenshotJpeg(File(context.cacheDir, "main_shot.jpg"), maxW)
                } finally {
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
                if (checkOverlayBlocked("坐标点击", out, isKey = false)) return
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
                if (checkOverlayBlocked("滑动", out, isKey = false)) return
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
                if (checkOverlayBlocked("按键 $k", out, isKey = true)) return
                val (ok, msg) = acc.performKey(k)
                val json = JSONObject().apply {
                    put("ok", ok)
                    if (ok) put("key", k) else put("error", msg)
                }.toString()
                writeResponse(out, if (ok) 200 else 400, "application/json", json)
            }
            method == "POST" && path == "/sys" -> {
                val sub = query["sub"]?.trim()?.lowercase().orEmpty()
                val valStr = query["val"]?.trim().orEmpty()
                if (sub == "volume") {
                    val v = valStr.toIntOrNull()
                    if (v == null) {
                        writeResponse(out, 400, "application/json", """{"ok":false,"error":"Usage: phone-ctl sys volume <0..15>"}""")
                        return
                    }
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val clamped = v.coerceIn(0, maxVol)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
                    val json = JSONObject().apply {
                        put("ok", true)
                        put("sub", "volume")
                        put("val", clamped)
                        put("max", maxVol)
                    }.toString()
                    writeResponse(out, 200, "application/json", json)
                } else {
                    val json = JSONObject().apply {
                        put("ok", false)
                        put("error", "普通模式下系统不允许直接修改亮度/WiFi/蓝牙开关，请切换到 ROOT 模式，或用 phone-ctl open 打开系统设置调整")
                    }.toString()
                    writeResponse(out, 403, "application/json", json)
                }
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
                val (ok, displayId, errMsg) = startOrReuseVirtualDisplay()
                if (ok) {
                    val json = JSONObject().apply {
                        put("ok", true)
                        put("displayId", displayId)
                        put("width", VD_WIDTH)
                        put("height", VD_HEIGHT)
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
                val res = captureVirtualDisplayJpeg()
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
                writeResponse(out, 200, "application/json", """{"ok":true}""")
            }
            method == "POST" && path == "/compress" -> {
                val src = query["src"]?.trim().orEmpty()
                val maxW = (query["maxW"]?.toIntOrNull() ?: 600).coerceIn(240, 1200)
                val res = compressMainScreenshot(src, maxW)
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
                val status = query["status"]?.ifBlank { null } ?: "执行中"
                val detail = query["detail"]?.ifBlank { null } ?: "正在操控手机..."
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
        val msg = "OVERLAY_OPEN: 悬浮窗当前已打开，画面与操作会被遮挡，请提示用户先关闭悬浮窗后再执行$actionLabel。"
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
                "ACCESSIBILITY_DISABLED: 请在系统设置 -> 无障碍 -> 已下载的应用 中开启「Antigravity 手机操控助手」（或在应用 设置 -> 常规 中一键跳转开启）。"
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

    private fun launchTargetApp(target: String, explicitComp: String): Triple<Boolean, String, Int> {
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
        val (ok, err) = startActivityOnMain(resolvedIntent)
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

    private fun startOrReuseVirtualDisplay(): Triple<Boolean, Int, String?> {
        synchronized(vdLock) {
            virtualDisplay?.let { existing ->
                return Triple(true, existing.display.displayId, null)
            }
            return runCatching {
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
                Triple(true, vd.display.displayId, null)
            }.getOrElse { e ->
                stopVirtualDisplayLocked()
                Triple(false, -1, e.message)
            }
        }
    }

    private fun captureVirtualDisplayJpeg(): Result<Pair<File, Int>> = runCatching {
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
        val outFile = File(context.cacheDir, "vd_shot.jpg")
        try {
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos)
            }
            outFile.setReadable(true, false)
        } finally {
            bmp.recycle()
        }
        outFile to displayId
    }

    private fun stopVirtualDisplay() {
        synchronized(vdLock) {
            stopVirtualDisplayLocked()
        }
    }

    private fun stopVirtualDisplayLocked() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { vdHandlerThread?.quitSafely() }
        vdHandlerThread = null
        runCatching { latestVdBitmap?.recycle() }
        latestVdBitmap = null
    }

    private class CompressedInfo(
        val outFile: File,
        val imgW: Int,
        val imgH: Int,
        val origW: Int,
        val origH: Int
    )

    private fun compressMainScreenshot(srcPath: String, maxW: Int): Result<CompressedInfo> = runCatching {
        val cacheRoot = context.cacheDir.canonicalPath + File.separator
        val srcFile = File(srcPath)
        val canonicalSrc = srcFile.canonicalPath
        require(canonicalSrc.startsWith(cacheRoot) && srcFile.isFile) {
            "invalid source path"
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(canonicalSrc, bounds)
        val origW = bounds.outWidth
        val origH = bounds.outHeight
        require(origW > 0 && origH > 0) { "unreadable screenshot image" }

        var sample = 1
        while ((origW / (sample * 2)) >= maxW) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeFile(
            canonicalSrc,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: error("decode screenshot failed")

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
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, fos)
            }
            outFile.setReadable(true, false)
        } finally {
            scaled.recycle()
        }
        CompressedInfo(outFile, targetW, targetH, origW, origH)
    }

    private fun writeResponse(
        out: java.io.OutputStream,
        status: Int,
        contentType: String,
        body: String
    ) {
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            412 -> "Precondition Failed"
            423 -> "Locked"
            else -> "Error"
        }
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val headers = "HTTP/1.1 $status $reason\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(headers.toByteArray(StandardCharsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    companion object {
        private const val TAG = "PhoneControlServer"
        private const val ENDPOINT_FILE_NAME = "phone_ctl_endpoint.json"
        private const val VD_WIDTH = 720
        private const val VD_HEIGHT = 1560
        private const val VD_DPI = 320
    }
}
