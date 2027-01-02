package com.antigravity.mobile.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.antigravity.mobile.ui.theme.AgyMotion
import com.antigravity.mobile.ui.theme.agyColors

/**
 * Single-layer crisp vertical expand/collapse (no conflicting scale/size transforms -> zero dialog flicker at 120Hz).
 */
@Composable
fun AgyAnimatedExpand(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable AnimatedVisibilityScope.() -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(
            animationSpec = spring<IntSize>(dampingRatio = 0.80f, stiffness = 500f),
            expandFrom = Alignment.Top,
            clip = true
        ) + fadeIn(tween(130)),
        exit = shrinkVertically(
            animationSpec = spring<IntSize>(dampingRatio = 0.86f, stiffness = 560f),
            shrinkTowards = Alignment.Top,
            clip = true
        ) + fadeOut(tween(90)),
        content = content
    )
}

/**
 * Solid circular accent checkmark badge with juicy spring bounce.
 */
@Composable
fun AgyAnimatedCheck(
    visible: Boolean,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    val c = agyColors()
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = scaleIn(
            initialScale = 0.25f,
            animationSpec = AgyMotion.SpringBouncy
        ) + fadeIn(tween(90)),
        exit = scaleOut(
            targetScale = 0.25f,
            animationSpec = tween(80)
        ) + fadeOut(tween(70))
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(c.accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = c.onAccent,
                modifier = Modifier.size(size * 0.66f)
            )
        }
    }
}

/**
 * Smooth top/bottom BlendMode.DstIn scroll edge fade pinned to the viewport.
 * Always place BEFORE verticalScroll(scrollState) and INSIDE any rounded background box.
 */
fun Modifier.verticalScrollEdgeFade(
    scrollState: ScrollState,
    fadeHeight: Dp = 20.dp
): Modifier = composed {
    val topFade by animateFloatAsState(
        targetValue = if (scrollState.canScrollBackward) 1f else 0f,
        animationSpec = tween(140),
        label = "vScrollTopFade"
    )
    val botFade by animateFloatAsState(
        targetValue = if (scrollState.canScrollForward) 1f else 0f,
        animationSpec = tween(140),
        label = "vScrollBotFade"
    )
    this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val h = size.height
            if (h > 4f) {
                val fadePx = fadeHeight.toPx().coerceAtMost(h * 0.28f)
                if (topFade > 0.01f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 1f - topFade), Color.Black),
                            startY = 0f,
                            endY = fadePx
                        ),
                        topLeft = Offset.Zero,
                        size = Size(size.width, fadePx),
                        blendMode = BlendMode.DstIn
                    )
                }
                if (botFade > 0.01f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Black, Color.Black.copy(alpha = 1f - botFade)),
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
}

/**
 * Borderless tonal inset well for option lists inside compact dialogs (no wireframe box-inside-box clutter).
 */
@Composable
fun AgyPickerWell(
    modifier: Modifier = Modifier,
    maxScrollHeight: Dp? = null,
    scrollState: ScrollState? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = agyColors()
    val wellBg = if (c.isDark) {
        Color.White.copy(alpha = 0.055f)
    } else {
        Color.Black.copy(alpha = 0.042f)
    }
    if (maxScrollHeight != null || scrollState != null) {
        val activeScroll = scrollState ?: rememberScrollState()
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(wellBg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (maxScrollHeight != null) Modifier.heightIn(max = maxScrollHeight) else Modifier)
                    .verticalScrollEdgeFade(activeScroll, fadeHeight = 20.dp)
                    .verticalScroll(activeScroll)
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content
            )
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(wellBg)
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content
        )
    }
}

/**
 * Inset floating pill row used inside AgyPickerWell.
 */
