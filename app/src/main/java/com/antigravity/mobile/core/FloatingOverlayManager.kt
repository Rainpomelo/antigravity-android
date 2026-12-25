package com.antigravity.mobile.core

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
    private var isShowing = false
    private var isDismissing = false
    private var passthroughDepth = 0
    private var passthroughRestoreRunnable: Runnable? = null

    private var screenWidthPx = 1080
    private var screenHeightPx = 2400
    private var lastCardWidthPx = 0
    private var lastCardHeightPx = 0

    fun isVisible(): Boolean = isShowing

    fun show() {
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
            val density = service.resources.displayMetrics.density
            val sideMarginPx = (4f * density).roundToInt()
            val cardWidth = (screenWidthPx - sideMarginPx * 2).coerceAtLeast((296f * density).roundToInt())
            lastCardWidthPx = cardWidth
            val defaultX = sideMarginPx
            val defaultY = (getStatusBarHeightPx() + (12f * density).roundToInt()).coerceAtLeast(sideMarginPx)
            val savedX = prefs.overlayPosX
            val savedY = prefs.overlayPosY
            val startX = if (savedX in 0..(screenWidthPx - cardWidth).coerceAtLeast(0)) savedX else defaultX
            val startY = if (savedY in 0..(screenHeightPx - (180f * density).roundToInt()).coerceAtLeast(0)) savedY else defaultY

            val params = WindowManager.LayoutParams(
                cardWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                BASE_FLAGS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = startX
                y = startY
            }

            val lifecycleOwner = OverlayLifecycleOwner()
            lifecycleOwner.onCreate()
            val container = object : FrameLayout(service) {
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
                    FloatingOverlayCardRoot(
                        visible = isCardVisible,
                        keyboardMode = isKeyboardMode,
                        keyboardFocused = isKeyboardFocused,
                        isExpandingToFull = isExpandingToFull,
                        onKeyboardModeChange = { enable -> setKeyboardMode(enable) },
                        onKeyboardFocusChange = { enable -> setKeyboardFocus(enable) },
                        prefs = prefs,
                        onDragBy = { dx, dy -> moveBy(dx, dy) },
                        onDragEnd = { persistPosition() },
                        onCardMeasured = { w, h ->
                            lastCardWidthPx = w
                            lastCardHeightPx = h
                            if (isShowing && !isDismissing) publishBounds()
                        },
                        onClose = { hideAnimated() },
                        onOpenFullApp = { openMainApp() },
                        onSendText = { txt -> AgyEngineService.sendFollowUpPrompt(service, txt) },
                        onStopTask = { AgyEngineService.takeoverLiveTask(service) },
                        onSendAudio = { audio -> AgyEngineService.sendAudioPrompt(service, audio) },
                        onRequestMicPermission = { openMainForMicPermission() },
                        onPickMedia = { kind -> openMainForMediaPick(kind) },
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

            val added = runCatching {
                wm.addView(container, params)
                true
            }.getOrDefault(false)
            if (!added) {
                lifecycleOwner.onDestroy()
                return@post
            }

            owner = lifecycleOwner
            rootView = container
            composeView = cv
            layoutParams = params
            isShowing = true
            isDismissing = false
            expandingToFullState.value = false
            passthroughDepth = 0
            lifecycleOwner.onResume()
            AgyEngineService.notifyOverlayVisibility(service, true)
            publishBounds()
            mainHandler.post { visibleState.value = true }
        }
    }

    fun hideAnimated(afterHide: (() -> Unit)? = null) {
        mainHandler.post {
            if (!isShowing) {
                afterHide?.invoke()
                return@post
            }
            if (isDismissing) return@post
            isDismissing = true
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
        AudioCaptureHelper.cancelRecording()
        passthroughDepth = 0
        isDismissing = false
        isShowing = false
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

    private fun moveBy(dx: Float, dy: Float) {
        val view = rootView ?: return
        val params = layoutParams ?: return
        val maxX = (screenWidthPx - lastCardWidthPx.coerceAtLeast(100)).coerceAtLeast(0)
        val minY = getStatusBarHeightPx().coerceAtLeast(0)
        val maxY = (screenHeightPx - lastCardHeightPx.coerceAtLeast(160)).coerceAtLeast(minY)
        params.x = (params.x + dx.roundToInt()).coerceIn(0, maxX)
        params.y = (params.y + dy.roundToInt()).coerceIn(minY, maxY)
        runCatching { wm.updateViewLayout(view, params) }
        publishBounds()
    }

    private fun persistPosition() {
        val params = layoutParams ?: return
        prefs.overlayPosX = params.x
        prefs.overlayPosY = params.y
    }

    private fun publishBounds() {
        val params = layoutParams ?: return
        LiveTaskStateHolder.setOverlayVisibility(
            visible = isShowing && !isDismissing,
            isTrueOverlay = true,
            left = params.x,
            top = params.y,
            right = params.x + lastCardWidthPx,
            bottom = params.y + lastCardHeightPx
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

    private fun openMainApp() {
        mainHandler.post {
            if (!isShowing || isDismissing || expandingToFullState.value) return@post
            setKeyboardMode(false)
            AudioCaptureHelper.cancelRecording()
            expandingToFullState.value = true
            isDismissing = true
            mainHandler.postDelayed({
                val opts = ActivityOptions.makeCustomAnimation(service, 0, 0)
                val intent = Intent(service, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                    putExtra(MainActivity.EXTRA_FROM_OVERLAY_EXPAND, true)
                }
                runCatching { service.startActivity(intent, opts.toBundle()) }
                mainHandler.postDelayed({
                    removeViewImmediate()
                }, 70L)
            }, 190L)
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
            val b = wm.maximumWindowMetrics.bounds
            screenWidthPx = b.width().coerceAtLeast(1)
            screenHeightPx = b.height().coerceAtLeast(1)
        } else {
            val dm = service.resources.displayMetrics
            screenWidthPx = dm.widthPixels.coerceAtLeast(1)
            screenHeightPx = dm.heightPixels.coerceAtLeast(1)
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
        private const val BASE_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
    }
}

@Composable
private fun FloatingOverlayCardRoot(
    visible: Boolean,
    keyboardMode: Boolean,
    keyboardFocused: Boolean,
    isExpandingToFull: Boolean,
    onKeyboardModeChange: (Boolean) -> Unit,
    onKeyboardFocusChange: (Boolean) -> Unit,
    prefs: AppPrefs,
    serviceContext: Context,
    onDragBy: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onCardMeasured: (Int, Int) -> Unit,
    onClose: () -> Unit,
    onOpenFullApp: () -> Unit,
    onSendText: (String) -> Unit,
    onStopTask: () -> Unit,
    onSendAudio: (AttachedAudio) -> Unit,
    onRequestMicPermission: () -> Unit,
    onPickMedia: (String) -> Unit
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
    var voiceStatusTip by remember { mutableStateOf("") }
    var draftText by remember { mutableStateOf("") }
    var collapsed by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = snap.messages.size)
    val bottomThresholdPx = with(density) { 36.dp.roundToPx() }
    var followBottom by remember { mutableStateOf(true) }
    var userInteractedScroll by remember { mutableStateOf(false) }
    var lastUserMsgId by remember {
        mutableStateOf(snap.messages.lastOrNull { it is ChatMessage.UserMessage }?.id)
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
    LaunchedEffect(listState, collapsed) {
        if (collapsed) return@LaunchedEffect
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
    LaunchedEffect(snap.messages.size, lastKey, collapsed, curLastUserMsgId) {
        val userSentNew = curLastUserMsgId != null && curLastUserMsgId != lastUserMsgId
        lastUserMsgId = curLastUserMsgId
        if (userSentNew) {
            followBottom = true
        }
        val total = listState.layoutInfo.totalItemsCount
        if (!collapsed && total > 0 && followBottom && !listState.isScrollInProgress) {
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
        val isPassthrough = snap.overlayConflictMode == OverlayConflictMode.PASSTHROUGH
        val policyLabel = if (isPassthrough) trUi("已穿透", "Passthrough") else trUi("无穿透", "Blocking")
        val expandProgress by animateFloatAsState(
            targetValue = if (isExpandingToFull) 1f else 0f,
            animationSpec = tween(durationMillis = 190, easing = AgyMotion.EmphasizedDecelerate),
            label = "overlayExpandToFull"
        )
        val chevronRotation by animateFloatAsState(
            targetValue = if (collapsed) 180f else 0f,
            animationSpec = AgyMotion.AppleChevronSpring,
            label = "overlayCollapseChevron"
        )

        AnimatedVisibility(
            visible = visible,
            enter = scaleIn(
                initialScale = 0.78f,
                transformOrigin = TransformOrigin(0.5f, 0f),
                animationSpec = AgyMotion.ApplePopupScaleSpring
            ) + slideInVertically(
                initialOffsetY = { -with(density) { 28.dp.roundToPx() } },
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f)
            ) + fadeIn(tween(130)),
            exit = scaleOut(
                targetScale = 0.72f,
                transformOrigin = TransformOrigin(0.5f, 0f),
                animationSpec = tween(190, easing = AgyMotion.EmphasizedAccelerate)
            ) + slideOutVertically(
                targetOffsetY = { -with(density) { 36.dp.roundToPx() } },
                animationSpec = tween(190, easing = AgyMotion.EmphasizedAccelerate)
            ) + fadeOut(tween(160))
        ) {
            Surface(
                shape = RoundedCornerShape((22f - 10f * expandProgress).dp),
                color = c.surface.copy(alpha = if (isDark) 0.96f else 0.98f),
                shadowElevation = (8f * (1f - expandProgress)).dp,
                border = BorderStroke(0.8.dp, c.borderStrong.copy(alpha = 1f - expandProgress)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .graphicsLayer {
                        val s = 1f + 0.055f * expandProgress
                        scaleX = s
                        scaleY = s
                        alpha = 1f - expandProgress * 0.92f
                    }
                    .onGloballyPositioned { coords ->
                        onCardMeasured(coords.size.width, coords.size.height)
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Draggable header bar (drag anywhere here to move the floating card out of the way)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragEnd = { onDragEnd() },
                                    onDragCancel = { onDragEnd() },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        onDragBy(dragAmount.x, dragAmount.y)
                                    }
                                )
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            GeminiSparkleIcon(size = 16.dp)
                            Text(
                                text = if (snap.isRunning) snap.shortStatus else "Antigravity",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (isPassthrough) c.surfaceElevated else c.surfaceSubtle)
                                    .border(0.6.dp, c.border.copy(alpha = 0.75f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 6.dp, vertical = 1.5.dp)
                            ) {
                                Text(
                                    text = policyLabel,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isPassthrough) c.textSecondary else c.textMuted
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            OverlayIconBtn(
                                icon = Icons.Rounded.KeyboardArrowUp,
                                desc = if (collapsed) trUi("展开对话", "Expand chat") else trUi("收起对话", "Collapse chat"),
                                tint = c.textSecondary,
                                rotationDeg = chevronRotation,
                                onClick = { collapsed = !collapsed }
                            )
                            OverlayIconBtn(
                                icon = Icons.Rounded.OpenInFull,
                                desc = trUi("回到主界面", "Open full app"),
                                tint = c.textSecondary,
                                onClick = onOpenFullApp
                            )
                            OverlayIconBtn(
                                icon = Icons.Rounded.Close,
                                desc = trUi("关闭浮窗", "Close overlay"),
                                tint = c.textSecondary,
                                onClick = onClose
                            )
                        }
                    }

                    // Compact live conversation body with Q-elastic collapse/expand animation
                    AnimatedVisibility(
                        visible = !collapsed && snap.messages.isNotEmpty(),
                        enter = expandVertically(
                            animationSpec = spring(dampingRatio = 0.76f, stiffness = 360f)
                        ) + fadeIn(tween(150)),
                        exit = shrinkVertically(
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f)
                        ) + fadeOut(tween(120))
                    ) {
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 84.dp, max = 260.dp)
                                .nestedScroll(followScrollConnection)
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
                            animationSpec = spring(dampingRatio = 0.76f, stiffness = 380f)
                        ) + fadeIn(tween(140)),
                        exit = shrinkVertically(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 460f)
                        ) + fadeOut(tween(100))
                    ) {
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
                                            if (draftText.isEmpty()) {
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
                                            BasicTextField(
                                                value = draftText,
                                                onValueChange = { draftText = it },
                                                textStyle = TextStyle(
                                                    color = c.textPrimary,
                                                    fontSize = 13.5.sp
                                                ),
                                                cursorBrush = SolidColor(c.accent),
                                                maxLines = 3,
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                                keyboardActions = KeyboardActions(onSend = { submitTypedText() }),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(inputFocusRequester)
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
    }
}

@Composable
private fun OverlayIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tint: Color,
    rotationDeg: Float = 0f,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .appleSpringPress(pressedScale = 0.82f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = tint,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = rotationDeg }
        )
    }
}
