package com.antigravity.mobile.core

import android.accessibilityservice.AccessibilityService
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect as AndroidRect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface as AndroidSurface
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import com.antigravity.mobile.ui.components.ComposerQuoteStrip
import com.antigravity.mobile.ui.components.ElicitationComposerCard
import com.antigravity.mobile.ui.components.GeminiSparkleIcon
import com.antigravity.mobile.ui.components.HyperSoftGlassSurface
import com.antigravity.mobile.ui.components.LocalSelectionToolbarHost
import com.antigravity.mobile.ui.components.PlanApprovalCard
import com.antigravity.mobile.ui.components.PlanModeBanner
import com.antigravity.mobile.ui.components.SelectionToolbarOverlayLayer
import com.antigravity.mobile.ui.components.SelectionToolbarOverlayState
import com.antigravity.mobile.ui.components.SessionStatusIndicator
import com.antigravity.mobile.ui.components.SoftGlassBackdropState
import com.antigravity.mobile.ui.components.SshConfirmCardContent
import com.antigravity.mobile.ui.components.UiForegroundGuard
import com.antigravity.mobile.ui.components.UserMessageBubble
import com.antigravity.mobile.ui.components.appleSpringPress
import com.antigravity.mobile.ui.components.extractActiveSlashToken
import com.antigravity.mobile.ui.components.rememberSoftGlassBackdropState
import com.antigravity.mobile.ui.components.softGlassBackdropSource
import com.antigravity.mobile.ui.components.softGlassBackdropSourceWithMask
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.AntigravityTheme
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * True zero-focus floating overlay card hosted inside AgyAccessibilityService via TYPE_ACCESSIBILITY_OVERLAY.
 * Locked to FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL so the underlying app stays RESUMED with window focus intact
 * during viewing, dragging, quick actions, and native voice recording (no soft keyboard).
 */