@Composable
fun AgyPickerOptionRow(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String? = null,
    subtitleMonospace: Boolean = false,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val c = agyColors()
    val density = LocalDensity.current
    val rowShape = remember { RoundedCornerShape(10.dp) }
    val targetBg = when {
        selected && c.isDark -> Color.White.copy(alpha = 0.13f)
        selected && !c.isDark -> Color.White.copy(alpha = 0.96f)
        else -> Color.Transparent
    }
    val rowBg by animateColorAsState(
        targetValue = targetBg,
        animationSpec = tween(150),
        label = "pickerRowBg"
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) c.textPrimary else c.textSecondary,
        animationSpec = tween(150),
        label = "pickerRowTitle"
    )
    val elevPx by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected && !c.isDark) with(density) { 1.5.dp.toPx() } else 0f,
        animationSpec = tween(150),
        label = "pickerRowElev"
    )
    val shadowColor = remember { Color.Black.copy(alpha = 0.14f) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                shadowElevation = elevPx
                shape = rowShape
                clip = true
                ambientShadowColor = shadowColor
                spotShadowColor = shadowColor
            }
            .background(rowBg)
            .appleSpringPress(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = if (subtitle.isNullOrBlank()) 9.dp else 7.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    fontFamily = if (subtitleMonospace) FontFamily.Monospace else FontFamily.Default,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        // Keep a fixed 18dp slot so toggling selection never shifts text column width
        Box(
            modifier = Modifier.size(18.dp),
            contentAlignment = Alignment.Center
        ) {
            AgyAnimatedCheck(visible = selected, size = 18.dp)
        }
        trailing?.invoke(this)
    }
}

/**
 * Apple-style one-piece sliding segmented pill (no wireframe borders).
 */
@Composable
fun AgySegmentedPill(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val c = agyColors()
    val selIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val trackBg = if (c.isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.055f)
    val thumbBg = if (c.isDark) Color.White.copy(alpha = 0.16f) else Color.White

    val density = LocalDensity.current
    val segShape = remember { RoundedCornerShape(8.dp) }
    val thumbElevPx = with(density) { if (c.isDark) 0f else 2.dp.toPx() }
    val thumbShadowColor = remember { Color.Black.copy(alpha = 0.14f) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(trackBg)
            .padding(3.dp)
    ) {
        val segWidth = maxWidth / options.size.toFloat()
        val thumbOffset by animateDpAsState(
            targetValue = segWidth * selIndex.toFloat(),
            animationSpec = spring(dampingRatio = 0.74f, stiffness = 480f),
            label = "segThumbOffset"
        )
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    shadowElevation = thumbElevPx
                    shape = segShape
                    clip = true
                    ambientShadowColor = thumbShadowColor
                    spotShadowColor = thumbShadowColor
                }
                .background(thumbBg)
        )
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { (id, label) ->
                val isSel = id == selected
                val txtColor by animateColorAsState(
                    targetValue = if (isSel) c.textPrimary else c.textMuted,
                    animationSpec = tween(140),
                    label = "segTxtColor"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .appleSpringPress(pressedScale = 0.94f) { onSelect(id) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                        color = txtColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Shared compact Apple-style dialog shell.
 * Deliberately avoids outer animateContentSize so inner AgyAnimatedExpand animations stay 120Hz flicker-free.
 */
@Composable
fun AgyCompactDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    maxWidth: Dp = 332.dp,
    headerTrailing: (@Composable RowScope.() -> Unit)? = null,
    footer: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = agyColors()
    val density = LocalDensity.current
    val subtleRing = if (c.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.045f)
    val shape = remember { RoundedCornerShape(22.dp) }
    val dialogElevPx = with(density) { (if (c.isDark) 20.dp else 14.dp).toPx() }
    val dialogShadowColor = Color.Black.copy(alpha = if (c.isDark) 0.45f else 0.14f)
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .appleDialogEntrance()
                .graphicsLayer {
                    shadowElevation = dialogElevPx
                    this.shape = shape
                    clip = true
                    ambientShadowColor = dialogShadowColor
                    spotShadowColor = dialogShadowColor
                }
                .background(c.surfaceElevated)
                .border(0.5.dp, subtleRing, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!title.isNullOrBlank() || headerTrailing != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary,
                            modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    headerTrailing?.invoke(this)
                }
            }
            content()
            if (footer != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = footer
                )
            }
        }
    }
}

