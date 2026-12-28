package com.antigravity.mobile.core

import android.accessibilityservice.AccessibilityService
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface as AndroidSurface
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.antigravity.mobile.MainActivity
import com.antigravity.mobile.ui.components.AnimatedCaretTextField
import com.antigravity.mobile.ui.components.AssistantMessageCard
import com.antigravity.mobile.ui.components.GeminiSparkleIcon
import com.antigravity.mobile.ui.components.UserMessageBubble
import com.antigravity.mobile.ui.components.appleSpringPress
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.AntigravityTheme
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * True zero-focus floating overlay card hosted inside AgyAccessibilityService via TYPE_ACCESSIBILITY_OVERLAY.
 * Locked to FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL so the underlying app stays RESUMED with window focus intact
 * during viewing, dragging, quick actions, and native voice recording (no soft keyboard).
 */
class FloatingOverlayManager(private val service: AccessibilityService) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = AppPrefs(service)

    private var rootView: FrameLayout? = null
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var owner: OverlayLifecycleOwner? = null
    private var visibleState = mutableStateOf(false)
    private var keyboardModeState = mutableStateOf(false)
    private var keyboardFocusState = mutableStateOf(false)
    private var expandingToFullState = mutableStateOf(false)
    private var chatMaxHeightDpState = mutableFloatStateOf(260f)
    private var overlayState = mutableStateOf(OverlayDisplayState.EXPANDED)
    private var cardVisualWidthPxState = mutableIntStateOf(0)
    private var expandedWidthPxState = mutableIntStateOf(0)
    private var cardCenterOffsetPxState = mutableFloatStateOf(0f)
    private var screenHeightPxState = mutableIntStateOf(2400)
    private var draftTextState = mutableStateOf("")
    private var voiceStatusTipState = mutableStateOf("")
    private var isResizingState = mutableStateOf(false)
    private var isShowing = false
    private var isDismissing = false
    private var isDragging = false
    private var pendingCollapseShrinkAfterDrag = false
    private var passthroughDepth = 0
    private var passthroughRestoreRunnable: Runnable? = null

    private var screenWidthPx = 1080
    private var screenHeightPx = 2400
    private var safeLeftPx = 0
    private var safeTopPx = 0
    private var safeRightPx = 1080
    private var safeBottomPx = 2400
    private var isLandscape = false
    private var currentRotation = AndroidSurface.ROTATION_0
    private var lastCardWidthPx = 0
    private var lastCardHeightPx = 0
    private var targetWindowX = 0
    private var targetWindowY = 0
    private var targetWindowWidthPx = 0
    private var expandedWindowWidthPx = 0

    // Raw touch tracking for zero-drift corner/edge resize & center-axis magnetic drag snap
    private var lastTouchRawX = 0f
    private var lastTouchRawY = 0f
    private var dragAccumX = 0f
    private var wasCenterSnapped = false
    private var lastHeaderTapUptimeMs = 0L

    // Rotation disappear-then-fade-in & collapse/circle lifecycle
    private var rotationRevealRunnable: Runnable? = null
    private var rotationFadeAnimator: ValueAnimator? = null
    private var rotateSeq = 0
    private var collapseSeq = 0
    private var collapseWindowShrinkRunnable: Runnable? = null
    private var activeCircleView: CircleExpandOverlayView? = null
    private var circleCleanupRunnable: Runnable? = null
    private var swapOldContainer: FrameLayout? = null
    private var swapOldOwner: OverlayLifecycleOwner? = null
    private var swapCleanupRunnable: Runnable? = null
    private var swapSeq = 0

    // Resize drag baseline (screen-space anchored so left-edge resize has zero oscillation)
    private var resizeStartScreenX = 0f
    private var resizeStartScreenY = 0f
    private var resizeStartX = 0
    private var resizeStartWidth = 0
    private var resizeStartChatDp = 260f

    private fun cardInsetPx(): Int = (8f * service.resources.displayMetrics.density).roundToInt()

    private fun compactCapsuleWidthPx(): Int =
        (COMPACT_CAPSULE_WIDTH_DP * service.resources.displayMetrics.density)
            .roundToInt()
            .coerceAtMost(screenWidthPx.coerceAtLeast(1))

    fun isVisible(): Boolean = isShowing

    fun show(startCollapsed: Boolean = false) {
        mainHandler.post {
            AppI18n.apply(prefs.appLanguage)
            if (isShowing && !isDismissing) {
                visibleState.value = true
                return@post
            }
            if (isShowing && isDismissing) {
                isDismissing = false
                visibleState.value = true
                publishBounds()
                return@post
            }
            refreshScreenMetrics()
            val inset = cardInsetPx()
            val geom = resolveGeometryForOrientation(isLandscape)
            val anchor = prefs.getCapsuleAnchor(isLandscape)
            val cardWidth: Int
            val startX: Int
            val startY: Int
            if (startCollapsed) {
                val pillW = compactCapsuleWidthPx()
                val minX = -inset
                val maxX = (screenWidthPx - pillW + inset).coerceAtLeast(minX)
                val idealX = if (!anchor.isCustom || anchor.centerAligned) {
                    (screenWidthPx - pillW) / 2
                } else {
                    (anchor.xFraction * screenWidthPx).roundToInt() - pillW / 2
                }
                cardWidth = pillW
                startX = idealX.coerceIn(minX, maxX)
                startY = geom.startY
                overlayState.value = OverlayDisplayState.COLLAPSED_PILL
            } else {
                cardWidth = geom.widthPx
                startX = geom.startX
                startY = geom.startY
                overlayState.value = OverlayDisplayState.EXPANDED
            }
            chatMaxHeightDpState.floatValue = geom.chatHeightDp
            expandedWindowWidthPx = geom.widthPx
            expandedWidthPxState.intValue = geom.widthPx
            cardVisualWidthPxState.intValue = cardWidth
            cardCenterOffsetPxState.floatValue = 0f
            isResizingState.value = false
            isDragging = false
            pendingCollapseShrinkAfterDrag = false
            lastHeaderTapUptimeMs = 0L
            targetWindowX = startX
            targetWindowY = startY
            targetWindowWidthPx = cardWidth
            lastCardWidthPx = (cardWidth - inset * 2).coerceAtLeast(1)

            val built = buildOverlayWindow(
                widthPx = cardWidth,
                x = startX,
                y = startY,
                flags = BASE_FLAGS,
                initialAlpha = 1f
            )

            val added = runCatching {
                wm.addView(built.container, built.params)
                true
            }.getOrDefault(false)
            if (!added) {
                built.owner.onDestroy()
                return@post
            }

            owner = built.owner
            rootView = built.container
            composeView = built.composeView
            layoutParams = built.params
            isShowing = true
            isDismissing = false
            expandingToFullState.value = false
            passthroughDepth = 0
            built.owner.onResume()
            AgyEngineService.notifyOverlayVisibility(service, true)
            publishBounds()
            mainHandler.post { visibleState.value = true }
        }
    }

    private data class BuiltOverlayWindow(
        val container: FrameLayout,
        val composeView: ComposeView,
        val params: WindowManager.LayoutParams,
        val owner: OverlayLifecycleOwner
    )

    private fun buildOverlayWindow(
        widthPx: Int,
        x: Int,
        y: Int,
        flags: Int,
        initialAlpha: Float
    ): BuiltOverlayWindow {
        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            windowAnimations = 0
            applyFullScreenWindowAttributes(this)
        }

        val lifecycleOwner = OverlayLifecycleOwner()
        lifecycleOwner.onCreate()
        val container = object : FrameLayout(service) {
            override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
                if (ev != null && (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE)) {
                    lastTouchRawX = ev.rawX
                    lastTouchRawY = ev.rawY
                }
                return super.dispatchTouchEvent(ev)
            }

            override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
                if (keyboardFocusState.value && event?.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    setKeyboardFocus(false)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }

            override fun onTouchEvent(event: MotionEvent?): Boolean {
                if (keyboardFocusState.value && event?.action == MotionEvent.ACTION_OUTSIDE) {
                    setKeyboardFocus(false)
                    return true
                }
                // Swallow non-outside touches inside the overlay window bounds so they never leak to the app underneath
                return if (event != null && event.action != MotionEvent.ACTION_OUTSIDE) true else super.onTouchEvent(event)
            }
        }.apply {
            alpha = initialAlpha
            clipChildren = false
            clipToPadding = false
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
        }

        val cv = ComposeView(service).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                val isCardVisible by visibleState
                val isKeyboardMode by keyboardModeState
                val isKeyboardFocused by keyboardFocusState
                val isExpandingToFull by expandingToFullState
                val chatMaxHeightDp by chatMaxHeightDpState
                val displayState by overlayState
                val cardVisualWidthPx by cardVisualWidthPxState
                val expandedWidthPx by expandedWidthPxState
                val cardCenterOffsetPx by cardCenterOffsetPxState
                val screenHeightPxVal by screenHeightPxState
                val isResizing by isResizingState
                FloatingOverlayCardRoot(
                    visible = isCardVisible,
                    displayState = displayState,
                    cardVisualWidthPx = cardVisualWidthPx,
                    expandedWidthPx = expandedWidthPx,
                    cardCenterOffsetPx = cardCenterOffsetPx,
                    maxRevealHeightPx = (screenHeightPxVal - cardInsetPx() * 2).coerceAtLeast(1),
                    draftTextState = draftTextState,
                    voiceStatusTipState = voiceStatusTipState,
                    isResizing = isResizing,
                    keyboardMode = isKeyboardMode,
                    keyboardFocused = isKeyboardFocused,
                    isExpandingToFull = isExpandingToFull,
                    chatMaxHeightDp = chatMaxHeightDp,
                    onDisplayStateChange = { next -> transitionOverlayState(next) },
                    onKeyboardModeChange = { enable -> setKeyboardMode(enable) },
                    onKeyboardFocusChange = { enable -> setKeyboardFocus(enable) },
                    prefs = prefs,
                    onDragBy = { dx, dy -> moveBy(dx, dy) },
                    onDragEnd = { persistPosition() },
                    onResizeStart = { edge, localX, localY -> beginResize(edge, localX, localY) },
                    onResizeMove = { edge, localX, localY -> updateResize(edge, localX, localY) },
                    onResizeEnd = { endResize() },
                    onCardMeasured = { w, h ->
                        val sizeChanged = kotlin.math.abs(w - lastCardWidthPx) >= 2 ||
                            kotlin.math.abs(h - lastCardHeightPx) >= 2
                        lastCardWidthPx = w
                        lastCardHeightPx = h
                        if (isShowing && !isDismissing && sizeChanged) {
                            publishBounds()
                        }
                    },
                    onClose = { hideAnimated() },
                    onHeaderTap = { px, py -> handleHeaderTap(px, py) },
                    onSendText = { txt -> AgyEngineService.sendFollowUpPrompt(service, txt) },
                    onStopTask = { AgyEngineService.takeoverLiveTask(service) },
                    onSendAudio = { audio -> AgyEngineService.sendAudioPrompt(service, audio) },
                    onRequestMicPermission = { openMainForMicPermission() },
                    onPickMedia = { kind -> openMainForMediaPick(kind) },
                    onSelectSession = { session ->
                        AgyEngineService.selectSessionFromOverlay(session)
                        transitionOverlayState(OverlayDisplayState.EXPANDED)
                    },
                    onExitSession = {
                        AgyEngineService.exitSessionFromOverlay()
                        transitionOverlayState(OverlayDisplayState.EXPANDED)
                    },
                    serviceContext = service
                )
            }
        }
        container.addView(
            cv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
        return BuiltOverlayWindow(container, cv, params, lifecycleOwner)
    }

    fun hideAnimated(afterHide: (() -> Unit)? = null) {
        mainHandler.post {
            if (!isShowing) {
                afterHide?.invoke()
                return@post
            }
            if (isDismissing) return@post
            cancelCollapseShrink()
            cancelRotationFade(restoreAlpha = true)
            cancelPendingSwap()
            isDismissing = true
            lastHeaderTapUptimeMs = 0L
            setKeyboardMode(false)
            AudioCaptureHelper.cancelRecording()
            visibleState.value = false
            LiveTaskStateHolder.setOverlayVisibility(visible = false, isTrueOverlay = false)
            mainHandler.postDelayed({
                if (isDismissing) {
                    removeViewImmediate()
                    afterHide?.invoke()
                }
            }, 220L)
        }
    }

    fun hideImmediate() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            removeViewImmediate()
        } else {
            mainHandler.post { removeViewImmediate() }
        }
    }

    /**
     * Deterministically switches FLAG_NOT_TOUCHABLE (and optionally alpha=0 for non-app screenshots).
     * Automatically self-restores after 3 seconds if a caller crashes before clearing passthrough.
     */
    fun setPassthrough(enable: Boolean, hideVisual: Boolean): Boolean {
        if (!isShowing) return false
        val latch = CountDownLatch(1)
        var applied = false
        mainHandler.post {
            val view = rootView
            val params = layoutParams
            if (view != null && params != null) {
                if (enable) {
                    passthroughDepth++
                    params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    if (hideVisual) view.alpha = 0f
                    runCatching { wm.updateViewLayout(view, params) }
                    schedulePassthroughSafetyRestore()
                    applied = true
                } else {
                    passthroughDepth = (passthroughDepth - 1).coerceAtLeast(0)
                    if (passthroughDepth == 0) {
                        clearPassthroughSafetyRestore()
                        params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                        view.alpha = 1f
                        runCatching { wm.updateViewLayout(view, params) }
                    }
                    applied = true
                }
            }
            latch.countDown()
        }
        latch.await(1500L, TimeUnit.MILLISECONDS)
        if (applied && enable) {
            // Allow WindowManager / InputDispatcher to commit FLAG_NOT_TOUCHABLE (and alpha=0 frame) before tap/screencap
            runCatching { Thread.sleep(if (hideVisual) 100L else 70L) }
        }
        return applied
    }

    private fun schedulePassthroughSafetyRestore() {
        clearPassthroughSafetyRestore()
        val r = Runnable {
            passthroughDepth = 0
            val view = rootView
            val params = layoutParams
            if (view != null && params != null) {
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                view.alpha = 1f
                runCatching { wm.updateViewLayout(view, params) }
            }
        }
        passthroughRestoreRunnable = r
        mainHandler.postDelayed(r, 3000L)
    }

    private fun clearPassthroughSafetyRestore() {
        passthroughRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        passthroughRestoreRunnable = null
    }

    private fun removeViewImmediate() {
        clearPassthroughSafetyRestore()
        cancelCollapseShrink()
        cancelRotationFade(restoreAlpha = true)
        cancelPendingSwap()
        AudioCaptureHelper.cancelRecording()
        passthroughDepth = 0
        isDismissing = false
        isShowing = false
        isDragging = false
        pendingCollapseShrinkAfterDrag = false
        lastHeaderTapUptimeMs = 0L
        isResizingState.value = false
        cardCenterOffsetPxState.floatValue = 0f
        keyboardModeState.value = false
        keyboardFocusState.value = false
        expandingToFullState.value = false
        visibleState.value = false
        val view = rootView
        val lo = owner
        rootView = null
        composeView = null
        layoutParams = null
        owner = null
        if (view != null) {
            runCatching { wm.removeViewImmediate(view) }
        }
        lo?.onDestroy()
        val curOv = LiveTaskStateHolder.overlayVisibility.value
        if (curOv.isTrueOverlay || !curOv.visible) {
            LiveTaskStateHolder.setOverlayVisibility(visible = false, isTrueOverlay = false)
            AgyEngineService.notifyOverlayVisibility(service, false)
        }
    }

    private fun cancelCollapseShrink() {
        collapseSeq++
        pendingCollapseShrinkAfterDrag = false
        collapseWindowShrinkRunnable?.let { mainHandler.removeCallbacks(it) }
        collapseWindowShrinkRunnable = null
    }

    private fun cancelPendingSwap() {
        swapSeq++
        swapCleanupRunnable?.let { mainHandler.removeCallbacks(it) }
        swapCleanupRunnable = null
        val old = swapOldContainer
        val oldLo = swapOldOwner
        swapOldContainer = null
        swapOldOwner = null
        if (old != null) {
            runCatching { wm.removeViewImmediate(old) }
        }
        oldLo?.onDestroy()
    }

    /**
     * Replaces the overlay window with a fresh WindowState at (targetX, targetWindowY, targetW)
     * so WindowManagerService NEVER runs its ~300ms startMoveAnimation() on x/width jumps.
     * Keeps the old window visible underneath until the new window's real hardware-rendered
     * frame (with shadow) is committed to SurfaceFlinger, avoiding blank-frame flashes and
     * software-snapshot mismatches.
     */
    private fun performDirectWindowSwap(
        targetW: Int,
        targetX: Int,
        beforeSwap: (() -> Unit)? = null,
        afterLatched: () -> Unit
    ) {
        cancelPendingSwap()
        val oldContainer = rootView ?: return
        val oldParams = layoutParams ?: return
        val oldOwner = owner
        val wasHiddenVisual = passthroughDepth > 0 && oldContainer.alpha == 0f

        beforeSwap?.invoke()
        val built = buildOverlayWindow(
            widthPx = targetW,
            x = targetX,
            y = targetWindowY,
            flags = oldParams.flags,
            initialAlpha = if (wasHiddenVisual) 0f else 1f
        )
        val newAdded = runCatching {
            wm.addView(built.container, built.params)
            true
        }.getOrDefault(false)
        if (!newAdded) {
            built.owner.onDestroy()
            oldParams.width = targetW
            oldParams.x = targetX
            targetWindowX = targetX
            targetWindowWidthPx = targetW
            runCatching { wm.updateViewLayout(oldContainer, oldParams) }
            afterLatched()
            return
        }

        built.owner.onResume()
        rootView = built.container
        composeView = built.composeView
        layoutParams = built.params
        owner = built.owner
        targetWindowX = targetX
        targetWindowWidthPx = targetW
        swapOldContainer = oldContainer
        swapOldOwner = oldOwner

        val mySeq = ++swapSeq
        var finished = false
        val finishSwap = {
            if (!finished && mySeq == swapSeq) {
                finished = true
                swapCleanupRunnable?.let { mainHandler.removeCallbacks(it) }
                swapCleanupRunnable = null
                val stale = swapOldContainer
                val staleLo = swapOldOwner
                swapOldContainer = null
                swapOldOwner = null
                if (stale != null) {
                    runCatching { wm.removeViewImmediate(stale) }
                }
                staleLo?.onDestroy()
                if (isShowing && !isDismissing) {
                    afterLatched()
                }
            }
        }

        val safety = Runnable { finishSwap() }
        swapCleanupRunnable = safety
        mainHandler.postDelayed(safety, 280L)

        var commitHooked = false
        val hookFrameCommit = {
            if (!commitHooked && !finished && mySeq == swapSeq) {
                commitHooked = true
                val afterSubmitted = {
                    if (!finished && mySeq == swapSeq) {
                        // Wait 1 extra vsync after RenderThread submits the buffer so SurfaceFlinger
                        // has latched the new window before we drop the old one underneath.
                        built.container.postOnAnimation { finishSwap() }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && built.container.viewTreeObserver.isAlive) {
                    built.container.viewTreeObserver.registerFrameCommitCallback {
                        mainHandler.post { afterSubmitted() }
                    }
                } else {
                    built.container.postOnAnimation { afterSubmitted() }
                }
            }
        }

        val layoutListener = object : android.view.View.OnLayoutChangeListener {
            override fun onLayoutChange(
                view: android.view.View,
                left: Int, top: Int, right: Int, bottom: Int,
                oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
            ) {
                if ((right - left) == targetW && (bottom - top) > 0 && built.composeView.height > 0) {
                    view.removeOnLayoutChangeListener(this)
                    hookFrameCommit()
                }
            }
        }
        built.container.addOnLayoutChangeListener(layoutListener)
        mainHandler.postDelayed({
            built.container.removeOnLayoutChangeListener(layoutListener)
            hookFrameCommit()
        }, 120L)
    }

    private fun shrinkCollapsedWindowNow() {
        if (!isShowing || isDismissing) return
        if (overlayState.value != OverlayDisplayState.COLLAPSED_PILL) return
        val p = layoutParams ?: return
        val inset = cardInsetPx()
        val pillW = compactCapsuleWidthPx()
        val curW = p.width
        val minX = -inset
        val maxX = (screenWidthPx - pillW + inset).coerceAtLeast(minX)
        val pillX = (targetWindowX + (curW - pillW) / 2).coerceIn(minX, maxX)
        if (p.width != pillW || p.x != pillX) {
            performDirectWindowSwap(
                targetW = pillW,
                targetX = pillX,
                beforeSwap = {
                    cardCenterOffsetPxState.floatValue = 0f
                    cardVisualWidthPxState.intValue = pillW
                }
            ) {
                lastCardWidthPx = (pillW - inset * 2).coerceAtLeast(1)
                publishBounds()
            }
        }
    }

    private fun transitionOverlayState(next: OverlayDisplayState) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { transitionOverlayState(next) }
            return
        }
        val prev = overlayState.value
        if (prev == next) return
        val view = rootView ?: run {
            overlayState.value = next
            return
        }
        val params = layoutParams ?: run {
            overlayState.value = next
            return
        }
        val inset = cardInsetPx()
        cancelCollapseShrink()

        if (next == OverlayDisplayState.COLLAPSED_PILL) {
            // Shrink symmetrically toward the exact center while keeping the window wide for the full 240ms morph
            val pillW = compactCapsuleWidthPx()
            setKeyboardMode(false)
            AudioCaptureHelper.cancelRecording()
            cardCenterOffsetPxState.floatValue = 0f
            overlayState.value = next
            cardVisualWidthPxState.intValue = pillW
            val mySeq = ++collapseSeq
            val shrinkTask = Runnable {
                if (mySeq != collapseSeq || !isShowing || isDismissing) return@Runnable
                if (overlayState.value != OverlayDisplayState.COLLAPSED_PILL) return@Runnable
                if (isDragging) {
                    pendingCollapseShrinkAfterDrag = true
                    return@Runnable
                }
                shrinkCollapsedWindowNow()
            }
            collapseWindowShrinkRunnable = shrinkTask
            mainHandler.postDelayed(shrinkTask, 265L)
        } else {
            // Expand symmetrically outward from the capsule's exact center using a zero-move-animation window swap
            val targetW = expandedWindowWidthPx.takeIf { it > 0 } ?: resolveGeometryForOrientation(isLandscape).widthPx
            val oldX = targetWindowX
            val oldW = params.width
            val idealX = oldX - (targetW - oldW) / 2
            val minX = -inset
            val maxX = (screenWidthPx - targetW + inset).coerceAtLeast(minX)
            val nextX = idealX.coerceIn(minX, maxX)
            val centerDelta = (oldX + oldW * 0.5f) - (nextX + targetW * 0.5f)

            expandedWidthPxState.intValue = targetW
            lastCardWidthPx = (targetW - inset * 2).coerceAtLeast(1)

            val beginExpandAnim = {
                if (isShowing && !isDismissing) {
                    overlayState.value = OverlayDisplayState.EXPANDED
                    cardVisualWidthPxState.intValue = targetW
                    cardCenterOffsetPxState.floatValue = 0f
                    publishBounds()
                }
            }

            if (view.width == targetW && params.x == nextX) {
                beginExpandAnim()
            } else {
                performDirectWindowSwap(
                    targetW = targetW,
                    targetX = nextX,
                    beforeSwap = {
                        // Anchor the pill at its exact pre-swap screen center inside the wider window for frame 0
                        cardCenterOffsetPxState.floatValue = centerDelta
                    }
                ) {
                    beginExpandAnim()
                }
            }
        }
    }

    fun onConfigurationChanged() {
        mainHandler.post {
            if (!isShowing || rootView == null || layoutParams == null) return@post
            val density = service.resources.displayMetrics.density
            val inset = cardInsetPx()
            val oldLandscape = isLandscape
            val oldRotation = currentRotation
            val oldX = targetWindowX
            val oldY = targetWindowY
            val oldCardH = lastCardHeightPx.coerceAtLeast((52f * density).roundToInt())
            val isPill = overlayState.value == OverlayDisplayState.COLLAPSED_PILL

            cancelCollapseShrink()
            isDragging = false
            cardCenterOffsetPxState.floatValue = 0f
            cancelPendingSwap()
            cancelRotationFade(restoreAlpha = false)
            refreshScreenMetrics()

            val orientationChanged = (isLandscape != oldLandscape) || (currentRotation != oldRotation)
            val geom = resolveGeometryForOrientation(isLandscape)
            val params = layoutParams ?: return@post
            val view = rootView ?: return@post

            expandedWindowWidthPx = geom.widthPx
            expandedWidthPxState.intValue = geom.widthPx
            chatMaxHeightDpState.floatValue = geom.chatHeightDp

            val targetW: Int
            val targetX: Int
            val targetY: Int
            if (isPill) {
                targetW = compactCapsuleWidthPx()
                val minX = -inset
                val maxX = (screenWidthPx - targetW + inset).coerceAtLeast(minX)
                val minY = -inset
                val maxY = (screenHeightPx - oldCardH.coerceAtLeast(120) - inset).coerceAtLeast(minY)
                if (orientationChanged) {
                    // Honor the new orientation's saved capsule anchor (center or custom X% + Y)
                    val anchor = prefs.getCapsuleAnchor(isLandscape)
                    val idealX = if (!anchor.isCustom || anchor.centerAligned) {
                        (screenWidthPx - targetW) / 2
                    } else {
                        (anchor.xFraction * screenWidthPx).roundToInt() - targetW / 2
                    }
                    targetX = idealX.coerceIn(minX, maxX)
                    targetY = geom.startY.coerceIn(minY, maxY)
                } else {
                    targetX = oldX.coerceIn(minX, maxX)
                    targetY = oldY.coerceIn(minY, maxY)
                }
            } else {
                targetW = geom.widthPx
                targetX = geom.startX
                targetY = geom.startY
            }

            params.width = targetW
            params.x = targetX
            params.y = targetY
            targetWindowX = targetX
            targetWindowY = targetY
            targetWindowWidthPx = targetW
            cardVisualWidthPxState.intValue = targetW
            lastCardWidthPx = (targetW - inset * 2).coerceAtLeast(1)
            applyFullScreenWindowAttributes(params)

            if (orientationChanged && !isDismissing && !keyboardFocusState.value) {
                // Disappear cleanly right as the screen rotates, then pure alpha fade-in after settle
                view.alpha = 0f
                runCatching { wm.updateViewLayout(view, params) }
                publishBounds()
                val mySeq = ++rotateSeq
                val reveal = Runnable {
                    if (mySeq != rotateSeq || !isShowing || isDismissing) return@Runnable
                    val v = rootView ?: return@Runnable
                    rotationRevealRunnable = null
                    val fade = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 200L
                        interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
                        addUpdateListener { anim ->
                            if (mySeq != rotateSeq) return@addUpdateListener
                            v.alpha = (anim.animatedValue as Float).coerceIn(0f, 1f)
                        }
                        addListener(object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                if (mySeq == rotateSeq) {
                                    rotationFadeAnimator = null
                                    v.alpha = 1f
                                }
                            }
                            override fun onAnimationCancel(animation: Animator) {
                                if (mySeq == rotateSeq) {
                                    rotationFadeAnimator = null
                                }
                            }
                        })
                    }
                    rotationFadeAnimator = fade
                    fade.start()
                }
                rotationRevealRunnable = reveal
                mainHandler.postDelayed(reveal, 240L)
            } else {
                view.alpha = 1f
                runCatching { wm.updateViewLayout(view, params) }
                publishBounds()
            }
        }
    }

    private fun isCurrentlyDark(): Boolean = when (prefs.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> {
            (service.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun cancelRotationFade(restoreAlpha: Boolean) {
        rotateSeq++
        rotationRevealRunnable?.let { mainHandler.removeCallbacks(it) }
        rotationRevealRunnable = null
        rotationFadeAnimator?.cancel()
        rotationFadeAnimator = null
        if (restoreAlpha) {
            rootView?.alpha = 1f
        }
    }

    private fun handleHeaderTap(originLocalX: Float, originLocalY: Float) {
        val now = SystemClock.uptimeMillis()
        val dt = now - lastHeaderTapUptimeMs
        if (dt in 35L..280L) {
            lastHeaderTapUptimeMs = 0L
            openMainApp(originLocalX, originLocalY)
        } else {
            lastHeaderTapUptimeMs = now
            val nextState = if (overlayState.value == OverlayDisplayState.COLLAPSED_PILL) {
                OverlayDisplayState.EXPANDED
            } else {
                OverlayDisplayState.COLLAPSED_PILL
            }
            transitionOverlayState(nextState)
        }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val view = rootView ?: return
        val params = layoutParams ?: return
        val inset = cardInsetPx()
        val visHeight = lastCardHeightPx.coerceAtLeast((52f * service.resources.displayMetrics.density).roundToInt())
        val minX = -inset
        val maxX = (screenWidthPx - params.width + inset).coerceAtLeast(minX)
        val minY = -inset
        val maxY = (screenHeightPx - (visHeight + inset)).coerceAtLeast(minY)
        if (!isDragging) {
            dragAccumX = params.x.toFloat()
            wasCenterSnapped = false
            isDragging = true
            lastHeaderTapUptimeMs = 0L
        }
        dragAccumX = (dragAccumX + dx).coerceIn(minX.toFloat(), maxX.toFloat())
        val centerX = (screenWidthPx - params.width) / 2
        val snapPx = 12f * service.resources.displayMetrics.density
        if (kotlin.math.abs(dragAccumX - centerX) <= snapPx) {
            params.x = centerX.coerceIn(minX, maxX)
            wasCenterSnapped = true
        } else {
            params.x = dragAccumX.roundToInt().coerceIn(minX, maxX)
            wasCenterSnapped = false
        }
        params.y = (params.y + dy.roundToInt()).coerceIn(minY, maxY)
        targetWindowX = params.x
        targetWindowY = params.y
        runCatching { wm.updateViewLayout(view, params) }
        publishBounds()
    }

    private fun persistPosition() {
        isDragging = false
        wasCenterSnapped = false
        if (pendingCollapseShrinkAfterDrag) {
            pendingCollapseShrinkAfterDrag = false
            shrinkCollapsedWindowNow()
        }
    }

    private fun beginResize(edge: OverlayResizeEdge, localX: Float, localY: Float) {
        if (overlayState.value == OverlayDisplayState.COLLAPSED_PILL) return
        val params = layoutParams ?: return
        isResizingState.value = true
        resizeStartScreenX = lastTouchRawX
        resizeStartScreenY = lastTouchRawY
        resizeStartX = params.x
        resizeStartWidth = params.width
        resizeStartChatDp = chatMaxHeightDpState.floatValue
    }

    private fun updateResize(edge: OverlayResizeEdge, localX: Float, localY: Float) {
        if (overlayState.value == OverlayDisplayState.COLLAPSED_PILL) return
        val view = rootView ?: return
        val params = layoutParams ?: return
        val density = service.resources.displayMetrics.density
        val inset = cardInsetPx()
        val fullW = screenWidthPx.coerceAtLeast(1)
        val fullH = screenHeightPx.coerceAtLeast(1)
        val minW = (256f * density).roundToInt().coerceAtMost(fullW)
        val maxW = (fullW + inset * 2).coerceAtLeast(minW)
        val minChatDp = 84f
        val maxChatDp = ((fullH / density) - 116f).coerceAtLeast(140f)

        val totalDx = lastTouchRawX - resizeStartScreenX
        val totalDy = lastTouchRawY - resizeStartScreenY

        var layoutChanged = false
        when (edge) {
            OverlayResizeEdge.RIGHT, OverlayResizeEdge.BOTTOM_RIGHT -> {
                val targetW = (resizeStartWidth + totalDx.roundToInt()).coerceIn(minW, maxW)
                val maxAllowedW = (screenWidthPx + inset - resizeStartX).coerceAtLeast(minW)
                val clampedW = targetW.coerceAtMost(maxAllowedW)
                if (clampedW != params.width || params.x != resizeStartX) {
                    params.x = resizeStartX
                    params.width = clampedW
                    targetWindowX = resizeStartX
                    targetWindowWidthPx = clampedW
                    expandedWindowWidthPx = clampedW
                    expandedWidthPxState.intValue = clampedW
                    cardVisualWidthPxState.intValue = clampedW
                    lastCardWidthPx = (clampedW - inset * 2).coerceAtLeast(1)
                    layoutChanged = true
                }
            }
            OverlayResizeEdge.LEFT, OverlayResizeEdge.BOTTOM_LEFT -> {
                val anchoredRight = resizeStartX + resizeStartWidth
                val targetW = (resizeStartWidth - totalDx.roundToInt()).coerceIn(minW, maxW)
                val maxAllowedW = (anchoredRight + inset).coerceAtLeast(minW)
                val clampedW = targetW.coerceAtMost(maxAllowedW)
                val minX = -inset
                val nextX = (anchoredRight - clampedW).coerceIn(minX, (screenWidthPx + inset - clampedW).coerceAtLeast(minX))
                if (clampedW != params.width || nextX != params.x) {
                    params.width = clampedW
                    params.x = nextX
                    targetWindowWidthPx = clampedW
                    expandedWindowWidthPx = clampedW
                    expandedWidthPxState.intValue = clampedW
                    cardVisualWidthPxState.intValue = clampedW
                    targetWindowX = nextX
                    lastCardWidthPx = (clampedW - inset * 2).coerceAtLeast(1)
                    layoutChanged = true
                }
            }
            OverlayResizeEdge.BOTTOM -> Unit
        }

        if (edge == OverlayResizeEdge.BOTTOM || edge == OverlayResizeEdge.BOTTOM_LEFT || edge == OverlayResizeEdge.BOTTOM_RIGHT) {
            val nextChatDp = (resizeStartChatDp + totalDy / density).coerceIn(minChatDp, maxChatDp)
            val maxBottomAllowedDp = ((screenHeightPx - (params.y + inset)) / density - 116f).coerceAtLeast(minChatDp)
            val finalDp = nextChatDp.coerceAtMost(maxBottomAllowedDp)
            if (kotlin.math.abs(finalDp - chatMaxHeightDpState.floatValue) >= 0.4f) {
                chatMaxHeightDpState.floatValue = finalDp
            }
        }

        if (layoutChanged) {
            runCatching { wm.updateViewLayout(view, params) }
        }
        publishBounds()
    }

    private fun endResize() {
        isResizingState.value = false
        val params = layoutParams ?: return
        if (overlayState.value == OverlayDisplayState.COLLAPSED_PILL) return
        expandedWindowWidthPx = params.width
        expandedWidthPxState.intValue = params.width
        prefs.setOverlaySize(isLandscape, params.width, chatMaxHeightDpState.floatValue.roundToInt())
    }

    private data class OverlayGeometry(
        val widthPx: Int,
        val startX: Int,
        val startY: Int,
        val chatHeightDp: Float
    )

    private fun resolveGeometryForOrientation(landscape: Boolean): OverlayGeometry {
        val density = service.resources.displayMetrics.density
        val inset = cardInsetPx()
        val safeW = (safeRightPx - safeLeftPx).coerceAtLeast(1)
        val safeH = (safeBottomPx - safeTopPx).coerceAtLeast(1)
        val sidePad = (4f * density).roundToInt()
        val minW = (256f * density).roundToInt().coerceAtMost(screenWidthPx)
        val maxDefaultW = (safeW - sidePad * 2).coerceAtLeast(minW)
        val maxSavedW = (screenWidthPx + inset * 2).coerceAtLeast(minW)
        val maxChatDp = ((screenHeightPx / density) - 116f).coerceAtLeast(120f)

        val defaultW = if (landscape) {
            (safeW * 0.62f).roundToInt().coerceIn(minW, maxDefaultW)
        } else {
            // Match exact portrait reference width: 1186px on 1200px @3x (7px side pad -> ~10.3dp visual margin)
            val portSidePad = (2.33f * density).roundToInt()
            (safeW - portSidePad * 2).coerceIn(minW, maxSavedW)
        }
        val defaultChatDp = if (landscape) {
            ((safeH * 0.78f) / density - 122f).coerceIn(100f, maxChatDp)
        } else {
            336f.coerceAtMost(maxChatDp)
        }
        val savedW = prefs.getOverlayWidthPx(landscape)
        val widthPx = if (savedW > 0) savedW.coerceIn(minW, maxSavedW) else defaultW
        val savedChatDp = prefs.getOverlayChatHeightDp(landscape)
        val chatDp = if (savedChatDp > 0) savedChatDp.toFloat().coerceIn(84f, maxChatDp) else defaultChatDp

        val anchor = prefs.getCapsuleAnchor(landscape)
        val defaultX = if (!anchor.isCustom || anchor.centerAligned) {
            (screenWidthPx - widthPx) / 2
        } else {
            (anchor.xFraction * screenWidthPx).roundToInt() - widthPx / 2
        }
        val defaultY = if (anchor.isCustom && anchor.yPx >= 0) {
            (anchor.yPx - inset).coerceAtLeast(-inset)
        } else if (landscape) {
            // Hug close to the top edge in landscape (window y=0 -> 8dp visual margin, shadow intact)
            (-inset + (8f * density).roundToInt()).coerceAtLeast(-inset)
        } else {
            // Hug right below the status bar / Super Island (matches window y=116 on 1200x2608 @3x)
            (safeTopPx - inset - (1.33f * density).roundToInt()).coerceAtLeast(-inset)
        }
        val minX = -inset
        val maxX = (screenWidthPx - widthPx + inset).coerceAtLeast(minX)
        val minY = -inset
        val maxY = (screenHeightPx - (104f * density).roundToInt() - inset).coerceAtLeast(minY)
        val startX = defaultX.coerceIn(minX, maxX)
        val startY = defaultY.coerceIn(minY, maxY)
        return OverlayGeometry(widthPx, startX, startY, chatDp)
    }

    private fun publishBounds() {
        val inset = cardInsetPx()
        val x = targetWindowX + inset
        val y = targetWindowY + inset
        LiveTaskStateHolder.setOverlayVisibility(
            visible = isShowing && !isDismissing,
            isTrueOverlay = true,
            left = x,
            top = y,
            right = x + lastCardWidthPx,
            bottom = y + lastCardHeightPx
        )
    }

    private fun setKeyboardMode(enable: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { setKeyboardMode(enable) }
            return
        }
        if (enable) {
            AudioCaptureHelper.cancelRecording()
            keyboardModeState.value = true
            // Intentionally keep FLAG_NOT_FOCUSABLE until the user taps inside the text input box itself
        } else {
            keyboardModeState.value = false
            setKeyboardFocus(false)
        }
    }

    private fun setKeyboardFocus(enable: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { setKeyboardFocus(enable) }
            return
        }
        val view = rootView
        val params = layoutParams
        if (keyboardFocusState.value == enable && view != null) return
        if (enable) {
            cancelPendingSwap()
            cancelRotationFade(restoreAlpha = true)
            AudioCaptureHelper.cancelRecording()
            keyboardFocusState.value = true
            if (view != null && params != null) {
                params.flags = (params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()) or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                runCatching { wm.updateViewLayout(view, params) }
            }
        } else {
            keyboardFocusState.value = false
            if (view != null) {
                val imm = service.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                runCatching { imm?.hideSoftInputFromWindow(view.windowToken, 0) }
                if (params != null) {
                    params.flags = (params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) and
                        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH.inv()
                    runCatching { wm.updateViewLayout(view, params) }
                }
            }
        }
    }

    private fun openMainApp(originLocalX: Float = -1f, originLocalY: Float = -1f) {
        mainHandler.post {
            if (!isShowing || isDismissing || expandingToFullState.value) return@post
            cancelCollapseShrink()
            cancelPendingSwap()
            cancelRotationFade(restoreAlpha = true)
            setKeyboardMode(false)
            AudioCaptureHelper.cancelRecording()
            expandingToFullState.value = true
            isDismissing = true

            val density = service.resources.displayMetrics.density
            val inset = cardInsetPx()
            val cardW = lastCardWidthPx.coerceAtLeast((120f * density).roundToInt()).toFloat()
            val cardH = lastCardHeightPx.coerceAtLeast((36f * density).roundToInt()).toFloat()
            val loc = IntArray(2)
            val cv = composeView
            val originX: Float
            val originY: Float
            if (cv != null && originLocalX >= 0f && originLocalY >= 0f) {
                cv.getLocationOnScreen(loc)
                originX = loc[0] + originLocalX
                originY = loc[1] + originLocalY
            } else {
                originX = targetWindowX + inset + cardW * 0.5f
                originY = targetWindowY + inset + cardH * 0.5f
            }

            val isDark = isCurrentlyDark()
            val customBg = if (isDark) prefs.darkPalette.bgArgb else prefs.lightPalette.bgArgb
            val fillColor = if (customBg != 0L) {
                customBg.toInt()
            } else if (isDark) {
                android.graphics.Color.parseColor("#131314")
            } else {
                android.graphics.Color.parseColor("#F8F9FA")
            }

            removeCircleViewImmediate()
            val circleView = CircleExpandOverlayView(
                context = service,
                originX = originX,
                originY = originY,
                fillColor = fillColor
            )
            val circleParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                BASE_FLAGS or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
                applyFullScreenWindowAttributes(this)
            }

            val added = runCatching {
                wm.addView(circleView, circleParams)
                true
            }.getOrDefault(false)

            if (!added) {
                launchMainActivityNoAnim(liquid = false)
                removeViewImmediate()
                return@post
            }

            activeCircleView = circleView
            val safety = Runnable {
                removeCircleViewImmediate()
                removeViewImmediate()
            }
            circleCleanupRunnable = safety
            mainHandler.postDelayed(safety, 950L)

            // Expand pure borderless dot to cover 100% of screen FIRST, then launch MainActivity underneath.
            circleView.post {
                circleView.startExpand(
                    onCovered = {
                        rootView?.visibility = android.view.View.GONE
                        launchMainActivityNoAnim(liquid = true)
                    },
                    onDone = {
                        removeCircleViewImmediate()
                        removeViewImmediate()
                    }
                )
            }
        }
    }

    private fun launchMainActivityNoAnim(liquid: Boolean) {
        val opts = ActivityOptions.makeCustomAnimation(service, 0, 0)
        val intent = Intent(service, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            putExtra(MainActivity.EXTRA_FROM_OVERLAY_EXPAND, true)
            putExtra(MainActivity.EXTRA_LIQUID_EXPAND, liquid)
        }
        runCatching { service.startActivity(intent, opts.toBundle()) }
    }

    private fun removeCircleViewImmediate() {
        circleCleanupRunnable?.let { mainHandler.removeCallbacks(it) }
        circleCleanupRunnable = null
        val cv = activeCircleView
        activeCircleView = null
        if (cv != null) {
            cv.cancelAnimation()
            runCatching { wm.removeViewImmediate(cv) }
        }
    }

    private fun openMainForMicPermission() {
        LiveTaskStateHolder.setOverlayFeedback(
            AppI18n.tr("请先授予麦克风权限后再使用语音", "Grant microphone permission first to use voice")
        )
        hideAnimated {
            val intent = Intent(service, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_REQUEST_AUDIO_PERMISSION, true)
            }
            runCatching { service.startActivity(intent) }
        }
    }

    private fun openMainForMediaPick(kind: String) {
        hideAnimated {
            val intent = Intent(service, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_PICK_MEDIA, kind)
            }
            runCatching { service.startActivity(intent) }
        }
    }

    private fun refreshScreenMetrics() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val metrics = wm.maximumWindowMetrics
            val b = metrics.bounds
            screenWidthPx = b.width().coerceAtLeast(1)
            screenHeightPx = b.height().coerceAtLeast(1)
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                android.view.WindowInsets.Type.statusBars() or
                    android.view.WindowInsets.Type.navigationBars() or
                    android.view.WindowInsets.Type.displayCutout()
            )
            safeLeftPx = insets.left.coerceAtLeast(0)
            safeTopPx = insets.top.coerceAtLeast(getStatusBarHeightPx())
            safeRightPx = (screenWidthPx - insets.right).coerceAtLeast(safeLeftPx + 1)
            safeBottomPx = (screenHeightPx - insets.bottom).coerceAtLeast(safeTopPx + 1)
        } else {
            val dm = service.resources.displayMetrics
            screenWidthPx = dm.widthPixels.coerceAtLeast(1)
            screenHeightPx = dm.heightPixels.coerceAtLeast(1)
            safeLeftPx = 0
            safeTopPx = getStatusBarHeightPx().coerceAtLeast(0)
            safeRightPx = screenWidthPx
            safeBottomPx = screenHeightPx
        }
        isLandscape = screenWidthPx > screenHeightPx
        screenHeightPxState.intValue = screenHeightPx
        currentRotation = runCatching {
            val dm = service.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: AndroidSurface.ROTATION_0
        }.getOrDefault(AndroidSurface.ROTATION_0)
    }

    private fun applyFullScreenWindowAttributes(params: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.fitInsetsTypes = 0
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            params.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
        }
    }

    private fun getStatusBarHeightPx(): Int {
        val resId = service.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) service.resources.getDimensionPixelSize(resId) else 0
    }

    private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val store = ViewModelStore()
        private val savedStateController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore: ViewModelStore get() = store
        override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

        fun onCreate() {
            savedStateController.performRestore(null)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        fun onResume() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun onDestroy() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            store.clear()
        }
    }

    companion object {
        private const val COMPACT_CAPSULE_WIDTH_DP = 140f
        private const val BASE_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
    }
}