class FloatingOverlayManager(private val service: AccessibilityService) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefs = AppPrefs(service)
    private val sshConfirmWatcherScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var autoShownForSshConfirm = false

    init {
        // When a high-risk SSH confirmation arrives while MainActivity is backgrounded,
        // automatically surface (or expand) the floating overlay so the prompt is never stranded invisible.
        sshConfirmWatcherScope.launch {
            combine(
                SshConfirmBridge.pendingRequest,
                UiForegroundGuard.isMainScreenForeground
            ) { req, mainFg -> req to mainFg }
                .distinctUntilChanged()
                .collect { (req, mainFg) ->
                    if (req != null && !mainFg) {
                        if (!isShowing || isDismissing) {
                            autoShownForSshConfirm = true
                            show(startCollapsed = false)
                        } else if (overlayState.value == OverlayDisplayState.COLLAPSED_PILL) {
                            transitionOverlayState(OverlayDisplayState.EXPANDED)
                        }
                    } else if (req == null && autoShownForSshConfirm) {
                        autoShownForSshConfirm = false
                        if (isShowing && !isDismissing && !prefs.alwaysShowFloatingCapsule) {
                            hideAnimated()
                        }
                    }
                }
        }
    }

    private var rootView: FrameLayout? = null
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var owner: OverlayLifecycleOwner? = null
    private var activeDialog: Dialog? = null
    private var activeBlurBgDrawable: GradientDrawable? = null
    private var lastRequestedBlurPx: Int = 0
    private var lastAppliedBlurPx: Int = 0
    private val crossWindowBlurSupportedState = mutableStateOf(
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { wm.isCrossWindowBlurEnabled }.getOrDefault(false)
    )
    private class WindowSwapState(
        displayState: OverlayDisplayState,
        expandUpward: Boolean,
        fillWindowHeight: Boolean,
        cardVisualWidthPx: Int,
        cardCenterOffsetPx: Float
    ) {
        var displayState by mutableStateOf(displayState)
        var expandUpward by mutableStateOf(expandUpward)
        var fillWindowHeight by mutableStateOf(fillWindowHeight)
        var cardVisualWidthPx by mutableIntStateOf(cardVisualWidthPx)
        var cardCenterOffsetPx by mutableFloatStateOf(cardCenterOffsetPx)
    }

    private class MirrorState<T>(initial: T, private val onSet: (T) -> Unit) {
        var value: T = initial
            set(v) {
                field = v
                onSet(v)
            }
    }

    private class MirrorIntState(initial: Int, private val onSet: (Int) -> Unit) {
        var intValue: Int = initial
            set(v) {
                field = v
                onSet(v)
            }
    }

    private class MirrorFloatState(initial: Float, private val onSet: (Float) -> Unit) {
        var floatValue: Float = initial
            set(v) {
                field = v
                onSet(v)
            }
    }

    private var activeSwapState: WindowSwapState? = null
    private var visibleState = mutableStateOf(false)
    private var keyboardModeState = mutableStateOf(false)
    private var keyboardFocusState = mutableStateOf(false)
    private var expandingToFullState = mutableStateOf(false)
    private var chatMaxHeightDpState = mutableFloatStateOf(260f)
    private var overlayState = MirrorState(OverlayDisplayState.EXPANDED) { activeSwapState?.displayState = it }
    private var cardVisualWidthPxState = MirrorIntState(0) { activeSwapState?.cardVisualWidthPx = it }
    private var expandedWidthPxState = mutableIntStateOf(0)
    private var expandedCornerDpState = mutableFloatStateOf(34f)
    private var cardCenterOffsetPxState = MirrorFloatState(0f) { activeSwapState?.cardCenterOffsetPx = it }
    private var screenHeightPxState = mutableIntStateOf(2400)
    private var expandUpwardState = MirrorState(false) { activeSwapState?.expandUpward = it }
    private var fillWindowHeightState = MirrorState(false) { activeSwapState?.fillWindowHeight = it }
    private var resizeLockedHeight = false
    private var draftTextState = mutableStateOf("")
    private val showAttachMenuState = mutableStateOf(false)
    private val actionSheetSessionState = mutableStateOf<SessionSummary?>(null)
    private val renameTargetSessionState = mutableStateOf<SessionSummary?>(null)
    private val deleteTargetSessionState = mutableStateOf<SessionSummary?>(null)
    private var lastPopupDismissOutsideUptimeMs: Long = 0L
    private var isResizingState = mutableStateOf(false)
    private var isShowing = false
    private var isDismissing = false
    private var isDragging = false
    private var isMorphing = false
    private var pendingCollapseShrinkAfterDrag = false
    private var passthroughDepth = 0
    private var passthroughRestoreRunnable: Runnable? = null
    private val lastExpandedHeightByMode = mutableMapOf<Boolean, Int>()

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
    private var targetWindowGravity = Gravity.TOP or Gravity.START
    private var targetWindowBottomMarginPx = 0
    private var targetWindowWidthPx = 0
    private var expandedWindowWidthPx = 0

    // Raw touch tracking for zero-drift corner/edge resize & center-axis magnetic drag snap
    private var lastTouchRawX = 0f
    private var lastTouchRawY = 0f
    private var dragAccumX = 0f
    private var wasCenterSnapped = false
    private var lastHeaderTapUptimeMs = 0L
    private var lastExpandStartUptimeMs = 0L

    // Rotation disappear-then-fade-in & collapse/circle lifecycle
    private var rotationRevealRunnable: Runnable? = null
    private var rotationFadeAnimator: ValueAnimator? = null
    private var rotateSeq = 0
    private var collapseSeq = 0
    private var collapseWindowShrinkRunnable: Runnable? = null
    private var expandSettleSeq = 0
    private var expandSettleRunnable: Runnable? = null
    private var activeCircleView: CircleExpandOverlayView? = null
    private var circleCleanupRunnable: Runnable? = null
    private var swapOldContainer: FrameLayout? = null
    private var swapOldDialog: Dialog? = null
    private var swapOldOwner: OverlayLifecycleOwner? = null
    private var swapCleanupRunnable: Runnable? = null
    private var swapSeq = 0

    // Resize drag baseline (screen-space anchored so left-edge resize has zero oscillation)
    private var resizeStartScreenX = 0f
    private var resizeStartScreenY = 0f
    private var resizeStartX = 0
    private var resizeStartWidth = 0
    private var resizeStartChatDp = 260f

    private fun cardInsetPx(): Int = (2f * service.resources.displayMetrics.density).roundToInt()

    private fun compactCapsuleWidthPx(): Int =
        (COMPACT_CAPSULE_WIDTH_DP * service.resources.displayMetrics.density)
            .roundToInt()
            .coerceAtMost(screenWidthPx.coerceAtLeast(1))

    private fun collapsedWindowHeightPx(): Int {
        val density = service.resources.displayMetrics.density
        return ((34f * density) + cardInsetPx() * 2).roundToInt()
    }

    private fun estimatedExpandedHeightPx(): Int {
        val density = service.resources.displayMetrics.density
        return ((chatMaxHeightDpState.floatValue + 132f) * density + cardInsetPx() * 2).roundToInt()
    }

    private fun shouldExpandUpwardFor(pillTopPx: Int, pillHeightPx: Int): Boolean {
        val availBelow = screenHeightPx - pillTopPx
        val pillBottomPx = pillTopPx + pillHeightPx
        return availBelow < estimatedExpandedHeightPx() && pillBottomPx > availBelow
    }

    private fun currentWindowTopPx(winH: Int): Int {
        return if ((targetWindowGravity and Gravity.BOTTOM) == Gravity.BOTTOM) {
            screenHeightPx - targetWindowBottomMarginPx - winH
        } else {
            targetWindowY
        }
    }

    fun isVisible(): Boolean = isShowing

    fun show(startCollapsed: Boolean = false) {
        mainHandler.post {
            AppI18n.apply(prefs.appLanguage)
            if (isShowing && !isDismissing) {
                visibleState.value = true
                if (!startCollapsed && overlayState.value == OverlayDisplayState.COLLAPSED_PILL) {
                    transitionOverlayState(OverlayDisplayState.EXPANDED)
                }
                return@post
            }
            if (isShowing && isDismissing) {
                isDismissing = false
                visibleState.value = true
                if (!startCollapsed && overlayState.value == OverlayDisplayState.COLLAPSED_PILL) {
                    transitionOverlayState(OverlayDisplayState.EXPANDED)
                }
                publishBounds()
                return@post
            }
            refreshScreenMetrics()
            val inset = cardInsetPx()
            val geom = resolveGeometryForOrientation(isLandscape, forCollapsed = startCollapsed)
            val anchor = prefs.getCapsuleAnchor(isLandscape)
            val cardWidth: Int
            val startX: Int
            val startGravity: Int
            val startWindowY: Int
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
                startGravity = Gravity.TOP or Gravity.START
                startWindowY = geom.startY
                expandUpwardState.value = false
                overlayState.value = OverlayDisplayState.COLLAPSED_PILL
                targetWindowY = geom.startY
                targetWindowBottomMarginPx = 0
            } else {
                cardWidth = geom.widthPx
                startX = geom.startX
                if (geom.expandUpward) {
                    startGravity = Gravity.BOTTOM or Gravity.START
                    startWindowY = geom.bottomMarginPx
                    expandUpwardState.value = true
                    targetWindowBottomMarginPx = geom.bottomMarginPx
                    targetWindowY = geom.startY
                } else {
                    startGravity = Gravity.TOP or Gravity.START
                    startWindowY = geom.startY
                    expandUpwardState.value = false
                    targetWindowBottomMarginPx = 0
                    targetWindowY = geom.startY
                }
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
            targetWindowGravity = startGravity
            targetWindowWidthPx = cardWidth
            lastCardWidthPx = (cardWidth - inset * 2).coerceAtLeast(1)

            crossWindowBlurSupportedState.value = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { wm.isCrossWindowBlurEnabled }.getOrDefault(false)
            val density = service.resources.displayMetrics.density
            val initBlur = if (!startCollapsed && crossWindowBlurSupportedState.value) defaultCrossBlurPx() else 0
            val initCorner = if (startCollapsed) 17f * density else expandedCornerDpState.floatValue * density

            val built = buildOverlayWindow(
                widthPx = cardWidth,
                x = startX,
                y = startWindowY,
                flags = BASE_FLAGS,
                initialAlpha = 1f,
                gravity = startGravity,
                initialCornerPx = initCorner
            )

            val added = runCatching {
                built.dialog.show()
                true
            }.getOrDefault(false)
            if (!added) {
                built.owner.onDestroy()
                return@post
            }

            owner = built.owner
            activeDialog = built.dialog
            activeBlurBgDrawable = built.blurBgDrawable
            activeSwapState = built.swapState
            rootView = (built.dialog.window?.decorView as? FrameLayout) ?: built.container
            composeView = built.composeView
            layoutParams = built.dialog.window?.attributes ?: built.params
            attachBlurSyncAndApply(built, initBlur)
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

    private fun defaultCrossBlurPx(): Int =
        (22f * service.resources.displayMetrics.density).roundToInt()

    private fun findBlurLayerDrawable(bg: Drawable?): Pair<LayerDrawable, Int>? = when (bg) {
        is LayerDrawable -> {
            var found: Pair<LayerDrawable, Int>? = null
            for (i in 0 until bg.numberOfLayers) {
                val child = bg.getDrawable(i)
                if (child != null && child.javaClass.name.contains("BackgroundBlurDrawable")) {
                    found = bg to i
                    break
                }
            }
            found
        }
        is DrawableWrapper -> findBlurLayerDrawable(bg.drawable)
        else -> null
    }

    private fun attachBlurSyncAndApply(built: BuiltOverlayWindow, initialBlurPx: Int) {
        val decor = built.dialog.window?.decorView
        if (decor != null) {
            val preDrawListener = ViewTreeObserver.OnPreDrawListener {
                built.syncBlurBounds(false)
                true
            }
            decor.viewTreeObserver.addOnPreDrawListener(preDrawListener)
            decor.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) = Unit
                override fun onViewDetachedFromWindow(v: android.view.View) {
                    if (v.viewTreeObserver.isAlive) {
                        v.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
                    }
                    v.removeOnAttachStateChangeListener(this)
                }
            })
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && initialBlurPx > 0 && crossWindowBlurSupportedState.value) {
            val hideActive = passthroughDepth > 0 && (decor?.alpha ?: 1f) == 0f
            val target = if (hideActive) 0 else initialBlurPx
            runCatching { built.dialog.window?.setBackgroundBlurRadius(target) }
            lastRequestedBlurPx = initialBlurPx
            lastAppliedBlurPx = target
            built.syncBlurBounds(false)
        } else {
            lastRequestedBlurPx = 0
            lastAppliedBlurPx = 0
        }
    }

    private fun applyWindowCrossBlur(blurRadiusPx: Int, cornerRadiusPx: Float) {
        val safeBlur = blurRadiusPx.coerceAtLeast(0)
        lastRequestedBlurPx = safeBlur
        activeBlurBgDrawable?.cornerRadius = cornerRadiusPx.coerceAtLeast(0f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val hideActive = passthroughDepth > 0 && rootView?.alpha == 0f
            val targetBlur = if (hideActive) 0 else safeBlur
            if (targetBlur != lastAppliedBlurPx) {
                runCatching { activeDialog?.window?.setBackgroundBlurRadius(targetBlur) }
                lastAppliedBlurPx = targetBlur
            }
        }
    }

    private data class BuiltOverlayWindow(
        val dialog: Dialog,
        val blurBgDrawable: GradientDrawable,
        val container: FrameLayout,
        val composeView: ComposeView,
        val params: WindowManager.LayoutParams,
        val owner: OverlayLifecycleOwner,
        val swapState: WindowSwapState,
        val syncBlurBounds: (forceInvalidate: Boolean) -> Unit
    )

    private fun buildOverlayWindow(
        widthPx: Int,
        x: Int,
        y: Int,
        flags: Int,
        initialAlpha: Float,
        gravity: Int = Gravity.TOP or Gravity.START,
        heightPx: Int = WindowManager.LayoutParams.WRAP_CONTENT,
        initialCardBounds: AndroidRect? = null,
        initialCornerPx: Float = 0f
    ): BuiltOverlayWindow {
        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.gravity = gravity
            this.x = x
            this.y = y
            windowAnimations = 0
            applyFullScreenWindowAttributes(this)
        }

        val bootstrapBg = ColorDrawable(android.graphics.Color.TRANSPARENT)
        var swappedToBlurBg = false
        val blurBgDrawable = GradientDrawable().apply {
            setColor(android.graphics.Color.TRANSPARENT)
            cornerRadius = initialCornerPx.coerceAtLeast(0f)
        }

        val winCardBounds = AndroidRect().apply {
            if (initialCardBounds != null) set(initialCardBounds)
        }
        var lastInsetL = -1
        var lastInsetT = -1
        var lastInsetR = -1
        var lastInsetB = -1
        var lastAlpha = -1
        var lastBlurDrawableRef: Drawable? = null

        val lifecycleOwner = OverlayLifecycleOwner()
        lifecycleOwner.onCreate()
        val container = FrameLayout(service).apply {
            alpha = initialAlpha
            clipChildren = false
            clipToPadding = false
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
        }

        val dialog = object : Dialog(
            ContextThemeWrapper(service, android.R.style.Theme_Translucent_NoTitleBar)
        ) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE) {
                    lastTouchRawX = ev.rawX
                    lastTouchRawY = ev.rawY
                }
                return super.dispatchTouchEvent(ev)
            }

            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    val sshReq = SshConfirmBridge.pendingRequest.value
                    if (sshReq != null && !UiForegroundGuard.isMainScreenForeground.value) {
                        SshConfirmBridge.resolve(sshReq.id, false)
                        return true
                    }
                    if (dismissActiveInCardPopup()) {
                        return true
                    }
                    if (keyboardFocusState.value) {
                        setKeyboardFocus(false)
                        return true
                    }
                }
                return super.dispatchKeyEvent(event)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    if (dismissActiveInCardPopup()) {
                        return true
                    }
                    if (hasActiveOverlaySshConfirm()) {
                        return true
                    }
                    if (keyboardFocusState.value) {
                        setKeyboardFocus(false)
                    } else {
                        handleOutsideTap()
                    }
                    return true
                }
                return true
            }
        }.apply {
            setCancelable(false)
            setCanceledOnTouchOutside(false)
            window?.let { win ->
                win.requestFeature(Window.FEATURE_NO_TITLE)
                win.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
                win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                win.setDimAmount(0f)
                win.setWindowAnimations(0)
                win.setBackgroundDrawable(bootstrapBg)
                win.decorView.setPadding(0, 0, 0, 0)
                win.decorView.alpha = initialAlpha
                win.decorView.setViewTreeLifecycleOwner(lifecycleOwner)
                win.decorView.setViewTreeViewModelStoreOwner(lifecycleOwner)
                win.decorView.setViewTreeSavedStateRegistryOwner(lifecycleOwner)
                win.attributes = params
                win.setLayout(params.width, params.height)
            }
        }

        fun syncWindowBlurBounds(decorView: android.view.View, forceInvalidate: Boolean) {
            val dw = decorView.width
            val dh = decorView.height
            if (dw <= 0 || dh <= 0) return
            // Two-step bootstrap swap: when DecorView creates ld1([BackgroundBlurDrawable, bootstrapBg]),
            // View.setBackgroundDrawable wipes bootstrapBg.callback -> null. Swapping to blurBgDrawable now
            // creates ld2([BackgroundBlurDrawable, blurBgDrawable]) and only clears ld1.callback, keeping
            // blurBgDrawable.callback === ld2 permanently intact (100% public SDK, zero reflection).
            if (!swappedToBlurBg && lastAppliedBlurPx > 0 && bootstrapBg.callback == null) {
                swappedToBlurBg = true
                runCatching { dialog.window?.setBackgroundDrawable(blurBgDrawable) }
            }
            val (ld, idx) = findBlurLayerDrawable(blurBgDrawable.callback as? Drawable)
                ?: findBlurLayerDrawable(decorView.background)
                ?: return
            val blurDrawable = ld.getDrawable(idx) ?: return
            val l: Int
            val t: Int
            val r: Int
            val b: Int
            val insetL: Int
            val insetT: Int
            val insetR: Int
            val insetB: Int
            val alpha: Int
            if (winCardBounds.isEmpty || winCardBounds.width() <= 2 || winCardBounds.height() <= 2) {
                l = 0; t = 0; r = 0; b = 0
                insetL = dw; insetT = dh; insetR = 0; insetB = 0
                alpha = 0
            } else {
                val cl = (winCardBounds.left + 1).coerceIn(0, dw)
                val ct = (winCardBounds.top + 1).coerceIn(0, dh)
                val cr = (winCardBounds.right - 1).coerceIn(cl, dw)
                val cb = (winCardBounds.bottom - 1).coerceIn(ct, dh)
                if (cr - cl <= 2 || cb - ct <= 2) {
                    l = 0; t = 0; r = 0; b = 0
                    insetL = dw; insetT = dh; insetR = 0; insetB = 0
                    alpha = 0
                } else {
                    l = cl; t = ct; r = cr; b = cb
                    insetL = l; insetT = t
                    insetR = (dw - r).coerceAtLeast(0)
                    insetB = (dh - b).coerceAtLeast(0)
                    alpha = 255
                }
            }
            val curBounds = blurDrawable.bounds
            val newlyAttached = blurDrawable !== lastBlurDrawableRef
            val changed = newlyAttached ||
                lastInsetL != insetL || lastInsetT != insetT ||
                lastInsetR != insetR || lastInsetB != insetB ||
                lastAlpha != alpha ||
                curBounds.left != l || curBounds.top != t ||
                curBounds.right != r || curBounds.bottom != b
            if (changed) {
                lastBlurDrawableRef = blurDrawable
                lastInsetL = insetL
                lastInsetT = insetT
                lastInsetR = insetR
                lastInsetB = insetB
                lastAlpha = alpha
                blurDrawable.alpha = alpha
                ld.setLayerInset(idx, insetL, insetT, insetR, insetB)
                blurDrawable.setBounds(l, t, r, b)
                decorView.invalidate()
            }
        }

        val swapState = WindowSwapState(
            displayState = overlayState.value,
            expandUpward = expandUpwardState.value,
            fillWindowHeight = fillWindowHeightState.value,
            cardVisualWidthPx = cardVisualWidthPxState.intValue,
            cardCenterOffsetPx = cardCenterOffsetPxState.floatValue
        )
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
                val displayState = swapState.displayState
                val cardVisualWidthPx = swapState.cardVisualWidthPx
                val expandedWidthPx by expandedWidthPxState
                val expandedCornerDp by expandedCornerDpState
                val cardCenterOffsetPx = swapState.cardCenterOffsetPx
                val screenHeightPxVal by screenHeightPxState
                val expandUpward = swapState.expandUpward
                val fillWindowHeight = swapState.fillWindowHeight
                val isResizing by isResizingState
                val crossWindowBlurEnabled by crossWindowBlurSupportedState
                FloatingOverlayCardRoot(
                    visible = isCardVisible,
                    displayState = displayState,
                    expandUpward = expandUpward,
                    fillWindowHeight = fillWindowHeight,
                    cardVisualWidthPx = cardVisualWidthPx,
                    expandedWidthPx = expandedWidthPx,
                    expandedCornerDp = expandedCornerDp,
                    cardCenterOffsetPx = cardCenterOffsetPx,
                    maxRevealHeightPx = (screenHeightPxVal - cardInsetPx() * 2).coerceAtLeast(1),
                    crossWindowBlurEnabled = crossWindowBlurEnabled,
                    onUpdateCrossBlur = { blurPx, cornerPx -> applyWindowCrossBlur(blurPx, cornerPx) },
                    onCardBoundsChanged = { left, top, right, bottom, cornerPx ->
                        winCardBounds.set(left, top, right, bottom)
                        val maxCorner = minOf((right - left).coerceAtLeast(0), (bottom - top).coerceAtLeast(0)) * 0.5f
                        blurBgDrawable.cornerRadius = cornerPx.coerceIn(0f, maxCorner)
                        dialog.window?.decorView?.let { syncWindowBlurBounds(it, forceInvalidate = true) }
                    },
                    draftTextState = draftTextState,
                    showAttachMenuState = showAttachMenuState,
                    actionSheetSessionState = actionSheetSessionState,
                    renameTargetSessionState = renameTargetSessionState,
                    deleteTargetSessionState = deleteTargetSessionState,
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
                        if (isShowing && !isDismissing && !isMorphing && sizeChanged) {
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
                    onTogglePinSession = { sid -> AgyEngineService.togglePinSessionFromOverlay(sid) },
                    onRenameSession = { sid, newTitle -> AgyEngineService.renameSessionFromOverlay(sid, newTitle) },
                    onDeleteSession = { sid -> AgyEngineService.deleteSessionFromOverlay(sid) },
                    serviceContext = service
                )
            }
        }
        val cvLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            if (heightPx == WindowManager.LayoutParams.WRAP_CONTENT) {
                FrameLayout.LayoutParams.WRAP_CONTENT
            } else {
                FrameLayout.LayoutParams.MATCH_PARENT
            }
        )
        container.addView(cv, cvLp)
        dialog.setContentView(
            container,
            android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                if (heightPx == WindowManager.LayoutParams.WRAP_CONTENT) {
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                } else {
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                }
            )
        )
        return BuiltOverlayWindow(
            dialog = dialog,
            blurBgDrawable = blurBgDrawable,
            container = container,
            composeView = cv,
            params = params,
            owner = lifecycleOwner,
            swapState = swapState,
            syncBlurBounds = { forceInvalidate ->
                dialog.window?.decorView?.let { syncWindowBlurBounds(it, forceInvalidate) }
            }
        )
    }

    fun hideIfCollapsed(): Boolean {
        if (!isShowing || isDismissing) return false
        if (overlayState.value != OverlayDisplayState.COLLAPSED_PILL) return false
        hideAnimated()
        return true
    }

    fun hideAnimated(afterHide: (() -> Unit)? = null) {
        mainHandler.post {
            if (!isShowing) {
                afterHide?.invoke()
                return@post
            }
            if (isDismissing) return@post
            cancelCollapseShrink()
            cancelExpandSettle()
            cancelRotationFade(restoreAlpha = true)
            cancelPendingSwap()
            isDismissing = true
            lastHeaderTapUptimeMs = 0L
            clearAllInCardPopups(releaseKeyboardFocus = false)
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
        sshConfirmWatcherScope.cancel()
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
                    if (hideVisual) {
                        view.alpha = 0f
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lastAppliedBlurPx != 0) {
                            runCatching { activeDialog?.window?.setBackgroundBlurRadius(0) }
                            lastAppliedBlurPx = 0
                        }
                    }
                    runCatching { wm.updateViewLayout(view, params) }
                    schedulePassthroughSafetyRestore()
                    applied = true
                } else {
                    passthroughDepth = (passthroughDepth - 1).coerceAtLeast(0)
                    if (passthroughDepth == 0) {
                        clearPassthroughSafetyRestore()
                        params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                        view.alpha = 1f
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lastAppliedBlurPx != lastRequestedBlurPx) {
                            runCatching { activeDialog?.window?.setBackgroundBlurRadius(lastRequestedBlurPx) }
                            lastAppliedBlurPx = lastRequestedBlurPx
                        }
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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lastAppliedBlurPx != lastRequestedBlurPx) {
                    runCatching { activeDialog?.window?.setBackgroundBlurRadius(lastRequestedBlurPx) }
                    lastAppliedBlurPx = lastRequestedBlurPx
                }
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
        cancelExpandSettle()
        cancelRotationFade(restoreAlpha = true)
        cancelPendingSwap()
        AudioCaptureHelper.cancelRecording()
        passthroughDepth = 0
        isDismissing = false
        isShowing = false
        isDragging = false
        isMorphing = false
        pendingCollapseShrinkAfterDrag = false
        lastHeaderTapUptimeMs = 0L
        lastExpandStartUptimeMs = 0L
        isResizingState.value = false
        resizeLockedHeight = false
        expandUpwardState.value = false
        fillWindowHeightState.value = false
        targetWindowGravity = Gravity.TOP or Gravity.START
        targetWindowBottomMarginPx = 0
        cardCenterOffsetPxState.floatValue = 0f
        clearAllInCardPopups(releaseKeyboardFocus = false)
        keyboardModeState.value = false
        keyboardFocusState.value = false
        expandingToFullState.value = false
        visibleState.value = false
        val dlg = activeDialog
        val lo = owner
        activeDialog = null
        activeBlurBgDrawable = null
        activeSwapState = null
        rootView = null
        composeView = null
        layoutParams = null
        owner = null
        lastRequestedBlurPx = 0
        lastAppliedBlurPx = 0
        if (dlg != null) {
            runCatching { dlg.dismiss() }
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

    private fun cancelExpandSettle() {
        expandSettleSeq++
        expandSettleRunnable?.let { mainHandler.removeCallbacks(it) }
        expandSettleRunnable = null
    }

    private fun hasActiveOverlaySshConfirm(): Boolean =
        SshConfirmBridge.pendingRequest.value != null && !UiForegroundGuard.isMainScreenForeground.value

    private fun hasOpenInCardPopup(): Boolean =
        deleteTargetSessionState.value != null ||
            renameTargetSessionState.value != null ||
            actionSheetSessionState.value != null ||
            showAttachMenuState.value ||
            hasActiveOverlaySshConfirm()

    private fun clearAllInCardPopups(releaseKeyboardFocus: Boolean = true) {
        val hadRename = renameTargetSessionState.value != null
        deleteTargetSessionState.value = null
        renameTargetSessionState.value = null
        actionSheetSessionState.value = null
        showAttachMenuState.value = false
        if (releaseKeyboardFocus && hadRename) {
            setKeyboardFocus(false)
        }
    }

    private fun dismissActiveInCardPopup(): Boolean {
        if (!hasOpenInCardPopup()) return false
        when {
            deleteTargetSessionState.value != null -> {
                deleteTargetSessionState.value = null
            }
            renameTargetSessionState.value != null -> {
                renameTargetSessionState.value = null
                setKeyboardFocus(false)
            }
            actionSheetSessionState.value != null -> {
                actionSheetSessionState.value = null
            }
            showAttachMenuState.value -> {
                showAttachMenuState.value = false
            }
        }
        lastPopupDismissOutsideUptimeMs = SystemClock.uptimeMillis()
        return true
    }

    private fun handleOutsideTap() {
        if (!isShowing || isDismissing || expandingToFullState.value) return
        if (overlayState.value != OverlayDisplayState.EXPANDED) return
        if (isDragging || isResizingState.value || passthroughDepth > 0) return
        if (AudioCaptureHelper.isRecording.value) return
        if (hasOpenInCardPopup()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPopupDismissOutsideUptimeMs < 180L) return
        if (now - lastAutomatedTouchUptimeMs < 450L) return
        if (now - lastExpandStartUptimeMs < 350L) return
        transitionOverlayState(OverlayDisplayState.COLLAPSED_PILL)
    }

    private fun cancelPendingSwap() {
        swapSeq++
        swapCleanupRunnable?.let { mainHandler.removeCallbacks(it) }
        swapCleanupRunnable = null
        val oldDlg = swapOldDialog
        val oldLo = swapOldOwner
        swapOldDialog = null
        swapOldContainer = null
        swapOldOwner = null
        if (oldDlg != null) {
            runCatching { oldDlg.dismiss() }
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
        targetGravity: Int = targetWindowGravity,
        targetY: Int = if ((targetGravity and Gravity.BOTTOM) == Gravity.BOTTOM) targetWindowBottomMarginPx else targetWindowY,
        targetH: Int = WindowManager.LayoutParams.WRAP_CONTENT,
        overlapVsync: Boolean = true,
        initialBlurRadiusPx: Int = 0,
        initialCardBounds: AndroidRect? = null,
        initialCornerPx: Float = 0f,
        beforeSwap: (() -> Unit)? = null,
        afterLatched: () -> Unit
    ) {
        cancelPendingSwap()
        val oldContainer = rootView ?: return
        val oldDialog = activeDialog
        val oldParams = layoutParams ?: return
        val oldOwner = owner
        val oldSwapState = activeSwapState
        val wasHiddenVisual = passthroughDepth > 0 && oldContainer.alpha == 0f

        // Detach activeSwapState BEFORE freezing old window and calling beforeSwap so the still-tall
        // old window never receives new expandUpward/fillWindowHeight/width values and flashes the pill upward.
        activeSwapState = null
        oldOwner?.onFreeze()
        beforeSwap?.invoke()
        val built = buildOverlayWindow(
            widthPx = targetW,
            x = targetX,
            y = targetY,
            flags = oldParams.flags,
            initialAlpha = if (wasHiddenVisual) 0f else 1f,
            gravity = targetGravity,
            heightPx = targetH,
            initialCardBounds = initialCardBounds,
            initialCornerPx = initialCornerPx
        )
        val newAdded = runCatching {
            built.dialog.show()
            true
        }.getOrDefault(false)
        if (!newAdded) {
            built.owner.onDestroy()
            activeSwapState = oldSwapState
            oldSwapState?.let { s ->
                s.displayState = overlayState.value
                s.expandUpward = expandUpwardState.value
                s.fillWindowHeight = fillWindowHeightState.value
                s.cardVisualWidthPx = cardVisualWidthPxState.intValue
                s.cardCenterOffsetPx = cardCenterOffsetPxState.floatValue
            }
            oldParams.gravity = targetGravity
            oldParams.width = targetW
            oldParams.height = targetH
            oldParams.x = targetX
            oldParams.y = targetY
            composeView?.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                if (targetH == WindowManager.LayoutParams.WRAP_CONTENT) {
                    FrameLayout.LayoutParams.WRAP_CONTENT
                } else {
                    FrameLayout.LayoutParams.MATCH_PARENT
                }
            )
            targetWindowGravity = targetGravity
            targetWindowX = targetX
            if ((targetGravity and Gravity.BOTTOM) == Gravity.BOTTOM) {
                targetWindowBottomMarginPx = targetY
            } else {
                targetWindowY = targetY
            }
            targetWindowWidthPx = targetW
            runCatching { wm.updateViewLayout(oldContainer, oldParams) }
            afterLatched()
            return
        }

        built.owner.onResume()
        activeDialog = built.dialog
        activeBlurBgDrawable = built.blurBgDrawable
        activeSwapState = built.swapState
        rootView = (built.dialog.window?.decorView as? FrameLayout) ?: built.container
        composeView = built.composeView
        layoutParams = built.dialog.window?.attributes ?: built.params
        owner = built.owner
        attachBlurSyncAndApply(built, initialBlurRadiusPx)
        targetWindowGravity = targetGravity
        targetWindowX = targetX
        if ((targetGravity and Gravity.BOTTOM) == Gravity.BOTTOM) {
            targetWindowBottomMarginPx = targetY
        } else {
            targetWindowY = targetY
        }
        targetWindowWidthPx = targetW
        swapOldDialog = oldDialog
        swapOldContainer = oldContainer
        swapOldOwner = oldOwner

        val mySeq = ++swapSeq
        var finished = false
        val finishSwap = {
            if (!finished && mySeq == swapSeq) {
                finished = true
                swapCleanupRunnable?.let { mainHandler.removeCallbacks(it) }
                swapCleanupRunnable = null
                val staleDlg = swapOldDialog
                val staleLo = swapOldOwner
                swapOldDialog = null
                swapOldContainer = null
                swapOldOwner = null
                if (staleDlg != null) {
                    runCatching { staleDlg.dismiss() }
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
                        if (overlapVsync) {
                            // Wait 1 extra vsync after RenderThread submits the buffer so SurfaceFlinger
                            // has latched the new window before we drop the old one underneath.
                            built.container.postOnAnimation { finishSwap() }
                        } else {
                            finishSwap()
                        }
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
        // Never use rootView.height while the window is pinned to a tall morph height.
        val pillH = collapsedWindowHeightPx()
        val curW = p.width
        val minX = -inset
        val maxX = (screenWidthPx - pillW + inset).coerceAtLeast(minX)
        val pillX = (targetWindowX + (curW - pillW) / 2).coerceIn(minX, maxX)
        val topGravity = Gravity.TOP or Gravity.START
        val minY = -inset
        val maxY = (screenHeightPx - pillH + inset).coerceAtLeast(minY)
        val nextTopY = if ((targetWindowGravity and Gravity.BOTTOM) == Gravity.BOTTOM) {
            (screenHeightPx - targetWindowBottomMarginPx - pillH).coerceIn(minY, maxY)
        } else {
            targetWindowY.coerceIn(minY, maxY)
        }
        isMorphing = false
        val needsSwap = p.width != pillW ||
            p.height != WindowManager.LayoutParams.WRAP_CONTENT ||
            p.x != pillX ||
            p.gravity != topGravity ||
            expandUpwardState.value ||
            fillWindowHeightState.value
        if (needsSwap) {
            performDirectWindowSwap(
                targetW = pillW,
                targetX = pillX,
                targetGravity = topGravity,
                targetY = nextTopY,
                targetH = WindowManager.LayoutParams.WRAP_CONTENT,
                beforeSwap = {
                    expandUpwardState.value = false
                    fillWindowHeightState.value = false
                    cardCenterOffsetPxState.floatValue = 0f
                    cardVisualWidthPxState.intValue = pillW
                }
            ) {
                targetWindowBottomMarginPx = 0
                targetWindowY = nextTopY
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
        cancelExpandSettle()
        resizeLockedHeight = false

        val snapNow = LiveTaskStateHolder.state.value
        val hasSessionNow = snapNow.messages.isNotEmpty() || snapNow.isLoadingSession

        if (next == OverlayDisplayState.COLLAPSED_PILL) {
            // Keep cross-window blur live during collapse morph so it shrinks in sync with the card
            // until the pill finishes turning opaque #0A0A0A and shrinkCollapsedWindowNow() swaps to a 0-blur window.
            // Lock window height during collapse morph so WMS never runs per-frame relayouts (zero jank).
            val curWinH = view.height.takeIf { it > 0 } ?: (lastCardHeightPx + inset * 2)
            if (params.height == WindowManager.LayoutParams.WRAP_CONTENT && curWinH > collapsedWindowHeightPx() + 16) {
                lastExpandedHeightByMode[hasSessionNow] = curWinH
            }
            isMorphing = true
            fillWindowHeightState.value = true
            if (params.height != curWinH) {
                composeView?.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                params.height = curWinH
                runCatching { wm.updateViewLayout(view, params) }
            }
            val pillW = compactCapsuleWidthPx()
            clearAllInCardPopups(releaseKeyboardFocus = false)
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
            // Expand symmetrically outward (and upward when space below is insufficient) inside a fixed-height
            // window so the 240ms GPU morph never triggers per-frame WMS relayouts.
            val targetW = expandedWindowWidthPx.takeIf { it > 0 } ?: resolveGeometryForOrientation(isLandscape).widthPx
            val oldX = targetWindowX
            val oldW = params.width
            val idealX = oldX - (targetW - oldW) / 2
            val minX = -inset
            val maxX = (screenWidthPx - targetW + inset).coerceAtLeast(minX)
            val nextX = idealX.coerceIn(minX, maxX)
            val centerDelta = (oldX + oldW * 0.5f) - (nextX + targetW * 0.5f)

            val pillH = if (fillWindowHeightState.value) {
                collapsedWindowHeightPx()
            } else {
                view.height.takeIf { it > 0 } ?: collapsedWindowHeightPx()
            }
            val curTop = currentWindowTopPx(pillH)
            val curBottom = curTop + pillH
            val upward = shouldExpandUpwardFor(curTop, pillH)
            val nextGravity = if (upward) Gravity.BOTTOM or Gravity.START else Gravity.TOP or Gravity.START
            val minY = -inset
            val maxY = (screenHeightPx - pillH + inset).coerceAtLeast(minY)
            val nextWindowY = if (upward) {
                (screenHeightPx - curBottom).coerceIn(minY, maxY)
            } else {
                curTop.coerceIn(minY, maxY)
            }
            val maxAvailH = (screenHeightPx - nextWindowY).coerceAtLeast(pillH)
            val morphWindowH = (lastExpandedHeightByMode[hasSessionNow] ?: estimatedExpandedHeightPx())
                .coerceIn(pillH, maxAvailH)

            expandedWidthPxState.intValue = targetW
            lastCardWidthPx = (targetW - inset * 2).coerceAtLeast(1)
            isMorphing = true
            lastExpandStartUptimeMs = SystemClock.uptimeMillis()

            val initBlur = if (crossWindowBlurSupportedState.value) defaultCrossBlurPx() else 0
            val initCorner = 17f * service.resources.displayMetrics.density
            val pillW = compactCapsuleWidthPx()
            val pillLeft = ((targetW - pillW) * 0.5f + centerDelta).roundToInt() + inset
            val pillRight = pillLeft + (pillW - inset * 2).coerceAtLeast(1)
            val pillTop = if (upward) (morphWindowH - pillH + inset) else inset
            val pillBottom = pillTop + (pillH - inset * 2).coerceAtLeast(1)
            val initPillBounds = AndroidRect(pillLeft, pillTop, pillRight, pillBottom)

            val scheduleSettle = {
                val mySettleSeq = ++expandSettleSeq
                val settle = Runnable {
                    if (mySettleSeq != expandSettleSeq || !isShowing || isDismissing) return@Runnable
                    isMorphing = false
                    if (overlayState.value != OverlayDisplayState.EXPANDED || isDragging || isResizingState.value) return@Runnable
                    val curView = rootView ?: return@Runnable
                    val curParams = layoutParams ?: return@Runnable
                    val actualH = lastCardHeightPx.coerceAtLeast(pillH)
                    lastExpandedHeightByMode[hasSessionNow] = actualH
                    // With PRIVATE_FLAG_NO_MOVE_ANIMATION active, in-place WRAP_CONTENT settle is atomic
                    // and avoids recreating Dialog/ComposeView/BackgroundBlurDrawable (zero flash).
                    fillWindowHeightState.value = false
                    composeView?.layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT
                    )
                    curParams.height = WindowManager.LayoutParams.WRAP_CONTENT
                    val dlgWin = activeDialog?.window
                    if (dlgWin != null) {
                        dlgWin.setLayout(curParams.width, WindowManager.LayoutParams.WRAP_CONTENT)
                    } else {
                        runCatching { wm.updateViewLayout(curView, curParams) }
                    }
                    publishBounds()
                }
                expandSettleRunnable = settle
                mainHandler.postDelayed(settle, 255L)
            }

            val beginExpandAnim = {
                if (isShowing && !isDismissing) {
                    overlayState.value = OverlayDisplayState.EXPANDED
                    cardVisualWidthPxState.intValue = targetW
                    cardCenterOffsetPxState.floatValue = 0f
                    scheduleSettle()
                }
            }

            val alreadyMatches = view.width == targetW &&
                params.height == morphWindowH &&
                params.x == nextX &&
                params.gravity == nextGravity &&
                params.y == nextWindowY &&
                expandUpwardState.value == upward &&
                fillWindowHeightState.value
            if (alreadyMatches) {
                if (initBlur > 0) applyWindowCrossBlur(initBlur, initCorner)
                beginExpandAnim()
            } else {
                performDirectWindowSwap(
                    targetW = targetW,
                    targetX = nextX,
                    targetGravity = nextGravity,
                    targetY = nextWindowY,
                    targetH = morphWindowH,
                    initialBlurRadiusPx = initBlur,
                    initialCardBounds = initPillBounds,
                    initialCornerPx = initCorner,
                    beforeSwap = {
                        expandUpwardState.value = upward
                        fillWindowHeightState.value = true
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
            cancelExpandSettle()
            lastExpandedHeightByMode.clear()
            isDragging = false
            isMorphing = false
            resizeLockedHeight = false
            fillWindowHeightState.value = false
            cardCenterOffsetPxState.floatValue = 0f
            cancelPendingSwap()
            cancelRotationFade(restoreAlpha = false)
            refreshScreenMetrics()

            val orientationChanged = (isLandscape != oldLandscape) || (currentRotation != oldRotation)
            val geom = resolveGeometryForOrientation(isLandscape, forCollapsed = isPill)
            val params = layoutParams ?: return@post
            val view = rootView ?: return@post

            expandedWindowWidthPx = geom.widthPx
            expandedWidthPxState.intValue = geom.widthPx
            chatMaxHeightDpState.floatValue = geom.chatHeightDp

            val targetW: Int
            val targetX: Int
            val targetY: Int
            val targetGravity: Int
            if (isPill) {
                targetW = compactCapsuleWidthPx()
                targetGravity = Gravity.TOP or Gravity.START
                expandUpwardState.value = false
                val minX = -inset
                val maxX = (screenWidthPx - targetW + inset).coerceAtLeast(minX)
                val minY = -inset
                val maxY = (screenHeightPx - oldCardH.coerceAtLeast((34f * density).roundToInt()) - inset).coerceAtLeast(minY)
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
                targetWindowBottomMarginPx = 0
                targetWindowY = targetY
            } else {
                targetW = geom.widthPx
                targetX = geom.startX
                if (geom.expandUpward) {
                    targetGravity = Gravity.BOTTOM or Gravity.START
                    expandUpwardState.value = true
                    targetY = geom.bottomMarginPx
                    targetWindowBottomMarginPx = geom.bottomMarginPx
                    targetWindowY = geom.startY
                } else {
                    targetGravity = Gravity.TOP or Gravity.START
                    expandUpwardState.value = false
                    targetY = geom.startY
                    targetWindowBottomMarginPx = 0
                    targetWindowY = geom.startY
                }
            }

            params.gravity = targetGravity
            params.width = targetW
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            params.x = targetX
            params.y = targetY
            composeView?.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            targetWindowGravity = targetGravity
            targetWindowX = targetX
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
        val visHeight = lastCardHeightPx.coerceAtLeast((34f * service.resources.displayMetrics.density).roundToInt())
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
        if ((targetWindowGravity and Gravity.BOTTOM) == Gravity.BOTTOM) {
            params.y = (params.y - dy.roundToInt()).coerceIn(minY, maxY)
            targetWindowBottomMarginPx = params.y
            targetWindowY = screenHeightPx - params.y - (visHeight + inset * 2)
        } else {
            params.y = (params.y + dy.roundToInt()).coerceIn(minY, maxY)
            targetWindowY = params.y
        }
        targetWindowX = params.x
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
        cancelExpandSettle()
        isMorphing = false
        val isVerticalResize = edge == OverlayResizeEdge.TOP ||
            edge == OverlayResizeEdge.TOP_LEFT ||
            edge == OverlayResizeEdge.TOP_RIGHT ||
            edge == OverlayResizeEdge.BOTTOM ||
            edge == OverlayResizeEdge.BOTTOM_LEFT ||
            edge == OverlayResizeEdge.BOTTOM_RIGHT
        if (isVerticalResize) {
            val inset = cardInsetPx()
            val curH = rootView?.height?.takeIf { it > 0 } ?: (lastCardHeightPx + inset * 2)
            val maxResizeH = if (expandUpwardState.value) {
                (screenHeightPx - targetWindowBottomMarginPx).coerceAtLeast(curH)
            } else {
                (screenHeightPx - targetWindowY.coerceAtLeast(0)).coerceAtLeast(curH)
            }
            resizeLockedHeight = true
            fillWindowHeightState.value = true
            if (params.height != maxResizeH) {
                composeView?.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                params.height = maxResizeH
                val dlgWin = activeDialog?.window
                if (dlgWin != null) {
                    dlgWin.setLayout(params.width, maxResizeH)
                } else {
                    rootView?.let { runCatching { wm.updateViewLayout(it, params) } }
                }
            }
        } else if (fillWindowHeightState.value) {
            resizeLockedHeight = false
            fillWindowHeightState.value = false
            composeView?.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            rootView?.let { runCatching { wm.updateViewLayout(it, params) } }
        }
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
            OverlayResizeEdge.RIGHT, OverlayResizeEdge.BOTTOM_RIGHT, OverlayResizeEdge.TOP_RIGHT -> {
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
            OverlayResizeEdge.LEFT, OverlayResizeEdge.BOTTOM_LEFT, OverlayResizeEdge.TOP_LEFT -> {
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
            OverlayResizeEdge.BOTTOM, OverlayResizeEdge.TOP -> Unit
        }

        if (edge == OverlayResizeEdge.BOTTOM || edge == OverlayResizeEdge.BOTTOM_LEFT || edge == OverlayResizeEdge.BOTTOM_RIGHT) {
            val nextChatDp = (resizeStartChatDp + totalDy / density).coerceIn(minChatDp, maxChatDp)
            val maxBottomAllowedDp = ((screenHeightPx - (params.y + inset)) / density - 116f).coerceAtLeast(minChatDp)
            val finalDp = nextChatDp.coerceAtMost(maxBottomAllowedDp)
            if (kotlin.math.abs(finalDp - chatMaxHeightDpState.floatValue) >= 0.4f) {
                chatMaxHeightDpState.floatValue = finalDp
            }
        } else if (edge == OverlayResizeEdge.TOP || edge == OverlayResizeEdge.TOP_LEFT || edge == OverlayResizeEdge.TOP_RIGHT) {
            val nextChatDp = (resizeStartChatDp - totalDy / density).coerceIn(minChatDp, maxChatDp)
            val maxTopAllowedDp = ((screenHeightPx - targetWindowBottomMarginPx - inset) / density - 116f).coerceAtLeast(minChatDp)
            val finalDp = nextChatDp.coerceAtMost(maxTopAllowedDp)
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
        val wasLockedHeight = resizeLockedHeight
        resizeLockedHeight = false
        isResizingState.value = false
        lastExpandedHeightByMode.clear()
        val params = layoutParams ?: return
        if (overlayState.value == OverlayDisplayState.COLLAPSED_PILL) return
        expandedWindowWidthPx = params.width
        expandedWidthPxState.intValue = params.width
        prefs.setOverlaySize(isLandscape, params.width, chatMaxHeightDpState.floatValue.roundToInt())
        if (wasLockedHeight && isShowing && !isDismissing && overlayState.value == OverlayDisplayState.EXPANDED) {
            fillWindowHeightState.value = false
            composeView?.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            params.height = WindowManager.LayoutParams.WRAP_CONTENT
            val dlgWin = activeDialog?.window
            if (dlgWin != null) {
                dlgWin.setLayout(params.width, WindowManager.LayoutParams.WRAP_CONTENT)
            } else {
                rootView?.let { runCatching { wm.updateViewLayout(it, params) } }
            }
            publishBounds()
        }
    }

    private data class OverlayGeometry(
        val widthPx: Int,
        val startX: Int,
        val startY: Int,
        val chatHeightDp: Float,
        val expandUpward: Boolean = false,
        val bottomMarginPx: Int = 0
    )

    private fun resolveGeometryForOrientation(landscape: Boolean, forCollapsed: Boolean = false): OverlayGeometry {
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
            // Preserve exact portrait visual margin (~10.3dp per side) after shrinking inset 8dp -> 2dp
            val portSidePad = (8.33f * density).roundToInt()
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
        val pillH = collapsedWindowHeightPx()
        val maxCollapsedY = (screenHeightPx - (34f * density).roundToInt() - inset).coerceAtLeast(minY)
        val startX = defaultX.coerceIn(minX, maxX)
        if (forCollapsed) {
            return OverlayGeometry(widthPx, startX, defaultY.coerceIn(minY, maxCollapsedY), chatDp)
        }
        val rawClampedY = defaultY.coerceIn(minY, maxCollapsedY)
        val estExpandedH = ((chatDp + 132f) * density + inset * 2).roundToInt()
        val availBelow = screenHeightPx - rawClampedY
        val pillBottomPx = rawClampedY + pillH
        val expandUpward = availBelow < estExpandedH && pillBottomPx > availBelow
        return if (expandUpward) {
            val bottomMargin = (screenHeightPx - pillBottomPx).coerceIn(minY, maxCollapsedY)
            OverlayGeometry(widthPx, startX, rawClampedY, chatDp, expandUpward = true, bottomMarginPx = bottomMargin)
        } else {
            val maxY = (screenHeightPx - (104f * density).roundToInt() - inset).coerceAtLeast(minY)
            OverlayGeometry(widthPx, startX, defaultY.coerceIn(minY, maxY), chatDp)
        }
    }

    private fun publishBounds() {
        val inset = cardInsetPx()
        val x = targetWindowX + inset
        val winTop = currentWindowTopPx(lastCardHeightPx + inset * 2)
        val y = winTop + inset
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
                    params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    runCatching { wm.updateViewLayout(view, params) }
                }
            }
        }
    }

    private fun openMainApp(originLocalX: Float = -1f, originLocalY: Float = -1f) {
        mainHandler.post {
            if (!isShowing || isDismissing || expandingToFullState.value) return@post
            cancelCollapseShrink()
            cancelExpandSettle()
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
                originY = currentWindowTopPx(cardH.roundToInt() + inset * 2) + inset + cardH * 0.5f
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
        expandedCornerDpState.floatValue = resolveConcentricExpandedCornerDp()
    }

    private fun resolveConcentricExpandedCornerDp(): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 34f
        val density = service.resources.displayMetrics.density.coerceAtLeast(1f)
        val positions = intArrayOf(
            android.view.RoundedCorner.POSITION_TOP_LEFT,
            android.view.RoundedCorner.POSITION_TOP_RIGHT,
            android.view.RoundedCorner.POSITION_BOTTOM_LEFT,
            android.view.RoundedCorner.POSITION_BOTTOM_RIGHT
        )
        val radii = mutableListOf<Int>()
        runCatching {
            val wi = wm.maximumWindowMetrics.windowInsets
            for (pos in positions) {
                val r = wi.getRoundedCorner(pos)?.radius ?: 0
                if (r > 0) radii += r
            }
        }
        if (radii.isEmpty()) {
            runCatching {
                val dm = service.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
                if (display != null) {
                    for (pos in positions) {
                        val r = display.getRoundedCorner(pos)?.radius ?: 0
                        if (r > 0) radii += r
                    }
                }
            }
        }
        val avgScreenCornerPx = if (radii.isNotEmpty()) radii.average().toFloat() else 0f
        if (avgScreenCornerPx <= 0f) return 34f
        val screenCornerDp = avgScreenCornerPx / density
        return (screenCornerDp - 11.5f).coerceIn(28f, 48f)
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
        // Suppress WMS startMoveAnimation() so bottom-anchored vertical resize/settle never bounces.
        runCatching {
            val f = WindowManager.LayoutParams::class.java.getField("privateFlags")
            f.setInt(params, f.getInt(params) or 0x00000040)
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

        fun onFreeze() {
            if (registry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            }
            if (registry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            }
        }

        fun onDestroy() {
            onFreeze()
            if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
                registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
            store.clear()
        }
    }

    companion object {
        // With 2dp inset per side, visual collapsed capsule width is exact 108dp (matches HyperOS Super Island 108dp × 34dp)
        private const val COMPACT_CAPSULE_WIDTH_DP = 112f
        private const val BASE_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

        @Volatile
        var lastAutomatedTouchUptimeMs: Long = 0L
            private set

        fun markAutomatedTouch() {
            lastAutomatedTouchUptimeMs = SystemClock.uptimeMillis()
        }
    }
}

private enum class OverlayDisplayState {
    COLLAPSED_PILL,
    EXPANDED
}

private enum class OverlayResizeEdge {
    LEFT, RIGHT, BOTTOM, BOTTOM_LEFT, BOTTOM_RIGHT, TOP, TOP_LEFT, TOP_RIGHT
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
private fun rememberCapsuleWavePhase(active: Boolean): Float {
    if (!active) return 0f
    val waveTransition = rememberInfiniteTransition(label = "capsuleWave")
    val phase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "capsuleWavePhase"
    )
    return phase
}

@Composable
private fun rememberSparklePulse(active: Boolean): Pair<Float, Float> {
    if (!active) return 1f to 1f
    val runningPulse = rememberInfiniteTransition(label = "overlaySparklePulse")
    val scale by runningPulse.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sparkleScale"
    )
    val alpha by runningPulse.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sparkleAlpha"
    )
    return scale to alpha
}

private fun liveVoicePalette(phase: LiveVoicePhase, isMuted: Boolean): Pair<Color, Color> = when {
    isMuted -> Color(0xFFB86670) to Color(0xFF8A5A64)
    phase == LiveVoicePhase.SPEAKING -> Color(0xFF3CE0A3) to Color(0xFF47C8F5)
    phase == LiveVoicePhase.THINKING || phase == LiveVoicePhase.CONNECTING -> Color(0xFFFFB547) to Color(0xFFFFD480)
    else -> Color(0xFF56A8FF) to Color(0xFF8CD3FF)
}

@Composable
private fun LiveCapsuleAmbientGlowLayer(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val fadeAlphaState = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = AgyMotion.StrongEaseOut),
        label = "liveGlowFade"
    )
    if (!active && fadeAlphaState.value <= 0.005f) return

    val statusFlow = remember {
        LiveVoiceSessionManager.state.map { it.phase to it.isMuted }.distinctUntilChanged()
    }
    val statusPair by statusFlow.collectAsStateWithLifecycle(
        initialValue = LiveVoiceSessionManager.state.value.let { it.phase to it.isMuted }
    )
    val (phase, isMuted) = statusPair
    val (targetPrimary, targetSecondary) = liveVoicePalette(phase, isMuted)
    val primaryColorState = animateColorAsState(
        targetValue = targetPrimary,
        animationSpec = tween(durationMillis = 360, easing = AgyMotion.StrongEaseOut),
        label = "liveGlowPrimary"
    )
    val secondaryColorState = animateColorAsState(
        targetValue = targetSecondary,
        animationSpec = tween(durationMillis = 360, easing = AgyMotion.StrongEaseOut),
        label = "liveGlowSecondary"
    )

    val timeSecState = remember { mutableFloatStateOf(0f) }
    val smoothAmpState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = ns
                timeSecState.floatValue += dt
                val snap = LiveVoiceSessionManager.state.value
                val rawAmp = when {
                    !snap.isActive || snap.isMuted -> 0f
                    snap.phase == LiveVoicePhase.SPEAKING -> snap.aiAmplitude.coerceIn(0f, 1f)
                    else -> snap.userAmplitude.coerceIn(0f, 1f)
                }
                val cur = smoothAmpState.floatValue
                val rate = if (rawAmp > cur) 18f else 7.5f
                smoothAmpState.floatValue = cur + (rawAmp - cur) * (1f - exp(-dt * rate))
            }
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val fade = fadeAlphaState.value
        if (w <= 2f || h <= 2f || fade <= 0.005f) return@Canvas

        val t = timeSecState.floatValue
        val amp = smoothAmpState.floatValue.coerceIn(0f, 1f)
        val boostedAmp = amp.pow(0.62f)
        val breath = 0.5f - 0.5f * cos(t * 2.1f)
        val isThinking = phase == LiveVoicePhase.THINKING || phase == LiveVoicePhase.CONNECTING
        val primary = primaryColorState.value
        val secondary = secondaryColorState.value

        val driftX = sin(t * 1.15f) * 2.2.dp.toPx()
        val driftY = cos(t * 0.85f) * 1.4.dp.toPx()

        val mainAlpha = when {
            isMuted -> 0.16f * fade
            isThinking -> (0.25f + 0.13f * breath) * fade
            else -> ((0.24f + 0.06f * breath + 0.30f * boostedAmp) * fade).coerceIn(0f, 0.58f)
        }

        // 1. Right-side primary diffused bloom anchored behind the voiceprint
        val r1 = h * (1.28f + 0.38f * boostedAmp + 0.10f * breath)
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to primary.copy(alpha = mainAlpha),
                0.36f to primary.copy(alpha = mainAlpha * 0.52f),
                0.70f to primary.copy(alpha = mainAlpha * 0.13f),
                1.0f to Color.Transparent,
                center = Offset(w * 0.79f + driftX, h * 0.54f + driftY),
                radius = r1
            ),
            radius = r1,
            center = Offset(w * 0.79f + driftX, h * 0.54f + driftY)
        )

        // 2. Secondary complementary mist drifting beneath center-right
        val r2 = h * (1.12f + 0.24f * boostedAmp)
        val secAlpha = mainAlpha * 0.52f
        val c2 = Offset(w * 0.64f - driftX * 0.7f, h * 0.74f)
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to secondary.copy(alpha = secAlpha),
                0.36f to secondary.copy(alpha = secAlpha * 0.52f),
                0.70f to secondary.copy(alpha = secAlpha * 0.13f),
                1.0f to Color.Transparent,
                center = c2,
                radius = r2
            ),
            radius = r2,
            center = c2
        )

        // 3. Subtle lower inner caustic reflection under waveform
        if (!isMuted) {
            val r3 = h * 0.74f
            val c3Color = lerp(primary, Color.White, 0.32f)
            val c3Alpha = mainAlpha * 0.42f
            val c3 = Offset(w * 0.78f, h * 1.06f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to c3Color.copy(alpha = c3Alpha),
                    0.36f to c3Color.copy(alpha = c3Alpha * 0.52f),
                    0.70f to c3Color.copy(alpha = c3Alpha * 0.13f),
                    1.0f to Color.Transparent,
                    center = c3,
                    radius = r3
                ),
                radius = r3,
                center = c3
            )
        }

        // 4. Whisper-soft catchlight under the left Gemini sparkle
        val r4 = h * 0.86f
        val c4Alpha = (if (isMuted) 0.05f else (0.08f + 0.05f * breath + 0.08f * boostedAmp)) * fade
        val c4 = Offset(w * 0.19f, h * 0.52f)
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to primary.copy(alpha = c4Alpha),
                0.36f to primary.copy(alpha = c4Alpha * 0.52f),
                0.70f to primary.copy(alpha = c4Alpha * 0.13f),
                1.0f to Color.Transparent,
                center = c4,
                radius = r4
            ),
            radius = r4,
            center = c4
        )
    }
}

