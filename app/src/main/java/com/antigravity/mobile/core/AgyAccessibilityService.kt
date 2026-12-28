package com.antigravity.mobile.core

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AgyAccessibilityService : AccessibilityService() {

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    data class ScreenshotInfo(
        val outFile: File,
        val imgW: Int,
        val imgH: Int,
        val origW: Int,
        val origH: Int
    )

    private var floatingOverlay: FloatingOverlayManager? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        floatingOverlay = FloatingOverlayManager(this)
        _connectedFlow.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // On-demand traversal is triggered via dumpTree/inputText; no continuous event work needed.
    }

    override fun onInterrupt() {
        // Nothing to interrupt.
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        floatingOverlay?.onConfigurationChanged()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        floatingOverlay?.hideImmediate()
        floatingOverlay = null
        if (instance === this) {
            instance = null
            _connectedFlow.value = false
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        floatingOverlay?.hideImmediate()
        floatingOverlay = null
        if (instance === this) {
            instance = null
            _connectedFlow.value = false
        }
        super.onDestroy()
    }

    fun showFloatingOverlay(startCollapsed: Boolean = false): Boolean {
        val mgr = floatingOverlay ?: return false
        mgr.show(startCollapsed = startCollapsed)
        return true
    }

    fun hideFloatingOverlay() {
        floatingOverlay?.hideAnimated()
    }

    fun setOverlayPassthrough(enable: Boolean, hideVisual: Boolean): Boolean {
        return floatingOverlay?.setPassthrough(enable, hideVisual) ?: false
    }

    @Volatile
    private var lastTreeNodes: List<AccessibilityNodeInfo> = emptyList()

    private fun getWindowsForDisplay(displayId: Int): List<AccessibilityWindowInfo> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val allDisplays = windowsOnAllDisplays
            val displayWindows = allDisplays.get(displayId)
            if (!displayWindows.isNullOrEmpty()) return displayWindows
        }
        return if (displayId == 0) windows.orEmpty() else emptyList()
    }

    private fun getRootsForDisplay(displayId: Int, includeOverlay: Boolean = false): List<AccessibilityNodeInfo> {
        val winList = getWindowsForDisplay(displayId)
        if (winList.isNotEmpty()) {
            if (!includeOverlay) {
                val filtered = winList.mapNotNull { win ->
                    if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@mapNotNull null
                    val root = win.root ?: return@mapNotNull null
                    val pkg = root.packageName?.toString().orEmpty()
                    if (pkg == "com.antigravity.mobile" || pkg == "com.android.systemui") null else root
                }
                if (filtered.isNotEmpty()) return filtered
            }
            val allRoots = winList.mapNotNull { it.root }
            if (allRoots.isNotEmpty()) return allRoots
        }
        if (displayId == 0) {
            rootInActiveWindow?.let { return listOf(it) }
        }
        return emptyList()
    }

    fun dumpTree(displayId: Int, includeOverlay: Boolean = false): String {
        val roots = getRootsForDisplay(displayId, includeOverlay)
        if (roots.isEmpty()) {
            lastTreeNodes = emptyList()
            return ""
        }

        val lines = mutableListOf<String>()
        val capturedNodes = mutableListOf<AccessibilityNodeInfo>()
        val seenEmpty = HashSet<String>()
        val rect = Rect()
        val dm = resources.displayMetrics
        val maxScreenW = dm.widthPixels.coerceAtLeast(1)
        val maxScreenH = dm.heightPixels.coerceAtLeast(1)

        fun visit(node: AccessibilityNodeInfo?) {
            if (node == null || lines.size >= MAX_TREE_NODES) return
            if (!node.isVisibleToUser) return

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val label = when {
                text.isNotEmpty() && desc.isNotEmpty() && text != desc -> "$text ($desc)"
                text.isNotEmpty() -> text
                else -> desc
            }.replace('\n', ' ').replace('\r', ' ').take(100)

            val clickable = node.isClickable
            val editable = node.isEditable
            val checkable = node.isCheckable
            val scrollable = node.isScrollable

            if (label.isNotEmpty() || clickable || editable || scrollable) {
                node.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0 &&
                    rect.right > 0 && rect.bottom > 0 &&
                    rect.left < maxScreenW && rect.top < maxScreenH
                ) {
                    val cx = rect.centerX()
                    val cy = rect.centerY()
                    val flags = buildList {
                        if (clickable) add("click")
                        if (editable) add("edit")
                        if (scrollable) add("scroll")
                        if (checkable) add(if (node.isChecked) "checked" else "check")
                    }.joinToString(",")
                    val shortId = node.viewIdResourceName?.substringAfterLast('/')?.take(32).orEmpty()
                    // Deduplicate empty nested clickable wrappers sharing the same center and flags
                    val isEmptyDup = label.isEmpty() && shortId.isEmpty() && !editable && !scrollable &&
                        !seenEmpty.add("$cx,$cy,$flags")
                    if (!isEmptyDup) {
                        val idx = lines.size
                        val line = buildString {
                            append('[').append(idx).append("] (").append(cx).append(',').append(cy).append(')')
                            if (label.isNotEmpty()) {
                                append(" \"").append(label.replace("\"", "'")).append('"')
                            }
                            if (flags.isNotEmpty()) {
                                append(" [").append(flags).append(']')
                            }
                            if (shortId.isNotEmpty()) {
                                append(" id=").append(shortId)
                            }
                        }
                        lines.add(line)
                        capturedNodes.add(node)
                    }
                }
            }

            val count = node.childCount
            for (i in 0 until count) {
                if (lines.size >= MAX_TREE_NODES) break
                visit(node.getChild(i))
            }
        }

        roots.forEach { visit(it) }
        lastTreeNodes = capturedNodes
        return lines.joinToString("\n")
    }

    fun currentFocusPackage(): String? = runCatching {
        getRootsForDisplay(0, includeOverlay = false).firstOrNull()?.packageName?.toString()
            ?: rootInActiveWindow?.packageName?.toString()
    }.getOrNull()

    private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null || !node.isVisibleToUser) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findFirstEditable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private fun findEditableTargets(displayId: Int): List<AccessibilityNodeInfo> {
        val roots = getRootsForDisplay(displayId)
        if (roots.isEmpty()) return emptyList()
        val targets = mutableListOf<AccessibilityNodeInfo>()
        for (root in roots) {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isVisibleToUser) {
                targets.add(focused)
            }
        }
        for (root in roots) {
            findFirstEditable(root)?.let { editable ->
                if (targets.none { it == editable }) {
                    targets.add(editable)
                }
            }
        }
        return targets
    }

    private fun findAncestor(
        start: AccessibilityNodeInfo?,
        maxDepth: Int = 5,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        var cur = start
        var depth = 0
        while (cur != null && depth <= maxDepth) {
            if (predicate(cur)) return cur
            cur = cur.parent
            depth++
        }
        return null
    }

    private fun findFirstNodeMatching(
        node: AccessibilityNodeInfo?,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (node == null || !node.isVisibleToUser) return null
        if (predicate(node)) return node
        for (i in 0 until node.childCount) {
            val found = findFirstNodeMatching(node.getChild(i), predicate)
            if (found != null) return found
        }
        return null
    }

    fun getNodeCenter(index: Int): Pair<Int, Int>? {
        val node = lastTreeNodes.getOrNull(index) ?: return null
        runCatching { node.refresh() }
        val r = Rect()
        node.getBoundsInScreen(r)
        if (r.width() <= 0 || r.height() <= 0) return null
        return r.centerX() to r.centerY()
    }

    fun clickNode(index: Int): Pair<Boolean, String> {
        val raw = lastTreeNodes.getOrNull(index)
            ?: return false to AppI18n.tr(
                "无效控件编号 [$index]，请先执行 phone-ctl tree 获取最新编号",
                "Invalid node index [$index]. Run phone-ctl tree first to get fresh indices."
            )
        runCatching { raw.refresh() }
        val target = findAncestor(raw) { it.isClickable } ?: raw
        val ok = runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        return if (ok) {
            true to "clicked [$index]"
        } else {
            false to AppI18n.tr(
                "控件 [$index] 不支持无障碍点击，请改用 phone-ctl tap 点击其坐标",
                "Node [$index] does not support accessibility click; use phone-ctl tap with its coordinates."
            )
        }
    }

    fun scrollNode(index: Int, forward: Boolean): Pair<Boolean, String> {
        val scrollable = if (index >= 0) {
            val raw = lastTreeNodes.getOrNull(index)
                ?: return false to AppI18n.tr(
                    "无效控件编号 [$index]，请先执行 phone-ctl tree 获取最新编号",
                    "Invalid node index [$index]. Run phone-ctl tree first to get fresh indices."
                )
            runCatching { raw.refresh() }
            findAncestor(raw, maxDepth = 8) { it.isScrollable }
                ?: findFirstNodeMatching(raw) { it.isScrollable }
        } else {
            getRootsForDisplay(0, includeOverlay = false).firstNotNullOfOrNull { root ->
                findFirstNodeMatching(root) { it.isScrollable }
            }
        } ?: return false to AppI18n.tr("未找到可滚动容器", "No scrollable container found")

        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        val ok = runCatching { scrollable.performAction(action) }.getOrDefault(false)
        return if (ok) {
            true to "scrolled ${if (forward) "down" else "up"}"
        } else {
            false to AppI18n.tr(
                "该容器已到底/顶或不支持无障碍滚动",
                "Container is at its end/start or does not support accessibility scrolling"
            )
        }
    }

    fun inputTextToNode(index: Int, text: String): Pair<Boolean, String> {
        val raw = lastTreeNodes.getOrNull(index)
            ?: return false to AppI18n.tr("无效控件编号 [$index]", "Invalid node index [$index]")
        runCatching { raw.refresh() }
        val target = if (raw.isEditable) {
            raw
        } else {
            findAncestor(raw, maxDepth = 4) { it.isEditable }
                ?: findFirstNodeMatching(raw) { it.isEditable }
                ?: raw
        }
        runCatching { target.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = runCatching { target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) }.getOrDefault(false)
        return if (ok) true to "typed [$index]" else false to AppI18n.tr(
            "控件 [$index] 不支持直接输入",
            "Node [$index] does not support direct text input"
        )
    }

    fun inputText(displayId: Int, text: String): Boolean {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        for (target in findEditableTargets(displayId)) {
            if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                return true
            }
        }
        return false
    }

    private fun dispatchStroke(path: Path, durationMs: Long): Boolean {
        val clampedMs = durationMs.coerceIn(50L, 5000L)
        val stroke = runCatching {
            GestureDescription.StrokeDescription(path, 0L, clampedMs)
        }.getOrNull() ?: return false
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val latch = CountDownLatch(1)
        var completed = false
        val dispatchBlock = Runnable {
            val ok = runCatching {
                dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            completed = true
                            latch.countDown()
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            completed = false
                            latch.countDown()
                        }
                    },
                    mainHandler
                )
            }.getOrDefault(false)
            if (!ok) {
                completed = false
                latch.countDown()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dispatchBlock.run()
        } else {
            mainHandler.post(dispatchBlock)
        }
        latch.await(clampedMs + 2500L, TimeUnit.MILLISECONDS)
        return completed
    }

    fun tap(x: Float, y: Float): Boolean {
        if (!x.isFinite() || !y.isFinite() || x < 0f || y < 0f) return false
        val path = Path().apply { moveTo(x, y) }
        return dispatchStroke(path, 60L)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 350L): Boolean {
        if (!x1.isFinite() || !y1.isFinite() || !x2.isFinite() || !y2.isFinite()) return false
        if (x1 < 0f || y1 < 0f || x2 < 0f || y2 < 0f) return false
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        return dispatchStroke(path, durationMs)
    }

    fun performKey(key: String): Pair<Boolean, String> {
        return when (key.lowercase()) {
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK) to "ok"
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME) to "ok"
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS) to "ok"
            "enter" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val roots = getRootsForDisplay(0)
                    for (root in roots) {
                        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                        if (focused != null && focused.isVisibleToUser &&
                            focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                        ) {
                            return true to "ok"
                        }
                    }
                }
                false to AppI18n.tr(
                    "当前输入框不支持无障碍回车动作，请用 phone-ctl tap 点击键盘或页面上的搜索/确认按钮",
                    "The focused input does not support accessibility Enter; use phone-ctl tap on the keyboard or submit button."
                )
            }
            "del" -> {
                for (target in findEditableTargets(0)) {
                    val cur = target.text?.toString().orEmpty()
                    if (cur.isEmpty()) {
                        return true to "ok"
                    }
                    val args = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, cur.dropLast(1))
                    }
                    if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                        return true to "ok"
                    }
                }
                false to AppI18n.tr("未找到可删除文字的聚焦输入框", "No focused editable input found for deletion")
            }
            else -> false to "Unsupported key: $key"
        }
    }

    fun takeScreenshotJpeg(outFile: File, maxW: Int): Result<ScreenshotInfo> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return Result.failure(
                IllegalStateException(
                    AppI18n.tr(
                        "当前系统版本低于 Android 11，不支持无障碍截屏",
                        "Accessibility screenshots require Android 11 or higher"
                    )
                )
            )
        }
        val latch = CountDownLatch(1)
        var result: Result<ScreenshotInfo>? = null
        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        result = runCatching {
                            val hwBuf = screenshot.hardwareBuffer
                            val hwBmp: Bitmap? = try {
                                Bitmap.wrapHardwareBuffer(hwBuf, screenshot.colorSpace)
                            } finally {
                                hwBuf.close()
                            }
                            if (hwBmp == null) {
                                error(AppI18n.tr("无法读取无障碍截屏缓冲", "Failed to read accessibility screenshot buffer"))
                            }
                            val softBmp: Bitmap = try {
                                hwBmp.copy(Bitmap.Config.ARGB_8888, false)
                                    ?: error(AppI18n.tr("截屏位图拷贝失败", "Failed to copy screenshot bitmap"))
                            } finally {
                                hwBmp.recycle()
                            }
                            val origW = softBmp.width
                            val origH = softBmp.height
                            val targetW = min(maxW, origW).coerceAtLeast(1)
                            val targetH = ((origH.toDouble() / origW.toDouble()) * targetW)
                                .toInt()
                                .coerceAtLeast(1)
                            val scaled = if (origW != targetW || origH != targetH) {
                                try {
                                    Bitmap.createScaledBitmap(softBmp, targetW, targetH, true)
                                } finally {
                                    softBmp.recycle()
                                }
                            } else {
                                softBmp
                            }
                            try {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    scaled.compress(Bitmap.CompressFormat.JPEG, 78, fos)
                                }
                                outFile.setReadable(true, false)
                            } finally {
                                scaled.recycle()
                            }
                            ScreenshotInfo(outFile, targetW, targetH, origW, origH)
                        }
                        latch.countDown()
                    }

                    override fun onFailure(errorCode: Int) {
                        val msg = if (errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                            AppI18n.tr(
                                "截屏频率过高（Android 限流约 1 次/秒），请稍等 1 秒重试",
                                "Screenshot rate limit hit (Android allows ~1/sec). Please retry in 1 second."
                            )
                        } else {
                            AppI18n.tr(
                                "无障碍截屏失败 (code=$errorCode)",
                                "Accessibility screenshot failed (code=$errorCode)"
                            )
                        }
                        result = Result.failure(IllegalStateException(msg))
                        latch.countDown()
                    }
                }
            )
        }.onFailure { e ->
            result = Result.failure(e)
            latch.countDown()
        }
        val completed = latch.await(5, TimeUnit.SECONDS)
        if (!completed) {
            return Result.failure(IllegalStateException(AppI18n.tr("无障碍截屏超时", "Accessibility screenshot timed out")))
        }
        return result ?: Result.failure(IllegalStateException(AppI18n.tr("无障碍截屏未返回结果", "Accessibility screenshot returned no result")))
    }

    companion object {
        private const val MAX_TREE_NODES = 220

        private val _connectedFlow = MutableStateFlow(false)
        val connectedFlow: StateFlow<Boolean> = _connectedFlow.asStateFlow()

        @Volatile
        var instance: AgyAccessibilityService? = null
            private set
    }
}