private enum class OverlayDisplayState {
    COLLAPSED_PILL,
    EXPANDED
}

private enum class OverlayResizeEdge {
    LEFT, RIGHT, BOTTOM, BOTTOM_LEFT, BOTTOM_RIGHT
}

/**
 * Pure solid borderless dot circular expansion reveal from the ⤢ button.
 * Phase 1 (280ms): expands smoothly via a liquid-style curve to engulf the full screen BEFORE launching MainActivity.
 * Phase 2 (110ms hold + 90ms fade): hands off seamlessly to MainActivity's identical background & 320ms content fade-in.
 */
private class CircleExpandOverlayView(
    context: Context,
    private val originX: Float,
    private val originY: Float,
    fillColor: Int
) : android.view.View(context) {

    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val startRadius = 14f * density
    private var maxRadius = 2800f
    private var radius = startRadius
    private var expandAnimator: ValueAnimator? = null
    private var fadeAnimator: ValueAnimator? = null
    private var cancelled = false
    private val holdRunnable = Runnable {
        if (cancelled) return@Runnable
        val fade = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 90L
            interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
            addUpdateListener { anim ->
                alpha = (anim.animatedValue as Float).coerceIn(0f, 1f)
            }
            addListener(object : AnimatorListenerAdapter() {
                private var ended = false
                override fun onAnimationEnd(animation: Animator) {
                    if (ended || cancelled) return
                    ended = true
                    doneCallback?.invoke()
                }
                override fun onAnimationCancel(animation: Animator) {
                    if (ended) return
                    ended = true
                    doneCallback?.invoke()
                }
            })
        }
        fadeAnimator = fade
        fade.start()
    }
    private var doneCallback: (() -> Unit)? = null

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val fw = w.toFloat()
        val fh = h.toFloat()
        val d1 = hypot(originX, originY)
        val d2 = hypot(fw - originX, originY)
        val d3 = hypot(originX, fh - originY)
        val d4 = hypot(fw - originX, fh - originY)
        maxRadius = max(max(d1, d2), max(d3, d4)) + 16f * density
    }

    fun startExpand(onCovered: () -> Unit, onDone: () -> Unit) {
        cancelAnimation()
        cancelled = false
        doneCallback = onDone
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280L
            interpolator = PathInterpolator(0.35f, 0f, 0.15f, 1f)
            addUpdateListener { va ->
                val f = (va.animatedValue as Float).coerceIn(0f, 1f)
                radius = startRadius + (maxRadius - startRadius) * f
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                private var fired = false
                override fun onAnimationEnd(animation: Animator) {
                    if (fired || cancelled) return
                    fired = true
                    radius = maxRadius
                    invalidate()
                    onCovered()
                    postDelayed(holdRunnable, 110L)
                }
            })
        }
        expandAnimator = anim
        anim.start()
    }

    fun cancelAnimation() {
        cancelled = true
        removeCallbacks(holdRunnable)
        expandAnimator?.cancel()
        expandAnimator = null
        fadeAnimator?.cancel()
        fadeAnimator = null
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawCircle(originX, originY, radius, paint)
    }
}