@Composable
private fun LiveCapsuleVoiceprintCanvas(
    modifier: Modifier = Modifier
) {
    val statusFlow = remember {
        LiveVoiceSessionManager.state.map { it.phase to it.isMuted }.distinctUntilChanged()
    }
    val statusPair by statusFlow.collectAsStateWithLifecycle(
        initialValue = LiveVoiceSessionManager.state.value.let { it.phase to it.isMuted }
    )
    val (phase, isMuted) = statusPair
    val (targetPrimary, targetSecondary) = liveVoicePalette(phase, isMuted)
    val primaryColorState = animateColorAsState(
        targetValue = targetPrimary,
        animationSpec = tween(durationMillis = 320, easing = AgyMotion.StrongEaseOut),
        label = "liveBarPrimary"
    )
    val secondaryColorState = animateColorAsState(
        targetValue = targetSecondary,
        animationSpec = tween(durationMillis = 320, easing = AgyMotion.StrongEaseOut),
        label = "liveBarSecondary"
    )

    val weights = remember { floatArrayOf(0.46f, 0.82f, 1.0f, 0.82f, 0.46f) }
    val offsets = remember { floatArrayOf(0f, 0.85f, 1.70f, 2.55f, 3.40f) }
    val barHeightsDp = remember { floatArrayOf(3.4f, 3.8f, 4.2f, 3.8f, 3.4f) }
    val frameTick = remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        var lastNs = 0L
        var timeSec = 0f
        while (true) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = ns
                timeSec += dt
                val snap = LiveVoiceSessionManager.state.value
                val curMuted = snap.isMuted
                val curThinking = snap.phase == LiveVoicePhase.THINKING || snap.phase == LiveVoicePhase.CONNECTING
                val rawAmp = when {
                    !snap.isActive || curMuted -> 0f
                    snap.phase == LiveVoicePhase.SPEAKING -> snap.aiAmplitude.coerceIn(0f, 1f)
                    else -> snap.userAmplitude.coerceIn(0f, 1f)
                }
                val boosted = rawAmp.pow(0.62f)
                for (i in 0..4) {
                    val targetDp = when {
                        curMuted -> 3.0f
                        curThinking -> {
                            val w = (0.5f - 0.5f * cos(timeSec * 5.6f + offsets[i])).coerceIn(0f, 1f)
                            val curved = w * w
                            3.4f + (12.5f - 3.4f) * curved * (0.72f + 0.28f * weights[i])
                        }
                        else -> {
                            val idleBreath = 3.2f + 1.6f * (0.5f - 0.5f * cos(timeSec * 3.8f + offsets[i])) * weights[i]
                            val voiceMod = 0.78f + 0.22f * sin(timeSec * 6.2f + offsets[i])
                            val excursion = (14.8f * weights[i] - idleBreath).coerceAtLeast(0f) * boosted * voiceMod
                            (idleBreath + excursion).coerceIn(3.0f, 14.8f)
                        }
                    }
                    val cur = barHeightsDp[i]
                    val rate = if (targetDp > cur) 22f else 10f
                    barHeightsDp[i] = cur + (targetDp - cur) * (1f - exp(-dt * rate))
                }
                frameTick.intValue++
            }
        }
    }

    Canvas(modifier = modifier) {
        // Read frameTick solely inside DrawScope so recomposition/layout never run per frame
        frameTick.intValue
        val barW = 2.1.dp.toPx()
        val gap = 2.0.dp.toPx()
        val totalW = barW * 5f + gap * 4f
        val startX = (size.width - totalW) * 0.5f
        val centerY = size.height * 0.5f
        val barColor = if (isMuted) primaryColorState.value.copy(alpha = 0.65f) else primaryColorState.value
        val topColor = if (isMuted) secondaryColorState.value.copy(alpha = 0.65f) else lerp(barColor, Color.White, 0.26f)
        val radius = CornerRadius(barW * 0.5f, barW * 0.5f)
        val fillBrush = Brush.verticalGradient(
            colors = listOf(topColor, barColor),
            startY = 0f,
            endY = size.height
        )
        for (i in 0..4) {
            val hPx = barHeightsDp[i].dp.toPx().coerceIn(barW, size.height)
            val x = startX + i * (barW + gap)
            drawRoundRect(
                brush = fillBrush,
                topLeft = Offset(x, centerY - hPx * 0.5f),
                size = Size(barW, hPx),
                cornerRadius = radius
            )
        }
    }
}

