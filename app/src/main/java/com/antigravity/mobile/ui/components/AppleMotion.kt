package com.antigravity.mobile.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.RenderEffect as PlatformRenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.antigravity.mobile.ui.theme.AgyMotion
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Popup host that stays mounted through both Apple Q-elastic spring enter and spring exit animations.
 */
@Composable
fun AppleSpringPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    alignment: Alignment,
    offset: IntOffset = IntOffset.Zero,
    transformOrigin: TransformOrigin,
    content: @Composable () -> Unit
) {
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = expanded

    if (visibleState.currentState || visibleState.targetState) {
        Popup(
            alignment = alignment,
            offset = offset,
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(focusable = true)
        ) {
            AnimatedVisibility(
                visibleState = visibleState,
                enter = scaleIn(
                    initialScale = 0.76f,
                    transformOrigin = transformOrigin,
                    animationSpec = AgyMotion.ApplePopupScaleSpring
                ) + fadeIn(tween(110)),
                exit = scaleOut(
                    targetScale = 0.84f,
                    transformOrigin = transformOrigin,
                    animationSpec = AgyMotion.ApplePopupExitSpring
                ) + fadeOut(tween(120))
            ) {
                content()
            }
        }
    }
}

/**
 * 2-layer concentric Apple popover shadow drawn via BlurMaskFilter without Android RenderNode smear.
 */
fun Modifier.applePopoverShadow(
    cornerRadius: Dp,
    isDark: Boolean
): Modifier = composed {
    val density = LocalDensity.current
    val radiusPx = with(density) { cornerRadius.toPx() }
    val ambientBlurPx = with(density) { 20.dp.toPx() }
    val ambientOffsetYPx = with(density) { 8.dp.toPx() }
    val contactBlurPx = with(density) { 5.dp.toPx() }
    val contactOffsetYPx = with(density) { 2.dp.toPx() }
    val ambientArgb = Color.Black.copy(alpha = if (isDark) 0.42f else 0.10f).toArgb()
    val contactArgb = Color.Black.copy(alpha = if (isDark) 0.22f else 0.05f).toArgb()

    val ambientPaint = remember(isDark, ambientBlurPx) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = ambientArgb
            maskFilter = BlurMaskFilter(ambientBlurPx.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
        }
    }
    val contactPaint = remember(isDark, contactBlurPx) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = contactArgb
            maskFilter = BlurMaskFilter(contactBlurPx.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
        }
    }

    this.drawBehind {
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.drawRoundRect(
                0f,
                ambientOffsetYPx,
                size.width,
                size.height + ambientOffsetYPx,
                radiusPx,
                radiusPx,
                ambientPaint
            )
            nc.drawRoundRect(
                0f,
                contactOffsetYPx,
                size.width,
                size.height + contactOffsetYPx,
                radiusPx,
                radiusPx,
                contactPaint
            )
        }
    }
}

class AppleSheetScope(
    private val onRequestDismiss: (() -> Unit) -> Unit
) {
    fun dismiss(afterDismiss: () -> Unit = {}) {
        onRequestDismiss(afterDismiss)
    }
}

/**
 * Custom bottom sheet with Q-elastic spring entrance, smooth animated dismiss on button clicks,
 * nested-scroll / drag-handle swipe dismissal, and an 80dp bottom overshoot skirt.
 */