@Composable
private fun FloatingOverlayCardRoot(
    visible: Boolean,
    displayState: OverlayDisplayState,
    cardVisualWidthPx: Int,
    expandedWidthPx: Int,
    cardCenterOffsetPx: Float,
    maxRevealHeightPx: Int,
    draftTextState: MutableState<String>,
    voiceStatusTipState: MutableState<String>,
    isResizing: Boolean,
    keyboardMode: Boolean,
    keyboardFocused: Boolean,
    isExpandingToFull: Boolean,
    chatMaxHeightDp: Float,
    onDisplayStateChange: (OverlayDisplayState) -> Unit,
    onKeyboardModeChange: (Boolean) -> Unit,
    onKeyboardFocusChange: (Boolean) -> Unit,
    prefs: AppPrefs,
    serviceContext: Context,
    onDragBy: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onResizeStart: (OverlayResizeEdge, Float, Float) -> Unit,
    onResizeMove: (OverlayResizeEdge, Float, Float) -> Unit,
    onResizeEnd: () -> Unit,
    onCardMeasured: (Int, Int) -> Unit,
    onClose: () -> Unit,
    onHeaderTap: (Float, Float) -> Unit,
    onSendText: (String) -> Unit,
    onStopTask: () -> Unit,
    onSendAudio: (AttachedAudio) -> Unit,
    onRequestMicPermission: () -> Unit,
    onPickMedia: (String) -> Unit,
    onSelectSession: (SessionSummary) -> Unit,
    onExitSession: () -> Unit
) {
    val snap by LiveTaskStateHolder.state.collectAsStateWithLifecycle()
    val appLang by AppI18n.languageFlow.collectAsStateWithLifecycle()
    val isRecording by AudioCaptureHelper.isRecording.collectAsStateWithLifecycle()
    val elapsedMs by AudioCaptureHelper.elapsedMs.collectAsStateWithLifecycle()
    val amplitude by AudioCaptureHelper.amplitude.collectAsStateWithLifecycle()
    val themeMode = prefs.themeMode
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }

    var dragCancelVoice by remember { mutableStateOf(false) }
    var voiceStatusTip by voiceStatusTipState
    var draftText by draftTextState
    var showAttachMenu by remember { mutableStateOf(false) }
    val isPill = displayState == OverlayDisplayState.COLLAPSED_PILL
    val isExpanded = displayState == OverlayDisplayState.EXPANDED
    val hasActiveSession = snap.messages.isNotEmpty() || snap.isLoadingSession
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = snap.messages.size)
    val bottomThresholdPx = with(density) { 36.dp.roundToPx() }
    var followBottom by remember { mutableStateOf(true) }
    var userInteractedScroll by remember { mutableStateOf(false) }
    var lastUserMsgId by remember {
        mutableStateOf(snap.messages.lastOrNull { it is ChatMessage.UserMessage }?.id)
    }

    LaunchedEffect(isPill) {
        if (isPill) showAttachMenu = false
    }

    fun isListAtBottom(): Boolean {
        val info = listState.layoutInfo
        val total = info.totalItemsCount
        if (total == 0) return true
        if (!listState.canScrollForward) return true
        val lastVis = info.visibleItemsInfo.lastOrNull() ?: return false
        val distFromBottom = (lastVis.offset + lastVis.size) - info.viewportEndOffset
        return lastVis.index >= total - 1 && distFromBottom <= bottomThresholdPx
    }

    val followScrollConnection = remember(listState, bottomThresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    userInteractedScroll = true
                    if (consumed.y > 0f) {
                        followBottom = false
                    } else if (consumed.y < 0f && isListAtBottom()) {
                        followBottom = true
                    }
                }
                return Offset.Zero
            }
        }
    }

    // Re-evaluate auto-follow after a user scroll/fling settles, without falsely pausing on content growth
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (!scrolling && userInteractedScroll) {
                    userInteractedScroll = false
                    val atBottom = isListAtBottom()
                    followBottom = atBottom
                    val total = listState.layoutInfo.totalItemsCount
                    if (atBottom && total > 0 && listState.canScrollForward) {
                        listState.scrollToItem(total - 1, Int.MAX_VALUE)
                    }
                }
            }
    }

    // Keep pinned to the bottom whenever content grows (new items, streaming text, expanding tool cards)
    LaunchedEffect(listState, isExpanded, hasActiveSession) {
        if (!isExpanded || !hasActiveSession) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVis = info.visibleItemsInfo.lastOrNull()
            val tailDist = lastVis?.let { (it.offset + it.size) - info.viewportEndOffset } ?: 0
            Triple(info.totalItemsCount, listState.canScrollForward, lastVis?.index to tailDist)
        }
            .distinctUntilChanged()
            .collect { (total, canScrollFwd, _) ->
                if (followBottom && !listState.isScrollInProgress && total > 0 && canScrollFwd) {
                    listState.scrollToItem(total - 1, Int.MAX_VALUE)
                }
            }
    }

    LaunchedEffect(keyboardFocused) {
        if (keyboardFocused) {
            delay(80L)
            runCatching { inputFocusRequester.requestFocus() }
            runCatching { keyboardController?.show() }
        } else {
            runCatching { keyboardController?.hide() }
        }
    }

    fun submitTypedText() {
        val clean = draftText.trim()
        if (clean.isEmpty() && snap.attachedImages.isEmpty() && snap.attachedFiles.isEmpty()) return
        draftText = ""
        showAttachMenu = false
        followBottom = true
        onSendText(clean)
        voiceStatusTip = if (snap.isRunning) AppI18n.tr("已插入引导", "Guidance sent") else AppI18n.tr("已发送", "Sent")
        onKeyboardFocusChange(false)
    }

    val lastMsg = snap.messages.lastOrNull()
    val curLastUserMsgId = snap.messages.lastOrNull { it is ChatMessage.UserMessage }?.id
    val lastKey = when (lastMsg) {
        is ChatMessage.AssistantMessage -> "${lastMsg.id}:${lastMsg.blocks.size}:${lastMsg.blocks.sumOf { it.hashCode() }}"
        is ChatMessage.UserMessage -> "${lastMsg.id}:${lastMsg.text.length}:${lastMsg.audioPreviews.size}"
        null -> "empty"
    }
    LaunchedEffect(snap.messages.size, lastKey, isExpanded, curLastUserMsgId) {
        val userSentNew = curLastUserMsgId != null && curLastUserMsgId != lastUserMsgId
        lastUserMsgId = curLastUserMsgId
        if (userSentNew) {
            followBottom = true
        }
        val total = listState.layoutInfo.totalItemsCount
        if (isExpanded && total > 0 && followBottom && !listState.isScrollInProgress) {
            listState.scrollToItem(total - 1, Int.MAX_VALUE)
        }
    }
    LaunchedEffect(voiceStatusTip) {
        if (voiceStatusTip.isNotBlank()) {
            delay(2600L)
            voiceStatusTip = ""
        }
    }
    LaunchedEffect(snap.overlayFeedback) {
        if (snap.overlayFeedback.isNotBlank()) {
            voiceStatusTip = snap.overlayFeedback
            LiveTaskStateHolder.setOverlayFeedback("")
        }
    }

    val isNonGemini = remember(snap.activeModelName) {
        val m = snap.activeModelName.lowercase()
        m.isNotBlank() && !m.contains("gemini") && (m.contains("claude") || m.contains("opus") || m.contains("sonnet"))
    }

    fun startVoice() {
        if (!AudioCaptureHelper.hasRecordPermission(serviceContext)) {
            onRequestMicPermission()
            return
        }
        val res = AudioCaptureHelper.startRecording(serviceContext) { autoAudio ->
            voiceStatusTip = AppI18n.tr("已达 60 秒上限，正在发送…", "Reached 60s limit, sending…")
            onSendAudio(autoAudio)
        }
        res.onSuccess {
            dragCancelVoice = false
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }.onFailure { e ->
            voiceStatusTip = e.message ?: AppI18n.tr("录音启动失败", "Failed to start recording")
        }
    }

    fun finishAndSendVoice() {
        val res = AudioCaptureHelper.stopAndBuildWav(serviceContext)
        res.onSuccess { audio ->
            voiceStatusTip = if (snap.isRunning) {
                AppI18n.tr(
                    "已发送语音 ${AudioCaptureHelper.formatDuration(audio.durationMs)}",
                    "Sent voice ${AudioCaptureHelper.formatDuration(audio.durationMs)}"
                )
            } else {
                AppI18n.tr("语音已发送", "Voice sent")
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSendAudio(audio)
        }.onFailure { e ->
            voiceStatusTip = e.message ?: AppI18n.tr("语音取消", "Voice cancelled")
        }
    }

    fun cancelVoice() {
        AudioCaptureHelper.cancelRecording()
        dragCancelVoice = false
        voiceStatusTip = AppI18n.tr("已取消录音", "Recording cancelled")
    }

    CompositionLocalProvider(LocalAppLanguage provides appLang) {
    AntigravityTheme(
        themeMode = themeMode,
        useDynamicColor = prefs.useDynamicColor,
        lightPalette = prefs.lightPalette,
        darkPalette = prefs.darkPalette
    ) {
        val c = agyColors()
        val isDark = when (themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }
        val morphDurationMs = 240
        val crispEase = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }
        val targetWidthDp = with(density) { cardVisualWidthPx.coerceAtLeast(1).toDp() }
        val animatedWidthDpRaw by animateDpAsState(
            targetValue = targetWidthDp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardWidth"
        )
        val animatedCenterOffsetPxRaw by animateFloatAsState(
            targetValue = cardCenterOffsetPx,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardCenterOffset"
        )
        val effectiveWidthDp = if (isResizing) targetWidthDp else animatedWidthDpRaw
        val effectiveCenterOffsetPx = if (isResizing) 0f else animatedCenterOffsetPxRaw
        val contentInnerWidthDp = with(density) {
            val basePx = if (isResizing) cardVisualWidthPx else expandedWidthPx.coerceAtLeast(cardVisualWidthPx)
            (basePx.coerceAtLeast(1).toDp() - 16.dp - 22.dp).coerceAtLeast(180.dp)
        }
        val animatedCornerDp by animateDpAsState(
            targetValue = if (isPill) 20.dp else 22.dp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardCorner"
        )
        val animatedTopPadDp by animateDpAsState(
            targetValue = if (isPill) 6.dp else 9.dp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardTopPad"
        )
        val animatedBottomPadDp by animateDpAsState(
            targetValue = if (isPill) 6.dp else 14.dp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardBottomPad"
        )
        val animatedStartPadDp by animateDpAsState(
            targetValue = if (isPill) 11.dp else 12.dp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardStartPad"
        )
        val animatedEndPadDp by animateDpAsState(
            targetValue = if (isPill) 11.dp else 10.dp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardEndPad"
        )
        val morphProgress by animateFloatAsState(
            targetValue = if (isPill) 0f else 1f,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayMorphProgress"
        )
        val revealContentAlpha = if (isExpanded) {
            ((morphProgress - 0.08f) / 0.58f).coerceIn(0f, 1f)
        } else {
            ((morphProgress - 0.30f) / 0.60f).coerceIn(0f, 1f)
        }
        val runningPulse = rememberInfiniteTransition(label = "overlaySparklePulse")
        val sparklePulseScale by runningPulse.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sparkleScale"
        )
        val sparklePulseAlpha by runningPulse.animateFloat(
            initialValue = 0.78f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sparkleAlpha"
        )

        val islandEnterEase = remember { CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f) }
        val islandFadeEase = remember { CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f) }
        val islandExitEase = remember { CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f) }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.fillMaxWidth(),
            enter = scaleIn(
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(0.5f, 0f),
                animationSpec = tween(durationMillis = 280, easing = islandEnterEase)
            ) + slideInVertically(
                initialOffsetY = { -with(density) { 12.dp.roundToPx() } },
                animationSpec = tween(durationMillis = 280, easing = islandEnterEase)
            ) + fadeIn(tween(durationMillis = 220, easing = islandFadeEase)),
            exit = scaleOut(
                targetScale = 0.92f,
                transformOrigin = TransformOrigin(0.5f, 0f),
                animationSpec = tween(durationMillis = 170, easing = islandExitEase)
            ) + slideOutVertically(
                targetOffsetY = { -with(density) { 10.dp.roundToPx() } },
                animationSpec = tween(durationMillis = 170, easing = islandExitEase)
            ) + fadeOut(tween(durationMillis = 150))
        ) {
            var activeResizeEdge by remember { mutableStateOf<OverlayResizeEdge?>(null) }
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
            Surface(
                shape = RoundedCornerShape(animatedCornerDp),
                color = c.surface.copy(alpha = if (isDark) 0.96f else 0.98f),
                shadowElevation = 8.dp,
                border = BorderStroke(
                    width = if (activeResizeEdge != null && !isPill) 1.2.dp else 0.8.dp,
                    color = if (activeResizeEdge != null && !isPill) c.accent.copy(alpha = 0.55f) else c.borderStrong
                ),
                modifier = Modifier
                    .then(
                        if (cardVisualWidthPx > 0) Modifier.width(effectiveWidthDp) else Modifier.fillMaxWidth()
                    )
                    .graphicsLayer {
                        translationX = effectiveCenterOffsetPx
                        alpha = if (isExpandingToFull) 0.99f else 1f
                    }
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .onGloballyPositioned { coords ->
                        onCardMeasured(coords.size.width, coords.size.height)
                    }
            ) {
                var holdCloseProgress by remember { mutableFloatStateOf(0f) }
                var suppressNextTap by remember { mutableStateOf(false) }
                val latestOnClose by rememberUpdatedState(onClose)
                val holdRingPath = remember { Path() }
                val holdRingSegment = remember { Path() }
                val holdRingMeasure = remember { PathMeasure() }
                LaunchedEffect(visible) {
                    if (!visible) {
                        suppressNextTap = false
                        holdCloseProgress = 0f
                    }
                }
                val holdRingColor = c.accent
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithContent {
                            drawContent()
                            val p = holdCloseProgress.coerceIn(0f, 1f)
                            if (p > 0.001f) {
                                val strokePx = 2.2.dp.toPx()
                                val inset = strokePx * 0.5f
                                val w = size.width
                                val h = size.height
                                val left = inset
                                val top = inset
                                val right = w - inset
                                val bottom = h - inset
                                val maxRad = ((minOf(right - left, bottom - top)) * 0.5f).coerceAtLeast(0f)
                                val rad = (animatedCornerDp.toPx() - inset).coerceIn(0f, maxRad)
                                if (right - left > 4f && bottom - top > 4f) {
                                    holdRingPath.reset()
                                    holdRingPath.moveTo(w * 0.5f, top)
                                    holdRingPath.lineTo(right - rad, top)
                                    if (rad > 0.5f) {
                                        holdRingPath.arcTo(
                                            rect = Rect(right - 2f * rad, top, right, top + 2f * rad),
                                            startAngleDegrees = -90f,
                                            sweepAngleDegrees = 90f,
                                            forceMoveTo = false
                                        )
                                    }
                                    holdRingPath.lineTo(right, bottom - rad)
                                    if (rad > 0.5f) {
                                        holdRingPath.arcTo(
                                            rect = Rect(right - 2f * rad, bottom - 2f * rad, right, bottom),
                                            startAngleDegrees = 0f,
                                            sweepAngleDegrees = 90f,
                                            forceMoveTo = false
                                        )
                                    }
                                    holdRingPath.lineTo(left + rad, bottom)
                                    if (rad > 0.5f) {
                                        holdRingPath.arcTo(
                                            rect = Rect(left, bottom - 2f * rad, left + 2f * rad, bottom),
                                            startAngleDegrees = 90f,
                                            sweepAngleDegrees = 90f,
                                            forceMoveTo = false
                                        )
                                    }
                                    holdRingPath.lineTo(left, top + rad)
                                    if (rad > 0.5f) {
                                        holdRingPath.arcTo(
                                            rect = Rect(left, top, left + 2f * rad, top + 2f * rad),
                                            startAngleDegrees = 180f,
                                            sweepAngleDegrees = 90f,
                                            forceMoveTo = false
                                        )
                                    }
                                    holdRingPath.close()

                                    holdRingMeasure.setPath(holdRingPath, forceClosed = true)
                                    val totalLen = holdRingMeasure.length
                                    holdRingSegment.reset()
                                    holdRingMeasure.getSegment(
                                        startDistance = 0f,
                                        stopDistance = (totalLen * p).coerceAtLeast(1f),
                                        destination = holdRingSegment,
                                        startWithMoveTo = true
                                    )
                                    drawPath(
                                        path = holdRingSegment,
                                        color = holdRingColor,
                                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                    )
                                }
                            }
                        }
                ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = animatedStartPadDp, end = animatedEndPadDp, bottom = animatedBottomPadDp)
                ) {
                    // Clean draggable header bar: instant single-tap toggles collapse/expand, double-tap opens full app, 1s hold closes
                    var headerRootOffset by remember { mutableStateOf(Offset.Zero) }
                    val latestOnHeaderTap by rememberUpdatedState(onHeaderTap)
                    val pillStatusText = when {
                        snap.isRunning -> snap.shortStatus.ifBlank { trUi("思考中", "Thinking") }
                        snap.shortStatus == "回答完毕" || snap.shortStatus == "Done" -> snap.shortStatus
                        else -> trUi("就绪", "Ready")
                    }
                    val pillStatusColor = when {
                        snap.isRunning -> c.accent
                        snap.shortStatus == "回答完毕" || snap.shortStatus == "Done" -> c.textPrimary
                        else -> c.textSecondary
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (isPill) 22.dp else 28.dp)
                            .onGloballyPositioned { coords ->
                                headerRootOffset = coords.positionInRoot()
                            }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragEnd = { onDragEnd() },
                                    onDragCancel = { onDragEnd() },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        onDragBy(dragAmount.x, dragAmount.y)
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                val slop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    suppressNextTap = false
                                    val startPos = down.position
                                    var cancelled = false
                                    var completed = false
                                    val holdJob = scope.launch {
                                        delay(140L)
                                        suppressNextTap = true
                                        val holdDurationMs = 610L
                                        val startTime = System.currentTimeMillis()
                                        while (true) {
                                            val elapsed = System.currentTimeMillis() - startTime
                                            val p = (elapsed.toFloat() / holdDurationMs).coerceIn(0f, 1f)
                                            holdCloseProgress = p
                                            if (p >= 1f) {
                                                completed = true
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                latestOnClose()
                                                break
                                            }
                                            delay(16L)
                                        }
                                    }
                                    try {
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val change = ev.changes.firstOrNull { it.id == down.id }
                                            if (change == null || !change.pressed) break
                                            val dx = change.position.x - startPos.x
                                            val dy = change.position.y - startPos.y
                                            if (dx * dx + dy * dy > slop * slop) {
                                                cancelled = true
                                                break
                                            }
                                            if (completed) break
                                        }
                                    } finally {
                                        holdJob.cancel()
                                        if (!completed || cancelled) {
                                            holdCloseProgress = 0f
                                        }
                                    }
                                }
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { tapOffset ->
                                        if (suppressNextTap) {
                                            suppressNextTap = false
                                            return@detectTapGestures
                                        }
                                        latestOnHeaderTap(
                                            headerRootOffset.x + tapOffset.x,
                                            headerRootOffset.y + tapOffset.y
                                        )
                                    },
                                    onLongPress = {
                                        suppressNextTap = true
                                    }
                                )
                            }
                            .padding(top = animatedTopPadDp)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = if (isPill) 0.dp else 2.dp)
                                .graphicsLayer {
                                    if (snap.isRunning) {
                                        scaleX = sparklePulseScale
                                        scaleY = sparklePulseScale
                                        alpha = sparklePulseAlpha
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            GeminiSparkleIcon(size = if (isPill) 14.5.dp else 16.dp)
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isPill,
                            enter = fadeIn(tween(140)),
                            exit = fadeOut(tween(90)),
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            Text(
                                text = pillStatusText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = pillStatusColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 22.dp)
                            )
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isExpanded && hasActiveSession,
                            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.78f, animationSpec = tween(160)),
                            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.78f, animationSpec = tween(120)),
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            OverlayIconBtn(
                                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                desc = trUi("退出会话", "Exit session"),
                                tint = c.textSecondary,
                                onClick = onExitSession
                            )
                        }
                    }

                    // Single unified reveal for body + lower deck.
                    // Measuring with screen-height maxHeight breaks ViewRootImpl's WRAP_CONTENT pass-2
                    // AT_MOST(prevMeasH) feedback loop so sibling rows never get squished or snap at the end.
                    if (isExpanded || morphProgress > 0.001f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clipToBounds()
                                .layout { measurable, constraints ->
                                    val safeMaxH = maxOf(constraints.maxHeight, maxRevealHeightPx)
                                    val placeable = measurable.measure(
                                        constraints.copy(minHeight = 0, maxHeight = safeMaxH)
                                    )
                                    val targetH = placeable.height
                                    val shownH = if (isExpanded && morphProgress >= 0.999f) {
                                        targetH
                                    } else {
                                        (targetH * morphProgress).roundToInt().coerceIn(0, targetH)
                                    }
                                    layout(placeable.width, shownH) {
                                        placeable.placeRelative(0, 0)
                                    }
                                },
                            contentAlignment = Alignment.TopCenter
                        ) {
                        Column(
                            modifier = Modifier
                                .requiredWidth(contentInnerWidthDp)
                                .graphicsLayer { alpha = revealContentAlpha }
                        ) {
                            Spacer(Modifier.height(6.dp))
                            val sessionPickerListState = rememberLazyListState()
                            val bodyPageState = when {
                                snap.messages.isNotEmpty() -> 2
                                snap.isLoadingSession -> 1
                                else -> 0
                            }
                            var lastStableBodyHeightPx by remember { mutableIntStateOf(0) }
                            val lockedLoadingHeightDp = if (lastStableBodyHeightPx > 0) {
                                with(density) { lastStableBodyHeightPx.toDp() }.coerceIn(84.dp, chatMaxHeightDp.dp)
                            } else {
                                chatMaxHeightDp.dp
                            }
                            AnimatedContent(
                                targetState = bodyPageState,
                                transitionSpec = {
                                    val forward = targetState > initialState
                                    val enter = slideInHorizontally(
                                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 380f),
                                        initialOffsetX = { fullW -> if (forward) fullW / 3 else -fullW / 3 }
                                    ) + fadeIn(tween(200, easing = AgyMotion.StrongEaseOut))
                                    val exit = slideOutHorizontally(
                                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 430f),
                                        targetOffsetX = { fullW -> if (forward) -fullW / 4 else fullW / 4 }
                                    ) + fadeOut(tween(150, easing = AgyMotion.StrongEaseOut))
                                    enter togetherWith exit using SizeTransform(
                                        clip = true,
                                        sizeAnimationSpec = { _, _ ->
                                            spring(dampingRatio = 0.84f, stiffness = 400f)
                                        }
                                    )
                                },
                                label = "overlay_session_transition",
                                modifier = Modifier.fillMaxWidth()
                            ) { pageState ->
                                when (pageState) {
                                    2 -> {
                                        val topFadeAlpha by animateFloatAsState(
                                            targetValue = if (listState.canScrollBackward) 1f else 0f,
                                            animationSpec = tween(160, easing = AgyMotion.StrongEaseOut),
                                            label = "chat_top_fade"
                                        )
                                        val bottomFadeAlpha by animateFloatAsState(
                                            targetValue = if (listState.canScrollForward) 1f else 0f,
                                            animationSpec = tween(160, easing = AgyMotion.StrongEaseOut),
                                            label = "chat_bottom_fade"
                                        )
                                        LazyColumn(
                                            state = listState,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            contentPadding = PaddingValues(top = 6.dp, bottom = 8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 84.dp, max = chatMaxHeightDp.dp)
                                                .onGloballyPositioned { coords ->
                                                    if (coords.size.height > 0 && pageState == bodyPageState) {
                                                        lastStableBodyHeightPx = coords.size.height
                                                    }
                                                }
                                                .nestedScroll(followScrollConnection)
                                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                                .drawWithContent {
                                                    drawContent()
                                                    val h = size.height.coerceAtLeast(1f)
                                                    val topFrac = (20.dp.toPx() / h).coerceIn(0f, 0.3f)
                                                    val botFrac = (24.dp.toPx() / h).coerceIn(0f, 0.3f)
                                                    val edgeTop = Color.Black.copy(alpha = 1f - 0.88f * topFadeAlpha)
                                                    val edgeBot = Color.Black.copy(alpha = 1f - 0.90f * bottomFadeAlpha)
                                                    drawRect(
                                                        brush = Brush.verticalGradient(
                                                            0f to edgeTop,
                                                            topFrac to Color.Black,
                                                            (1f - botFrac) to Color.Black,
                                                            1f to edgeBot
                                                        ),
                                                        blendMode = BlendMode.DstIn
                                                    )
                                                }
                                                .pointerInput(Unit) {
                                                    // Keep touch sequence attached inside the card body even on sparse gaps
                                                }
                                        ) {
                                            items(snap.messages, key = { it.id }) { msg ->
                                                when (msg) {
                                                    is ChatMessage.UserMessage -> UserMessageBubble(msg = msg)
                                                    is ChatMessage.AssistantMessage -> AssistantMessageCard(
                                                        msg = msg,
                                                        canRetry = false,
                                                        onRetry = {},
                                                        defaultExpandTimeline = true,
                                                        showActionRow = false
                                                    )
                                                }
                                            }
                                            item(key = "__floating_bottom_anchor__") {
                                                Spacer(Modifier.height(1.dp))
                                            }
                                        }
                                    }
                                    1 -> {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(lockedLoadingHeightDp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                color = c.accent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = trUi("正在加载会话…", "Loading session…"),
                                                fontSize = 12.sp,
                                                color = c.textMuted
                                            )
                                        }
                                    }
                                    else -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 84.dp, max = chatMaxHeightDp.dp)
                                                .onGloballyPositioned { coords ->
                                                    if (coords.size.height > 0 && pageState == bodyPageState) {
                                                        lastStableBodyHeightPx = coords.size.height
                                                    }
                                                }
                                        ) {
                                            // Session picker dropdown when no session is open
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = trUi("选择会话", "Select session"),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = c.textMuted
                                                )
                                                if (snap.sessions.isNotEmpty()) {
                                                    Text(
                                                        text = "${snap.sessions.size}",
                                                        fontSize = 10.5.sp,
                                                        color = c.textMuted
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            if (snap.sessions.isEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 18.dp, horizontal = 8.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = trUi(
                                                            "暂无历史会话，直接在下方说话或打字开始",
                                                            "No recent sessions yet — talk or type below to start"
                                                        ),
                                                        fontSize = 11.5.sp,
                                                        color = c.textMuted
                                                    )
                                                }
                                            } else {
                                                val pickerTopFade by animateFloatAsState(
                                                    targetValue = if (sessionPickerListState.canScrollBackward) 1f else 0f,
                                                    animationSpec = tween(160, easing = AgyMotion.StrongEaseOut),
                                                    label = "picker_top_fade"
                                                )
                                                val pickerBotFade by animateFloatAsState(
                                                    targetValue = if (sessionPickerListState.canScrollForward) 1f else 0f,
                                                    animationSpec = tween(160, easing = AgyMotion.StrongEaseOut),
                                                    label = "picker_bottom_fade"
                                                )
                                                LazyColumn(
                                                    state = sessionPickerListState,
                                                    verticalArrangement = Arrangement.spacedBy(0.dp),
                                                    contentPadding = PaddingValues(top = 2.dp, bottom = 4.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .weight(1f, fill = false)
                                                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                                        .drawWithContent {
                                                            drawContent()
                                                            val h = size.height.coerceAtLeast(1f)
                                                            val topFrac = (18.dp.toPx() / h).coerceIn(0f, 0.3f)
                                                            val botFrac = (22.dp.toPx() / h).coerceIn(0f, 0.3f)
                                                            val edgeTop = Color.Black.copy(alpha = 1f - 0.88f * pickerTopFade)
                                                            val edgeBot = Color.Black.copy(alpha = 1f - 0.90f * pickerBotFade)
                                                            drawRect(
                                                                brush = Brush.verticalGradient(
                                                                    0f to edgeTop,
                                                                    topFrac to Color.Black,
                                                                    (1f - botFrac) to Color.Black,
                                                                    1f to edgeBot
                                                                ),
                                                                blendMode = BlendMode.DstIn
                                                            )
                                                        }
                                                ) {
                                                    items(snap.sessions, key = { it.sessionId }) { session ->
                                                        val dirName = session.cwd.trimEnd('/').substringAfterLast('/')
                                                        val meta = listOfNotNull(
                                                            dirName.takeIf { it.isNotBlank() },
                                                            session.updatedAt?.take(16)?.replace('T', ' ')?.takeIf { it.isNotBlank() }
                                                        ).joinToString(" · ")
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(
                                                                    if (session.sessionId == snap.currentSessionId) {
                                                                        c.surfaceElevated
                                                                    } else {
                                                                        Color.Transparent
                                                                    }
                                                                )
                                                                .border(
                                                                    0.6.dp,
                                                                    if (session.sessionId == snap.currentSessionId) c.border else Color.Transparent,
                                                                    RoundedCornerShape(10.dp)
                                                                )
                                                                .appleSpringPress(pressedScale = 0.97f) {
                                                                    onSelectSession(session)
                                                                }
                                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            if (session.isPinned) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.PushPin,
                                                                    contentDescription = null,
                                                                    tint = c.accent,
                                                                    modifier = Modifier.size(13.dp)
                                                                )
                                                            } else {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.ChatBubbleOutline,
                                                                    contentDescription = null,
                                                                    tint = c.textMuted,
                                                                    modifier = Modifier.size(13.dp)
                                                                )
                                                            }
                                                            Column(
                                                                modifier = Modifier.weight(1f),
                                                                verticalArrangement = Arrangement.spacedBy(1.dp)
                                                            ) {
                                                                Text(
                                                                    text = session.title.ifBlank { trUi("未命名会话", "Untitled session") },
                                                                    fontSize = 13.sp,
                                                                    lineHeight = 16.sp,
                                                                    fontWeight = FontWeight.Medium,
                                                                    color = c.textPrimary,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                                if (meta.isNotBlank()) {
                                                                    Text(
                                                                        text = meta,
                                                                        fontSize = 10.5.sp,
                                                                        lineHeight = 13.sp,
                                                                        color = c.textMuted,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                    // Lower deck (tip, attachments, attach menu, bottom action bar) shares the unified reveal above.
                    // Optional subtle tip (permission / non-Gemini warning / send feedback)
                    val shownTip = when {
                        isRecording && dragCancelVoice -> trUi("松开取消录音", "Release to cancel")
                        isRecording -> trUi(
                            "正在录音 ${AudioCaptureHelper.formatDuration(elapsedMs)} · ${
                                if (snap.voiceTriggerMode == VoiceTriggerMode.HOLD_TO_TALK) "松开发送，上滑取消" else "再点发送"
                            }",
                            "Recording ${AudioCaptureHelper.formatDuration(elapsedMs)} · ${
                                if (snap.voiceTriggerMode == VoiceTriggerMode.HOLD_TO_TALK) "Release to send, slide up to cancel" else "Tap again to send"
                            }"
                        )
                        voiceStatusTip.isNotBlank() -> voiceStatusTip
                        isNonGemini -> trUi(
                            "当前模型可能不支持原生语音，建议切回 Gemini",
                            "Current model may not support native voice; consider switching to Gemini"
                        )
                        else -> ""
                    }
                    if (shownTip.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = shownTip,
                            fontSize = 10.5.sp,
                            color = when {
                                isRecording && dragCancelVoice -> c.red
                                isRecording -> c.accent
                                isNonGemini -> c.amber
                                else -> c.textMuted
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }

                    // Attached media thumbnails (synced with MainViewModel)
                    if (snap.attachedImages.isNotEmpty() || snap.attachedFiles.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(snap.attachedImages) { idx, img ->
                                Box(modifier = Modifier.size(46.dp)) {
                                    val bmp = remember(img.previewBytes) {
                                        BitmapFactory.decodeByteArray(img.previewBytes, 0, img.previewBytes.size)?.asImageBitmap()
                                    }
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp))
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(2.dp)
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .clickable { AgyEngineService.onRemoveAttachedImageRequested?.invoke(idx) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                                    }
                                }
                            }
                            itemsIndexed(snap.attachedFiles) { idx, f ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.surfaceElevated)
                                        .border(0.6.dp, c.border, RoundedCornerShape(999.dp))
                                        .clickable { AgyEngineService.onRemoveAttachedFileRequested?.invoke(idx) }
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (f.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = c.textSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = f.name,
                                        fontSize = 11.sp,
                                        color = c.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 120.dp)
                                    )
                                    Icon(Icons.Rounded.Close, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                    }

                    // Expandable attach options (image / video / file)
                    AnimatedVisibility(
                        visible = showAttachMenu,
                        enter = expandVertically(
                            expandFrom = Alignment.Top,
                            animationSpec = spring(
                                dampingRatio = 0.84f,
                                stiffness = 380f,
                                visibilityThreshold = androidx.compose.ui.unit.IntSize(2, 2)
                            )
                        ) + fadeIn(tween(140, easing = AgyMotion.StrongEaseOut)),
                        exit = shrinkVertically(
                            shrinkTowards = Alignment.Top,
                            animationSpec = tween(190, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
                        ) + fadeOut(tween(100, easing = AgyMotion.StrongEaseOut))
                    ) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 2.dp)
                            ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.surfaceElevated)
                                    .border(0.7.dp, c.border, RoundedCornerShape(12.dp))
                                    .appleSpringPress(pressedScale = 0.94f) {
                                        showAttachMenu = false
                                        onPickMedia("image")
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Image, contentDescription = trUi("图片", "Image"), tint = c.textPrimary, modifier = Modifier.size(16.dp))
                                Text(trUi("图片", "Image"), fontSize = 12.5.sp, color = c.textPrimary)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.surfaceElevated)
                                    .border(0.7.dp, c.border, RoundedCornerShape(12.dp))
                                    .appleSpringPress(pressedScale = 0.94f) {
                                        showAttachMenu = false
                                        onPickMedia("video")
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Videocam, contentDescription = trUi("视频", "Video"), tint = c.textPrimary, modifier = Modifier.size(16.dp))
                                Text(trUi("视频", "Video"), fontSize = 12.5.sp, color = c.textPrimary)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.surfaceElevated)
                                    .border(0.7.dp, c.border, RoundedCornerShape(12.dp))
                                    .appleSpringPress(pressedScale = 0.94f) {
                                        showAttachMenu = false
                                        onPickMedia("file")
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.AttachFile, contentDescription = trUi("文件", "File"), tint = c.textPrimary, modifier = Modifier.size(16.dp))
                                Text(trUi("文件", "File"), fontSize = 12.5.sp, color = c.textPrimary)
                            }
                        }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    // Action bar: keep '+' and Stop stationary; only animate the middle voice <-> keyboard transition
                    val plusRotation by animateFloatAsState(
                        targetValue = if (showAttachMenu) 45f else 0f,
                        animationSpec = AgyMotion.AppleChevronSpring,
                        label = "overlayAttachPlusRot"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (keyboardMode || !isRecording) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (showAttachMenu) c.accentContainer else c.surfaceElevated)
                                    .border(0.8.dp, if (showAttachMenu) c.accent.copy(alpha = 0.5f) else c.border, RoundedCornerShape(999.dp))
                                    .appleSpringPress(pressedScale = 0.88f) { showAttachMenu = !showAttachMenu },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = trUi("添加图片、视频或文件", "Add image, video, or file"),
                                    tint = if (showAttachMenu) c.onAccentContainer else c.textSecondary,
                                    modifier = Modifier
                                        .size(19.dp)
                                        .graphicsLayer { rotationZ = plusRotation }
                                )
                            }
                        }

                        AnimatedContent(
                            targetState = keyboardMode,
                            modifier = Modifier.weight(1f),
                            transitionSpec = {
                                val dir = if (targetState) 1 else -1
                                (slideInHorizontally(
                                    animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
                                    initialOffsetX = { (it * 0.18f * dir).roundToInt() }
                                ) + scaleIn(
                                    initialScale = 0.94f,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)
                                ) + fadeIn(tween(150))) togetherWith
                                    (slideOutHorizontally(
                                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 480f),
                                        targetOffsetX = { (-it * 0.14f * dir).roundToInt() }
                                    ) + scaleOut(
                                        targetScale = 0.94f,
                                        animationSpec = tween(120)
                                    ) + fadeOut(tween(110))) using SizeTransform(clip = true)
                            },
                            label = "overlayInputModeTransition"
                        ) { inKeyboard ->
                            if (inKeyboard) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(c.surfaceElevated)
                                            .border(0.8.dp, c.border, RoundedCornerShape(999.dp))
                                            .clickable { onKeyboardModeChange(false) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.Mic,
                                            contentDescription = trUi("切回语音", "Switch to voice"),
                                            tint = c.textSecondary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 38.dp, max = 96.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(c.surfaceElevated)
                                            .border(
                                                0.9.dp,
                                                if (keyboardFocused) c.accent.copy(alpha = 0.55f) else c.border,
                                                RoundedCornerShape(20.dp)
                                            )
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            var draftFieldValue by remember {
                                                mutableStateOf(TextFieldValue(draftText, TextRange(draftText.length)))
                                            }
                                            LaunchedEffect(draftText) {
                                                if (draftFieldValue.text != draftText) {
                                                    draftFieldValue = TextFieldValue(draftText, TextRange(draftText.length))
                                                }
                                            }
                                            AnimatedCaretTextField(
                                                value = draftFieldValue,
                                                onValueChange = {
                                                    draftFieldValue = it
                                                    if (draftText != it.text) {
                                                        draftText = it.text
                                                    }
                                                },
                                                textStyle = TextStyle(
                                                    color = c.textPrimary,
                                                    fontSize = 13.5.sp
                                                ),
                                                cursorColor = c.accent,
                                                maxLines = 3,
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                                keyboardActions = KeyboardActions(onSend = { submitTypedText() }),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(inputFocusRequester),
                                                placeholder = {
                                                    Text(
                                                        text = when {
                                                            !keyboardFocused -> trUi("点击输入（会打断焦点）", "Tap to type (steals focus)")
                                                            snap.isRunning -> trUi("输入引导指令…", "Type guidance…")
                                                            else -> trUi("输入消息…", "Type a message…")
                                                        },
                                                        fontSize = 12.5.sp,
                                                        color = c.textMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            )
                                            if (!keyboardFocused) {
                                                Box(
                                                    modifier = Modifier
                                                        .matchParentSize()
                                                        .clickable(
                                                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                                            indication = null
                                                        ) { onKeyboardFocusChange(true) }
                                                )
                                            }
                                        }
                                    }
                                    val canSend = draftText.isNotBlank() ||
                                        snap.attachedImages.isNotEmpty() ||
                                        snap.attachedFiles.isNotEmpty()
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(if (canSend) c.accent else c.surfaceSubtle)
                                            .clickable(enabled = canSend) { submitTypedText() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowUpward,
                                            contentDescription = trUi("发送", "Send"),
                                            tint = if (canSend) c.onAccent else c.textMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val pulseScale by animateFloatAsState(
                                        targetValue = if (isRecording) 1f + amplitude * 0.08f else 1f,
                                        animationSpec = tween(90),
                                        label = "voicePulse"
                                    )
                                    val voiceBg = when {
                                        isRecording && dragCancelVoice -> c.redBg
                                        isRecording -> c.accentContainer
                                        else -> c.surfaceElevated
                                    }
                                    val voiceTint = when {
                                        isRecording && dragCancelVoice -> c.red
                                        isRecording -> c.onAccentContainer
                                        else -> c.textPrimary
                                    }
                                    val voiceBorder = when {
                                        isRecording && dragCancelVoice -> c.red.copy(alpha = 0.6f)
                                        isRecording -> c.accent
                                        else -> c.border
                                    }

                                    if (snap.voiceTriggerMode == VoiceTriggerMode.HOLD_TO_TALK) {
                                        val cancelThresholdPx = with(density) { 48.dp.toPx() }
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp)
                                                .graphicsLayer {
                                                    scaleX = pulseScale
                                                    scaleY = pulseScale
                                                }
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(voiceBg)
                                                .border(0.9.dp, voiceBorder, RoundedCornerShape(999.dp))
                                                .pointerInput(Unit) {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        val startY = down.position.y
                                                        dragCancelVoice = false
                                                        startVoice()
                                                        var cancelled = false
                                                        while (true) {
                                                            val ev = awaitPointerEvent()
                                                            val change = ev.changes.firstOrNull { it.id == down.id } ?: break
                                                            if (!change.pressed) break
                                                            val deltaY = startY - change.position.y
                                                            val nowCancel = deltaY >= cancelThresholdPx
                                                            if (nowCancel != dragCancelVoice) {
                                                                dragCancelVoice = nowCancel
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                            cancelled = nowCancel
                                                        }
                                                        if (AudioCaptureHelper.isRecording.value) {
                                                            if (cancelled) cancelVoice() else finishAndSendVoice()
                                                        }
                                                    }
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isRecording && dragCancelVoice) Icons.Rounded.Close else Icons.Rounded.Mic,
                                                contentDescription = trUi("按住说话", "Hold to talk"),
                                                tint = voiceTint,
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = when {
                                                    isRecording && dragCancelVoice -> trUi("松开取消", "Release to cancel")
                                                    isRecording -> trUi("正在听 · ${AudioCaptureHelper.formatDuration(elapsedMs)}", "Listening · ${AudioCaptureHelper.formatDuration(elapsedMs)}")
                                                    else -> trUi("按住说话", "Hold to talk")
                                                },
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = voiceTint,
                                                maxLines = 1
                                            )
                                        }
                                    } else {
                                        // TAP_TO_TOGGLE
                                        if (isRecording) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(c.redBg)
                                                    .clickable { cancelVoice() },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.Close, contentDescription = trUi("取消录音", "Cancel recording"), tint = c.red, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp)
                                                .graphicsLayer {
                                                    scaleX = pulseScale
                                                    scaleY = pulseScale
                                                }
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(voiceBg)
                                                .border(0.9.dp, voiceBorder, RoundedCornerShape(999.dp))
                                                .clickable {
                                                    if (isRecording) finishAndSendVoice() else startVoice()
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isRecording) Icons.Rounded.ArrowUpward else Icons.Rounded.Mic,
                                                contentDescription = if (isRecording) trUi("结束并发送", "Stop and send") else trUi("点击说话", "Tap to talk"),
                                                tint = voiceTint,
                                                modifier = Modifier.size(17.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (isRecording) {
                                                    trUi("发送语音 · ${AudioCaptureHelper.formatDuration(elapsedMs)}", "Send voice · ${AudioCaptureHelper.formatDuration(elapsedMs)}")
                                                } else {
                                                    trUi("点击说话", "Tap to talk")
                                                },
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = voiceTint,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    if (!isRecording) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(c.surfaceElevated)
                                                .border(0.8.dp, c.border, RoundedCornerShape(999.dp))
                                                .clickable { onKeyboardModeChange(true) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.Keyboard, contentDescription = trUi("切到键盘输入", "Switch to keyboard"), tint = c.textSecondary, modifier = Modifier.size(17.dp))
                                        }
                                    }
                                }
                            }
                        }

                        if (snap.isRunning) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(c.redBg)
                                    .clickable { onStopTask() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = trUi("停止", "Stop"), tint = c.red, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                        }
                        }
                    }
                }

                // Subtle edge & corner resize handles (fade grabber smoothly during collapse)
                val grabberAlpha by animateFloatAsState(
                    targetValue = if (isPill) 0f else 1f,
                    animationSpec = tween(160, easing = AgyMotion.StrongEaseOut),
                    label = "overlayGrabberAlpha"
                )
                if (!isPill || grabberAlpha > 0.01f) {
                    val handleColor by androidx.compose.animation.animateColorAsState(
                        targetValue = if (activeResizeEdge != null) c.accent.copy(alpha = 0.78f) else c.textMuted.copy(alpha = 0.28f),
                        animationSpec = tween(140),
                        label = "overlayResizeHandleColor"
                    )
                    Box(modifier = Modifier.matchParentSize()) {
                        if (!isPill) {
                            @Composable
                            fun ResizeHandle(
                                edge: OverlayResizeEdge,
                                modifier: Modifier,
                                content: @Composable BoxScope.() -> Unit = {}
                            ) {
                                var rootOffset by remember { mutableStateOf(Offset.Zero) }
                                Box(
                                    modifier = modifier
                                        .onGloballyPositioned { coords -> rootOffset = coords.positionInRoot() }
                                        .pointerInput(edge) {
                                            detectDragGestures(
                                                onDragStart = { offset ->
                                                    activeResizeEdge = edge
                                                    onResizeStart(edge, rootOffset.x + offset.x, rootOffset.y + offset.y)
                                                },
                                                onDragEnd = {
                                                    activeResizeEdge = null
                                                    onResizeEnd()
                                                },
                                                onDragCancel = {
                                                    activeResizeEdge = null
                                                    onResizeEnd()
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    onResizeMove(edge, rootOffset.x + change.position.x, rootOffset.y + change.position.y)
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                    content = content
                                )
                            }
                            // Bottom edge grabber (interactive)
                            ResizeHandle(
                                edge = OverlayResizeEdge.BOTTOM,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 28.dp)
                                    .height(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .graphicsLayer { alpha = grabberAlpha }
                                        .width(38.dp)
                                        .height(3.5.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(handleColor)
                                )
                            }
                            // Left edge resize strip
                            ResizeHandle(
                                edge = OverlayResizeEdge.LEFT,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(12.dp)
                                    .fillMaxHeight()
                                    .padding(top = 42.dp, bottom = 22.dp)
                            )
                            // Right edge resize strip
                            ResizeHandle(
                                edge = OverlayResizeEdge.RIGHT,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(12.dp)
                                    .fillMaxHeight()
                                    .padding(top = 42.dp, bottom = 22.dp)
                            )
                            // Bottom-left diagonal corner
                            ResizeHandle(
                                edge = OverlayResizeEdge.BOTTOM_LEFT,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .size(24.dp)
                            )
                            // Bottom-right diagonal corner
                            ResizeHandle(
                                edge = OverlayResizeEdge.BOTTOM_RIGHT,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(24.dp)
                            )
                        } else {
                            // Fading-out grabber pill without touch interception while collapsing
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 5.dp)
                                    .graphicsLayer { alpha = grabberAlpha }
                                    .width(38.dp)
                                    .height(3.5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(handleColor)
                            )
                        }
                    }
                }
                }
            }
            }
        }
    }
    }
}

@Composable
private fun OverlayIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tint: Color,
    rotationDeg: Float = 0f,
    buttonSize: androidx.compose.ui.unit.Dp = 28.dp,
    iconSize: androidx.compose.ui.unit.Dp = 16.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(buttonSize)
            .clip(CircleShape)
            .appleSpringPress(pressedScale = 0.82f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = tint,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer { rotationZ = rotationDeg }
        )
    }
}
