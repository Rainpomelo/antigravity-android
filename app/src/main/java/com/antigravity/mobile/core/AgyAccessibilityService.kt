package com.antigravity.mobile.core

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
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

    private val uiEventSeq = AtomicLong(0L)
    private val lastUiEventUptimeMs = AtomicLong(0L)
    private val vdFocusExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "AgyVdFocus").apply { isDaemon = true }
    }
    private val vdFocusCheckScheduled = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile
    private var lastVdFocusEventPkg: String = ""
    @Volatile
    private var lastVdFocusEventDisplayId: Int = Display.DEFAULT_DISPLAY
    @Volatile
    private var armedVdId: Int = -1
    @Volatile
    private var vdHandoverArmed: Boolean = false
    @Volatile
    private var vdWasUnfocusedWhileArmed: Boolean = false
    private val launcherPackages: Set<String> by lazy {
        val set = linkedSetOf(
            "com.miui.home",
            "com.android.launcher3",
            "com.google.android.apps.nexuslauncher",
            "com.sec.android.app.launcher",
            "com.oppo.launcher",
            "com.bbk.launcher2",
            "com.huawei.android.launcher",
            "com.hihonor.android.launcher",
            "com.oneplus.launcher",
            "com.nothing.launcher"
        )
        runCatching {
            val homeIntent = android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_HOME)
            packageManager.queryIntentActivities(homeIntent, 0).forEach { ri ->
                val pkg = ri.activityInfo?.packageName
                if (!pkg.isNullOrBlank()) set.add(pkg)
            }
        }
        set
    }
    private val uiEventMonitor = Object()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        val vdFocusCb = onVdFocusTakeoverCandidate
        if (vdFocusCb != null && activeVdDisplayIdProvider?.invoke()?.let { it > 0 } == true) {
            val shouldCheck = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED && (
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
                        event.windowChanges == 0 ||
                        (event.windowChanges and RELEVANT_WINDOW_CHANGES) != 0
                    ))
            if (shouldCheck) {
                lastVdFocusEventPkg = event.packageName?.toString().orEmpty()
                lastVdFocusEventDisplayId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching { event.displayId }.getOrDefault(Display.DEFAULT_DISPLAY)
                } else {
                    Display.DEFAULT_DISPLAY
                }
                scheduleVdFocusCheck()
            }
        }
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg == "com.antigravity.mobile" || pkg == "com.android.systemui") return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            lastUiEventUptimeMs.set(SystemClock.uptimeMillis())
            uiEventSeq.incrementAndGet()
            synchronized(uiEventMonitor) {
                uiEventMonitor.notifyAll()
            }
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg.isNotEmpty()) {
                val cb = onMainDisplayPackageChanged
                if (cb != null) {
                    val onMain = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val evDisplay = runCatching { event.displayId }.getOrDefault(Display.DEFAULT_DISPLAY)
                        evDisplay == Display.DEFAULT_DISPLAY
                    } else {
                        currentFocusPackage(Display.DEFAULT_DISPLAY) == pkg
                    }
                    if (onMain) {
                        runCatching { cb.invoke(pkg) }
                    }
                }
            }
        }
    }

    fun isLauncherPackage(pkg: String): Boolean = pkg.isNotBlank() && pkg in launcherPackages

    fun scheduleVdFocusCheck() {
        if (vdFocusCheckScheduled.compareAndSet(false, true)) {
            runCatching {
                vdFocusExecutor.execute {
                    vdFocusCheckScheduled.set(false)
                    if (instance !== this) return@execute
                    val cb = onVdFocusTakeoverCandidate ?: return@execute
                    checkVdFocusTakeover(lastVdFocusEventPkg, lastVdFocusEventDisplayId, cb)
                }
            }.onFailure {
                vdFocusCheckScheduled.set(false)
            }
        }
    }

    private fun checkVdFocusTakeover(
        eventPkg: String,
        eventDisplayId: Int,
        cb: (Int, String, Boolean) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val vdId = activeVdDisplayIdProvider?.invoke() ?: -1
        if (vdId <= 0) {
            armedVdId = -1
            vdHandoverArmed = false
            vdWasUnfocusedWhileArmed = false
            return
        }
        if (armedVdId != vdId) {
            armedVdId = vdId
            vdHandoverArmed = false
            vdWasUnfocusedWhileArmed = false
        }
        val aiBusy = isVdAiBusyProvider?.invoke() == true
        val allDisplays = runCatching { windowsOnAllDisplays }.getOrNull() ?: return
        val vdWindows = allDisplays.get(vdId) ?: return
        val vdHasApp = vdWindows.any { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val focusedVdWin = vdWindows.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
        }
        val mainWindows = allDisplays.get(Display.DEFAULT_DISPLAY)
        val focusedMainWin = mainWindows?.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
        }

        if (aiBusy) {
            vdHandoverArmed = false
            vdWasUnfocusedWhileArmed = false
            return
        }
        if (focusedMainWin != null) {
            val winTitle = runCatching { focusedMainWin.title?.toString().orEmpty() }.getOrDefault("")
            val mainPkg = when {
                AgyEngineService.isMainActivityForeground && (
                    winTitle.equals("Antigravity", ignoreCase = true) ||
                        (eventDisplayId == Display.DEFAULT_DISPLAY && eventPkg == "com.antigravity.mobile")
                    ) -> "com.antigravity.mobile"
                eventDisplayId == Display.DEFAULT_DISPLAY && eventPkg in launcherPackages -> eventPkg
                else -> {
                    val fromRoot = runCatching {
                        val r = focusedMainWin.root
                        try { r?.packageName?.toString().orEmpty() } finally { runCatching { r?.recycle() } }
                    }.getOrDefault("")
                    if (fromRoot.isNotEmpty()) {
                        fromRoot
                    } else if (eventDisplayId == Display.DEFAULT_DISPLAY) {
                        eventPkg
                    } else {
                        ""
                    }
                }
            }
            if (mainPkg in launcherPackages && vdHasApp) {
                vdHandoverArmed = true
                vdWasUnfocusedWhileArmed = (focusedVdWin == null)
            } else if (mainPkg.isNotEmpty()) {
                vdHandoverArmed = false
                vdWasUnfocusedWhileArmed = false
            }
            return
        }
        if (vdHandoverArmed && focusedVdWin != null) {
            val needsDebounce = !vdWasUnfocusedWhileArmed
            vdHandoverArmed = false
            vdWasUnfocusedWhileArmed = false
            val focusedPkg = runCatching {
                val r = focusedVdWin.root
                try { r?.packageName?.toString().orEmpty() } finally { runCatching { r?.recycle() } }
            }.getOrDefault("")
            runCatching { cb.invoke(vdId, focusedPkg, needsDebounce) }
        }
    }

    fun isVdExclusivelyFocused(vdId: Int): Boolean {
        if (vdId <= 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val allDisplays = runCatching { windowsOnAllDisplays }.getOrNull() ?: return false
        val vdWindows = allDisplays.get(vdId) ?: return false
        val vdFocused = vdWindows.any {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
        }
        if (!vdFocused) return false
        val mainFocused = allDisplays.get(Display.DEFAULT_DISPLAY)?.any {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
        } == true
        return !mainFocused
    }

    fun currentUiEventSeq(): Long = uiEventSeq.get()

    /**
     * Event-driven settle wait: returns as soon as the UI has stopped emitting window/content
     * events for [quietMs], or right after [initialChangeWaitMs] if nothing changed at all.
     */
    fun waitForUiSettle(
        sinceSeq: Long,
        quietMs: Long = 130L,
        maxWaitMs: Long = 900L,
        initialChangeWaitMs: Long = 220L
    ): Long {
        val start = SystemClock.uptimeMillis()
        val deadline = start + maxWaitMs.coerceIn(80L, 4500L)
        val initWait = initialChangeWaitMs.coerceIn(60L, maxWaitMs.coerceAtLeast(60L))
        val quiet = quietMs.coerceIn(50L, 800L)
        while (true) {
            val now = SystemClock.uptimeMillis()
            if (now >= deadline) return (now - start).coerceAtLeast(0L)
            val curSeq = uiEventSeq.get()
            if (curSeq <= sinceSeq) {
                val initLeft = (start + initWait) - now
                if (initLeft <= 0L) return (now - start).coerceAtLeast(0L)
                synchronized(uiEventMonitor) {
                    if (uiEventSeq.get() <= sinceSeq) {
                        runCatching { uiEventMonitor.wait(initLeft.coerceAtMost(80L)) }
                    }
                }
            } else {
                val idleFor = now - lastUiEventUptimeMs.get()
                if (idleFor >= quiet) return (now - start).coerceAtLeast(0L)
                val waitSlice = (quiet - idleFor).coerceAtMost(deadline - now).coerceAtLeast(15L)
                synchronized(uiEventMonitor) {
                    runCatching { uiEventMonitor.wait(waitSlice.coerceAtMost(60L)) }
                }
            }
        }
    }

    /**
     * Lightweight short-circuit counter of visible labeled nodes (<3ms) so launch settle waits
     * past blank splash/loading shells before returning control to the model.
     */
    private fun countLabeledVisibleNodes(limit: Int, displayId: Int = 0): Int {
        if (limit <= 0) return 0
        val roots = getRootsForDisplay(displayId, includeOverlay = false)
        if (roots.isEmpty()) return 0
        var count = 0
        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24 || count >= limit) return
            if (!node.isVisibleToUser) return
            val hasText = !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()
            if (hasText) {
                count++
                if (count >= limit) return
            }
            val n = node.childCount
            for (i in 0 until n) {
                if (count >= limit) return
                visit(node.getChild(i), depth + 1)
            }
        }
        for (root in roots) {
            if (count >= limit) break
            visit(root, 0)
        }
        return count
    }

    /**
     * Launch-aware settle wait after `open`/`shortcut`/`url`: waits up to [initialChangeWaitMs]
     * for the foreground package to switch (or content events to advance), then waits for [quietMs]
     * of quiet time AND at least [minLabeledNodes] visible labeled nodes up to [maxWaitMs].
     */
    fun waitForAppLaunchSettle(
        sinceSeq: Long,
        prevPackage: String?,
        quietMs: Long = 220L,
        maxWaitMs: Long = 2600L,
        initialChangeWaitMs: Long = 1600L,
        minLabeledNodes: Int = 5,
        displayId: Int = 0
    ): Long {
        val start = SystemClock.uptimeMillis()
        val limit = maxWaitMs.coerceIn(400L, 4500L)
        val deadline = start + limit
        val initLimit = start + initialChangeWaitMs.coerceIn(400L, limit)
        val quiet = quietMs.coerceIn(80L, 800L)
        val prev = prevPackage?.trim().orEmpty()
        var sawTransition = false

        while (true) {
            val now = SystemClock.uptimeMillis()
            if (now >= deadline) return (now - start).coerceAtLeast(0L)

            if (!sawTransition) {
                val seqAdvanced = uiEventSeq.get() > sinceSeq
                val curPkg = runCatching { currentFocusPackage(displayId).orEmpty() }.getOrDefault("")
                val pkgChanged = curPkg.isNotEmpty() && (prev.isEmpty() || curPkg != prev)
                if (pkgChanged || (seqAdvanced && (prev.isEmpty() || (now - start) >= 700L))) {
                    sawTransition = true
                    continue
                }
                if (now >= initLimit) {
                    return (now - start).coerceAtLeast(0L)
                }
                synchronized(uiEventMonitor) {
                    runCatching { uiEventMonitor.wait(80L) }
                }
            } else {
                val idleFor = now - lastUiEventUptimeMs.get()
                if (idleFor >= quiet && (now - start) >= 300L) {
                    if (minLabeledNodes <= 0 || countLabeledVisibleNodes(minLabeledNodes, displayId) >= minLabeledNodes) {
                        return (now - start).coerceAtLeast(0L)
                    }
                    // Still on a blank splash / loading spinner: wait briefly for real content
                    val waitLeft = (deadline - now).coerceAtMost(120L).coerceAtLeast(20L)
                    synchronized(uiEventMonitor) {
                        runCatching { uiEventMonitor.wait(waitLeft) }
                    }
                    continue
                }
                val waitSlice = (quiet - idleFor).coerceAtMost(deadline - now).coerceAtLeast(20L)
                synchronized(uiEventMonitor) {
                    runCatching { uiEventMonitor.wait(waitSlice.coerceAtMost(60L)) }
                }
            }
        }
    }

    override fun onInterrupt() {
        // Nothing to interrupt.
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        floatingOverlay?.onConfigurationChanged()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        ControlPointerOverlay.detach()
        floatingOverlay?.hideImmediate()
        floatingOverlay = null
        if (instance === this) {
            instance = null
            _connectedFlow.value = false
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        runCatching { vdFocusExecutor.shutdownNow() }
        ControlPointerOverlay.detach()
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

    fun hideFloatingOverlayIfCollapsed(): Boolean {
        return floatingOverlay?.hideIfCollapsed() == true
    }

    fun setOverlayPassthrough(enable: Boolean, hideVisual: Boolean): Boolean {
        return floatingOverlay?.setPassthrough(enable, hideVisual) ?: false
    }

    private val lastTreeNodesByDisplay = ConcurrentHashMap<Int, List<AccessibilityNodeInfo>>()

    private fun getDisplayBounds(displayId: Int): Pair<Int, Int> {
        if (displayId == Display.DEFAULT_DISPLAY) {
            val dm = resources.displayMetrics
            return dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }
        val dMgr = getSystemService(DisplayManager::class.java)
        val disp = runCatching { dMgr?.getDisplay(displayId) }.getOrNull()
        if (disp != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val mode = runCatching { disp.mode }.getOrNull()
                if (mode != null && mode.physicalWidth > 0 && mode.physicalHeight > 0) {
                    return mode.physicalWidth to mode.physicalHeight
                }
            }
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            runCatching { disp.getRealMetrics(metrics) }
            if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                return metrics.widthPixels to metrics.heightPixels
            }
        }
        return 4096 to 4096
    }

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
            lastTreeNodesByDisplay[displayId] = emptyList()
            return ""
        }

        val lines = mutableListOf<String>()
        val capturedNodes = mutableListOf<AccessibilityNodeInfo>()
        val seenEmpty = HashSet<String>()
        val rect = Rect()
        val (maxScreenW, maxScreenH) = getDisplayBounds(displayId)

        fun shortRoleTag(className: CharSequence?): String {
            val cls = className?.toString().orEmpty()
            return when {
                cls.endsWith("CheckBox") -> "chk"
                cls.endsWith("RadioButton") -> "radio"
                cls.endsWith("Switch") || cls.endsWith("ToggleButton") -> "sw"
                cls.endsWith("EditText") -> "et"
                cls.endsWith("TabWidget") || cls.contains("ActionBar\$Tab") -> "tab"
                else -> ""
            }
        }

        fun visit(node: AccessibilityNodeInfo?) {
            if (node == null || lines.size >= MAX_TREE_NODES) return
            if (!node.isVisibleToUser) return

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = node.hintText?.toString()?.trim().orEmpty()
            val stateDesc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                node.stateDescription?.toString()?.trim().orEmpty()
            } else ""
            val clickable = node.isClickable
            val editable = node.isEditable
            val checkable = node.isCheckable
            val scrollable = node.isScrollable
            val selected = node.isSelected
            val enabled = node.isEnabled
            val focused = node.isFocused
            val roleTag = shortRoleTag(node.className)

            val label = when {
                text.isNotEmpty() && desc.isNotEmpty() && text != desc -> "$text ($desc)"
                text.isNotEmpty() -> text
                desc.isNotEmpty() -> desc
                editable && hint.isNotEmpty() -> "hint:$hint"
                else -> ""
            }.replace('\n', ' ').replace('\r', ' ').take(100)

            val cleanState = stateDesc.replace('\n', ' ').replace('\r', ' ').take(32)

            if (label.isNotEmpty() || clickable || editable || scrollable || checkable || selected || cleanState.isNotEmpty()) {
                node.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0 &&
                    rect.right > 0 && rect.bottom > 0 &&
                    rect.left < maxScreenW && rect.top < maxScreenH
                ) {
                    val cx = rect.centerX()
                    val cy = rect.centerY()
                    val flags = buildList {
                        if (roleTag.isNotEmpty()) add(roleTag)
                        if (clickable) add("click")
                        if (editable) add("edit")
                        if (scrollable) add("scroll")
                        if (checkable) add(if (node.isChecked) "checked" else "check")
                        if (selected) add("sel")
                        if (!enabled) add("dis")
                        if (focused) add("foc")
                    }.joinToString(",")
                    val shortId = node.viewIdResourceName?.substringAfterLast('/')?.take(32).orEmpty()
                    // Deduplicate empty nested clickable wrappers sharing the same center and flags
                    val isEmptyDup = label.isEmpty() && cleanState.isEmpty() && shortId.isEmpty() && !editable && !scrollable &&
                        !seenEmpty.add("$cx,$cy,$flags")
                    if (!isEmptyDup) {
                        val idx = lines.size
                        val line = buildString {
                            append('[').append(idx).append("] (").append(cx).append(',').append(cy).append(')')
                            if (label.isNotEmpty()) {
                                append(" \"").append(label.replace("\"", "'")).append('"')
                            }
                            if (cleanState.isNotEmpty() && !label.contains(cleanState, ignoreCase = true)) {
                                append(" state=\"").append(cleanState.replace("\"", "'")).append('"')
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
        lastTreeNodesByDisplay[displayId] = capturedNodes
        return lines.joinToString("\n")
    }

    fun currentFocusPackage(displayId: Int = 0): String? = runCatching {
        getRootsForDisplay(displayId, includeOverlay = false).firstOrNull()?.packageName?.toString()
            ?: if (displayId == 0) rootInActiveWindow?.packageName?.toString() else null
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

    fun getNodeCenter(index: Int, displayId: Int = 0): Pair<Int, Int>? {
        val node = lastTreeNodesByDisplay[displayId]?.getOrNull(index) ?: return null
        runCatching { node.refresh() }
        val r = Rect()
        node.getBoundsInScreen(r)
        if (r.width() <= 0 || r.height() <= 0) return null
        return r.centerX() to r.centerY()
    }

    /**
     * Find the best visible node matching [query] by text / contentDescription / hintText.
     * Scores exact matches above substring matches, and prefers interactive nodes on ties.
     */
    fun findNodeByText(
        query: String,
        exact: Boolean = false,
        displayId: Int = 0
    ): Pair<AccessibilityNodeInfo, Rect>? {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return null
        val roots = getRootsForDisplay(displayId, includeOverlay = false)
        if (roots.isEmpty()) return null

        val (maxScreenW, maxScreenH) = getDisplayBounds(displayId)
        val tmpRect = Rect()

        var bestNode: AccessibilityNodeInfo? = null
        var bestRect: Rect? = null
        var bestScore = Int.MIN_VALUE

        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 40) return
            if (!node.isVisibleToUser) return

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = node.hintText?.toString()?.trim().orEmpty()
            val candidates = listOf(text, desc, hint)

            var matchScore = 0
            for (cand in candidates) {
                if (cand.isEmpty()) continue
                val low = cand.lowercase()
                if (low == needle) {
                    matchScore = maxOf(matchScore, 100)
                } else if (!exact && low.contains(needle)) {
                    matchScore = maxOf(matchScore, 50)
                }
            }

            if (matchScore > 0) {
                node.getBoundsInScreen(tmpRect)
                if (tmpRect.width() > 0 && tmpRect.height() > 0 &&
                    tmpRect.right > 0 && tmpRect.bottom > 0 &&
                    tmpRect.left < maxScreenW && tmpRect.top < maxScreenH
                ) {
                    var score = matchScore
                    if (node.isClickable) score += 20
                    if (node.isEditable) score += 15
                    if (node.isCheckable) score += 12
                    if (node.isEnabled) score += 5
                    // Prefer slightly tighter/specific elements over huge container labels
                    if (text.length in 1..24 || desc.length in 1..24) score += 4
                    if (score > bestScore) {
                        bestScore = score
                        bestNode = node
                        bestRect = Rect(tmpRect)
                    }
                }
            }

            val count = node.childCount
            for (i in 0 until count) {
                visit(node.getChild(i), depth + 1)
            }
        }

        roots.forEach { visit(it, 0) }
        val n = bestNode ?: return null
        val r = bestRect ?: return null
        return n to r
    }

    /**
     * Locate a visible node by label and perform Accessibility click.
     * Returns Triple(clickedByAccessibility, matchedLabelOrError, centerCoordsOrNull).
     */
    fun clickByText(
        query: String,
        exact: Boolean = false,
        displayId: Int = 0
    ): Triple<Boolean, String, Pair<Int, Int>?> {
        val (node, rect) = findNodeByText(query, exact = exact, displayId = displayId)
            ?: return Triple(false, "NOT_FOUND", null)
        val matchedLabel = node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: node.hintText?.toString()?.trim().orEmpty()
            .take(60)
        val target = findAncestor(node) { it.isClickable } ?: node
        val ok = runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        return Triple(ok, matchedLabel.ifBlank { query }, rect.centerX() to rect.centerY())
    }

    /**
     * Poll-free event-driven wait until a visible node containing [query] appears.
     */
    fun waitForText(
        query: String,
        timeoutMs: Long = 3500L,
        displayId: Int = 0
    ): Pair<Boolean, Long> {
        val start = SystemClock.uptimeMillis()
        val limit = timeoutMs.coerceIn(200L, 15_000L)
        val deadline = start + limit
        while (true) {
            if (findNodeByText(query, exact = false, displayId = displayId) != null) {
                return true to (SystemClock.uptimeMillis() - start).coerceAtLeast(0L)
            }
            val remaining = deadline - SystemClock.uptimeMillis()
            if (remaining <= 0L) {
                return false to (SystemClock.uptimeMillis() - start).coerceAtLeast(0L)
            }
            synchronized(uiEventMonitor) {
                runCatching { uiEventMonitor.wait(remaining.coerceAtMost(90L)) }
            }
        }
    }

    fun clickNode(index: Int, displayId: Int = 0): Pair<Boolean, String> {
        val raw = lastTreeNodesByDisplay[displayId]?.getOrNull(index)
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

    fun scrollNode(index: Int, forward: Boolean, displayId: Int = 0): Pair<Boolean, String> {
        val scrollable = if (index >= 0) {
            val raw = lastTreeNodesByDisplay[displayId]?.getOrNull(index)
                ?: return false to AppI18n.tr(
                    "无效控件编号 [$index]，请先执行 phone-ctl tree 获取最新编号",
                    "Invalid node index [$index]. Run phone-ctl tree first to get fresh indices."
                )
            runCatching { raw.refresh() }
            findAncestor(raw, maxDepth = 8) { it.isScrollable }
                ?: findFirstNodeMatching(raw) { it.isScrollable }
        } else {
            getRootsForDisplay(displayId, includeOverlay = false).firstNotNullOfOrNull { root ->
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

    fun inputTextToNode(index: Int, text: String, displayId: Int = 0): Pair<Boolean, String> {
        val raw = lastTreeNodesByDisplay[displayId]?.getOrNull(index)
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
            FloatingOverlayManager.markAutomatedTouch()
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

    fun performKey(key: String, displayId: Int = 0): Pair<Boolean, String> {
        return when (key.lowercase()) {
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK) to "ok"
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME) to "ok"
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS) to "ok"
            "enter" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val roots = getRootsForDisplay(displayId)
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
                for (target in findEditableTargets(displayId)) {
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
        private const val RELEVANT_WINDOW_CHANGES =
            AccessibilityEvent.WINDOWS_CHANGE_FOCUSED or
                AccessibilityEvent.WINDOWS_CHANGE_ACTIVE or
                AccessibilityEvent.WINDOWS_CHANGE_ADDED or
                AccessibilityEvent.WINDOWS_CHANGE_REMOVED

        private val _connectedFlow = MutableStateFlow(false)
        val connectedFlow: StateFlow<Boolean> = _connectedFlow.asStateFlow()

        @Volatile
        var instance: AgyAccessibilityService? = null
            private set

        @Volatile
        var onMainDisplayPackageChanged: ((String) -> Unit)? = null

        @Volatile
        var activeVdDisplayIdProvider: (() -> Int)? = null

        @Volatile
        var isVdAiBusyProvider: (() -> Boolean)? = null

        @Volatile
        var onVdFocusTakeoverCandidate: ((displayId: Int, focusedPkg: String, needsDebounce: Boolean) -> Unit)? = null
    }
}
