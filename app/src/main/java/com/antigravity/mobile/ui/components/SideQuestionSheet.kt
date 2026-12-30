package com.antigravity.mobile.ui.components

import android.graphics.RenderEffect as PlatformRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.antigravity.mobile.core.ChatMessage
import com.antigravity.mobile.core.ConfigChoice
import com.antigravity.mobile.core.ConfigOption
import com.antigravity.mobile.core.ExecutionMode
import com.antigravity.mobile.core.ModelOption
import com.antigravity.mobile.core.OrchestratorModelCatalog
import com.antigravity.mobile.core.SideQuestionState
import com.antigravity.mobile.core.trUi
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * In-window true frosted-glass bottom sheet for side questions about a highlighted excerpt.
 * Blurs the main chat + live particle backdrop in real time, uses full-height DstIn-faded
 * messages behind unified HyperSoftGlassSurface chrome, and provides a floating true-glass
 * model + EffortParticleSlider popover with zero layout jump.
 */
@Composable
fun SideQuestionSheet(
    state: SideQuestionState,
    availableModels: List<ModelOption>,
    executionMode: ExecutionMode,
    autoExpandThinking: Boolean,
    onSelectModelEffort: (baseId: String, effort: String) -> Unit,
    onSend: (String) -> Unit,
    onCancel: () -> Unit,
    onQuoteToMain: () -> Unit,
    onPromoteToSession: () -> Unit,
    onDismiss: () -> Unit,
    mainGlassBackdrop: SoftGlassBackdropState? = null,
    isDark: Boolean = agyColors().isDark,
    baseBg: Color = agyColors().bg
) {
    val c = agyColors()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val cfg = LocalConfiguration.current
    val sheetMaxHeight = (cfg.screenHeightDp * 0.78f).dp
    val onDismissLatest by rememberUpdatedState(onDismiss)

    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var entered by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    val offsetY = remember { Animatable(0f) }
    val scrimAlpha = remember { Animatable(0f) }
    var pendingDismissAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    var sheetOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    val sheetGlassBackdrop = rememberSoftGlassBackdropState()
    val popoverGlassBackdrop = rememberSoftGlassBackdropState()
    val sheetSelectionHost = remember { SelectionToolbarOverlayState() }

    var topDeckHeightPx by remember { mutableIntStateOf(0) }
    var headerBottomPx by remember { mutableIntStateOf(0) }
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }
    var modelPillOffsetX by remember { mutableIntStateOf(0) }

    var inputText by remember { mutableStateOf("") }
    var isInputFocused by remember { mutableStateOf(false) }
    var excerptExpanded by remember { mutableStateOf(false) }
    var modelPickerOpen by remember { mutableStateOf(false) }
    val inputFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var followBottom by remember { mutableStateOf(true) }

    val focusGlow by animateFloatAsState(
        targetValue = if (isInputFocused) 1f else 0f,
        animationSpec = tween(180),
        label = "sideAskFocusGlow"
    )

    fun requestDismiss(initialVelocity: Float = 0f, actionAfter: (() -> Unit)? = null) {
        if (isClosing) return
        pendingDismissAction = actionAfter
        isClosing = true
        modelPickerOpen = false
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
            val act = pendingDismissAction
            pendingDismissAction = null
            if (act != null) act() else onDismissLatest()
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

    BackHandler(enabled = !isClosing) {
        if (modelPickerOpen) {
            modelPickerOpen = false
        } else {
            requestDismiss()
        }
    }

    val isModelOpt: (ConfigOption) -> Boolean = {
        it.category == "model" || it.id.contains("model", ignoreCase = true)
    }
    val isThoughtOpt: (ConfigOption) -> Boolean = {
        it.id.contains("thought", ignoreCase = true) ||
            it.id.contains("thinking", ignoreCase = true) ||
            it.id.contains("reasoning", ignoreCase = true) ||
            it.id.contains("effort", ignoreCase = true) ||
            it.category.contains("thought", ignoreCase = true) ||
            it.category.contains("thinking", ignoreCase = true) ||
            it.category.contains("reasoning", ignoreCase = true) ||
            it.category.contains("effort", ignoreCase = true)
    }
    val modelOpt = remember(state.configOptions) { state.configOptions.firstOrNull(isModelOpt) }
    val thoughtOpt = remember(state.configOptions) { state.configOptions.firstOrNull(isThoughtOpt) }
    val families = remember(availableModels) {
        OrchestratorModelCatalog.familiesForDefaultModel(availableModels)
    }
    val rawModelVal = modelOpt?.currentValue.orEmpty()
    val (parsedBase, parsedEff) = remember(rawModelVal) {
        OrchestratorModelCatalog.splitModelEffort(rawModelVal)
    }
    val curBase = remember(parsedBase, rawModelVal, families) {
        when {
            parsedBase.isNotBlank() -> parsedBase
            rawModelVal.isNotBlank() -> rawModelVal
            else -> families.firstOrNull()?.baseId.orEmpty()
        }
    }
    val curEffort = remember(parsedEff, thoughtOpt?.currentValue, curBase, families) {
        val eff = parsedEff.ifBlank { thoughtOpt?.currentValue.orEmpty() }.lowercase()
        val fam = families.firstOrNull { it.baseId.equals(curBase, ignoreCase = true) }
        when {
            eff == "extra" -> "xhigh"
            eff.isNotBlank() && (fam == null || fam.efforts.isEmpty() || eff in fam.efforts) -> eff
            fam != null -> fam.defaultEffort
            else -> "high"
        }
    }
    val activeFamily = remember(curBase, families) {
        families.firstOrNull { it.baseId.equals(curBase, ignoreCase = true) }
    }
    val fallbackModelLabel = trUi("模型", "Model")
    val modelPillLabel = remember(activeFamily, curBase, curEffort, fallbackModelLabel) {
        val shortName = activeFamily?.shortName ?: curBase.ifBlank { fallbackModelLabel }
        if (activeFamily != null && activeFamily.efforts.isNotEmpty() && curEffort.isNotBlank()) {
            "$shortName · ${OrchestratorModelCatalog.effortDisplayName(curEffort)}"
        } else {
            shortName
        }
    }

    LaunchedEffect(Unit) {
        delay(220)
        runCatching { inputFocus.requestFocus() }
    }

    LaunchedEffect(isDragged) {
        if (isDragged) {
            followBottom = false
        } else if (!listState.canScrollForward) {
            followBottom = true
        }
    }

    val lastMsg = state.messages.lastOrNull()
    val scrollKey = "${state.messages.size}:${(lastMsg as? ChatMessage.AssistantMessage)?.blocks?.size ?: 0}:${(lastMsg as? ChatMessage.AssistantMessage)?.blocks?.sumOf { it.hashCode() } ?: 0}"
    LaunchedEffect(scrollKey) {
        if (followBottom && state.messages.isNotEmpty()) {
            val total = listState.layoutInfo.totalItemsCount
            if (total > 0) {
                listState.scrollBy(10000f)
            }
        }
    }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isClosing || modelPickerOpen || source != NestedScrollSource.UserInput) return Offset.Zero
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
                if (isClosing || modelPickerOpen || source != NestedScrollSource.UserInput) return Offset.Zero
                val deltaY = available.y
                if (deltaY > 0f) {
                    scope.launch { offsetY.snapTo((offsetY.value + deltaY).coerceAtLeast(0f)) }
                    return Offset(0f, deltaY)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (isClosing || modelPickerOpen) return Velocity.Zero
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

    val sheetCornerDp = 28.dp
    val sheetShape = RoundedCornerShape(topStart = sheetCornerDp, topEnd = sheetCornerDp)
    val sheetCornerPx = with(density) { sheetCornerDp.toPx() }
    val skirtPx = with(density) { 80.dp.toPx() }
    val sheetBlurPx = with(density) { 24.dp.toPx() }
    val sheetBlurEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(sheetBlurPx) {
            PlatformRenderEffect.createBlurEffect(sheetBlurPx, sheetBlurPx, Shader.TileMode.CLAMP)
                .asComposeRenderEffect()
        }
    } else null

    val hasLiveSheetBlur = mainGlassBackdrop != null && sheetBlurEffect != null
    val veilTop = if (isDark) c.surface.copy(alpha = if (hasLiveSheetBlur) 0.72f else 0.94f)
        else c.surface.copy(alpha = if (hasLiveSheetBlur) 0.80f else 0.96f)
    val veilBottom = if (isDark) c.surface.copy(alpha = if (hasLiveSheetBlur) 0.80f else 0.96f)
        else c.surface.copy(alpha = if (hasLiveSheetBlur) 0.88f else 0.98f)

    Box(modifier = Modifier.fillMaxSize().zIndex(60f)) {
        // Scrim behind sheet
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f * scrimAlpha.value.coerceIn(0f, 1f)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !isClosing
                ) { requestDismiss() }
        )

        // Sheet body with true in-window blur of main chat + particles
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = sheetMaxHeight)
                .imePadding()
                .onSizeChanged { sheetHeightPx = it.height.toFloat() }
                .onGloballyPositioned { coords -> sheetOffsetInWindow = coords.positionInWindow() }
                .graphicsLayer {
                    alpha = if (entered) 1f else 0f
                    translationY = offsetY.value
                }
                .drawBehind {
                    if (entered) {
                        drawRect(
                            color = veilBottom,
                            topLeft = Offset(0f, size.height - 2f),
                            size = Size(size.width, skirtPx)
                        )
                    }
                }
                .clip(sheetShape)
                .nestedScroll(nestedScrollConnection)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            // Record Layers 0–3 (sheet blur, messages, header, excerpt card, composer) so the floating
            // model picker genuinely blurs and refracts everything underneath it including the excerpt card.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .softGlassBackdropSource(popoverGlassBackdrop)
            ) {
            // Layer 0: Blurred main chat + live particle backdrop
            if (mainGlassBackdrop != null && sheetBlurEffect != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            renderEffect = sheetBlurEffect
                            clip = true
                            shape = sheetShape
                        }
                        .drawBehind {
                            if (mainGlassBackdrop.hasParticleLayer) {
                                @Suppress("UNUSED_EXPRESSION")
                                mainGlassBackdrop.particleFrameTick
                                val pdx = mainGlassBackdrop.particleOffsetInWindow.x - sheetOffsetInWindow.x
                                val pdy = mainGlassBackdrop.particleOffsetInWindow.y - sheetOffsetInWindow.y
                                translate(left = pdx, top = pdy) {
                                    drawLayer(mainGlassBackdrop.particleLayer)
                                }
                            }
                            val dx = mainGlassBackdrop.rootOffsetInWindow.x - sheetOffsetInWindow.x
                            val dy = mainGlassBackdrop.rootOffsetInWindow.y - sheetOffsetInWindow.y
                            translate(left = dx, top = dy) {
                                drawLayer(mainGlassBackdrop.layer)
                            }
                        }
                )
            }

            // Strictly neutral charcoal/light smoked veil
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Brush.verticalGradient(listOf(veilTop, veilBottom)))
            )

            // Crisp 0.65dp top hairline specular rim
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                if (w > 4f && h > 4f) {
                    val strokeW = 0.65.dp.toPx()
                    val half = strokeW * 0.5f
                    val rimColors = if (isDark) {
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.04f),
                            Color.White.copy(alpha = 0.10f)
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.78f),
                            Color(0x289EB0C8).copy(alpha = 0.18f),
                            Color.White.copy(alpha = 0.45f)
                        )
                    }
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = rimColors,
                            start = Offset.Zero,
                            end = Offset(w, h)
                        ),
                        topLeft = Offset(half, half),
                        size = Size((w - strokeW).coerceAtLeast(1f), (h + sheetCornerPx).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius((sheetCornerPx - half).coerceAtLeast(0f)),
                        style = Stroke(width = strokeW)
                    )
                }
            }

            val topDeckHeightDp = with(density) { topDeckHeightPx.toDp() }.let { if (it > 0.dp) it else 104.dp }
            val bottomBarHeightDp = with(density) { bottomBarHeightPx.toDp() }.let { if (it > 0.dp) it else 68.dp }

            // Layer 1: Full-height messages scrolling behind glass top deck & composer with DstIn fade
            CompositionLocalProvider(LocalSelectionToolbarHost provides sheetSelectionHost) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .softGlassBackdropSourceWithMask(sheetGlassBackdrop) {
                            val h = size.height.coerceAtLeast(1f)
                            val topDeckF = if (topDeckHeightPx > 0) topDeckHeightPx.toFloat() else 104.dp.toPx()
                            val botBarF = if (bottomBarHeightPx > 0) bottomBarHeightPx.toFloat() else 68.dp.toPx()
                            val topClearEnd = ((topDeckF - 4.dp.toPx()) / h).coerceIn(0f, 0.45f)
                            val topSolid = ((topDeckF + 14.dp.toPx()) / h).coerceIn(topClearEnd, 0.55f)
                            val botSolid = ((h - botBarF - 16.dp.toPx()) / h).coerceIn(topSolid, 0.96f)
                            val botClearStart = ((h - botBarF + 2.dp.toPx()) / h).coerceIn(botSolid, 1f)
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0f to Color.Transparent,
                                        topClearEnd to Color.Transparent,
                                        topSolid to Color.Black,
                                        botSolid to Color.Black,
                                        botClearStart to Color.Transparent,
                                        1f to Color.Transparent
                                    )
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    if (state.messages.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = topDeckHeightDp, bottom = bottomBarHeightDp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = trUi("针对选中内容直接追问，关闭后不留记录", "Ask about the excerpt — discarded when closed"),
                                fontSize = 12.5.sp,
                                color = c.textMuted
                            )
                        }
                    } else {
                        val lastAssistantId = state.messages.lastOrNull { it is ChatMessage.AssistantMessage }?.id
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                top = topDeckHeightDp + 8.dp,
                                bottom = bottomBarHeightDp + 14.dp,
                                start = 14.dp,
                                end = 14.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.messages, key = { it.id }) { msg ->
                                when (msg) {
                                    is ChatMessage.UserMessage -> UserMessageBubble(msg = msg)
                                    is ChatMessage.AssistantMessage -> AssistantMessageCard(
                                        msg = msg,
                                        canRetry = false,
                                        onRetry = {},
                                        defaultExpandTimeline = false,
                                        autoExpandThinking = autoExpandThinking,
                                        showActionRow = true,
                                        executionMode = executionMode,
                                        sessionId = state.tempSessionId,
                                        liveFocusText = if (msg.id == lastAssistantId && msg.isStreaming) state.focusText else ""
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Layer 2: Top floating glass deck (drag handle + header pills + excerpt card)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { topDeckHeightPx = it.height }
            ) {
                // Drag handle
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
                            .background(if (isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.18f))
                    )
                }

                // Header row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            headerBottomPx = (coords.positionInParent().y + coords.size.height).roundToInt()
                        }
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = trUi("侧边提问", "Side Ask"),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.textPrimary
                    )

                    HyperSoftGlassSurface(
                        backdrop = sheetGlassBackdrop,
                        isDark = isDark,
                        baseBg = c.surface,
                        shape = RoundedCornerShape(999.dp),
                        cornerRadiusDp = 16.dp,
                        blurRadiusDp = 7.5.dp,
                        bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                        transparentBackdrop = true,
                        lensRefraction = 0.18f,
                        showAmbientShadow = false,
                        onClick = { modelPickerOpen = !modelPickerOpen },
                        modifier = Modifier
                            .height(30.dp)
                            .onGloballyPositioned { coords ->
                                modelPillOffsetX = coords.positionInParent().x.roundToInt()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = modelPillLabel,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 128.dp)
                            )
                            val mRot by animateFloatAsState(
                                targetValue = if (modelPickerOpen) 180f else 0f,
                                animationSpec = AgyMotion.AppleChevronSpring,
                                label = "sideAskModelChevron"
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = c.textMuted,
                                modifier = Modifier
                                    .size(14.dp)
                                    .graphicsLayer { rotationZ = mRot }
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    HyperSoftGlassSurface(
                        backdrop = sheetGlassBackdrop,
                        isDark = isDark,
                        baseBg = c.surface,
                        shape = RoundedCornerShape(999.dp),
                        cornerRadiusDp = 15.dp,
                        blurRadiusDp = 7.5.dp,
                        bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                        transparentBackdrop = true,
                        lensRefraction = 0.18f,
                        showAmbientShadow = false,
                        onClick = { requestDismiss(actionAfter = onQuoteToMain) },
                        modifier = Modifier.height(30.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FormatQuote,
                                contentDescription = null,
                                tint = c.textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = trUi("引用", "Quote"),
                                fontSize = 11.5.sp,
                                color = c.textPrimary
                            )
                        }
                    }

                    if (state.tempSessionId != null && state.messages.isNotEmpty() && !state.isStreaming) {
                        HyperSoftGlassSurface(
                            backdrop = sheetGlassBackdrop,
                            isDark = isDark,
                            baseBg = c.surface,
                            shape = RoundedCornerShape(999.dp),
                            cornerRadiusDp = 15.dp,
                            blurRadiusDp = 7.5.dp,
                            bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                            transparentBackdrop = true,
                            lensRefraction = 0.18f,
                            showAmbientShadow = false,
                            onClick = { requestDismiss(actionAfter = onPromoteToSession) },
                            modifier = Modifier.height(30.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = c.accent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = trUi("转新会话", "Save"),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textPrimary
                                )
                            }
                        }
                    }

                    HyperSoftGlassSurface(
                        backdrop = sheetGlassBackdrop,
                        isDark = isDark,
                        baseBg = c.surface,
                        shape = CircleShape,
                        cornerRadiusDp = 15.dp,
                        blurRadiusDp = 7.5.dp,
                        bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                        transparentBackdrop = true,
                        lensRefraction = 0.18f,
                        showAmbientShadow = false,
                        onClick = { requestDismiss() },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = trUi("关闭", "Close"),
                            tint = c.textMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                // Collapsible excerpt capsule wrapped in matching glass
                if (state.selectedText.isNotBlank()) {
                    val preview = remember(state.selectedText) {
                        state.selectedText.replace(Regex("\\s+"), " ").trim()
                    }
                    val excerptScroll = rememberScrollState()
                    val exTopFade by animateFloatAsState(
                        targetValue = if (excerptScroll.canScrollBackward) 1f else 0f,
                        animationSpec = tween(140),
                        label = "exTopFade"
                    )
                    val exBotFade by animateFloatAsState(
                        targetValue = if (excerptScroll.canScrollForward) 1f else 0f,
                        animationSpec = tween(140),
                        label = "exBotFade"
                    )
                    HyperSoftGlassSurface(
                        backdrop = sheetGlassBackdrop,
                        isDark = isDark,
                        baseBg = c.surface,
                        shape = RoundedCornerShape(14.dp),
                        cornerRadiusDp = 14.dp,
                        blurRadiusDp = 7.5.dp,
                        bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                        transparentBackdrop = true,
                        lensRefraction = 0.16f,
                        showAmbientShadow = false,
                        contentAlignment = Alignment.TopStart,
                        onClick = { excerptExpanded = !excerptExpanded },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FormatQuote,
                                    contentDescription = null,
                                    tint = c.textMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (excerptExpanded) trUi("已选中片段", "Selected excerpt") else preview,
                                    fontSize = 12.sp,
                                    lineHeight = 16.5.sp,
                                    color = c.textSecondary,
                                    maxLines = if (excerptExpanded) 1 else 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                val rot by animateFloatAsState(
                                    targetValue = if (excerptExpanded) 180f else 0f,
                                    animationSpec = AgyMotion.AppleChevronSpring,
                                    label = "sideAskExcerptChevron"
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = c.textMuted,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .graphicsLayer { rotationZ = rot }
                                )
                            }
                            AnimatedVisibility(
                                visible = excerptExpanded,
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
                                Text(
                                    text = state.selectedText,
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = c.textSecondary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 132.dp)
                                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                        .drawWithContent {
                                            drawContent()
                                            val h = size.height
                                            if (h > 4f) {
                                                val fadePx = 14.dp.toPx().coerceAtMost(h * 0.3f)
                                                if (exTopFade > 0.01f) {
                                                    drawRect(
                                                        brush = Brush.verticalGradient(
                                                            listOf(Color.Black.copy(alpha = 1f - exTopFade), Color.Black),
                                                            startY = 0f,
                                                            endY = fadePx
                                                        ),
                                                        topLeft = Offset.Zero,
                                                        size = Size(size.width, fadePx),
                                                        blendMode = BlendMode.DstIn
                                                    )
                                                }
                                                if (exBotFade > 0.01f) {
                                                    drawRect(
                                                        brush = Brush.verticalGradient(
                                                            listOf(Color.Black, Color.Black.copy(alpha = 1f - exBotFade)),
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
                                        .verticalScroll(excerptScroll)
                                        .padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Layer 3: Bottom floating glass composer
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .onSizeChanged { bottomBarHeightPx = it.height }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!state.errorMessage.isNullOrBlank()) {
                    Text(
                        text = state.errorMessage,
                        fontSize = 11.5.sp,
                        color = c.red,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                HyperSoftGlassSurface(
                    backdrop = sheetGlassBackdrop,
                    isDark = isDark,
                    baseBg = c.surface,
                    shape = RoundedCornerShape(24.dp),
                    cornerRadiusDp = 24.dp,
                    blurRadiusDp = 7.5.dp,
                    highlightGlow = focusGlow * 0.78f,
                    bodyVeilBoost = if (isDark) 0.14f else 0.16f,
                    transparentBackdrop = true,
                    lensRefraction = 0.18f,
                    showAmbientShadow = false,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 15.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = trUi("针对选中内容提问...", "Ask about the excerpt..."),
                                    fontSize = 14.sp,
                                    color = c.textMuted
                                )
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                textStyle = TextStyle(
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = c.textPrimary
                                ),
                                cursorBrush = SolidColor(c.accent),
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        val t = inputText.trim()
                                        if (t.isNotEmpty() && !state.isStreaming) {
                                            inputText = ""
                                            onSend(t)
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(inputFocus)
                                    .onFocusChanged { isInputFocused = it.isFocused }
                            )
                        }

                        val canSend = inputText.isNotBlank() && !state.isStreaming
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        state.isStreaming -> c.red.copy(alpha = 0.22f)
                                        canSend -> c.accent
                                        else -> if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
                                    }
                                )
                                .clickable {
                                    if (state.isStreaming) {
                                        onCancel()
                                    } else {
                                        val t = inputText.trim()
                                        if (t.isNotEmpty()) {
                                            inputText = ""
                                            onSend(t)
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.isStreaming) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                                contentDescription = if (state.isStreaming) trUi("停止", "Stop") else trUi("发送", "Send"),
                                tint = when {
                                    state.isStreaming -> c.red
                                    canSend -> c.onAccent
                                    else -> c.textMuted
                                },
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
            } // end popoverGlassBackdrop source

            // Layer 4: Floating true-glass model picker popover (never pushes down content)
            if (modelPickerOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(30f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { modelPickerOpen = false }
                )
            }

            val popoverWidthDp = minOf(256, (cfg.screenWidthDp - 36).coerceAtLeast(220)).dp
            val popoverWidthPx = with(density) { popoverWidthDp.roundToPx() }
            val padEdgePx = with(density) { 14.dp.roundToPx() }
            val screenWidthPx = with(density) { cfg.screenWidthDp.dp.roundToPx() }
            val anchorX = modelPillOffsetX.coerceIn(
                padEdgePx,
                (screenWidthPx - popoverWidthPx - padEdgePx).coerceAtLeast(padEdgePx)
            )
            val anchorY = (if (headerBottomPx > 0) headerBottomPx else with(density) { 56.dp.roundToPx() }) +
                with(density) { 4.dp.roundToPx() }

            AnimatedVisibility(
                visible = modelPickerOpen,
                enter = scaleIn(
                    initialScale = 0.94f,
                    transformOrigin = TransformOrigin(0.22f, 0f),
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
                ) + fadeIn(tween(150)),
                exit = scaleOut(
                    targetScale = 0.95f,
                    transformOrigin = TransformOrigin(0.22f, 0f),
                    animationSpec = tween(110)
                ) + fadeOut(tween(110)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(anchorX, anchorY) }
                    .zIndex(35f)
            ) {
                val modelListScroll = rememberScrollState()
                val mTopFade by animateFloatAsState(
                    targetValue = if (modelListScroll.canScrollBackward) 1f else 0f,
                    animationSpec = tween(140),
                    label = "sideModelTopFade"
                )
                val mBotFade by animateFloatAsState(
                    targetValue = if (modelListScroll.canScrollForward) 1f else 0f,
                    animationSpec = tween(140),
                    label = "sideModelBotFade"
                )
                HyperSoftGlassSurface(
                    backdrop = popoverGlassBackdrop,
                    isDark = isDark,
                    baseBg = c.surface,
                    shape = RoundedCornerShape(18.dp),
                    cornerRadiusDp = 18.dp,
                    blurRadiusDp = 12.dp,
                    bodyVeilBoost = if (isDark) 0.16f else 0.14f,
                    transparentBackdrop = false,
                    lensRefraction = 0.25f,
                    showAmbientShadow = true,
                    contentAlignment = Alignment.TopStart,
                    modifier = Modifier.width(popoverWidthDp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val rowBounds = remember(families.size) { mutableStateMapOf<Int, Pair<Float, Float>>() }
                        val selIdx = families.indexOfFirst { it.baseId.equals(curBase, ignoreCase = true) }
                        val targetBounds = if (selIdx >= 0) rowBounds[selIdx] else null
                        val pillY by animateFloatAsState(
                            targetValue = targetBounds?.first ?: 0f,
                            animationSpec = spring(dampingRatio = 0.74f, stiffness = 480f),
                            label = "sideModelPillY"
                        )
                        val pillH by animateFloatAsState(
                            targetValue = targetBounds?.second ?: 0f,
                            animationSpec = spring(dampingRatio = 0.74f, stiffness = 480f),
                            label = "sideModelPillH"
                        )
                        val pillAlpha by animateFloatAsState(
                            targetValue = if (targetBounds != null && targetBounds.second > 0f) 1f else 0f,
                            animationSpec = tween(140),
                            label = "sideModelPillAlpha"
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    val h = size.height
                                    if (h > 4f) {
                                        val fadePx = 16.dp.toPx().coerceAtMost(h * 0.28f)
                                        if (mTopFade > 0.01f) {
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    listOf(Color.Black.copy(alpha = 1f - mTopFade), Color.Black),
                                                    startY = 0f,
                                                    endY = fadePx
                                                ),
                                                topLeft = Offset.Zero,
                                                size = Size(size.width, fadePx),
                                                blendMode = BlendMode.DstIn
                                            )
                                        }
                                        if (mBotFade > 0.01f) {
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    listOf(Color.Black, Color.Black.copy(alpha = 1f - mBotFade)),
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
                                .verticalScroll(modelListScroll)
                                .padding(6.dp)
                        ) {
                            if (pillH > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(with(density) { pillH.toDp() })
                                        .graphicsLayer {
                                            translationY = pillY
                                            alpha = pillAlpha
                                        }
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.075f))
                                )
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                families.forEachIndexed { idx, fam ->
                                    val isSel = fam.baseId.equals(curBase, ignoreCase = true)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onPlaced { coords ->
                                                rowBounds[idx] = coords.positionInParent().y to coords.size.height.toFloat()
                                            }
                                            .clip(RoundedCornerShape(10.dp))
                                            .appleSpringPress(pressedScale = 0.98f) {
                                                val nextEff = if (fam.efforts.isNotEmpty()) {
                                                    if (curEffort in fam.efforts) curEffort else fam.defaultEffort
                                                } else ""
                                                onSelectModelEffort(fam.baseId, nextEff)
                                                if (fam.efforts.isEmpty()) modelPickerOpen = false
                                            }
                                            .padding(horizontal = 10.dp, vertical = 7.5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = fam.displayName,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (isSel) c.textPrimary else c.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                                        )
                                        Box(
                                            modifier = Modifier.size(18.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AgyAnimatedCheck(visible = isSel, size = 16.dp)
                                        }
                                    }
                                }
                            }
                        }

                        if (activeFamily != null && activeFamily.efforts.isNotEmpty()) {
                            val effortChoices = remember(activeFamily.efforts) {
                                activeFamily.efforts.map { eff ->
                                    ConfigChoice(
                                        value = eff,
                                        name = OrchestratorModelCatalog.effortDisplayName(eff)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                            ) {
                                EffortParticleSlider(
                                    choices = effortChoices,
                                    currentValue = curEffort,
                                    title = trUi("推理强度", "Reasoning effort"),
                                    onSelect = { eff -> onSelectModelEffort(activeFamily.baseId, eff) }
                                )
                            }
                        }
                    }
                }
            }

            // Layer 5: Same-window true glass selection pill for messages inside the sheet
            SelectionToolbarOverlayLayer(
                host = sheetSelectionHost,
                backdrop = sheetGlassBackdrop,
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
