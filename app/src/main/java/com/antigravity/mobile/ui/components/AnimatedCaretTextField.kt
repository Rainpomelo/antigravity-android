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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.antigravity.mobile.core.SlashCommandSpan
import com.antigravity.mobile.core.applySlashPillEdit
import com.antigravity.mobile.core.findLeadingSlashCommandSpans
import com.antigravity.mobile.ui.theme.agyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos

private const val SLASH_PAD = "\u2004\u2005"
private const val SLASH_PAD_LEN = SLASH_PAD.length

internal class SlashPillTransformResult(
    val transformedText: TransformedText,
    val transformedSpans: List<IntRange>
)

internal fun buildSlashPillTransform(original: AnnotatedString): SlashPillTransformResult {
    val raw = original.text
    val spans = findLeadingSlashCommandSpans(raw, requireTrailingSpace = true)
    if (spans.isEmpty()) {
        return SlashPillTransformResult(
            transformedText = TransformedText(original, OffsetMapping.Identity),
            transformedSpans = emptyList()
        )
    }

    val sb = AnnotatedString.Builder()
    val tSpans = mutableListOf<IntRange>()
    var cursor = 0
    for (s in spans) {
        if (s.start > cursor) {
            sb.append(raw.substring(cursor, s.start))
        }
        val tStart = sb.length
        sb.append(SLASH_PAD)
        sb.pushStyle(SpanStyle(fontWeight = FontWeight.Medium))
        sb.append(raw.substring(s.start, s.end))
        sb.pop()
        sb.append(SLASH_PAD)
        val tEnd = sb.length // exclusive, includes both pad runs
        tSpans.add(tStart until tEnd)
        cursor = s.end
    }
    if (cursor < raw.length) {
        sb.append(raw.substring(cursor))
    }

    // Offset mapping: each span adds +SLASH_PAD_LEN before s.start and +SLASH_PAD_LEN after s.end
    val mapping = object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int {
            val safe = offset.coerceIn(0, raw.length)
            var shift = 0
            for (s in spans) {
                if (safe > s.start) shift += SLASH_PAD_LEN
                if (safe >= s.end) shift += SLASH_PAD_LEN
            }
            return (safe + shift).coerceIn(0, sb.length)
        }

        override fun transformedToOriginal(offset: Int): Int {
            val safe = offset.coerceIn(0, sb.length)
            var shift = 0
            for (i in spans.indices) {
                val ts = tSpans[i]
                // Leading pad: ts.first .. ts.first + SLASH_PAD_LEN - 1
                if (safe > ts.first) {
                    shift += (safe - ts.first).coerceAtMost(SLASH_PAD_LEN)
                }
                // Trailing pad: (ts.last - SLASH_PAD_LEN + 1) .. ts.last
                val trailStart = ts.last - SLASH_PAD_LEN + 1
                if (safe > trailStart) {
                    shift += (safe - trailStart).coerceAtMost(SLASH_PAD_LEN)
                }
            }
            return (safe - shift).coerceIn(0, raw.length)
        }
    }

    return SlashPillTransformResult(
        transformedText = TransformedText(sb.toAnnotatedString(), mapping),
        transformedSpans = tSpans
    )
}

/**
 * BasicTextField wrapper with a smooth gliding rounded caret and soft breathing pulse.
 * Optionally renders committed leading `/command ` tokens as neutral rounded inline pills
 * with atomic single-backspace deletion.
 */
