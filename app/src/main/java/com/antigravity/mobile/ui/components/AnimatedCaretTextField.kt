package com.antigravity.mobile.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos

/**
 * BasicTextField wrapper with a smooth gliding rounded caret and soft breathing pulse.
 * Falls back to the native cursor brush (still breathing) when selection is expanded or
 * text overflows vertically into internal scrolling so caret position never drifts.
 */
@Composable
fun AnimatedCaretTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    textStyle: TextStyle,
    cursorColor: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    placeholder: (@Composable () -> Unit)? = null
) {
    val density = LocalDensity.current
    var isFocused by remember { mutableStateOf(false) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var caretAlpha by remember { mutableFloatStateOf(0f) }

    val animX = remember { Animatable(0f) }
    val animY = remember { Animatable(0f) }
    val animH = remember { Animatable(with(density) { 18.dp.toPx() }) }
    var hasSnappedForFocus by remember { mutableStateOf(false) }

    // Smooth solid-then-breathing alpha cycle whenever focused or cursor/text moves
    LaunchedEffect(isFocused, value.text, value.selection) {
        if (!isFocused) {
            caretAlpha = 0f
            hasSnappedForFocus = false
            return@LaunchedEffect
        }
        caretAlpha = 1f
        delay(450L)
        val startMs = withFrameMillis { it }
        while (true) {
            val elapsed = withFrameMillis { it } - startMs
            val phase = (elapsed % 1100L) / 1100f
            val wave = (0.5f + 0.5f * cos(2.0 * PI * phase)).toFloat()
            caretAlpha = 0.18f + 0.82f * wave
        }
    }

    val useCustomCaret = isFocused &&
        value.selection.collapsed &&
        (textLayoutResult == null ||
            (textLayoutResult!!.lineCount <= maxLines && !textLayoutResult!!.didOverflowHeight))

    val defaultLineHeightPx = with(density) {
        if (textStyle.lineHeight.isSp) textStyle.lineHeight.toPx()
        else if (textStyle.fontSize.isSp) (textStyle.fontSize.toPx() * 1.32f)
        else 20.dp.toPx()
    }

    val targetRect: Rect = remember(textLayoutResult, value.selection, defaultLineHeightPx) {
        val layout = textLayoutResult
        if (layout != null) {
            val safeIdx = value.selection.end.coerceIn(0, layout.layoutInput.text.length)
            layout.getCursorRect(safeIdx)
        } else {
            Rect(0f, 0f, 0f, defaultLineHeightPx)
        }
    }

    LaunchedEffect(useCustomCaret, targetRect, isFocused) {
        if (!isFocused || !useCustomCaret) return@LaunchedEffect
        val h = targetRect.height.coerceAtLeast(10f)
        if (!hasSnappedForFocus) {
            animX.snapTo(targetRect.left)
            animY.snapTo(targetRect.top)
            animH.snapTo(h)
            hasSnappedForFocus = true
        } else {
            val spec = spring<Float>(dampingRatio = 0.82f, stiffness = 900f)
            launch { animX.animateTo(targetRect.left, spec) }
            launch { animY.animateTo(targetRect.top, spec) }
            launch { animH.animateTo(h, spec) }
        }
    }

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = textStyle,
        cursorBrush = if (useCustomCaret) SolidColor(Color.Transparent) else SolidColor(cursorColor.copy(alpha = caretAlpha)),
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        onTextLayout = { textLayoutResult = it },
        modifier = modifier.onFocusChanged { isFocused = it.isFocused },
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        drawContent()
                        if (useCustomCaret && caretAlpha > 0.01f) {
                            val caretWidthPx = 2.dp.toPx()
                            val glowWidthPx = 4.dp.toPx()
                            val insetYPx = 1.dp.toPx()
                            val top = animY.value + insetYPx
                            val height = (animH.value - insetYPx * 2f).coerceAtLeast(8.dp.toPx())
                            val maxLeft = (size.width - caretWidthPx).coerceAtLeast(0f)
                            val left = animX.value.coerceIn(0f, maxLeft)
                            val glowLeft = (left - (glowWidthPx - caretWidthPx) * 0.5f)
                            drawRoundRect(
                                color = cursorColor.copy(alpha = 0.22f * caretAlpha),
                                topLeft = Offset(glowLeft, top),
                                size = Size(glowWidthPx, height),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            )
                            drawRoundRect(
                                color = cursorColor.copy(alpha = caretAlpha),
                                topLeft = Offset(left, top),
                                size = Size(caretWidthPx, height),
                                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                            )
                        }
                    }
            ) {
                if (value.text.isEmpty() && placeholder != null) {
                    placeholder()
                }
                innerTextField()
            }
        }
    )
}