@Composable
private fun LiveCapsuleSparkle(
    isPill: Boolean,
    isLiveVoiceActive: Boolean,
    isRunning: Boolean,
    sparklePulseScale: Float,
    sparklePulseAlpha: Float,
    modifier: Modifier = Modifier
) {
    val liveMode = isPill && isLiveVoiceActive
    val scaleState = remember { mutableFloatStateOf(1f) }
    val alphaState = remember { mutableFloatStateOf(1f) }
    if (liveMode) {
        val mutedFlow = remember {
            LiveVoiceSessionManager.state.map { it.isMuted }.distinctUntilChanged()
        }
        val isMuted by mutedFlow.collectAsStateWithLifecycle(
            initialValue = LiveVoiceSessionManager.state.value.isMuted
        )
        LaunchedEffect(isMuted) {
            var lastNs = 0L
            var t = 0f
            var smoothAmp = 0f
            while (true) {
                withFrameNanos { ns ->
                    val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    lastNs = ns
                    t += dt
                    val snap = LiveVoiceSessionManager.state.value
                    val rawAmp = when {
                        !snap.isActive || snap.isMuted -> 0f
                        snap.phase == LiveVoicePhase.SPEAKING -> snap.aiAmplitude.coerceIn(0f, 1f)
                        else -> snap.userAmplitude.coerceIn(0f, 1f)
                    }
                    val rate = if (rawAmp > smoothAmp) 16f else 7f
                    smoothAmp += (rawAmp - smoothAmp) * (1f - exp(-dt * rate))
                    val breath = 0.5f - 0.5f * cos(t * 2.1f)
                    if (isMuted) {
                        scaleState.floatValue = 0.96f
                        alphaState.floatValue = 0.55f
                    } else {
                        scaleState.floatValue = 1f + 0.035f * breath + 0.065f * smoothAmp
                        alphaState.floatValue = 0.90f + 0.10f * breath
                    }
                }
            }
        }
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                if (liveMode) {
                    val s = scaleState.floatValue
                    scaleX = s
                    scaleY = s
                    alpha = alphaState.floatValue
                } else if (isRunning) {
                    scaleX = sparklePulseScale
                    scaleY = sparklePulseScale
                    alpha = sparklePulseAlpha
                }
            },
        contentAlignment = Alignment.Center
    ) {
        GeminiSparkleIcon(size = if (isPill) 17.5.dp else 16.dp)
    }
}