@Composable
fun AppleBottomSheet(
    onDismiss: () -> Unit,
    containerColor: Color,
    handleColor: Color,
    cornerRadius: Dp = 28.dp,
    content: @Composable AppleSheetScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val onDismissLatest by rememberUpdatedState(onDismiss)

    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var entered by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    val offsetY = remember { Animatable(0f) }
    val scrimAlpha = remember { Animatable(0f) }

    fun requestDismiss(initialVelocity: Float = 0f, afterDismiss: () -> Unit = {}) {
        if (isClosing) return
        isClosing = true
        scope.launch {
            val targetY = (sheetHeightPx.takeIf { it > 0f } ?: 1200f) + 60f
            val scrimJob = launch { scrimAlpha.animateTo(0f, tween(200)) }
            val slideJob = launch {
                offsetY.animateTo(
                    targetValue = targetY,
                    animationSpec = AgyMotion.AppleSheetCloseSpring,
                    initialVelocity = initialVelocity
                )
            }
            scrimJob.join()
            slideJob.join()
            onDismissLatest()
            afterDismiss()
        }
    }

    val sheetReady = sheetHeightPx > 0f
    LaunchedEffect(sheetReady) {
        if (sheetReady && !entered && !isClosing) {
            offsetY.snapTo(sheetHeightPx + 40f)
            entered = true
            launch { scrimAlpha.animateTo(1f, tween(220)) }
            launch { offsetY.animateTo(0f, AgyMotion.AppleSheetOpenSpring) }
        }
    }

    Dialog(
        onDismissRequest = { requestDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.apply {
                setDimAmount(0f)
                clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                setWindowAnimations(0)
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                @Suppress("DEPRECATION")
                statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                navigationBarColor = android.graphics.Color.TRANSPARENT
            }
        }

        val nestedScrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (isClosing || source != NestedScrollSource.UserInput) return Offset.Zero
                    val deltaY = available.y
                    if (deltaY < 0f && offsetY.value > 0f) {
                        val consumed = deltaY.coerceAtLeast(-offsetY.value)
                        scope.launch { offsetY.snapTo((offsetY.value + consumed).coerceAtLeast(0f)) }
                        return Offset(0f, consumed)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    if (isClosing || source != NestedScrollSource.UserInput) return Offset.Zero
                    val deltaY = available.y
                    if (deltaY > 0f) {
                        scope.launch { offsetY.snapTo((offsetY.value + deltaY).coerceAtLeast(0f)) }
                        return Offset(0f, deltaY)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (isClosing) return Velocity.Zero
                    if (offsetY.value > 0f) {
                        if (offsetY.value > sheetHeightPx * 0.28f || available.y > 1200f) {
                            requestDismiss(initialVelocity = available.y)
                        } else {
                            scope.launch {
                                offsetY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = AgyMotion.AppleSheetOpenSpring,
                                    initialVelocity = available.y
                                )
                            }
                        }
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

        val skirtPx = with(density) { 80.dp.toPx() }
        val sheetShape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)

        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.44f * scrimAlpha.value.coerceIn(0f, 1f)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !isClosing
                    ) { requestDismiss() }
            )

            Surface(
                shape = sheetShape,
                color = containerColor,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { sheetHeightPx = it.height.toFloat() }
                    .graphicsLayer {
                        alpha = if (entered) 1f else 0f
                        translationY = offsetY.value
                    }
                    .drawBehind {
                        if (entered) {
                            drawRect(
                                color = containerColor,
                                topLeft = Offset(0f, size.height - 2f),
                                size = Size(size.width, skirtPx)
                            )
                        }
                    }
                    .nestedScroll(nestedScrollConnection)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .draggable(
                                orientation = Orientation.Vertical,
                                enabled = !isClosing,
                                state = rememberDraggableState { delta ->
                                    scope.launch {
                                        val cur = offsetY.value
                                        val next = if (cur + delta < 0f) {
                                            (cur + delta * 0.18f).coerceAtLeast(-skirtPx * 0.7f)
                                        } else {
                                            cur + delta
                                        }
                                        offsetY.snapTo(next)
                                    }
                                },
                                onDragStopped = { velocity ->
                                    if (!isClosing) {
                                        if (offsetY.value > sheetHeightPx * 0.28f || velocity > 1200f) {
                                            requestDismiss(initialVelocity = velocity)
                                        } else {
                                            scope.launch {
                                                offsetY.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = AgyMotion.AppleSheetOpenSpring,
                                                    initialVelocity = velocity
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                            .padding(top = 10.dp, bottom = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(handleColor)
                        )
                    }

                    val sheetScope = remember {
                        AppleSheetScope { after -> requestDismiss(afterDismiss = after) }
                    }
                    sheetScope.content()
                }
            }
        }
    }
}

class AppleDrawerState(initialOpen: Boolean = false) {
    internal val animatable = Animatable(if (initialOpen) 1f else 0f)
    var isDragging by mutableStateOf(false)
        internal set

    val progress: Float
        get() = animatable.value

    val isOpen: Boolean
        get() = animatable.targetValue >= 0.5f

    suspend fun open(initialVelocity: Float = 0f) {
        isDragging = false
        animatable.animateTo(
            targetValue = 1f,
            animationSpec = AgyMotion.AppleDrawerOpenSpring,
            initialVelocity = initialVelocity
        )
    }

    suspend fun close(initialVelocity: Float = 0f) {
        isDragging = false
        animatable.animateTo(
            targetValue = 0f,
            animationSpec = AgyMotion.AppleDrawerCloseSpring,
            initialVelocity = initialVelocity
        )
    }
}

@Composable
fun rememberAppleDrawerState(initialOpen: Boolean = false): AppleDrawerState {
    return remember { AppleDrawerState(initialOpen) }
}

/**
 * Q-elastic spring drawer with parallax + scale main content coupling, interactive edge drag,
 * and a 56dp left overscroll skirt so overshoot never exposes a gap at the left edge.
 */
@Composable
fun AppleSpringDrawer(
    drawerState: AppleDrawerState,
    drawerWidth: Dp = 304.dp,
    drawerContainerColor: Color,
    drawerCornerRadius: Dp = 28.dp,
    gesturesEnabled: Boolean = true,
    floating: Boolean = false,
    enableGlassBlur: Boolean = false,
    backdropTickProvider: (() -> Long)? = null,
    drawerContent: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val skirtDp = 56.dp
    val floatingMarginStartDp = 10.dp
    val floatingVerticalMarginDp = 8.dp
    val drawerWidthPx = with(density) { drawerWidth.toPx() }.coerceAtLeast(1f)
    val skirtPx = with(density) { skirtDp.toPx() }
    val floatingMarginStartPx = with(density) { floatingMarginStartDp.toPx() }
    val isDarkContainer = drawerContainerColor.luminance() < 0.5f

    val useGlassDrawer = enableGlassBlur
    val contentLayer = rememberGraphicsLayer()
    var rootOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    var drawerOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    val drawerBlurPx = with(density) { 20.dp.toPx() }
    val drawerBlurEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(drawerBlurPx) {
            PlatformRenderEffect.createBlurEffect(drawerBlurPx, drawerBlurPx, Shader.TileMode.CLAMP)
                .asComposeRenderEffect()
        }
    } else null

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    fun snapDrag(deltaPx: Float) {
        scope.launch {
            drawerState.isDragging = true
            val cur = drawerState.animatable.value
            val deltaProgress = deltaPx / drawerWidthPx
            val next = if (cur + deltaProgress > 1f) {
                (1f + ((cur + deltaProgress) - 1f) * 0.22f).coerceAtMost(1.12f)
            } else {
                (cur + deltaProgress).coerceAtLeast(0f)
            }
            drawerState.animatable.snapTo(next)
        }
    }

    fun finishDrag(velocityPx: Float) {
        scope.launch {
            val vNorm = velocityPx / drawerWidthPx
            val shouldOpen = when {
                velocityPx > 650f -> true
                velocityPx < -650f -> false
                else -> drawerState.animatable.value >= 0.40f
            }
            if (shouldOpen) {
                drawerState.open(initialVelocity = vNorm)
            } else {
                drawerState.close(initialVelocity = vNorm)
            }
        }
    }

    val p = drawerState.progress
    val drawerMounted = p > 0.002f || drawerState.isDragging

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (useGlassDrawer) {
                    Modifier.onGloballyPositioned { coords ->
                        rootOffsetInWindow = coords.positionInWindow()
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (useGlassDrawer) {
                        Modifier.drawWithContent {
                            if (drawerMounted) {
                                // Read tick while drawer is visible so live particles continue updating behind the glass
                                @Suppress("UNUSED_EXPRESSION")
                                backdropTickProvider?.invoke()
                                contentLayer.record {
                                    this@drawWithContent.drawContent()
                                }
                                drawLayer(contentLayer)
                            } else {
                                this@drawWithContent.drawContent()
                            }
                        }
                    } else {
                        Modifier
                    }
                )
                .graphicsLayer {
                    if (abs(p) > 0.0005f || drawerState.isDragging) {
                        translationX = drawerWidthPx * 0.16f * p
                        val s = (1f - 0.035f * p).coerceIn(0.95f, 1.015f)
                        scaleX = s
                        scaleY = s
                    }
                }
        ) {
            content()
        }

        if (gesturesEnabled && p <= 0.002f && !drawerState.isDragging) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .padding(top = 110.dp, bottom = 140.dp)
                    .width(24.dp)
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { snapDrag(it) },
                        onDragStarted = { drawerState.isDragging = true },
                        onDragStopped = { finishDrag(it) }
                    )
            )
        }

        if (drawerMounted) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (if (floating) 0.30f else 0.34f) * p.coerceIn(0f, 1f)))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { scope.launch { drawerState.close() } }
                    .then(
                        if (gesturesEnabled) {
                            Modifier.draggable(
                                orientation = Orientation.Horizontal,
                                state = rememberDraggableState { snapDrag(it) },
                                onDragStarted = { drawerState.isDragging = true },
                                onDragStopped = { finishDrag(it) }
                            )
                        } else {
                            Modifier
                        }
                    )
            )

            if (floating) {
                val drawerShape = RoundedCornerShape(drawerCornerRadius)
                val cornerPx = with(density) { drawerCornerRadius.toPx() }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(
                            start = floatingMarginStartDp,
                            top = floatingVerticalMarginDp,
                            bottom = floatingVerticalMarginDp
                        )
                        .width(drawerWidth)
                        .graphicsLayer {
                            translationX = if (p <= 1f) {
                                (p - 1f) * (drawerWidthPx + floatingMarginStartPx)
                            } else {
                                (p - 1f) * drawerWidthPx * 0.38f
                            }
                        }
                        .applePopoverShadow(cornerRadius = drawerCornerRadius, isDark = isDarkContainer)
                        .then(
                            if (gesturesEnabled) {
                                Modifier.draggable(
                                    orientation = Orientation.Horizontal,
                                    state = rememberDraggableState { snapDrag(it) },
                                    onDragStarted = { drawerState.isDragging = true },
                                    onDragStopped = { finishDrag(it) }
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .onGloballyPositioned { coords ->
                            drawerOffsetInWindow = coords.positionInWindow()
                        }
                        .clip(drawerShape)
                ) {
                    if (useGlassDrawer && drawerBlurEffect != null) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    renderEffect = drawerBlurEffect
                                    clip = true
                                    shape = drawerShape
                                }
                                .drawBehind {
                                    @Suppress("UNUSED_EXPRESSION")
                                    backdropTickProvider?.invoke()
                                    val dx = rootOffsetInWindow.x - drawerOffsetInWindow.x
                                    val dy = rootOffsetInWindow.y - drawerOffsetInWindow.y
                                    translate(left = dx, top = dy) {
                                        drawLayer(contentLayer)
                                    }
                                }
                        )
                    }
                    // Frosted neutral body veil over live blur (derived from theme surface, zero blue cast)
                    val veilColors = if (useGlassDrawer && drawerBlurEffect != null) {
                        if (isDarkContainer) {
                            listOf(
                                drawerContainerColor.copy(alpha = 0.84f),
                                drawerContainerColor.copy(alpha = 0.89f)
                            )
                        } else {
                            listOf(
                                drawerContainerColor.copy(alpha = 0.86f),
                                drawerContainerColor.copy(alpha = 0.91f)
                            )
                        }
                    } else {
                        if (isDarkContainer) {
                            listOf(
                                drawerContainerColor.copy(alpha = 0.95f),
                                drawerContainerColor.copy(alpha = 0.97f)
                            )
                        } else {
                            listOf(
                                drawerContainerColor.copy(alpha = 0.96f),
                                drawerContainerColor.copy(alpha = 0.98f)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Brush.verticalGradient(veilColors))
                    )
                    // 0.65dp 135-degree hairline specular rim
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val w = size.width
                        val h = size.height
                        if (w <= 1f || h <= 1f) return@Canvas
                        val strokeW = 0.65.dp.toPx()
                        val half = strokeW * 0.5f
                        val rimColors = if (isDarkContainer) {
                            listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.04f),
                                Color.White.copy(alpha = 0.11f)
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.85f),
                                Color(0x389EB0C8),
                                Color.White.copy(alpha = 0.55f)
                            )
                        }
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                colors = rimColors,
                                start = Offset.Zero,
                                end = Offset(w, h)
                            ),
                            topLeft = Offset(half, half),
                            size = Size((w - strokeW).coerceAtLeast(1f), (h - strokeW).coerceAtLeast(1f)),
                            cornerRadius = CornerRadius((cornerPx - half).coerceAtLeast(0f), (cornerPx - half).coerceAtLeast(0f)),
                            style = Stroke(width = strokeW)
                        )
                    }
                    drawerContent()
                }
            } else {
                val drawerShape = RoundedCornerShape(topEnd = drawerCornerRadius, bottomEnd = drawerCornerRadius)
                val cornerPx = with(density) { drawerCornerRadius.toPx() }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(drawerWidth + skirtDp)
                        .graphicsLayer {
                            translationX = -skirtPx + (p - 1f) * drawerWidthPx
                        }
                        .applePopoverShadow(cornerRadius = drawerCornerRadius, isDark = isDarkContainer)
                        .then(
                            if (gesturesEnabled) {
                                Modifier.draggable(
                                    orientation = Orientation.Horizontal,
                                    state = rememberDraggableState { snapDrag(it) },
                                    onDragStarted = { drawerState.isDragging = true },
                                    onDragStopped = { finishDrag(it) }
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .onGloballyPositioned { coords ->
                            drawerOffsetInWindow = coords.positionInWindow()
                        }
                        .clip(drawerShape)
                ) {
                    if (useGlassDrawer && drawerBlurEffect != null) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    renderEffect = drawerBlurEffect
                                    clip = true
                                    shape = drawerShape
                                }
                                .drawBehind {
                                    @Suppress("UNUSED_EXPRESSION")
                                    backdropTickProvider?.invoke()
                                    val dx = rootOffsetInWindow.x - drawerOffsetInWindow.x
                                    val dy = rootOffsetInWindow.y - drawerOffsetInWindow.y
                                    translate(left = dx, top = dy) {
                                        drawLayer(contentLayer)
                                    }
                                }
                        )
                        val dockedVeil = if (isDarkContainer) {
                            listOf(
                                Color(0xFF0E0E0E).copy(alpha = 0.62f),
                                Color(0xFF0A0A0A).copy(alpha = 0.70f)
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.68f),
                                Color(0xFFF6F6F6).copy(alpha = 0.76f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(Brush.verticalGradient(dockedVeil))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(drawerContainerColor.copy(alpha = 0.94f))
                        )
                    }
                    // 0.65dp specular hairline along the right edge & right corners only
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val w = size.width
                        val h = size.height
                        if (w <= 1f || h <= 1f) return@Canvas
                        val strokeW = 0.65.dp.toPx()
                        val bleedPx = 2.dp.toPx()
                        val rimColors = if (isDarkContainer) {
                            listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.08f),
                                Color.White.copy(alpha = 0.14f)
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.80f),
                                Color(0x459EB0C8),
                                Color.White.copy(alpha = 0.62f)
                            )
                        }
                        drawRoundRect(
                            brush = Brush.verticalGradient(rimColors),
                            topLeft = Offset(-bleedPx, -bleedPx),
                            size = Size(w + bleedPx - strokeW * 0.5f, h + bleedPx * 2f),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = strokeW)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = skirtDp)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        drawerContent()
                    }
                }
            }
        }
    }
}

