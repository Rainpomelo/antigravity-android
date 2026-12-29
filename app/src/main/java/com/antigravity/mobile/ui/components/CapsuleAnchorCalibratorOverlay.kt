package com.antigravity.mobile.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlignHorizontalCenter
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.mobile.core.AppPrefs
import com.antigravity.mobile.core.CapsuleAnchor
import com.antigravity.mobile.core.trUi
import com.antigravity.mobile.ui.theme.agyColors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full-screen edge-to-edge calibrator for the floating overlay collapsed capsule start position.
 * Mirrors the exact visual dimensions (108.dp × 34.dp, matching HyperOS Super Island) and
 * orientation-aware coordinate math used by FloatingOverlayManager so saved coordinates match pixel-for-pixel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CapsuleAnchorCalibratorOverlay(
    prefs: AppPrefs,
    onSaved: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = agyColors()
    val density = LocalDensity.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    BackHandler { onDismiss() }

    val pillWidthDp = 108.dp
    val pillHeightDp = 34.dp
    val pillWidthPx = with(density) { pillWidthDp.toPx() }
    val pillHeightPx = with(density) { pillHeightDp.toPx() }
    val snapThresholdPx = with(density) { 14.dp.toPx() }
    val statusBarTopPx = WindowInsets.statusBarsIgnoringVisibility.getTop(density)

    var containerW by remember { mutableIntStateOf(0) }
    var containerH by remember { mutableIntStateOf(0) }
    var screenOffsetY by remember { mutableIntStateOf(0) }

    val isLandscape = containerW > containerH && containerW > 0

    var initializedForKey by remember { mutableStateOf<String?>(null) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var centerAligned by remember { mutableStateOf(true) }
    var pendingResetDefault by remember { mutableStateOf(false) }

    val defaultLocalYFor: (Boolean) -> Float = { land ->
        val rawScreenY = if (land) {
            with(density) { 8.dp.roundToPx() }
        } else {
            (statusBarTopPx - with(density) { 1.33.dp.roundToPx() }).coerceAtLeast(0)
        }
        (rawScreenY - screenOffsetY).toFloat().coerceIn(0f, (containerH - pillHeightPx).coerceAtLeast(0f))
    }

    val orientKey = "${isLandscape}_${containerW}_${containerH}"
    LaunchedEffect(orientKey, screenOffsetY) {
        if (containerW <= 0 || containerH <= 0) return@LaunchedEffect
        if (initializedForKey == orientKey) return@LaunchedEffect
        val anchor = prefs.getCapsuleAnchor(isLandscape)
        val centerX = ((containerW - pillWidthPx) * 0.5f).coerceAtLeast(0f)
        val maxX = (containerW - pillWidthPx).coerceAtLeast(0f)
        val maxY = (containerH - pillHeightPx).coerceAtLeast(0f)

        centerAligned = !anchor.isCustom || anchor.centerAligned
        dragX = if (centerAligned) {
            centerX
        } else {
            (anchor.xFraction * containerW - pillWidthPx * 0.5f).coerceIn(0f, maxX)
        }
        dragY = if (anchor.isCustom && anchor.yPx >= 0) {
            (anchor.yPx - screenOffsetY).toFloat().coerceIn(0f, maxY)
        } else {
            defaultLocalYFor(isLandscape)
        }
        pendingResetDefault = false
        initializedForKey = orientKey
    }

    val latestContainerW by rememberUpdatedState(containerW)
    val latestContainerH by rememberUpdatedState(containerH)
    val latestCenterAligned by rememberUpdatedState(centerAligned)

    val axisColor by animateColorAsState(
        targetValue = if (centerAligned) c.accent else Color.White.copy(alpha = 0.25f),
        animationSpec = tween(160),
        label = "calibratorAxisColor"
    )
    val capsuleBorderColor by animateColorAsState(
        targetValue = if (centerAligned) c.accent else Color.White.copy(alpha = 0.28f),
        animationSpec = tween(160),
        label = "calibratorCapsuleBorder"
    )

    val topScreenDp = remember(dragY, screenOffsetY, density.density) {
        ((screenOffsetY + dragY) / density.density).roundToInt().coerceAtLeast(0)
    }
    val xPercent = remember(dragX, containerW, pillWidthPx) {
        if (containerW <= 0) 50 else (((dragX + pillWidthPx * 0.5f) / containerW) * 100f).roundToInt().coerceIn(0, 100)
    }
    val dockAtTop = containerH > 0 && dragY > containerH * 0.72f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .onSizeChanged { size ->
                containerW = size.width
                containerH = size.height
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                screenOffsetY = loc[1]
            }
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        // Vertical center-axis alignment guide
        if (containerW > 0 && containerH > 0) {
            val strokePx = with(density) { (if (centerAligned) 1.3.dp else 0.8.dp).toPx() }
            val dashEffect = remember(density.density) {
                PathEffect.dashPathEffect(
                    floatArrayOf(with(density) { 6.dp.toPx() }, with(density) { 5.dp.toPx() }),
                    0f
                )
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val midX = size.width * 0.5f
                drawLine(
                    color = axisColor,
                    start = Offset(midX, 0f),
                    end = Offset(midX, size.height),
                    strokeWidth = strokePx,
                    pathEffect = if (centerAligned) null else dashEffect
                )
            }
        }

        // Subtle alignment chip directly below (or above) the capsule when snapped to center
        AnimatedVisibility(
            visible = centerAligned && containerW > 0,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.offset {
                val badgeY = if (dragY + pillHeightPx + with(density) { 36.dp.toPx() } < containerH) {
                    (dragY + pillHeightPx + with(density) { 10.dp.toPx() }).roundToInt()
                } else {
                    (dragY - with(density) { 30.dp.toPx() }).roundToInt().coerceAtLeast(0)
                }
                IntOffset(0, badgeY)
            }
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF162238))
                        .border(0.75.dp, c.accent.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = trUi("中轴已对齐", "Centered"),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }

        // Real-size draggable preview capsule (108.dp × 34.dp, zero shadow)
        if (containerW > 0 && containerH > 0) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(dragX.roundToInt(), dragY.roundToInt()) }
                    .size(width = pillWidthDp, height = pillHeightDp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(Color(0xFF1A1B1E).copy(alpha = 0.96f))
                    .border(1.dp, capsuleBorderColor, RoundedCornerShape(17.dp))
                    .pointerInput(Unit) {
                        var rawAccumX = 0f
                        detectDragGestures(
                            onDragStart = {
                                rawAccumX = dragX
                                pendingResetDefault = false
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val w = latestContainerW
                                val h = latestContainerH
                                val maxX = (w - pillWidthPx).coerceAtLeast(0f)
                                val maxY = (h - pillHeightPx).coerceAtLeast(0f)
                                val centerX = maxX * 0.5f
                                rawAccumX = (rawAccumX + dragAmount.x).coerceIn(0f, maxX)
                                val snapped = abs(rawAccumX - centerX) <= snapThresholdPx
                                if (snapped && !latestCenterAligned) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                centerAligned = snapped
                                dragX = if (snapped) centerX else rawAccumX
                                dragY = (dragY + dragAmount.y).coerceIn(0f, maxY)
                            }
                        )
                    }
                    .padding(horizontal = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier.align(Alignment.CenterStart),
                        contentAlignment = Alignment.Center
                    ) {
                        GeminiSparkleIcon(size = 17.5.dp)
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(18.dp)
                            .height(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val dotColor = Color.White.copy(alpha = 0.56f)
                        Box(modifier = Modifier.width(2.8.dp).height(3.0.dp).clip(CircleShape).background(dotColor))
                        Box(modifier = Modifier.width(2.8.dp).height(4.0.dp).clip(CircleShape).background(dotColor))
                        Box(modifier = Modifier.width(2.8.dp).height(3.0.dp).clip(CircleShape).background(dotColor))
                    }
                }
            }
        }

        // Floating control dock (moves to top automatically when capsule is dragged near the bottom)
        Column(
            modifier = Modifier
                .align(if (dockAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                .then(
                    if (dockAtTop) Modifier.statusBarsPadding().padding(top = 14.dp)
                    else Modifier.navigationBarsPadding().padding(bottom = 18.dp)
                )
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF17181C))
                .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(c.accent.copy(alpha = 0.18f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (isLandscape) trUi("横屏", "Landscape") else trUi("竖屏", "Portrait"),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.accent
                        )
                    }
                    Text(
                        text = if (centerAligned) {
                            trUi("水平居中 · 距顶 ${topScreenDp}dp", "Centered · ${topScreenDp}dp from top")
                        } else {
                            trUi("水平 $xPercent% · 距顶 ${topScreenDp}dp", "X $xPercent% · ${topScreenDp}dp from top")
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.90f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = trUi(
                    "拖动上方小胶囊调整起始位置，靠近屏幕中轴会自动磁吸对齐",
                    "Drag the preview capsule to set its starting position; it snaps near center"
                ),
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.56f),
                lineHeight = 15.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CalibratorChipButton(
                        icon = Icons.Rounded.AlignHorizontalCenter,
                        label = trUi("居中", "Center"),
                        onClick = {
                            if (containerW > 0) {
                                dragX = ((containerW - pillWidthPx) * 0.5f).coerceAtLeast(0f)
                                centerAligned = true
                                pendingResetDefault = false
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    )
                    CalibratorChipButton(
                        icon = Icons.Rounded.RestartAlt,
                        label = trUi("恢复默认", "Reset"),
                        onClick = {
                            if (containerW > 0 && containerH > 0) {
                                dragX = ((containerW - pillWidthPx) * 0.5f).coerceAtLeast(0f)
                                dragY = defaultLocalYFor(isLandscape)
                                centerAligned = true
                                pendingResetDefault = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .appleSpringPress(pressedScale = 0.93f) { onDismiss() }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = trUi("取消", "Cancel"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.accent)
                            .appleSpringPress(pressedScale = 0.93f) {
                                if (pendingResetDefault) {
                                    prefs.clearCapsuleAnchor(isLandscape)
                                } else {
                                    val xFrac = if (containerW > 0) {
                                        ((dragX + pillWidthPx * 0.5f) / containerW).coerceIn(0f, 1f)
                                    } else {
                                        0.5f
                                    }
                                    prefs.setCapsuleAnchor(
                                        isLandscape,
                                        CapsuleAnchor(
                                            isCustom = true,
                                            centerAligned = centerAligned,
                                            xFraction = xFrac,
                                            yPx = (screenOffsetY + dragY).roundToInt().coerceAtLeast(0)
                                        )
                                    )
                                }
                                onSaved()
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = trUi("保存", "Save"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.onAccent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalibratorChipButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .appleSpringPress(pressedScale = 0.93f, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(13.5.dp)
        )
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.88f)
        )
    }
}
