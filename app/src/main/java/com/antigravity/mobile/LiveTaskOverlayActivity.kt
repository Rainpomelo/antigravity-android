package com.antigravity.mobile

import android.app.ActivityOptions
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.antigravity.mobile.ui.components.appleSpringPress
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antigravity.mobile.core.AgyEngineService
import com.antigravity.mobile.core.AppI18n
import com.antigravity.mobile.core.AppPrefs
import com.antigravity.mobile.core.ChatMessage
import com.antigravity.mobile.core.LiveTaskStateHolder
import com.antigravity.mobile.core.LocalAppLanguage
import com.antigravity.mobile.core.ThemeMode
import com.antigravity.mobile.core.trUi
import com.antigravity.mobile.ui.components.AnimatedEllipsisText
import com.antigravity.mobile.ui.components.AntigravityParticlesLayer
import com.antigravity.mobile.ui.components.AssistantMessageCard
import com.antigravity.mobile.ui.components.ParticleTouchController
import com.antigravity.mobile.ui.components.UserMessageBubble
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.AntigravityTheme
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LiveTaskOverlayActivity : ComponentActivity() {

    override fun onResume() {
        super.onResume()
        LiveTaskStateHolder.setOverlayVisibility(visible = true, isTrueOverlay = false)
        AgyEngineService.notifyOverlayVisibility(this, true)
    }

    override fun onPause() {
        LiveTaskStateHolder.setOverlayVisibility(visible = false, isTrueOverlay = false)
        AgyEngineService.notifyOverlayVisibility(this, false)
        super.onPause()
    }

    override fun onDestroy() {
        LiveTaskStateHolder.setOverlayVisibility(visible = false, isTrueOverlay = false)
        AgyEngineService.notifyOverlayVisibility(this, false)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!LiveTaskStateHolder.state.value.isRunning) {
            AgyEngineService.dismissCompletedLiveTask(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
        val prefs = AppPrefs(this)
        AppI18n.apply(prefs.appLanguage)

        setContent {
            val snap by LiveTaskStateHolder.state.collectAsStateWithLifecycle()
            val appLang by AppI18n.languageFlow.collectAsStateWithLifecycle()
            var particleConfig by remember { mutableStateOf(prefs.particleConfig) }
            var themeMode by remember { mutableStateOf(prefs.themeMode) }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        particleConfig = prefs.particleConfig
                        themeMode = prefs.themeMode
                        AppI18n.apply(prefs.appLanguage)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }
            CompositionLocalProvider(LocalAppLanguage provides appLang) {
            AntigravityTheme(
                themeMode = themeMode,
                useDynamicColor = prefs.useDynamicColor,
                lightPalette = prefs.lightPalette,
                darkPalette = prefs.darkPalette
            ) {
                val c = agyColors()
                val isDarkOverlay = when (themeMode) {
                    ThemeMode.DARK -> true
                    ThemeMode.LIGHT -> false
                    ThemeMode.SYSTEM -> isSystemInDarkTheme()
                }
                val overlayParticleTouch = remember { ParticleTouchController() }
                var overlayCardSize by remember { mutableStateOf(IntSize.Zero) }
                var visible by remember { mutableStateOf(false) }
                var isDismissing by remember { mutableStateOf(false) }
                var isExpandingToFull by remember { mutableStateOf(false) }
                var followUpText by remember { mutableStateOf("") }
                var showAttachBar by remember { mutableStateOf(false) }
                var justSentFeedback by remember { mutableStateOf(false) }
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = snap.messages.size)
                val scope = rememberCoroutineScope()
                val density = LocalDensity.current
                val haptic = LocalHapticFeedback.current

                val imagePicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri ->
                    if (uri != null) {
                        AgyEngineService.onAttachImageUriRequested?.invoke(uri)
                    }
                }
                val filePicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        AgyEngineService.onAttachFileUriRequested?.invoke(uri)
                    }
                }

                val dragOffsetY = remember { Animatable(0f) }
                var crossedThreshold by remember { mutableStateOf(false) }
                var restingHeightPx by remember { mutableIntStateOf(0) }
                var expandStartHeightDp by remember { mutableStateOf(0.dp) }
                val expandThresholdPx = with(density) { 56.dp.toPx() }
                val expandMaxPx = with(density) { 120.dp.toPx() }
                val dismissUpThresholdPx = with(density) { 44.dp.toPx() }
                val dismissUpMaxPx = with(density) { 80.dp.toPx() }

                val liveDragDp = if (!isExpandingToFull && dragOffsetY.value > 0f) {
                    with(density) { (dragOffsetY.value * 0.72f).toDp() }
                } else {
                    0.dp
                }

                fun dismissToIsland() {
                    if (isDismissing || isExpandingToFull) return
                    isDismissing = true
                    visible = false
                    scope.launch {
                        delay(235L)
                        finish()
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            @Suppress("DEPRECATION")
                            overridePendingTransition(0, 0)
                        }
                    }
                }

                fun expandToFullApp() {
                    if (isDismissing || isExpandingToFull) return
                    expandStartHeightDp = if (restingHeightPx > 0) {
                        with(density) { restingHeightPx.toDp() } + liveDragDp
                    } else {
                        360.dp + liveDragDp
                    }
                    isExpandingToFull = true
                    scope.launch {
                        delay(210L)
                        val options = ActivityOptions.makeCustomAnimation(
                            this@LiveTaskOverlayActivity,
                            0,
                            0
                        )
                        startActivity(
                            Intent(this@LiveTaskOverlayActivity, MainActivity::class.java).apply {
                                addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                                )
                                putExtra(MainActivity.EXTRA_FROM_OVERLAY_EXPAND, true)
                            },
                            options.toBundle()
                        )
                        delay(80L)
                        finish()
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            @Suppress("DEPRECATION")
                            overridePendingTransition(0, 0)
                        }
                    }
                }

                BackHandler(enabled = !isDismissing && !isExpandingToFull) { dismissToIsland() }

                val scrimAlpha by animateFloatAsState(
                    targetValue = if (visible) 0.44f else 0f,
                    animationSpec = tween(
                        durationMillis = if (visible) 220 else 210,
                        easing = if (visible) AgyMotion.StrongEaseOut else AgyMotion.EmphasizedAccelerate
                    ),
                    label = "overlayScrimAlpha"
                )
                val expandProgress by animateFloatAsState(
                    targetValue = if (isExpandingToFull) 1f else 0f,
                    animationSpec = tween(210, easing = AgyMotion.EmphasizedDecelerate),
                    label = "expandToFullProgress"
                )

                LaunchedEffect(Unit) { visible = true }
                LaunchedEffect(snap.isRunning) {
                    if (!snap.isRunning) {
                        AgyEngineService.dismissCompletedLiveTask(this@LiveTaskOverlayActivity)
                    }
                }
                LaunchedEffect(justSentFeedback) {
                    if (justSentFeedback) {
                        delay(2000L)
                        justSentFeedback = false
                    }
                }

                val lastMsg = snap.messages.lastOrNull()
                val lastKey = when (lastMsg) {
                    is ChatMessage.AssistantMessage -> "${lastMsg.id}:${lastMsg.blocks.size}:${lastMsg.blocks.lastOrNull().hashCode()}"
                    is ChatMessage.UserMessage -> "${lastMsg.id}:${lastMsg.text.length}"
                    null -> "empty"
                }
                LaunchedEffect(snap.messages.size, lastKey) {
                    if (snap.messages.isNotEmpty()) {
                        listState.scrollToItem(snap.messages.size)
                    }
                }

                fun submitFollowUp() {
                    val clean = followUpText.trim()
                    if (clean.isEmpty() && snap.attachedImages.isEmpty() && snap.attachedFiles.isEmpty()) return
                    followUpText = ""
                    showAttachBar = false
                    justSentFeedback = true
                    AgyEngineService.sendFollowUpPrompt(this@LiveTaskOverlayActivity, clean)
                }

                val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val imeBottomInset = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                val effectiveBottomInset = maxOf(navBottomInset, imeBottomInset)

                val outerHorizPadding = lerp(12.dp, 0.dp, expandProgress)
                val outerTopPadding = lerp(topInset + 12.dp, 0.dp, expandProgress)
                val outerBottomPadding = lerp(effectiveBottomInset + 12.dp, 0.dp, expandProgress)
                val innerTopPadding = lerp(14.dp, topInset + 14.dp, expandProgress)
                val innerBottomPadding = lerp(4.dp, navBottomInset + 12.dp, expandProgress)
                val cardCorner = lerp(28.dp, 0.dp, expandProgress)
                val cardColor = lerp(c.surface, c.bg, expandProgress)
                val cardShadow = lerp(20.dp, 0.dp, expandProgress)
                val cardBorderAlpha = (1f - expandProgress).coerceIn(0f, 1f)

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { dismissToIsland() }
                        .padding(
                            start = outerHorizPadding,
                            end = outerHorizPadding,
                            top = outerTopPadding,
                            bottom = outerBottomPadding
                        ),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val fullHeightDp = maxHeight
                    val restingBaseDp = if (restingHeightPx > 0) with(density) { restingHeightPx.toDp() } else 0.dp
                    val targetExpandHeightDp = when {
                        isExpandingToFull -> lerp(expandStartHeightDp, fullHeightDp, expandProgress)
                        liveDragDp > 0.dp && restingBaseDp > 0.dp ->
                            (restingBaseDp + liveDragDp).coerceAtMost(maxHeight)
                        else -> androidx.compose.ui.unit.Dp.Unspecified
                    }

                    AnimatedVisibility(
                        visible = visible,
                        enter = scaleIn(
                            initialScale = 0.72f,
                            transformOrigin = TransformOrigin(0.5f, 0f),
                            animationSpec = AgyMotion.ApplePopupScaleSpring
                        ) + slideInVertically(
                            initialOffsetY = { -with(density) { 42.dp.roundToPx() } },
                            animationSpec = spring(dampingRatio = 0.66f, stiffness = 360f)
                        ) + fadeIn(tween(140)),
                        exit = scaleOut(
                            targetScale = 0.56f,
                            transformOrigin = TransformOrigin(0.5f, 0f),
                            animationSpec = tween(220, easing = AgyMotion.EmphasizedAccelerate)
                        ) + slideOutVertically(
                            targetOffsetY = { -with(density) { 64.dp.roundToPx() } },
                            animationSpec = tween(220, easing = AgyMotion.EmphasizedAccelerate)
                        ) + fadeOut(tween(180))
                    ) {
                        val heightModifier = if (targetExpandHeightDp != androidx.compose.ui.unit.Dp.Unspecified) {
                            Modifier.height(targetExpandHeightDp)
                        } else {
                            Modifier.heightIn(max = 640.dp)
                        }
                        Surface(
                            shape = RoundedCornerShape(cardCorner),
                            color = cardColor,
                            tonalElevation = 6.dp * cardBorderAlpha,
                            shadowElevation = cardShadow,
                            border = BorderStroke(0.8.dp, c.borderStrong.copy(alpha = cardBorderAlpha)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(heightModifier)
                                .onSizeChanged {
                                    if (!isExpandingToFull && dragOffsetY.value == 0f && it.height > 0) {
                                        restingHeightPx = it.height
                                    }
                                }
                                .graphicsLayer {
                                    if (!isExpandingToFull && dragOffsetY.value < 0f) {
                                        transformOrigin = TransformOrigin(0.5f, 0f)
                                        val dragUpFraction = (-dragOffsetY.value / dismissUpThresholdPx).coerceIn(0f, 1f)
                                        translationY = dragOffsetY.value * 0.45f
                                        scaleX = 1f - 0.04f * dragUpFraction
                                        scaleY = 1f - 0.04f * dragUpFraction
                                    }
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { /* absorb touches inside floating sheet */ }
                        ) {
                            val contentFade = (1f - ((expandProgress - 0.35f) / 0.55f)).coerceIn(0f, 1f)
                            val overlayParticleAlpha = if (particleConfig.showInOverlay) {
                                particleConfig.chatAlpha * contentFade
                            } else {
                                0f
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onSizeChanged { overlayCardSize = it }
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                                val first = ev.changes.firstOrNull()
                                                if (first != null && overlayCardSize.width > 0 && overlayCardSize.height > 0) {
                                                    val isDown = ev.changes.any { it.pressed }
                                                    overlayParticleTouch.update(
                                                        nx = first.position.x / overlayCardSize.width.toFloat(),
                                                        ny = first.position.y / overlayCardSize.height.toFloat(),
                                                        isDown = isDown
                                                    )
                                                }
                                            }
                                        }
                                    }
                            ) {
                                if (overlayParticleAlpha > 0.01f) {
                                    AntigravityParticlesLayer(
                                        isDark = isDarkOverlay,
                                        config = particleConfig,
                                        alpha = overlayParticleAlpha,
                                        touchController = overlayParticleTouch,
                                        modifier = Modifier.matchParentSize()
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = contentFade
                                        }
                                        .padding(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = innerTopPadding,
                                            bottom = innerBottomPadding
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                // Interleaved Antigravity Timeline + Live Conversation Stream
                                val fillConversationWeight = isExpandingToFull || liveDragDp > 0.dp
                                if (snap.messages.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (fillConversationWeight) {
                                                    Modifier.weight(1f, fill = true)
                                                } else {
                                                    Modifier.heightIn(min = 120.dp)
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = trUi("暂无对话，可在下方直接发指令", "No messages yet. Send a prompt below."),
                                            fontSize = 13.sp,
                                            color = c.textMuted
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        state = listState,
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                        contentPadding = PaddingValues(vertical = 4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f, fill = fillConversationWeight)
                                            .then(
                                                if (fillConversationWeight) {
                                                    Modifier
                                                } else {
                                                    Modifier.heightIn(min = 120.dp, max = 480.dp)
                                                }
                                            )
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
                                        item(key = "__overlay_bottom_anchor__") {
                                            Spacer(Modifier.height(1.dp))
                                        }
                                    }
                                }

                                // Inline attachment previews + picker strip + follow-up input bar + clickable pull-down chevron
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (snap.attachedFiles.isNotEmpty()) {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            itemsIndexed(snap.attachedFiles) { idx, f ->
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(c.surfaceSubtle)
                                                        .clickable { AgyEngineService.onRemoveAttachedFileRequested?.invoke(idx) }
                                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(Icons.Rounded.Description, contentDescription = null, tint = c.accent, modifier = Modifier.size(13.dp))
                                                    Text(f.name, fontSize = 12.sp, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Icon(Icons.Rounded.Close, contentDescription = trUi("移除", "Remove"), tint = c.textMuted, modifier = Modifier.size(13.dp))
                                                }
                                            }
                                        }
                                    }

                                    if (snap.attachedImages.isNotEmpty()) {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            itemsIndexed(snap.attachedImages) { idx, img ->
                                                Box(modifier = Modifier.size(54.dp)) {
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
                                                                .clip(RoundedCornerShape(12.dp))
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .padding(2.dp)
                                                            .size(17.dp)
                                                            .clip(CircleShape)
                                                            .background(Color.Black.copy(alpha = 0.65f))
                                                            .clickable { AgyEngineService.onRemoveAttachedImageRequested?.invoke(idx) },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = showAttachBar,
                                        enter = expandVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeIn(tween(140)),
                                        exit = shrinkVertically(animationSpec = AgyMotion.AppleExpandSizeSpring) + fadeOut(tween(100))
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(horizontal = 2.dp)
                                        ) {
                                            OverlayAttachOptionPill(
                                                icon = Icons.Rounded.Image,
                                                label = trUi("选择图片", "Pick image"),
                                                containerColor = c.surfaceElevated,
                                                borderColor = c.border,
                                                contentColor = c.textPrimary
                                            ) {
                                                showAttachBar = false
                                                imagePicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                            OverlayAttachOptionPill(
                                                icon = Icons.Rounded.AttachFile,
                                                label = trUi("选择文件", "Pick file"),
                                                containerColor = c.surfaceElevated,
                                                borderColor = c.border,
                                                contentColor = c.textPrimary
                                            ) {
                                                showAttachBar = false
                                                filePicker.launch(arrayOf("*/*"))
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(c.surfaceElevated)
                                            .border(0.8.dp, c.border, RoundedCornerShape(22.dp))
                                            .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val plusRotation by animateFloatAsState(
                                            targetValue = if (showAttachBar) 45f else 0f,
                                            animationSpec = AgyMotion.AppleChevronSpring,
                                            label = "attachPlusRotation"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(if (showAttachBar) c.accentContainer else c.surfaceSubtle)
                                                .appleSpringPress(pressedScale = 0.88f) { showAttachBar = !showAttachBar },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = trUi("添加图片或文件", "Add image or file"),
                                                tint = if (showAttachBar) c.onAccentContainer else c.textSecondary,
                                                modifier = Modifier
                                                    .size(19.dp)
                                                    .graphicsLayer { rotationZ = plusRotation }
                                            )
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            if (followUpText.isEmpty()) {
                                                Text(
                                                    text = if (snap.isRunning) {
                                                        trUi("继续对话或提要求，不打断当前执行…", "Send guidance without interrupting the task…")
                                                    } else {
                                                        trUi("继续发送消息…", "Send a message…")
                                                    },
                                                    fontSize = 13.sp,
                                                    color = c.textMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            BasicTextField(
                                                value = followUpText,
                                                onValueChange = { followUpText = it },
                                                textStyle = TextStyle(
                                                    color = c.textPrimary,
                                                    fontSize = 13.5.sp
                                                ),
                                                cursorBrush = SolidColor(c.accent),
                                                maxLines = 3,
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                                keyboardActions = KeyboardActions(onSend = { submitFollowUp() }),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        val canSend = followUpText.isNotBlank() ||
                                            snap.attachedImages.isNotEmpty() ||
                                            snap.attachedFiles.isNotEmpty()
                                        if (snap.isRunning) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (canSend) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .clip(CircleShape)
                                                            .background(c.accent)
                                                            .clickable { submitFollowUp() },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.ArrowUpward,
                                                            contentDescription = trUi("插话引导", "Send guidance"),
                                                            tint = c.onAccent,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(CircleShape)
                                                        .background(c.redBg)
                                                        .clickable {
                                                            AgyEngineService.takeoverLiveTask(this@LiveTaskOverlayActivity)
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Stop,
                                                        contentDescription = trUi("停止", "Stop"),
                                                        tint = c.red,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(if (canSend) c.accent else c.surfaceSubtle)
                                                    .clickable(enabled = canSend) { submitFollowUp() },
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
                                    }
                                    if (justSentFeedback) {
                                        AnimatedEllipsisText(
                                            text = if (snap.isRunning) trUi("已发送，正在不打断吸收…", "Sent; applying without interrupting…") else trUi("已发送", "Sent"),
                                            fontSize = 11.sp,
                                            color = c.accent,
                                            modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                                            animate = snap.isRunning
                                        )
                                    }

                                    // Compact chevron: both tap and pull-down expand into full MainActivity
                                    val pullProgress = (dragOffsetY.value / expandThresholdPx).coerceIn(0f, 1.3f)
                                    val handleColor = if (crossedThreshold) c.accent else c.textMuted.copy(alpha = 0.7f)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                expandToFullApp()
                                            }
                                            .pointerInput(Unit) {
                                                detectVerticalDragGestures(
                                                    onDragStart = { crossedThreshold = false },
                                                    onDragEnd = {
                                                        val current = dragOffsetY.value
                                                        crossedThreshold = false
                                                        when {
                                                            current >= expandThresholdPx -> expandToFullApp()
                                                            current <= -dismissUpThresholdPx -> dismissToIsland()
                                                            else -> scope.launch {
                                                                dragOffsetY.animateTo(
                                                                    targetValue = 0f,
                                                                    animationSpec = spring(
                                                                        dampingRatio = 0.68f,
                                                                        stiffness = 480f
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    },
                                                    onDragCancel = {
                                                        crossedThreshold = false
                                                        scope.launch {
                                                            dragOffsetY.animateTo(
                                                                targetValue = 0f,
                                                                animationSpec = spring(
                                                                    dampingRatio = 0.68f,
                                                                    stiffness = 480f
                                                                )
                                                            )
                                                        }
                                                    },
                                                    onVerticalDrag = { change, dragAmount ->
                                                        change.consume()
                                                        val cur = dragOffsetY.value
                                                        val damp = when {
                                                            dragAmount > 0f && cur >= expandThresholdPx -> 0.35f
                                                            dragAmount > 0f -> 0.85f
                                                            else -> 0.75f
                                                        }
                                                        val next = (cur + dragAmount * damp).coerceIn(-dismissUpMaxPx, expandMaxPx)
                                                        val nowCrossed = next >= expandThresholdPx
                                                        if (nowCrossed && !crossedThreshold) {
                                                            crossedThreshold = true
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        } else if (!nowCrossed && crossedThreshold) {
                                                            crossedThreshold = false
                                                        }
                                                        scope.launch { dragOffsetY.snapTo(next) }
                                                    }
                                                )
                                            }
                                            .padding(top = 3.dp, bottom = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = trUi("点击或下拉打开完整界面", "Tap or pull down to open full app"),
                                            tint = handleColor,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .graphicsLayer {
                                                    translationY = with(density) { (3.dp.toPx() * pullProgress).coerceAtLeast(0f) }
                                                    val s = 1f + 0.15f * pullProgress.coerceIn(0f, 1f)
                                                    scaleX = s
                                                    scaleY = s
                                                    alpha = (1f - expandProgress * 3f).coerceIn(0f, 1f)
                                                }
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
    }
}

@Composable
private fun OverlayAttachOptionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    containerColor: Color,
    borderColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .border(0.8.dp, borderColor, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(15.dp))
        Text(label, fontSize = 12.5.sp, color = contentColor)
    }
}