@Composable
private fun OverlayLiveVoiceBar(
    isDark: Boolean,
    isEn: Boolean,
    overlayGlassBackdrop: SoftGlassBackdropState,
    serviceContext: Context
) {
    val c = agyColors()
    val liveVoice by LiveVoiceSessionManager.state.collectAsStateWithLifecycle()
    var overlayVoiceSec by remember(liveVoice.startedAtMs) { mutableIntStateOf(0) }
    LaunchedEffect(liveVoice.isActive, liveVoice.startedAtMs) {
        while (liveVoice.isActive && liveVoice.startedAtMs > 0L) {
            overlayVoiceSec = ((System.currentTimeMillis() - liveVoice.startedAtMs) / 1000L).toInt().coerceAtLeast(0)
            delay(1000L)
        }
    }
    val lvDotColor = liveVoicePalette(liveVoice.phase, liveVoice.isMuted).first
    val lvAmp = if (liveVoice.phase == LiveVoicePhase.SPEAKING) liveVoice.aiAmplitude else liveVoice.userAmplitude
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        HyperSoftGlassSurface(
            backdrop = overlayGlassBackdrop,
            isDark = isDark,
            baseBg = c.surface,
            shape = CircleShape,
            cornerRadiusDp = 19.dp,
            blurRadiusDp = 7.5.dp,
            accentTint = if (liveVoice.isMuted) c.red else null,
            accentStrength = if (liveVoice.isMuted) 0.24f else 0f,
            bodyVeilBoost = if (isDark) 0.14f else 0.16f,
            showAmbientShadow = false,
            transparentBackdrop = true,
            lensRefraction = 0.18f,
            onClick = { LiveVoiceSessionManager.toggleMute() },
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = if (liveVoice.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                contentDescription = if (liveVoice.isMuted) trUi("取消静音", "Unmute") else trUi("静音", "Mute"),
                tint = if (liveVoice.isMuted) c.red else c.textPrimary,
                modifier = Modifier.size(17.dp)
            )
        }
        HyperSoftGlassSurface(
            backdrop = overlayGlassBackdrop,
            isDark = isDark,
            baseBg = c.surface,
            shape = RoundedCornerShape(999.dp),
            cornerRadiusDp = 19.dp,
            blurRadiusDp = 7.5.dp,
            bodyVeilBoost = if (isDark) 0.14f else 0.16f,
            accentTint = null,
            accentStrength = 0f,
            showAmbientShadow = false,
            transparentBackdrop = true,
            lensRefraction = 0.18f,
            onClick = { AgyEngineService.requestFocusLiveVoiceSession() },
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                VoiceAmplitudeWaveform(
                    amplitude = lvAmp,
                    tint = lvDotColor
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = liveVoice.phaseLabel(isEn),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "%02d:%02d".format(overlayVoiceSec / 60, overlayVoiceSec % 60),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = c.textMuted,
                    maxLines = 1
                )
            }
        }
        HyperSoftGlassSurface(
            backdrop = overlayGlassBackdrop,
            isDark = isDark,
            baseBg = c.surface,
            shape = CircleShape,
            cornerRadiusDp = 19.dp,
            blurRadiusDp = 7.5.dp,
            bodyVeilBoost = if (isDark) 0.14f else 0.16f,
            showAmbientShadow = false,
            transparentBackdrop = true,
            lensRefraction = 0.18f,
            onClick = { LiveVoiceSessionManager.toggleSpeaker() },
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = if (liveVoice.isSpeakerOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.PhoneInTalk,
                contentDescription = if (liveVoice.isSpeakerOn) trUi("扬声器", "Speaker") else trUi("听筒", "Earpiece"),
                tint = c.textPrimary,
                modifier = Modifier.size(17.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color(0xFFEA4335))
                .clickable { AgyEngineService.requestStopLiveVoiceFromOverlay(serviceContext) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.CallEnd,
                contentDescription = trUi("挂断", "Hang up"),
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun CapsuleStatusIndicator(
    isRunning: Boolean,
    showDoneCheck: Boolean,
    accentColor: Color,
    idleColor: Color,
    doneColor: Color,
    modifier: Modifier = Modifier,
    isLiveVoice: Boolean = false
) {
    val stateKey = when {
        isLiveVoice -> 3
        isRunning -> 1
        showDoneCheck -> 2
        else -> 0
    }
    val energy by animateFloatAsState(
        targetValue = if (isRunning && !isLiveVoice) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
        label = "capsuleWaveEnergy"
    )
    val phase = rememberCapsuleWavePhase(active = !isLiveVoice && (isRunning || energy > 0.01f))

    AnimatedContent(
        targetState = stateKey,
        modifier = modifier.size(width = 19.dp, height = 16.dp),
        transitionSpec = {
            (scaleIn(
                initialScale = 0.65f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f)
            ) + fadeIn(tween(140))) togetherWith
                (scaleOut(
                    targetScale = 0.70f,
                    animationSpec = tween(110)
                ) + fadeOut(tween(100)))
        },
        label = "capsuleStatusSwap"
    ) { mode ->
        if (mode == 3) {
            LiveCapsuleVoiceprintCanvas(modifier = Modifier.fillMaxSize())
        } else if (mode == 2) {
            var started by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { started = true }
            val drawP by animateFloatAsState(
                targetValue = if (started) 1f else 0f,
                animationSpec = tween(durationMillis = 280, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)),
                label = "capsuleCheckStroke"
            )
            val checkPath = remember { Path() }
            val checkMeasure = remember { PathMeasure() }
            val checkSeg = remember { Path() }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val p = drawP.coerceIn(0f, 1f)
                if (p > 0.01f) {
                    val w = size.width
                    val h = size.height
                    checkPath.reset()
                    checkPath.moveTo(w * 0.16f, h * 0.52f)
                    checkPath.lineTo(w * 0.41f, h * 0.76f)
                    checkPath.lineTo(w * 0.84f, h * 0.25f)
                    checkMeasure.setPath(checkPath, forceClosed = false)
                    checkSeg.reset()
                    checkMeasure.getSegment(0f, checkMeasure.length * p, checkSeg, true)
                    drawPath(
                        path = checkSeg,
                        color = doneColor,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                    )
                }
            }
        } else {
            val barColor by androidx.compose.animation.animateColorAsState(
                targetValue = if (isRunning) accentColor else idleColor,
                animationSpec = tween(180),
                label = "capsuleBarColor"
            )
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val offsets = floatArrayOf(0f, 1.25f, 2.5f)
                val idleHeights = floatArrayOf(3.0f, 4.0f, 3.0f)
                val maxHeights = floatArrayOf(11.0f, 15.0f, 11.0f)
                for (i in 0..2) {
                    val wave = 0.5f - 0.5f * cos(phase + offsets[i])
                    val runningH = 3.6f + (maxHeights[i] - 3.6f) * wave
                    val hDp = idleHeights[i] + (runningH - idleHeights[i]) * energy
                    Box(
                        modifier = Modifier
                            .width(2.8.dp)
                            .height(hDp.dp)
                            .clip(CircleShape)
                            .background(barColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceAmplitudeWaveform(
    amplitude: Float,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val barCount = 15
    val latestAmp by rememberUpdatedState(amplitude.coerceIn(0f, 1f))
    val samples = remember { FloatArray(barCount) }
    val smoothed = remember { FloatArray(barCount) }
    var frameTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        var accumNs = 0L
        while (true) {
            withFrameNanos { nowNanos ->
                val dtNs = if (lastNanos == 0L) 16_000_000L else (nowNanos - lastNanos).coerceIn(1_000_000L, 64_000_000L)
                lastNanos = nowNanos
                accumNs += dtNs
                if (accumNs >= 45_000_000L) {
                    accumNs = 0L
                    // Ripple new microphone energy outward from the center for a natural symmetric voiceprint.
                    val mid = barCount / 2
                    for (i in 0 until mid) {
                        samples[i] = samples[i + 1]
                    }
                    for (i in barCount - 1 downTo mid + 1) {
                        samples[i] = samples[i - 1]
                    }
                    samples[mid] = latestAmp
                }
                val dtSec = dtNs / 1_000_000_000f
                val alpha = 1f - exp(-dtSec * 16f)
                for (i in 0 until barCount) {
                    val target = samples[i]
                    smoothed[i] = smoothed[i] + (target - smoothed[i]) * alpha
                }
                frameTick++
            }
        }
    }

    Canvas(
        modifier = modifier
            .width(86.dp)
            .height(18.dp)
    ) {
        @Suppress("UNUSED_EXPRESSION")
        frameTick
        val barW = 2.4.dp.toPx()
        val minH = 3.2.dp.toPx()
        val maxH = size.height.coerceAtLeast(minH)
        val totalBarW = barW * barCount
        val gap = if (barCount > 1) ((size.width - totalBarW) / (barCount - 1)).coerceAtLeast(0f) else 0f
        val radius = CornerRadius(barW * 0.5f, barW * 0.5f)
        val centerY = size.height * 0.5f
        for (i in 0 until barCount) {
            val env = 0.32f + 0.68f * sin(PI * (i + 0.5) / barCount).toFloat()
            val level = (smoothed[i] * env).coerceIn(0f, 1f)
            val h = minH + (maxH - minH) * level
            val x = i * (barW + gap)
            drawRoundRect(
                color = tint.copy(alpha = 0.45f + 0.55f * (0.35f + 0.65f * level)),
                topLeft = Offset(x, centerY - h * 0.5f),
                size = Size(barW, h),
                cornerRadius = radius
            )
        }
    }
}

private fun buildSmoothRoundedRectPath(
    path: Path,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    radiusPx: Float,
    smoothing: Float
) {
    path.reset()
    val w = right - left
    val h = bottom - top
    if (w <= 0.5f || h <= 0.5f) return
    val halfMin = minOf(w, h) * 0.5f
    val r = radiusPx.coerceIn(0f, halfMin)
    val midX = (left + right) * 0.5f
    if (r <= 0.5f) {
        path.moveTo(midX, top)
        path.lineTo(right, top)
        path.lineTo(right, bottom)
        path.lineTo(left, bottom)
        path.lineTo(left, top)
        path.close()
        return
    }
    val p = minOf(r * (1f + smoothing.coerceIn(0f, 1f)), halfMin)
    val sEff = ((p / r) - 1f).coerceIn(0f, 1f)
    if (sEff < 0.01f) {
        path.moveTo(midX, top)
        path.lineTo(right - r, top)
        path.arcTo(Rect(right - 2f * r, top, right, top + 2f * r), -90f, 90f, false)
        path.lineTo(right, bottom - r)
        path.arcTo(Rect(right - 2f * r, bottom - 2f * r, right, bottom), 0f, 90f, false)
        path.lineTo(left + r, bottom)
        path.arcTo(Rect(left, bottom - 2f * r, left + 2f * r, bottom), 90f, 90f, false)
        path.lineTo(left, top + r)
        path.arcTo(Rect(left, top, left + 2f * r, top + 2f * r), 180f, 90f, false)
        path.close()
        return
    }

    val thetaDeg = 45f * sEff
    val thetaRad = thetaDeg * (PI / 180.0)
    val sinT = sin(thetaRad).toFloat()
    val cosT = cos(thetaRad).toFloat()
    val halfTan = tan(thetaRad * 0.5).toFloat()
    val halfCos = cos(thetaRad * 0.5).toFloat()
    val arcSweepDeg = 90f - 2f * thetaDeg
    val qDist = r * (1f - halfTan)
    val l1 = (p - qDist).coerceAtLeast(0.01f)
    val cpDist = (0.75f * r * halfTan / (halfCos * halfCos)).coerceIn(0f, l1 * 0.95f)
    val qPlusCp = qDist + cpDist
    val a1 = r * (1f - sinT)
    val a2 = r * (1f - cosT)

    // Start at top-center clockwise so PathMeasure progress rings always begin at top-center.
    path.moveTo(midX, top)

    // Top-Right corner
    path.lineTo(right - p, top)
    path.cubicTo(
        right - qPlusCp, top,
        right - qDist, top,
        right - a1, top + a2
    )
    path.arcTo(Rect(right - 2f * r, top, right, top + 2f * r), -90f + thetaDeg, arcSweepDeg, false)
    path.cubicTo(
        right, top + qDist,
        right, top + qPlusCp,
        right, top + p
    )

    // Bottom-Right corner
    path.lineTo(right, bottom - p)
    path.cubicTo(
        right, bottom - qPlusCp,
        right, bottom - qDist,
        right - a2, bottom - a1
    )
    path.arcTo(Rect(right - 2f * r, bottom - 2f * r, right, bottom), thetaDeg, arcSweepDeg, false)
    path.cubicTo(
        right - qDist, bottom,
        right - qPlusCp, bottom,
        right - p, bottom
    )

    // Bottom-Left corner
    path.lineTo(left + p, bottom)
    path.cubicTo(
        left + qPlusCp, bottom,
        left + qDist, bottom,
        left + a1, bottom - a2
    )
    path.arcTo(Rect(left, bottom - 2f * r, left + 2f * r, bottom), 90f + thetaDeg, arcSweepDeg, false)
    path.cubicTo(
        left, bottom - qDist,
        left, bottom - qPlusCp,
        left, bottom - p
    )

    // Top-Left corner
    path.lineTo(left, top + p)
    path.cubicTo(
        left, top + qPlusCp,
        left, top + qDist,
        left + a2, top + a1
    )
    path.arcTo(Rect(left, top, left + 2f * r, top + 2f * r), 180f + thetaDeg, arcSweepDeg, false)
    path.cubicTo(
        left + qDist, top,
        left + qPlusCp, top,
        left + p, top
    )

    path.close()
}

private class SmoothRoundedCornerShape(
    private val cornerRadiusDp: Dp,
    private val smoothing: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val path = Path()
        buildSmoothRoundedRectPath(
            path = path,
            left = 0f,
            top = 0f,
            right = size.width,
            bottom = size.height,
            radiusPx = with(density) { cornerRadiusDp.toPx() },
            smoothing = smoothing
        )
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SmoothRoundedCornerShape) return false
        return cornerRadiusDp == other.cornerRadiusDp && smoothing == other.smoothing
    }

    override fun hashCode(): Int = 31 * cornerRadiusDp.hashCode() + smoothing.hashCode()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingOverlayCardRoot(
    visible: Boolean,
    displayState: OverlayDisplayState,
    expandUpward: Boolean,
    fillWindowHeight: Boolean,
    cardVisualWidthPx: Int,
    expandedWidthPx: Int,
    expandedCornerDp: Float,
    cardCenterOffsetPx: Float,
    maxRevealHeightPx: Int,
    crossWindowBlurEnabled: Boolean,
    onUpdateCrossBlur: (blurRadiusPx: Int, cornerRadiusPx: Float) -> Unit,
    onCardBoundsChanged: (left: Int, top: Int, right: Int, bottom: Int, cornerPx: Float) -> Unit,
    draftTextState: MutableState<String>,
    showAttachMenuState: MutableState<Boolean>,
    actionSheetSessionState: MutableState<SessionSummary?>,
    renameTargetSessionState: MutableState<SessionSummary?>,
    deleteTargetSessionState: MutableState<SessionSummary?>,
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
    onExitSession: () -> Unit,
    onTogglePinSession: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onDeleteSession: (String) -> Unit
) {
    val snap by LiveTaskStateHolder.state.collectAsStateWithLifecycle()
    val pendingSshConfirm by SshConfirmBridge.pendingRequest.collectAsStateWithLifecycle()
    val isMainForeground by UiForegroundGuard.isMainScreenForeground.collectAsStateWithLifecycle()
    val appLang by AppI18n.languageFlow.collectAsStateWithLifecycle()
    val isRecording by AudioCaptureHelper.isRecording.collectAsStateWithLifecycle()
    val elapsedMs by AudioCaptureHelper.elapsedMs.collectAsStateWithLifecycle()
    val amplitude by AudioCaptureHelper.amplitude.collectAsStateWithLifecycle()
    val isLiveVoiceActive by remember {
        LiveVoiceSessionManager.state.map { it.isActive }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = LiveVoiceSessionManager.state.value.isActive)
    val isEn = isAppEn()
    val themeMode = prefs.themeMode
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    val renameFocusRequester = remember { FocusRequester() }

    var dragCancelVoice by remember { mutableStateOf(false) }
    var draftText by draftTextState
    var draftFieldValue by remember {
        mutableStateOf(TextFieldValue(draftText, TextRange(draftText.length)))
    }
    LaunchedEffect(draftText) {
        if (draftFieldValue.text != draftText) {
            draftFieldValue = TextFieldValue(draftText, TextRange(draftText.length))
        }
    }
    val activeSlashToken = remember(draftFieldValue, keyboardMode) {
        if (!keyboardMode) null else extractActiveSlashToken(draftFieldValue)
    }
    val filteredSlashCommands = remember(activeSlashToken, snap.slashCommands) {
        val token = activeSlashToken ?: return@remember emptyList()
        val q = token.query
        snap.slashCommands.filter {
            q.isEmpty() ||
                it.name.contains(q, ignoreCase = true) ||
                it.description.contains(q, ignoreCase = true)
        }
    }
    var cachedOverlayElicitation by remember { mutableStateOf<ElicitationRequest?>(null) }
    LaunchedEffect(snap.pendingElicitation) {
        if (snap.pendingElicitation != null) cachedOverlayElicitation = snap.pendingElicitation
    }
    var cachedOverlayPlanApproval by remember { mutableStateOf<PlanApprovalState?>(null) }
    LaunchedEffect(snap.pendingPlanApproval) {
        if (snap.pendingPlanApproval != null) cachedOverlayPlanApproval = snap.pendingPlanApproval
    }
    var cachedOverlaySshConfirm by remember { mutableStateOf<SshConfirmRequest?>(null) }
    LaunchedEffect(pendingSshConfirm) {
        if (pendingSshConfirm != null) cachedOverlaySshConfirm = pendingSshConfirm
    }
    var showAttachMenu by showAttachMenuState
    var actionSheetSession by actionSheetSessionState
    var cachedActionSession by remember { mutableStateOf<SessionSummary?>(null) }
    var renameTargetSession by renameTargetSessionState
    var cachedRenameSession by remember { mutableStateOf<SessionSummary?>(null) }
    var deleteTargetSession by deleteTargetSessionState
    var cachedDeleteSession by remember { mutableStateOf<SessionSummary?>(null) }
    LaunchedEffect(actionSheetSession) { if (actionSheetSession != null) cachedActionSession = actionSheetSession }
    LaunchedEffect(renameTargetSession) { if (renameTargetSession != null) cachedRenameSession = renameTargetSession }
    LaunchedEffect(deleteTargetSession) { if (deleteTargetSession != null) cachedDeleteSession = deleteTargetSession }

    val isPill = displayState == OverlayDisplayState.COLLAPSED_PILL
    val isExpanded = displayState == OverlayDisplayState.EXPANDED
    val hasActiveSession = snap.messages.isNotEmpty() || snap.isLoadingSession
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = snap.messages.size)
    val sessionPickerListState = rememberLazyListState()
    val bottomThresholdPx = with(density) { 36.dp.roundToPx() }
    var followBottom by remember { mutableStateOf(true) }
    var userInteractedScroll by remember { mutableStateOf(false) }
    var lastUserMsgId by remember {
        mutableStateOf(snap.messages.lastOrNull { it is ChatMessage.UserMessage }?.id)
    }

    LaunchedEffect(pendingSshConfirm?.id, isMainForeground, isPill, visible) {
        if (visible && isPill && pendingSshConfirm != null && !isMainForeground) {
            onDisplayStateChange(OverlayDisplayState.EXPANDED)
        }
    }

    LaunchedEffect(isPill, visible) {
        if (isPill || !visible) {
            showAttachMenu = false
            if (renameTargetSession != null) onKeyboardFocusChange(false)
            actionSheetSession = null
            renameTargetSession = null
            deleteTargetSession = null
        }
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

    val isUserDraggingList by listState.interactionSource.collectIsDraggedAsState()
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    val isOverlaySmoothActive = snap.isRunning || isLiveVoiceActive
    var overlaySmoothTail by remember { mutableStateOf(false) }
    LaunchedEffect(isOverlaySmoothActive) {
        if (isOverlaySmoothActive) {
            overlaySmoothTail = true
        } else {
            delay(550L)
            overlaySmoothTail = false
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
                        isProgrammaticScroll = true
                        try {
                            listState.scrollToItem(total - 1, Int.MAX_VALUE)
                        } finally {
                            isProgrammaticScroll = false
                        }
                    }
                }
            }
    }

    // Smooth exponential bottom glide during streaming / live voice (plus brief drain tail)
    LaunchedEffect(listState, isExpanded, hasActiveSession, followBottom, isOverlaySmoothActive, overlaySmoothTail) {
        if (!isExpanded || !hasActiveSession || !followBottom) return@LaunchedEffect
        if (!isOverlaySmoothActive && !overlaySmoothTail) return@LaunchedEffect
        var lastFrameNs = 0L
        while (true) {
            var dtSec = 0.016f
            withFrameNanos { ns ->
                if (lastFrameNs != 0L) {
                    dtSec = ((ns - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                }
                lastFrameNs = ns
            }
            if (isUserDraggingList || !followBottom) continue
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total <= 0) continue
            val lastVis = info.visibleItemsInfo.lastOrNull() ?: continue
            if (lastVis.index >= total - 1) {
                val overflowPx = (lastVis.offset + lastVis.size - info.viewportEndOffset).toFloat()
                if (overflowPx > 0.75f) {
                    val factor = 1f - kotlin.math.exp(-14f * dtSec)
                    val step = maxOf(1.5f, overflowPx * factor).coerceAtMost(overflowPx)
                    isProgrammaticScroll = true
                    try {
                        listState.scrollBy(step)
                    } finally {
                        isProgrammaticScroll = false
                    }
                }
            } else {
                val step = maxOf(24f, info.viewportSize.height * 0.28f * (dtSec / 0.016f))
                isProgrammaticScroll = true
                try {
                    listState.scrollBy(step)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }
    }

    // Keep pinned to the bottom for non-streaming jumps (expanding card, tool cards toggling, etc.)
    LaunchedEffect(listState, isExpanded, hasActiveSession, isOverlaySmoothActive, overlaySmoothTail) {
        if (!isExpanded || !hasActiveSession || isOverlaySmoothActive || overlaySmoothTail) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVis = info.visibleItemsInfo.lastOrNull()
            val tailDist = lastVis?.let { (it.offset + it.size) - info.viewportEndOffset } ?: 0
            Triple(info.totalItemsCount, listState.canScrollForward, lastVis?.index to tailDist)
        }
            .distinctUntilChanged()
            .collect { (total, canScrollFwd, _) ->
                if (followBottom && !listState.isScrollInProgress && !isProgrammaticScroll && total > 0 && canScrollFwd) {
                    isProgrammaticScroll = true
                    try {
                        listState.scrollToItem(total - 1, Int.MAX_VALUE)
                    } finally {
                        isProgrammaticScroll = false
                    }
                }
            }
    }

    LaunchedEffect(keyboardFocused, renameTargetSession != null) {
        if (keyboardFocused) {
            delay(80L)
            if (renameTargetSession != null) {
                runCatching { renameFocusRequester.requestFocus() }
            } else {
                runCatching { inputFocusRequester.requestFocus() }
            }
            runCatching { keyboardController?.show() }
        } else {
            runCatching { keyboardController?.hide() }
        }
    }

    fun submitTypedText() {
        val clean = draftText.trim()
        if (clean.isEmpty() && snap.attachedImages.isEmpty() && snap.attachedFiles.isEmpty() && snap.quotedSnippets.isEmpty()) return
        draftText = ""
        showAttachMenu = false
        followBottom = true
        onSendText(clean)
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
        if (isExpanded && total > 0 && followBottom && !listState.isScrollInProgress &&
            (userSentNew || (!isOverlaySmoothActive && !overlaySmoothTail))
        ) {
            isProgrammaticScroll = true
            try {
                listState.scrollToItem(total - 1, Int.MAX_VALUE)
            } finally {
                isProgrammaticScroll = false
            }
        }
    }
    LaunchedEffect(snap.overlayFeedback) {
        if (snap.overlayFeedback.isNotBlank()) {
            android.widget.Toast.makeText(
                serviceContext,
                snap.overlayFeedback,
                android.widget.Toast.LENGTH_SHORT
            ).show()
            LiveTaskStateHolder.setOverlayFeedback("")
        }
    }

    val isNonGemini = remember(snap.activeModelName) {
        val m = snap.activeModelName.lowercase()
        m.isNotBlank() && !m.contains("gemini") && (m.contains("claude") || m.contains("opus") || m.contains("sonnet"))
    }

    fun startVoice() {
        if (LiveVoiceSessionManager.state.value.isActive) {
            android.widget.Toast.makeText(
                serviceContext,
                AppI18n.tr("请先挂断实时语音", "Hang up live voice first"),
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (!AudioCaptureHelper.hasRecordPermission(serviceContext)) {
            onRequestMicPermission()
            return
        }
        val res = AudioCaptureHelper.startRecording(serviceContext) { autoAudio ->
            onSendAudio(autoAudio)
        }
        res.onSuccess {
            dragCancelVoice = false
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }.onFailure { e ->
            android.widget.Toast.makeText(
                serviceContext,
                e.message ?: AppI18n.tr("录音启动失败", "Failed to start recording"),
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun finishAndSendVoice() {
        val res = AudioCaptureHelper.stopAndBuildWav(serviceContext)
        res.onSuccess { audio ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSendAudio(audio)
        }
    }

    fun cancelVoice() {
        AudioCaptureHelper.cancelRecording()
        dragCancelVoice = false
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
            animationSpec = if (isResizing) snap() else tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardWidth"
        )
        val animatedCenterOffsetPxRaw by animateFloatAsState(
            targetValue = cardCenterOffsetPx,
            animationSpec = if (isResizing) snap() else tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardCenterOffset"
        )
        val effectiveWidthDp = if (isResizing) targetWidthDp else animatedWidthDpRaw
        val effectiveCenterOffsetPx = if (isResizing) 0f else animatedCenterOffsetPxRaw
        val cornerExtraPad = ((expandedCornerDp - 24f) * 0.24f).coerceIn(0f, 6f)
        val expandedStartEndPad = 12f + cornerExtraPad
        val expandedTopPad = 10f + cornerExtraPad * 0.7f
        val expandedBottomPad = 13f + cornerExtraPad * 0.6f
        val contentInnerWidthDp = with(density) {
            val basePx = if (isResizing) cardVisualWidthPx else expandedWidthPx.coerceAtLeast(cardVisualWidthPx)
            (basePx.coerceAtLeast(1).toDp() - (4f + expandedStartEndPad * 2f).dp).coerceAtLeast(180.dp)
        }
        val animatedCornerDp by animateDpAsState(
            targetValue = if (isPill) 17.dp else expandedCornerDp.dp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardCorner"
        )
        val animatedCornerSmoothing by animateFloatAsState(
            targetValue = if (isPill) 0f else 0.60f,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardCornerSmooth"
        )
        val animatedTopPadDp by animateDpAsState(
            targetValue = if (isPill) 0.dp else expandedTopPad.dp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardTopPad"
        )
        val animatedBottomPadDp by animateDpAsState(
            targetValue = if (isPill) 0.dp else expandedBottomPad.dp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardBottomPad"
        )
        val animatedStartPadDp by animateDpAsState(
            targetValue = if (isPill) 13.dp else expandedStartEndPad.dp,
            animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
            label = "overlayCardStartPad"
        )
        val animatedEndPadDp by animateDpAsState(
            targetValue = if (isPill) 13.dp else expandedStartEndPad.dp,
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
        val (sparklePulseScale, sparklePulseAlpha) = rememberSparklePulse(active = snap.isRunning)

        var wasRunning by remember { mutableStateOf(snap.isRunning) }
        var showDoneCheck by remember { mutableStateOf(false) }
        LaunchedEffect(snap.isRunning, snap.shortStatus) {
            val isDoneNow = snap.shortStatus == "回答完毕" || snap.shortStatus == "Done"
            if (snap.isRunning) {
                wasRunning = true
                showDoneCheck = false
            } else if (wasRunning && isDoneNow) {
                wasRunning = false
                showDoneCheck = true
                delay(1900L)
                showDoneCheck = false
            } else {
                wasRunning = false
            }
        }

        val islandEnterEase = remember { CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f) }
        val islandFadeEase = remember { CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f) }
        val islandExitEase = remember { CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f) }

        val slideDir = if (expandUpward) 1 else -1
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fillWindowHeight) Modifier.fillMaxHeight() else Modifier),
            enter = scaleIn(
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(0.5f, if (expandUpward) 1f else 0f),
                animationSpec = tween(durationMillis = 280, easing = islandEnterEase)
            ) + slideInVertically(
                initialOffsetY = { slideDir * with(density) { 12.dp.roundToPx() } },
                animationSpec = tween(durationMillis = 280, easing = islandEnterEase)
            ) + fadeIn(tween(durationMillis = 220, easing = islandFadeEase)),
            exit = scaleOut(
                targetScale = 0.92f,
                transformOrigin = TransformOrigin(0.5f, if (expandUpward) 1f else 0f),
                animationSpec = tween(durationMillis = 170, easing = islandExitEase)
            ) + slideOutVertically(
                targetOffsetY = { slideDir * with(density) { 10.dp.roundToPx() } },
                animationSpec = tween(durationMillis = 170, easing = islandExitEase)
            ) + fadeOut(tween(durationMillis = 150))
        ) {
            var activeResizeEdge by remember { mutableStateOf<OverlayResizeEdge?>(null) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (fillWindowHeight) Modifier.fillMaxHeight() else Modifier),
                contentAlignment = if (expandUpward) Alignment.BottomCenter else Alignment.TopCenter
            ) {
            val cardShape = remember(animatedCornerDp, animatedCornerSmoothing) {
                SmoothRoundedCornerShape(animatedCornerDp, animatedCornerSmoothing)
            }
            val overlayGlassBackdrop = rememberSoftGlassBackdropState()
            val overlaySelectionToolbarHost = remember { SelectionToolbarOverlayState() }
            val wantsCrossBlur = crossWindowBlurEnabled && visible && !isExpandingToFull &&
                (isExpanded || fillWindowHeight || morphProgress > 0.005f)
            val targetCrossBlurPx = if (wantsCrossBlur) with(density) { 22.dp.toPx().roundToInt() } else 0
            LaunchedEffect(targetCrossBlurPx, animatedCornerDp, isPill) {
                val cornerPx = with(density) { (animatedCornerDp.toPx() * if (isPill) 1f else 1.02f) }
                onUpdateCrossBlur(targetCrossBlurPx, cornerPx)
            }
            val animatedOuterPadDp by animateDpAsState(
                targetValue = if (isPill) 2.dp else 0.dp,
                animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
                label = "overlayOuterPad"
            )
            val cardBaseColor by androidx.compose.animation.animateColorAsState(
                targetValue = if (isPill && isDark) Color(0xFF0A0A0A) else c.surface,
                animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
                label = "overlayCardBaseColor"
            )
            val cardSurfaceAlpha by animateFloatAsState(
                targetValue = when {
                    isPill -> 1f
                    crossWindowBlurEnabled -> if (isDark) 0.76f else 0.82f
                    else -> if (isDark) 0.94f else 0.96f
                },
                animationSpec = tween(durationMillis = morphDurationMs, easing = crispEase),
                label = "overlayCardSurfaceAlpha"
            )
            val cardFillColor = cardBaseColor.copy(alpha = cardSurfaceAlpha)
            val resizeBorderAlpha by animateFloatAsState(
                targetValue = if (activeResizeEdge != null && !isPill) 1f else 0f,
                animationSpec = tween(durationMillis = 140, easing = AgyMotion.StrongEaseOut),
                label = "overlayResizeBorderAlpha"
            )
            Surface(
                shape = cardShape,
                color = cardFillColor,
                shadowElevation = 0.dp,
                border = if (resizeBorderAlpha > 0.01f && !isPill) {
                    BorderStroke(1.2.dp, c.accent.copy(alpha = 0.55f * resizeBorderAlpha))
                } else {
                    null
                },
                modifier = Modifier
                    .then(
                        if (cardVisualWidthPx > 0) Modifier.width(effectiveWidthDp) else Modifier.fillMaxWidth()
                    )
                    .graphicsLayer {
                        translationX = effectiveCenterOffsetPx
                        alpha = if (isExpandingToFull) 0.99f else 1f
                    }
                    .padding(animatedOuterPadDp)
                    .onGloballyPositioned { coords ->
                        val b = coords.boundsInWindow()
                        val cornerPx = with(density) { (animatedCornerDp.toPx() * if (isPill) 1f else 1.02f) }
                        onCardBoundsChanged(
                            ceil(b.left).toInt(),
                            ceil(b.top).toInt(),
                            floor(b.right).toInt(),
                            floor(b.bottom).toInt(),
                            cornerPx
                        )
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
                            // Subtle 0.65dp 135-degree hairline specular rim on the outer glass card
                            val w = size.width
                            val h = size.height
                            if (w > 4f && h > 4f && resizeBorderAlpha < 0.99f) {
                                val rimW = 0.65.dp.toPx()
                                val inset = rimW * 0.5f
                                val rad = (animatedCornerDp.toPx() - inset).coerceIn(0f, minOf(w, h) * 0.5f)
                                val rimFade = (1f - resizeBorderAlpha).coerceIn(0f, 1f)
                                if (rimFade > 0.01f) {
                                    val rimColors = if (isPill) {
                                        val cEdge = if (isDark) Color.White.copy(alpha = 0.10f * rimFade) else Color.Black.copy(alpha = 0.08f * rimFade)
                                        listOf(cEdge, cEdge)
                                    } else if (isDark) {
                                        listOf(
                                            Color.White.copy(alpha = 0.20f * rimFade),
                                            Color.White.copy(alpha = 0.04f * rimFade),
                                            Color.White.copy(alpha = 0.10f * rimFade)
                                        )
                                    } else {
                                        listOf(
                                            Color.White.copy(alpha = 0.82f * rimFade),
                                            Color(0x309EB0C8).copy(alpha = 0.19f * rimFade),
                                            Color.White.copy(alpha = 0.50f * rimFade)
                                        )
                                    }
                                    drawRoundRect(
                                        brush = Brush.linearGradient(
                                            colors = rimColors,
                                            start = Offset.Zero,
                                            end = Offset(w, h)
                                        ),
                                        topLeft = Offset(inset, inset),
                                        size = Size((w - rimW).coerceAtLeast(1f), (h - rimW).coerceAtLeast(1f)),
                                        cornerRadius = CornerRadius(rad, rad),
                                        style = Stroke(width = rimW)
                                    )
                                }
                            }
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
                                    buildSmoothRoundedRectPath(
                                        path = holdRingPath,
                                        left = left,
                                        top = top,
                                        right = right,
                                        bottom = bottom,
                                        radiusPx = rad,
                                        smoothing = animatedCornerSmoothing
                                    )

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
                val headerBar: @Composable () -> Unit = {
                    // Clean draggable header bar: instant single-tap toggles collapse/expand, double-tap opens full app, hold closes
                    var headerRootOffset by remember { mutableStateOf(Offset.Zero) }
                    val latestOnHeaderTap by rememberUpdatedState(onHeaderTap)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (expandUpward) Modifier.padding(bottom = animatedTopPadDp)
                                else Modifier.padding(top = animatedTopPadDp)
                            )
                            .heightIn(min = if (isPill) 34.dp else 28.dp)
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
                    ) {
                        LiveCapsuleSparkle(
                            isPill = isPill,
                            isLiveVoiceActive = isLiveVoiceActive,
                            isRunning = snap.isRunning,
                            sparklePulseScale = sparklePulseScale,
                            sparklePulseAlpha = sparklePulseAlpha,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = if (isPill) 0.dp else 2.dp)
                        )
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isPill,
                            enter = fadeIn(tween(140)),
                            exit = fadeOut(tween(90)),
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            CapsuleStatusIndicator(
                                isRunning = snap.isRunning || isLiveVoiceActive,
                                showDoneCheck = showDoneCheck && !isLiveVoiceActive,
                                accentColor = c.accent,
                                idleColor = c.textSecondary.copy(alpha = 0.52f),
                                doneColor = c.green,
                                isLiveVoice = isLiveVoiceActive
                            )
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isExpanded && hasActiveSession,
                            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.78f, animationSpec = tween(160)),
                            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.78f, animationSpec = tween(120)),
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            HyperSoftGlassSurface(
                                backdrop = overlayGlassBackdrop,
                                isDark = isDark,
                                baseBg = c.surface,
                                shape = CircleShape,
                                cornerRadiusDp = 15.dp,
                                blurRadiusDp = 7.5.dp,
                                bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                showAmbientShadow = false,
                                transparentBackdrop = true,
                                lensRefraction = 0.18f,
                                onClick = onExitSession,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = trUi("退出会话", "Exit session"),
                                    tint = c.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                val expandedDeck: @Composable () -> Unit = {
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
                                        val yOffset = if (expandUpward) shownH - targetH else 0
                                        placeable.placeRelative(0, yOffset)
                                    }
                                },
                            contentAlignment = if (expandUpward) Alignment.BottomCenter else Alignment.TopCenter
                        ) {
                        Column(
                            modifier = Modifier
                                .requiredWidth(contentInnerWidthDp)
                                .graphicsLayer { alpha = revealContentAlpha }
                        ) {
                            if (!expandUpward) Spacer(Modifier.height(6.dp))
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
                            var bottomDeckHeightPx by remember { mutableIntStateOf(0) }
                            val bottomDeckHeightDp = if (bottomDeckHeightPx > 0) {
                                with(density) { bottomDeckHeightPx.toDp() }
                            } else {
                                50.dp
                            }
                            var cachedChatMessages by remember { mutableStateOf(snap.messages) }
                            if (snap.messages.isNotEmpty()) {
                                cachedChatMessages = snap.messages
                            }
                            val hasOverlayPromptCard = snap.pendingElicitation != null || snap.pendingPlanApproval != null
                            val effectiveChatMaxHeightDp = if (hasOverlayPromptCard) {
                                (chatMaxHeightDp * 0.54f).coerceAtLeast(104f)
                            } else {
                                chatMaxHeightDp
                            }
                            Box(modifier = Modifier.fillMaxWidth()) {
                            CompositionLocalProvider(LocalSelectionToolbarHost provides overlaySelectionToolbarHost) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.fillMaxWidth()) {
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
                                        val displayMessages = if (snap.messages.isNotEmpty()) snap.messages else cachedChatMessages
                                        val lastAssistantId = displayMessages.lastOrNull { it is ChatMessage.AssistantMessage }?.id
                                        LazyColumn(
                                            state = listState,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            contentPadding = PaddingValues(
                                                top = 6.dp,
                                                bottom = if (hasOverlayPromptCard) 8.dp else bottomDeckHeightDp + 16.dp
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 84.dp, max = effectiveChatMaxHeightDp.dp)
                                                .onGloballyPositioned { coords ->
                                                    if (coords.size.height > 0 && pageState == bodyPageState) {
                                                        lastStableBodyHeightPx = coords.size.height
                                                    }
                                                }
                                                .nestedScroll(followScrollConnection)
                                                .then(
                                                    if (pageState == bodyPageState) {
                                                        Modifier.softGlassBackdropSourceWithMask(overlayGlassBackdrop) {
                                                            val h = size.height.coerceAtLeast(1f)
                                                            val topFrac = (18.dp.toPx() / h).coerceIn(0f, 0.25f)
                                                            val rawDeckPx = if (bottomDeckHeightPx > 0) bottomDeckHeightPx.toFloat() else 46.dp.toPx()
                                                            val deckPx = if (hasOverlayPromptCard) 0f else rawDeckPx.coerceAtMost(h * 0.45f)
                                                            val fadeStart = ((h - deckPx - 14.dp.toPx()) / h).coerceIn(topFrac + 0.05f, 0.94f)
                                                            val fadeEnd = ((h - deckPx + 4.dp.toPx()) / h).coerceIn(fadeStart, 1f)
                                                            val edgeTop = Color.Black.copy(alpha = 1f - 0.88f * topFadeAlpha)
                                                            if (hasOverlayPromptCard) {
                                                                drawRect(
                                                                    brush = Brush.verticalGradient(
                                                                        0f to edgeTop,
                                                                        topFrac to Color.Black,
                                                                        1f to Color.Black
                                                                    ),
                                                                    blendMode = BlendMode.DstIn
                                                                )
                                                            } else {
                                                                drawRect(
                                                                    brush = Brush.verticalGradient(
                                                                        0f to edgeTop,
                                                                        topFrac to Color.Black,
                                                                        fadeStart to Color.Black,
                                                                        fadeEnd to Color.Transparent,
                                                                        1f to Color.Transparent
                                                                    ),
                                                                    blendMode = BlendMode.DstIn
                                                                )
                                                            }
                                                        }
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .pointerInput(Unit) {
                                                    // Keep touch sequence attached inside the card body even on sparse gaps
                                                }
                                        ) {
                                            items(displayMessages, key = { it.id }) { msg ->
                                                when (msg) {
                                                    is ChatMessage.UserMessage -> UserMessageBubble(
                                                        msg = msg,
                                                        onQuote = { text ->
                                                            AgyEngineService.addQuotedSnippetFromOverlay(text, "user")
                                                            onKeyboardModeChange(true)
                                                            onKeyboardFocusChange(true)
                                                        },
                                                        onSideAsk = null
                                                    )
                                                    is ChatMessage.AssistantMessage -> AssistantMessageCard(
                                                        msg = msg,
                                                        canRetry = false,
                                                        onRetry = {},
                                                        defaultExpandTimeline = false,
                                                        autoExpandThinking = snap.autoExpandThinking,
                                                        showActionRow = false,
                                                        executionMode = snap.executionMode,
                                                        sessionId = snap.currentSessionId,
                                                        isLiveStreamingVoice = isLiveVoiceActive && msg.id == lastAssistantId,
                                                        liveFocusText = if (msg.id == lastAssistantId && msg.isStreaming) snap.focusText else "",
                                                        fallbackPlanItems = if (msg.id == lastAssistantId) snap.planItems else emptyList(),
                                                        onQuote = { text ->
                                                            AgyEngineService.addQuotedSnippetFromOverlay(text, "assistant")
                                                            onKeyboardModeChange(true)
                                                            onKeyboardFocusChange(true)
                                                        },
                                                        onSideAsk = null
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
                                                .height(lockedLoadingHeightDp)
                                                .padding(bottom = bottomDeckHeightDp),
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
                                                LazyColumn(
                                                    state = sessionPickerListState,
                                                    verticalArrangement = Arrangement.spacedBy(0.dp),
                                                    contentPadding = PaddingValues(top = 2.dp, bottom = bottomDeckHeightDp + 16.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .weight(1f, fill = false)
                                                        .then(
                                                            if (pageState == bodyPageState) {
                                                                Modifier.softGlassBackdropSourceWithMask(overlayGlassBackdrop) {
                                                                    val h = size.height.coerceAtLeast(1f)
                                                                    val topFrac = (18.dp.toPx() / h).coerceIn(0f, 0.25f)
                                                                    val rawDeckPx = if (bottomDeckHeightPx > 0) bottomDeckHeightPx.toFloat() else 46.dp.toPx()
                                                                    val deckPx = if (hasOverlayPromptCard) 0f else rawDeckPx.coerceAtMost(h * 0.45f)
                                                                    val fadeStart = ((h - deckPx - 14.dp.toPx()) / h).coerceIn(topFrac + 0.05f, 0.94f)
                                                                    val fadeEnd = ((h - deckPx + 4.dp.toPx()) / h).coerceIn(fadeStart, 1f)
                                                                    val edgeTop = Color.Black.copy(alpha = 1f - 0.88f * pickerTopFade)
                                                                    drawRect(
                                                                        brush = Brush.verticalGradient(
                                                                            0f to edgeTop,
                                                                            topFrac to Color.Black,
                                                                            fadeStart to Color.Black,
                                                                            fadeEnd to Color.Transparent,
                                                                            1f to Color.Transparent
                                                                        ),
                                                                        blendMode = BlendMode.DstIn
                                                                    )
                                                                }
                                                            } else {
                                                                Modifier
                                                            }
                                                        )
                                                ) {
                                                    items(snap.sessions, key = { it.sessionId }) { session ->
                                                        val dirName = session.cwd.trimEnd('/').substringAfterLast('/')
                                                        val meta = listOfNotNull(
                                                            dirName.takeIf { it.isNotBlank() },
                                                            session.updatedAt?.take(16)?.replace('T', ' ')?.takeIf { it.isNotBlank() }
                                                        ).joinToString(" · ")
                                                        val isSessionLiveVoice = session.sessionId in snap.liveVoiceSessionIds
                                                        val isSessionRunning = session.sessionId in snap.runningSessionIds
                                                        val isSessionUnreadCompleted = session.sessionId in snap.unreadCompletedSessionIds
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .animateItem(
                                                                    placementSpec = spring(dampingRatio = 0.80f, stiffness = 360f)
                                                                )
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
                                                                .combinedClickable(
                                                                    onClick = { onSelectSession(session) },
                                                                    onLongClick = {
                                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                        actionSheetSession = session
                                                                    }
                                                                )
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
                                                            SessionStatusIndicator(
                                                                isLiveVoice = isSessionLiveVoice,
                                                                isRunning = isSessionRunning,
                                                                isUnreadCompleted = isSessionUnreadCompleted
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
                            // Plan approval & /grill-me elicitation cards positioned cleanly below chat & above bottom deck
                            AnimatedVisibility(
                                visible = snap.pendingPlanApproval != null,
                                enter = expandVertically(
                                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                                    expandFrom = Alignment.Top,
                                    clip = true
                                ) + fadeIn(tween(150)),
                                exit = shrinkVertically(
                                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                                    shrinkTowards = Alignment.Top,
                                    clip = true
                                ) + fadeOut(tween(110))
                            ) {
                                val activeApproval = snap.pendingPlanApproval ?: cachedOverlayPlanApproval
                                activeApproval?.let { approval ->
                                    PlanApprovalCard(
                                        summary = approval.summary,
                                        compact = true,
                                        onApprove = { AgyEngineService.approvePlanFromOverlay() },
                                        onRevise = { AgyEngineService.dismissPlanApprovalFromOverlay() },
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                }
                            }
                            AnimatedVisibility(
                                visible = snap.pendingElicitation != null,
                                enter = expandVertically(
                                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                                    expandFrom = Alignment.Top,
                                    clip = true
                                ) + fadeIn(tween(150)),
                                exit = shrinkVertically(
                                    animationSpec = AgyMotion.AppleExpandSizeSpring,
                                    shrinkTowards = Alignment.Top,
                                    clip = true
                                ) + fadeOut(tween(110))
                            ) {
                                val activeReq = snap.pendingElicitation ?: cachedOverlayElicitation
                                activeReq?.let { req ->
                                    ElicitationComposerCard(
                                        req = req,
                                        compact = true,
                                        textInputFocusable = keyboardFocused,
                                        onRequestTextInputFocus = { onKeyboardFocusChange(true) },
                                        onSubmit = { content ->
                                            onKeyboardFocusChange(false)
                                            AgyEngineService.respondElicitationFromOverlay(req.rpcId, "accept", content)
                                        },
                                        onCancel = {
                                            onKeyboardFocusChange(false)
                                            AgyEngineService.respondElicitationFromOverlay(req.rpcId, "cancel", emptyMap())
                                        },
                                        backdrop = overlayGlassBackdrop,
                                        isDark = isDark,
                                        baseBg = c.surface,
                                        transparentBackdrop = true,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                            if (hasOverlayPromptCard) {
                                Spacer(Modifier.height(bottomDeckHeightDp + 8.dp))
                            }
                            }
                            }
                            // Floating Liquid Glass bottom deck over scrolling chat/session backdrop
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .onSizeChanged { bottomDeckHeightPx = it.height }
                            ) {
                    // Slash command auto-popup above the floating input bar when typing /
                    AnimatedVisibility(
                        visible = keyboardMode && filteredSlashCommands.isNotEmpty(),
                        enter = expandVertically(
                            animationSpec = AgyMotion.AppleExpandSizeSpring,
                            expandFrom = Alignment.Top,
                            clip = true
                        ) + fadeIn(tween(140)),
                        exit = shrinkVertically(
                            animationSpec = AgyMotion.AppleExpandSizeSpring,
                            shrinkTowards = Alignment.Top,
                            clip = true
                        ) + fadeOut(tween(100))
                    ) {
                        val overlaySlashState = rememberLazyListState()
                        val oSlashTopFade by animateFloatAsState(
                            targetValue = if (overlaySlashState.canScrollBackward) 1f else 0f,
                            animationSpec = tween(140),
                            label = "overlaySlashTopFade"
                        )
                        val oSlashBotFade by animateFloatAsState(
                            targetValue = if (overlaySlashState.canScrollForward) 1f else 0f,
                            animationSpec = tween(140),
                            label = "overlaySlashBotFade"
                        )
                        HyperSoftGlassSurface(
                            backdrop = overlayGlassBackdrop,
                            isDark = isDark,
                            baseBg = c.surface,
                            shape = RoundedCornerShape(16.dp),
                            cornerRadiusDp = 16.dp,
                            blurRadiusDp = 7.5.dp,
                            bodyVeilBoost = if (isDark) 0.16f else 0.18f,
                            transparentBackdrop = true,
                            lensRefraction = 0.18f,
                            showAmbientShadow = false,
                            contentAlignment = Alignment.TopStart,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            LazyColumn(
                                state = overlaySlashState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 136.dp)
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                    .drawWithContent {
                                        drawContent()
                                        val h = size.height
                                        if (h > 4f) {
                                            val fadePx = 14.dp.toPx().coerceAtMost(h * 0.28f)
                                            if (oSlashTopFade > 0.01f) {
                                                drawRect(
                                                    brush = Brush.verticalGradient(
                                                        listOf(Color.Black.copy(alpha = 1f - oSlashTopFade), Color.Black),
                                                        startY = 0f,
                                                        endY = fadePx
                                                    ),
                                                    topLeft = Offset.Zero,
                                                    size = Size(size.width, fadePx),
                                                    blendMode = BlendMode.DstIn
                                                )
                                            }
                                            if (oSlashBotFade > 0.01f) {
                                                drawRect(
                                                    brush = Brush.verticalGradient(
                                                        listOf(Color.Black, Color.Black.copy(alpha = 1f - oSlashBotFade)),
                                                        startY = h - fadePx,
                                                        endY = h
                                                    ),
                                                    topLeft = Offset(0f, h - fadePx),
                                                    size = Size(size.width, fadePx),
                                                    blendMode = BlendMode.DstIn
                                                )
                                            }
                                        }
                                    }
                            ) {
                                items(filteredSlashCommands) { cmd ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val token = activeSlashToken
                                                if (token != null) {
                                                    val cur = draftFieldValue.text
                                                    val safeStart = token.startIndex.coerceIn(0, cur.length)
                                                    val safeEnd = token.endIndex.coerceIn(safeStart, cur.length)
                                                    val prefix = cur.substring(0, safeStart)
                                                    val suffix = cur.substring(safeEnd)
                                                    val insertion = if (suffix.isNotEmpty() && suffix[0].isWhitespace()) {
                                                        "/${cmd.name}"
                                                    } else {
                                                        "/${cmd.name} "
                                                    }
                                                    val next = prefix + insertion + suffix
                                                    val nextCursor = prefix.length + insertion.length
                                                    draftFieldValue = TextFieldValue(next, TextRange(nextCursor))
                                                    draftText = next
                                                } else {
                                                    val next = "/${cmd.name} "
                                                    draftFieldValue = TextFieldValue(next, TextRange(next.length))
                                                    draftText = next
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "/${cmd.name}",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace,
                                            color = c.accent
                                        )
                                        Text(
                                            text = cmd.description,
                                            fontSize = 11.5.sp,
                                            color = c.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Minimal /plan mode indicator bar right above the composer
                    AnimatedVisibility(
                        visible = snap.currentModeId.contains("plan", ignoreCase = true),
                        enter = expandVertically(
                            animationSpec = AgyMotion.AppleExpandSizeSpring,
                            expandFrom = Alignment.Top,
                            clip = true
                        ) + fadeIn(tween(150)),
                        exit = shrinkVertically(
                            animationSpec = AgyMotion.AppleExpandSizeSpring,
                            shrinkTowards = Alignment.Top,
                            clip = true
                        ) + fadeOut(tween(110))
                    ) {
                        PlanModeBanner(
                            compact = true,
                            onExit = { AgyEngineService.exitPlanModeFromOverlay() },
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    // Only show the rare non-Gemini voice warning; no mic/send status text rows.
                    if (isNonGemini) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = trUi(
                                "当前模型可能不支持原生语音，建议切回 Gemini",
                                "Current model may not support native voice; consider switching to Gemini"
                            ),
                            fontSize = 10.5.sp,
                            color = c.amber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }

                    ComposerQuoteStrip(
                        quotes = snap.quotedSnippets,
                        onRemove = { AgyEngineService.removeQuotedSnippetFromOverlay(it) },
                        compact = true,
                        modifier = Modifier.padding(top = 6.dp)
                    )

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
                            animationSpec = AgyMotion.AppleExpandSizeSpring,
                            clip = true
                        ) + fadeIn(tween(140, easing = AgyMotion.StrongEaseOut)),
                        exit = shrinkVertically(
                            shrinkTowards = Alignment.Top,
                            animationSpec = AgyMotion.AppleExpandSizeSpring,
                            clip = true
                        ) + fadeOut(tween(100, easing = AgyMotion.StrongEaseOut))
                    ) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 2.dp)
                            ) {
                            HyperSoftGlassSurface(
                                backdrop = overlayGlassBackdrop,
                                isDark = isDark,
                                baseBg = c.surface,
                                shape = RoundedCornerShape(13.dp),
                                cornerRadiusDp = 13.dp,
                                blurRadiusDp = 7.5.dp,
                                bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                showAmbientShadow = false,
                                transparentBackdrop = true,
                                lensRefraction = 0.18f,
                                onClick = {
                                    showAttachMenu = false
                                    onPickMedia("image")
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.Image, contentDescription = trUi("图片", "Image"), tint = c.textPrimary, modifier = Modifier.size(16.dp))
                                    Text(trUi("图片", "Image"), fontSize = 12.5.sp, color = c.textPrimary)
                                }
                            }
                            HyperSoftGlassSurface(
                                backdrop = overlayGlassBackdrop,
                                isDark = isDark,
                                baseBg = c.surface,
                                shape = RoundedCornerShape(13.dp),
                                cornerRadiusDp = 13.dp,
                                blurRadiusDp = 7.5.dp,
                                bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                showAmbientShadow = false,
                                transparentBackdrop = true,
                                lensRefraction = 0.18f,
                                onClick = {
                                    showAttachMenu = false
                                    onPickMedia("video")
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.Videocam, contentDescription = trUi("视频", "Video"), tint = c.textPrimary, modifier = Modifier.size(16.dp))
                                    Text(trUi("视频", "Video"), fontSize = 12.5.sp, color = c.textPrimary)
                                }
                            }
                            HyperSoftGlassSurface(
                                backdrop = overlayGlassBackdrop,
                                isDark = isDark,
                                baseBg = c.surface,
                                shape = RoundedCornerShape(13.dp),
                                cornerRadiusDp = 13.dp,
                                blurRadiusDp = 7.5.dp,
                                bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                showAmbientShadow = false,
                                transparentBackdrop = true,
                                lensRefraction = 0.18f,
                                onClick = {
                                    showAttachMenu = false
                                    onPickMedia("file")
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.AttachFile, contentDescription = trUi("文件", "File"), tint = c.textPrimary, modifier = Modifier.size(16.dp))
                                    Text(trUi("文件", "File"), fontSize = 12.5.sp, color = c.textPrimary)
                                }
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
                        AnimatedContent(
                            targetState = isLiveVoiceActive,
                            modifier = Modifier.fillMaxWidth(),
                            transitionSpec = {
                                (fadeIn(tween(160)) + scaleIn(
                                    initialScale = 0.94f,
                                    animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f)
                                )) togetherWith (fadeOut(tween(110)) + scaleOut(
                                    targetScale = 0.95f,
                                    animationSpec = tween(110)
                                )) using SizeTransform(clip = false)
                            },
                            label = "overlayLiveVoiceBarSwitch"
                        ) { voiceActive ->
                        if (voiceActive) {
                            OverlayLiveVoiceBar(
                                isDark = isDark,
                                isEn = isEn,
                                overlayGlassBackdrop = overlayGlassBackdrop,
                                serviceContext = serviceContext
                            )
                        } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                        if (keyboardMode || !isRecording) {
                            HyperSoftGlassSurface(
                                backdrop = overlayGlassBackdrop,
                                isDark = isDark,
                                baseBg = c.surface,
                                shape = CircleShape,
                                cornerRadiusDp = 19.dp,
                                blurRadiusDp = 7.5.dp,
                                bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                accentTint = if (showAttachMenu) c.accent else null,
                                accentStrength = if (showAttachMenu) 0.22f else 0f,
                                showAmbientShadow = false,
                                transparentBackdrop = true,
                                lensRefraction = 0.18f,
                                onClick = { showAttachMenu = !showAttachMenu },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = trUi("添加图片、视频或文件", "Add image, video, or file"),
                                    tint = if (showAttachMenu) c.accent else c.textPrimary,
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
                                    HyperSoftGlassSurface(
                                        backdrop = overlayGlassBackdrop,
                                        isDark = isDark,
                                        baseBg = c.surface,
                                        shape = CircleShape,
                                        cornerRadiusDp = 19.dp,
                                        blurRadiusDp = 7.5.dp,
                                        bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                        showAmbientShadow = false,
                                        transparentBackdrop = true,
                                        lensRefraction = 0.18f,
                                        onClick = { onKeyboardModeChange(false) },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Mic,
                                            contentDescription = trUi("切回语音", "Switch to voice"),
                                            tint = c.textPrimary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                    HyperSoftGlassSurface(
                                        backdrop = overlayGlassBackdrop,
                                        isDark = isDark,
                                        baseBg = c.surface,
                                        shape = RoundedCornerShape(20.dp),
                                        cornerRadiusDp = 20.dp,
                                        blurRadiusDp = 7.5.dp,
                                        highlightGlow = if (keyboardFocused) 0.78f else 0f,
                                        bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                        showAmbientShadow = false,
                                        transparentBackdrop = true,
                                        lensRefraction = 0.18f,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 38.dp, max = 96.dp)
                                    ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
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
                                                enableSlashPills = true,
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
                                    }
                                    val canSend = draftText.isNotBlank() ||
                                        snap.attachedImages.isNotEmpty() ||
                                        snap.attachedFiles.isNotEmpty() ||
                                        snap.quotedSnippets.isNotEmpty()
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
                                    val voiceTint by androidx.compose.animation.animateColorAsState(
                                        targetValue = when {
                                            isRecording && dragCancelVoice -> c.red
                                            isRecording -> c.accent
                                            else -> c.textPrimary
                                        },
                                        animationSpec = tween(160),
                                        label = "voiceTint"
                                    )

                                    if (snap.voiceTriggerMode == VoiceTriggerMode.HOLD_TO_TALK) {
                                        val cancelThresholdPx = with(density) { 48.dp.toPx() }
                                        val holdContentState = when {
                                            !isRecording -> 0
                                            dragCancelVoice -> 2
                                            else -> 1
                                        }
                                        HyperSoftGlassSurface(
                                            backdrop = overlayGlassBackdrop,
                                            isDark = isDark,
                                            baseBg = c.surface,
                                            shape = RoundedCornerShape(999.dp),
                                            cornerRadiusDp = 19.dp,
                                            blurRadiusDp = 7.5.dp,
                                            bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                            accentTint = when {
                                                isRecording && dragCancelVoice -> c.red
                                                isRecording -> c.accent
                                                else -> null
                                            },
                                            accentStrength = if (isRecording) 0.24f else 0f,
                                            showAmbientShadow = false,
                                            transparentBackdrop = true,
                                            lensRefraction = 0.18f,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp)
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
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AnimatedContent(
                                                targetState = holdContentState,
                                                transitionSpec = {
                                                    (fadeIn(tween(140)) + scaleIn(
                                                        initialScale = 0.92f,
                                                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
                                                    )) togetherWith (fadeOut(tween(100)) + scaleOut(
                                                        targetScale = 0.94f,
                                                        animationSpec = tween(100)
                                                    ))
                                                },
                                                label = "holdVoiceContent"
                                            ) { mode ->
                                                when (mode) {
                                                    1 -> Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center
                                                    ) {
                                                        VoiceAmplitudeWaveform(
                                                            amplitude = amplitude,
                                                            tint = voiceTint
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = AudioCaptureHelper.formatDuration(elapsedMs),
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            fontFamily = FontFamily.Monospace,
                                                            color = voiceTint,
                                                            maxLines = 1
                                                        )
                                                    }
                                                    2 -> Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Close,
                                                            contentDescription = trUi("松开取消", "Release to cancel"),
                                                            tint = voiceTint,
                                                            modifier = Modifier.size(17.dp)
                                                        )
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(
                                                            text = trUi("松开取消", "Release to cancel"),
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = voiceTint,
                                                            maxLines = 1
                                                        )
                                                    }
                                                    else -> Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Mic,
                                                            contentDescription = trUi("按住说话", "Hold to talk"),
                                                            tint = voiceTint,
                                                            modifier = Modifier.size(17.dp)
                                                        )
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(
                                                            text = trUi("按住说话", "Hold to talk"),
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = voiceTint,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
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
                                        HyperSoftGlassSurface(
                                            backdrop = overlayGlassBackdrop,
                                            isDark = isDark,
                                            baseBg = c.surface,
                                            shape = RoundedCornerShape(999.dp),
                                            cornerRadiusDp = 19.dp,
                                            blurRadiusDp = 7.5.dp,
                                            bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                            accentTint = when {
                                                isRecording && dragCancelVoice -> c.red
                                                isRecording -> c.accent
                                                else -> null
                                            },
                                            accentStrength = if (isRecording) 0.24f else 0f,
                                            showAmbientShadow = false,
                                            transparentBackdrop = true,
                                            lensRefraction = 0.18f,
                                            onClick = {
                                                if (isRecording) finishAndSendVoice() else startVoice()
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp)
                                        ) {
                                            AnimatedContent(
                                                targetState = isRecording,
                                                transitionSpec = {
                                                    (fadeIn(tween(140)) + scaleIn(
                                                        initialScale = 0.92f,
                                                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
                                                    )) togetherWith (fadeOut(tween(100)) + scaleOut(
                                                        targetScale = 0.94f,
                                                        animationSpec = tween(100)
                                                    ))
                                                },
                                                label = "tapVoiceContent"
                                            ) { rec ->
                                                if (rec) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center
                                                    ) {
                                                        VoiceAmplitudeWaveform(
                                                            amplitude = amplitude,
                                                            tint = voiceTint
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = AudioCaptureHelper.formatDuration(elapsedMs),
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            fontFamily = FontFamily.Monospace,
                                                            color = voiceTint,
                                                            maxLines = 1
                                                        )
                                                        Spacer(Modifier.width(6.dp))
                                                        Icon(
                                                            imageVector = Icons.Rounded.ArrowUpward,
                                                            contentDescription = trUi("结束并发送", "Stop and send"),
                                                            tint = voiceTint,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                } else {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Mic,
                                                            contentDescription = trUi("点击说话", "Tap to talk"),
                                                            tint = voiceTint,
                                                            modifier = Modifier.size(17.dp)
                                                        )
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(
                                                            text = trUi("点击说话", "Tap to talk"),
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = voiceTint,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (!isRecording) {
                                        HyperSoftGlassSurface(
                                            backdrop = overlayGlassBackdrop,
                                            isDark = isDark,
                                            baseBg = c.surface,
                                            shape = CircleShape,
                                            cornerRadiusDp = 19.dp,
                                            blurRadiusDp = 7.5.dp,
                                            bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                            showAmbientShadow = false,
                                            transparentBackdrop = true,
                                            lensRefraction = 0.18f,
                                            onClick = {
                                                if (!AudioCaptureHelper.hasRecordPermission(serviceContext)) {
                                                    onRequestMicPermission()
                                                } else {
                                                    AgyEngineService.requestStartLiveVoiceFromOverlay(serviceContext)
                                                }
                                            },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.GraphicEq,
                                                contentDescription = trUi("实时语音", "Live voice"),
                                                tint = c.textPrimary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        HyperSoftGlassSurface(
                                            backdrop = overlayGlassBackdrop,
                                            isDark = isDark,
                                            baseBg = c.surface,
                                            shape = CircleShape,
                                            cornerRadiusDp = 19.dp,
                                            blurRadiusDp = 7.5.dp,
                                            bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                                            showAmbientShadow = false,
                                            transparentBackdrop = true,
                                            lensRefraction = 0.18f,
                                            onClick = { onKeyboardModeChange(true) },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(Icons.Rounded.Keyboard, contentDescription = trUi("切到键盘输入", "Switch to keyboard"), tint = c.textPrimary, modifier = Modifier.size(17.dp))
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
                            }
                            if (expandUpward) Spacer(Modifier.height(6.dp))
                        }
                        }
                    }
                }

                LiveCapsuleAmbientGlowLayer(
                    active = isPill && isLiveVoiceActive,
                    modifier = Modifier.matchParentSize()
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (expandUpward) {
                                Modifier.padding(start = animatedStartPadDp, end = animatedEndPadDp, top = animatedBottomPadDp)
                            } else {
                                Modifier.padding(start = animatedStartPadDp, end = animatedEndPadDp, bottom = animatedBottomPadDp)
                            }
                        )
                ) {
                    if (expandUpward) {
                        expandedDeck()
                        headerBar()
                    } else {
                        headerBar()
                        expandedDeck()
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
                            if (expandUpward) {
                                // Top edge grabber (interactive)
                                ResizeHandle(
                                    edge = OverlayResizeEdge.TOP,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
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
                                        .padding(top = 22.dp, bottom = 42.dp)
                                )
                                // Right edge resize strip
                                ResizeHandle(
                                    edge = OverlayResizeEdge.RIGHT,
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .width(12.dp)
                                        .fillMaxHeight()
                                        .padding(top = 22.dp, bottom = 42.dp)
                                )
                                // Top-left diagonal corner
                                ResizeHandle(
                                    edge = OverlayResizeEdge.TOP_LEFT,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .size(24.dp)
                                )
                                // Top-right diagonal corner
                                ResizeHandle(
                                    edge = OverlayResizeEdge.TOP_RIGHT,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(24.dp)
                                )
                            } else {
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
                            }
                        } else {
                            // Fading-out grabber pill without touch interception while collapsing
                            Box(
                                modifier = Modifier
                                    .align(if (expandUpward) Alignment.TopCenter else Alignment.BottomCenter)
                                    .then(
                                        if (expandUpward) Modifier.padding(top = 5.dp)
                                        else Modifier.padding(bottom = 5.dp)
                                    )
                                    .graphicsLayer { alpha = grabberAlpha }
                                    .width(38.dp)
                                    .height(3.5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(handleColor)
                            )
                        }
                    }
                }

                // Compact in-card session action menu (TYPE_ACCESSIBILITY_OVERLAY cannot host Window Dialogs).
                val showActionSheet = isExpanded && actionSheetSession != null
                AnimatedVisibility(
                    visible = showActionSheet,
                    enter = fadeIn(tween(130)),
                    exit = fadeOut(tween(100)),
                    modifier = Modifier.matchParentSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.36f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { actionSheetSession = null }
                    )
                }
                AnimatedVisibility(
                    visible = showActionSheet,
                    enter = scaleIn(
                        initialScale = 0.88f,
                        animationSpec = AgyMotion.ApplePopupScaleSpring
                    ) + fadeIn(tween(130)),
                    exit = scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(110, easing = CubicBezierEasing(0.4f, 0f, 1f, 1f))
                    ) + fadeOut(tween(100)),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    val sess = actionSheetSession ?: cachedActionSession
                    if (sess != null) {
                        Column(
                            modifier = Modifier
                                .width(172.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(c.surface)
                                .border(0.75.dp, c.borderStrong, RoundedCornerShape(16.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {}
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val pinning = !sess.isPinned
                                        actionSheetSession = null
                                        onTogglePinSession(sess.sessionId)
                                        if (pinning) {
                                            scope.launch {
                                                delay(90L)
                                                var guard = 0
                                                while (sessionPickerListState.canScrollBackward && guard < 4) {
                                                    guard++
                                                    val approxPx = sessionPickerListState.firstVisibleItemScrollOffset.toFloat() +
                                                        (sessionPickerListState.firstVisibleItemIndex.coerceAtLeast(0) * 180f).coerceAtLeast(240f)
                                                    val durationMs = (360 + (approxPx / 12f).toInt()).coerceIn(360, 560)
                                                    sessionPickerListState.animateScrollBy(
                                                        value = -approxPx,
                                                        animationSpec = tween(
                                                            durationMillis = durationMs,
                                                            easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    .padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = null,
                                    tint = c.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (sess.isPinned) trUi("取消置顶", "Unpin") else trUi("置顶对话", "Pin chat"),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textPrimary
                                )
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = c.border,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        actionSheetSession = null
                                        renameTargetSession = sess
                                        onKeyboardFocusChange(true)
                                    }
                                    .padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = c.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = trUi("重命名", "Rename"),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textPrimary
                                )
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = c.border,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        actionSheetSession = null
                                        deleteTargetSession = sess
                                    }
                                    .padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = c.red,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = trUi("删除对话", "Delete chat"),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.red
                                )
                            }
                        }
                    }
                }

                // In-card rename dialog
                val showRenameDialog = isExpanded && renameTargetSession != null
                AnimatedVisibility(
                    visible = showRenameDialog,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(120)),
                    modifier = Modifier.matchParentSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.56f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                renameTargetSession = null
                                onKeyboardFocusChange(false)
                            }
                    )
                }
                AnimatedVisibility(
                    visible = showRenameDialog,
                    enter = scaleIn(
                        initialScale = 0.90f,
                        animationSpec = AgyMotion.ApplePopupScaleSpring
                    ) + fadeIn(tween(140)),
                    exit = scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(110)
                    ) + fadeOut(tween(110)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 18.dp)
                ) {
                    val sess = renameTargetSession ?: cachedRenameSession
                    if (sess != null) {
                        var renameFieldValue by remember(sess.sessionId) {
                            mutableStateOf(TextFieldValue(sess.title, TextRange(sess.title.length)))
                        }
                        val submitRename = {
                            onRenameSession(sess.sessionId, renameFieldValue.text)
                            renameTargetSession = null
                            onKeyboardFocusChange(false)
                        }
                        Column(
                            modifier = Modifier
                                .widthIn(max = 268.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(c.surface)
                                .border(0.8.dp, c.borderStrong, RoundedCornerShape(18.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {}
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = trUi("重命名对话", "Rename conversation"),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.surfaceElevated)
                                    .border(0.9.dp, c.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                AnimatedCaretTextField(
                                    value = renameFieldValue,
                                    onValueChange = { renameFieldValue = it },
                                    textStyle = TextStyle(
                                        color = c.textPrimary,
                                        fontSize = 13.5.sp
                                    ),
                                    cursorColor = c.accent,
                                    maxLines = 1,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { submitRename() }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(renameFocusRequester),
                                    placeholder = {
                                        Text(
                                            text = trUi("输入新标题", "Enter title"),
                                            fontSize = 13.sp,
                                            color = c.textMuted
                                        )
                                    }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .appleSpringPress(pressedScale = 0.94f) {
                                            renameTargetSession = null
                                            onKeyboardFocusChange(false)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = trUi("取消", "Cancel"),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.textSecondary
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.accent)
                                        .appleSpringPress(pressedScale = 0.94f) { submitRename() }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = trUi("保存", "Save"),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.onAccent
                                    )
                                }
                            }
                        }
                    }
                }

                // In-card delete confirmation dialog
                val showDeleteDialog = isExpanded && deleteTargetSession != null
                AnimatedVisibility(
                    visible = showDeleteDialog,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(120)),
                    modifier = Modifier.matchParentSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.56f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { deleteTargetSession = null }
                    )
                }
                AnimatedVisibility(
                    visible = showDeleteDialog,
                    enter = scaleIn(
                        initialScale = 0.90f,
                        animationSpec = AgyMotion.ApplePopupScaleSpring
                    ) + fadeIn(tween(140)),
                    exit = scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(110)
                    ) + fadeOut(tween(110)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 18.dp)
                ) {
                    val sess = deleteTargetSession ?: cachedDeleteSession
                    if (sess != null) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 268.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(c.surface)
                                .border(0.8.dp, c.borderStrong, RoundedCornerShape(18.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {}
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = trUi("删除对话", "Delete conversation"),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textPrimary
                            )
                            Text(
                                text = trUi(
                                    "确定要删除「${sess.title}」吗？该对话的本地记录也会一并清除。",
                                    "Delete \"${sess.title}\"? Local history for this conversation will also be removed."
                                ),
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = c.textSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .appleSpringPress(pressedScale = 0.94f) {
                                            deleteTargetSession = null
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = trUi("取消", "Cancel"),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.textSecondary
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(c.redBg)
                                        .appleSpringPress(pressedScale = 0.94f) {
                                            onDeleteSession(sess.sessionId)
                                            deleteTargetSession = null
                                        }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = trUi("删除", "Delete"),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.red
                                    )
                                }
                            }
                        }
                    }
                }

                // In-card SSH high-risk command confirmation (shown only when MainActivity is not foreground)
                val showSshConfirmOverlay = isExpanded && !isMainForeground && pendingSshConfirm != null
                AnimatedVisibility(
                    visible = showSshConfirmOverlay,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(120)),
                    modifier = Modifier.matchParentSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.56f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                    )
                }
                AnimatedVisibility(
                    visible = showSshConfirmOverlay,
                    enter = scaleIn(
                        initialScale = 0.90f,
                        animationSpec = AgyMotion.ApplePopupScaleSpring
                    ) + fadeIn(tween(140)),
                    exit = scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(110)
                    ) + fadeOut(tween(110)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 16.dp)
                ) {
                    val req = pendingSshConfirm ?: cachedOverlaySshConfirm
                    if (req != null) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 288.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(c.surfaceElevated)
                                .border(0.8.dp, c.borderStrong, RoundedCornerShape(18.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {}
                                .padding(14.dp)
                        ) {
                            SshConfirmCardContent(
                                serverName = req.serverName,
                                host = req.host,
                                username = req.username,
                                command = req.command,
                                reason = req.reason,
                                onDecision = { approved -> SshConfirmBridge.resolve(req.id, approved) },
                                compact = true
                            )
                        }
                    }
                }
                }
                SelectionToolbarOverlayLayer(
                    host = overlaySelectionToolbarHost,
                    backdrop = overlayGlassBackdrop,
                    isDark = isDark,
                    baseBg = c.surface,
                    transparentBackdrop = true,
                    modifier = Modifier
                        .matchParentSize()
                        .zIndex(45f)
                )
            }
            }
        }
    }
    }
}