@Composable
fun AnimatedCaretTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    textStyle: TextStyle,
    cursorColor: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    enableSlashPills: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    placeholder: (@Composable () -> Unit)? = null
) {
    val c = agyColors()
    val density = LocalDensity.current
    var isFocused by remember { mutableStateOf(false) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var caretAlpha by remember { mutableFloatStateOf(0f) }

    val animX = remember { Animatable(0f) }
    val animY = remember { Animatable(0f) }
    val animH = remember { Animatable(with(density) { 18.dp.toPx() }) }
    var hasSnappedForFocus by remember { mutableStateOf(false) }

    val pillResult = remember(value.text, enableSlashPills) {
        if (enableSlashPills) {
            buildSlashPillTransform(AnnotatedString(value.text))
        } else {
            null
        }
    }
    val visualTransformation = remember(enableSlashPills) {
        if (enableSlashPills) {
            VisualTransformation { text -> buildSlashPillTransform(text).transformedText }
        } else {
            VisualTransformation.None
        }
    }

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

    val targetRect: Rect = remember(textLayoutResult, value.selection, pillResult, defaultLineHeightPx) {
        val layout = textLayoutResult
        if (layout != null) {
            val maxIdx = layout.layoutInput.text.length
            val mappedIdx = pillResult?.transformedText?.offsetMapping
                ?.originalToTransformed(value.selection.end)
                ?: value.selection.end
            val safeIdx = mappedIdx.coerceIn(0, maxIdx)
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

    val pillFillColors = if (c.isDark) {
        listOf(Color.Black.copy(alpha = 0.38f), Color.Black.copy(alpha = 0.52f))
    } else {
        listOf(Color.White.copy(alpha = 0.78f), Color(0xFFEBEBEB).copy(alpha = 0.52f))
    }
    val pillRimColors = if (c.isDark) {
        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.04f), Color.White.copy(alpha = 0.12f))
    } else {
        listOf(Color.White.copy(alpha = 0.85f), Color(0x289EB0C8).copy(alpha = 0.18f), Color.White.copy(alpha = 0.52f))
    }

    BasicTextField(
        value = value,
        onValueChange = { next ->
            if (enableSlashPills) {
                onValueChange(applySlashPillEdit(value, next))
            } else {
                onValueChange(next)
            }
        },
        textStyle = textStyle,
        cursorBrush = if (useCustomCaret) SolidColor(Color.Transparent) else SolidColor(cursorColor.copy(alpha = caretAlpha)),
        maxLines = maxLines,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        onTextLayout = { textLayoutResult = it },
        modifier = modifier.onFocusChanged { isFocused = it.isFocused },
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        val layout = textLayoutResult
                        val tSpans = pillResult?.transformedSpans.orEmpty()
                        if (enableSlashPills && layout != null && tSpans.isNotEmpty() && !layout.didOverflowHeight) {
                            val totalLen = layout.layoutInput.text.length
                            val expandVPx = 2.5.dp.toPx()
                            val strokeW = 0.65.dp.toPx()
                            for (range in tSpans) {
                                if (range.first < 0 || range.last >= totalLen || range.first >= range.last) continue
                                val lineStart = layout.getLineForOffset(range.first)
                                val lineEnd = layout.getLineForOffset(range.last)
                                if (lineStart != lineEnd) continue
                                val bStart = layout.getBoundingBox(range.first)
                                val bEnd = layout.getBoundingBox(range.last)
                                val left = bStart.left.coerceAtLeast(0f)
                                val right = bEnd.right.coerceAtLeast(left + 12f)
                                val top = layout.getLineTop(lineStart) - expandVPx
                                val bottom = (layout.getLineBottom(lineStart) + expandVPx).coerceAtLeast(top + 20f)
                                val h = bottom - top
                                val cornerPx = h * 0.5f
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        colors = pillFillColors,
                                        startY = top,
                                        endY = bottom
                                    ),
                                    topLeft = Offset(left, top),
                                    size = Size(right - left, h),
                                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                                )
                                drawRoundRect(
                                    brush = Brush.linearGradient(
                                        colors = pillRimColors,
                                        start = Offset(left, top),
                                        end = Offset(right, bottom)
                                    ),
                                    topLeft = Offset(left, top),
                                    size = Size(right - left, h),
                                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                                    style = Stroke(width = strokeW)
                                )
                            }
                        }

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