@Composable
fun AgyCompactTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    isPassword: Boolean = false,
    isNumber: Boolean = false,
    monospace: Boolean = false
) {
    val c = agyColors()
    var focused by remember { mutableStateOf(false) }
    val fillBg by animateColorAsState(
        targetValue = when {
            focused && c.isDark -> Color.White.copy(alpha = 0.09f)
            focused && !c.isDark -> Color.White
            c.isDark -> Color.White.copy(alpha = 0.06f)
            else -> Color.Black.copy(alpha = 0.045f)
        },
        animationSpec = tween(130),
        label = "compactFieldBg"
    )
    val ringColor by animateColorAsState(
        targetValue = if (focused) c.accent else Color.Transparent,
        animationSpec = tween(130),
        label = "compactFieldRing"
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = c.textMuted,
                modifier = Modifier.padding(start = 3.dp)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(fillBg)
                .border(1.1.dp, ringColor, RoundedCornerShape(11.dp))
                .padding(horizontal = 11.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 12.5.sp,
                    color = c.textMuted.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = if (isNumber) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                    color = c.textPrimary
                ),
                cursorBrush = SolidColor(c.accent),
                visualTransformation = if (isPassword) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}

@Composable
fun AgyCompactMultilineField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    monospace: Boolean = false,
    minHeight: Dp = 140.dp,
    maxHeight: Dp = 280.dp
) {
    val c = agyColors()
    var focused by remember { mutableStateOf(false) }
    val fillBg by animateColorAsState(
        targetValue = when {
            focused && c.isDark -> Color.White.copy(alpha = 0.08f)
            focused && !c.isDark -> Color.White
            c.isDark -> Color.White.copy(alpha = 0.055f)
            else -> Color.Black.copy(alpha = 0.042f)
        },
        animationSpec = tween(130),
        label = "compactMultiBg"
    )
    val ringColor by animateColorAsState(
        targetValue = if (focused) c.accent else Color.Transparent,
        animationSpec = tween(130),
        label = "compactMultiRing"
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = c.textMuted,
                modifier = Modifier.padding(start = 3.dp)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight, max = maxHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(fillBg)
                .border(1.1.dp, ringColor, RoundedCornerShape(12.dp))
                .padding(horizontal = 11.dp, vertical = 9.dp)
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 12.sp,
                    color = c.textMuted.copy(alpha = 0.78f)
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = TextStyle(
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                    fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                    color = c.textPrimary
                ),
                cursorBrush = SolidColor(c.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
    }
}

enum class AgyCompactButtonStyle { Primary, Tonal, Danger, DangerTonal, Text }

@Composable
fun AgyCompactButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: AgyCompactButtonStyle = AgyCompactButtonStyle.Primary,
    enabled: Boolean = true
) {
    val c = agyColors()
    val bg = when (style) {
        AgyCompactButtonStyle.Primary -> c.accent
        AgyCompactButtonStyle.Tonal -> if (c.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
        AgyCompactButtonStyle.Danger -> c.red
        AgyCompactButtonStyle.DangerTonal -> c.red.copy(alpha = 0.14f)
        AgyCompactButtonStyle.Text -> Color.Transparent
    }
    val fg = when (style) {
        AgyCompactButtonStyle.Primary -> c.onAccent
        AgyCompactButtonStyle.Tonal -> c.textPrimary
        AgyCompactButtonStyle.Danger -> Color.White
        AgyCompactButtonStyle.DangerTonal -> c.red
        AgyCompactButtonStyle.Text -> c.textSecondary
    }
    Box(
        modifier = modifier
            .height(33.dp)
            .alpha(if (enabled) 1f else 0.40f)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .appleSpringPress(pressedScale = 0.92f, enabled = enabled, onClick = onClick)
            .padding(horizontal = if (style == AgyCompactButtonStyle.Text) 10.dp else 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = if (style == AgyCompactButtonStyle.Text) FontWeight.Normal else FontWeight.Medium,
            color = fg,
            maxLines = 1
        )
    }
}