/**
 * Elastic Apple spring pop-in entrance for AlertDialogs and custom Dialog Surfaces.
 */
fun Modifier.appleDialogEntrance(): Modifier = composed {
    val density = LocalDensity.current
    val scale = remember { Animatable(0.84f) }
    val alpha = remember { Animatable(0f) }
    val offsetY = remember { Animatable(14f) }

    LaunchedEffect(Unit) {
        launch { scale.animateTo(1f, AgyMotion.AppleDialogScaleSpring) }
        launch { alpha.animateTo(1f, tween(120)) }
        launch { offsetY.animateTo(0f, AgyMotion.AppleDialogScaleSpring) }
    }

    val offsetPx = with(density) { offsetY.value.dp.toPx() }
    this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        this.alpha = alpha.value
        translationY = offsetPx
    }
}

/**
 * Tactile spring bounce entrance for ModalBottomSheet contents.
 */
fun Modifier.appleSheetEntrance(): Modifier = composed {
    val density = LocalDensity.current
    val scale = remember { Animatable(0.95f) }
    val offsetY = remember { Animatable(28f) }

    LaunchedEffect(Unit) {
        launch { scale.animateTo(1f, AgyMotion.AppleSheetSpring) }
        launch { offsetY.animateTo(0f, AgyMotion.AppleSheetSpring) }
    }

    val offsetPx = with(density) { offsetY.value.dp.toPx() }
    this.graphicsLayer {
        transformOrigin = TransformOrigin(0.5f, 1f)
        scaleX = scale.value
        scaleY = scale.value
        translationY = offsetPx
    }
}

/**
 * Clickable modifier with Apple iOS Q-elastic spring press scale feedback.
 */
fun Modifier.appleSpringPress(
    pressedScale: Float = 0.93f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedScale else 1f,
        animationSpec = AgyMotion.ApplePressScaleSpring,
        label = "appleSpringPressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * Pure spring press-scale modifier for IconButtons or controls that manage their own InteractionSource.
 */
fun Modifier.applePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.90f,
    enabled: Boolean = true
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedScale else 1f,
        animationSpec = AgyMotion.ApplePressScaleSpring,
        label = "applePressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
