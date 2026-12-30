package com.antigravity.mobile.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import kotlin.math.ceil
import kotlin.math.floor

enum class StreamingRevealPace {
    NORMAL,
    LIVE_VOICE
}

internal const val STREAM_FADE_WINDOW_CHARS = 5.0f
private const val MIN_REVEAL_FRAME_STEP_NS = 14_000_000L

internal fun easeOutCubic(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    val inv = 1f - x
    return 1f - inv * inv * inv
}

internal fun safeSliceLength(text: String, desiredLen: Int): Int {
    val cut = desiredLen.coerceIn(0, text.length)
    if (cut in 1 until text.length && Character.isHighSurrogate(text[cut - 1])) {
        return (cut + 1).coerceAtMost(text.length)
    }
    return cut
}

internal fun commonPrefixLength(a: String, b: String): Int {
    val limit = minOf(a.length, b.length)
    var i = 0
    while (i < limit && a[i] == b[i]) {
        i++
    }
    if (i > 0 && i < limit && Character.isLowSurrogate(a[i]) && Character.isHighSurrogate(a[i - 1])) {
        i--
    }
    return i
}

internal fun stepSmoothReveal(
    currentPos: Float,
    targetLen: Int,
    dtSec: Float,
    isActivelyStreaming: Boolean,
    pace: StreamingRevealPace,
    fadeWindow: Float = STREAM_FADE_WINDOW_CHARS
): Float {
    if (targetLen <= 0) return 0f
    val finalTarget = targetLen.toFloat() + fadeWindow
    if (currentPos >= finalTarget) return finalTarget
    val dt = dtSec.coerceIn(0.001f, 0.05f)
    val backlog = (targetLen.toFloat() - currentPos).coerceAtLeast(0f)

    val rate = if (backlog > 0f) {
        val tau: Float
        val minRate: Float
        val maxRate: Float
        when (pace) {
            StreamingRevealPace.NORMAL -> {
                if (isActivelyStreaming) {
                    tau = 0.24f; minRate = 28f; maxRate = 650f
                } else {
                    tau = 0.10f; minRate = 75f; maxRate = 900f
                }
            }
            StreamingRevealPace.LIVE_VOICE -> {
                if (isActivelyStreaming) {
                    tau = 0.11f; minRate = 48f; maxRate = 900f
                } else {
                    tau = 0.07f; minRate = 110f; maxRate = 1100f
                }
            }
        }
        maxOf(minRate, backlog / tau).coerceAtMost(maxRate)
    } else {
        fadeWindow / if (pace == StreamingRevealPace.LIVE_VOICE) 0.12f else 0.15f
    }

    return (currentPos + rate * dt).coerceAtMost(finalTarget)
}

internal fun applyTrailingRevealFade(
    src: AnnotatedString,
    localRevealPos: Float,
    defaultColor: Color,
    fadeWindow: Float = STREAM_FADE_WINDOW_CHARS
): AnnotatedString {
    if (src.isEmpty() || localRevealPos <= 0f) return AnnotatedString("")
    if (localRevealPos >= src.length + fadeWindow) return src

    val visibleLen = safeSliceLength(src.text, ceil(localRevealPos).toInt())
    if (visibleLen <= 0) return AnnotatedString("")
    val sub = src.subSequence(0, visibleLen)

    var fadeStart = floor(localRevealPos - fadeWindow).toInt().coerceIn(0, visibleLen)
    if (fadeStart > 0 && fadeStart < visibleLen && Character.isLowSurrogate(sub.text[fadeStart])) {
        fadeStart--
    }
    if (fadeStart >= visibleLen) return sub

    val builder = AnnotatedString.Builder(sub)
    val spanStyles = sub.spanStyles
    var i = fadeStart
    while (i < visibleLen) {
        val cp = Character.codePointAt(sub.text, i)
        val cpLen = Character.charCount(cp)
        val end = (i + cpLen).coerceAtMost(visibleLen)
        val t = ((localRevealPos - i) / fadeWindow).coerceIn(0f, 1f)
        val alphaFactor = easeOutCubic(t)
        if (alphaFactor < 0.999f) {
            var effectiveColor = defaultColor
            for (sIdx in spanStyles.indices) {
                val range = spanStyles[sIdx]
                if (i >= range.start && i < range.end && range.item.color != Color.Unspecified) {
                    effectiveColor = range.item.color
                }
            }
            if (effectiveColor != Color.Unspecified) {
                builder.addStyle(
                    SpanStyle(color = effectiveColor.copy(alpha = effectiveColor.alpha * alphaFactor)),
                    start = i,
                    end = end
                )
            }
        }
        i = end
    }
    return builder.toAnnotatedString()
}

@Composable
internal fun rememberSmoothRevealPosition(
    revealKey: Any,
    targetText: String,
    renderedTotalLen: Int,
    isActivelyStreaming: Boolean,
    pace: StreamingRevealPace,
    animateFirstShortChunk: Boolean = false
): Float {
    var wasEverStreaming by remember(revealKey) { mutableStateOf(isActivelyStreaming) }
    var prevRawText by remember(revealKey) { mutableStateOf(targetText) }
    var prevRenderedLen by remember(revealKey) { mutableIntStateOf(renderedTotalLen) }
    val revealPos = remember(revealKey) {
        val startAtZero = isActivelyStreaming && (
            renderedTotalLen == 0 ||
                (animateFirstShortChunk && renderedTotalLen <= 36)
            )
        val initPos = if (startAtZero) 0f else renderedTotalLen.toFloat() + STREAM_FADE_WINDOW_CHARS
        mutableFloatStateOf(initPos)
    }

    if (isActivelyStreaming && !wasEverStreaming) {
        wasEverStreaming = true
    }
    if (targetText != prevRawText || renderedTotalLen != prevRenderedLen) {
        if (!wasEverStreaming && !isActivelyStreaming) {
            revealPos.floatValue = renderedTotalLen.toFloat() + STREAM_FADE_WINDOW_CHARS
        } else if (renderedTotalLen < prevRenderedLen || !targetText.startsWith(prevRawText)) {
            val prefix = commonPrefixLength(prevRawText, targetText)
            revealPos.floatValue = minOf(
                revealPos.floatValue,
                prefix.toFloat() + STREAM_FADE_WINDOW_CHARS
            ).coerceAtLeast(0f)
        }
        prevRawText = targetText
        prevRenderedLen = renderedTotalLen
    }

    LaunchedEffect(revealKey, renderedTotalLen, isActivelyStreaming, pace) {
        if ((!wasEverStreaming && !isActivelyStreaming) || renderedTotalLen <= 0) return@LaunchedEffect
        val finalTarget = renderedTotalLen.toFloat() + STREAM_FADE_WINDOW_CHARS
        if (revealPos.floatValue >= finalTarget) return@LaunchedEffect

        var lastFrameNs = 0L
        while (revealPos.floatValue < finalTarget) {
            withFrameNanos { frameNs ->
                if (lastFrameNs == 0L) {
                    lastFrameNs = frameNs
                } else {
                    val elapsedNs = frameNs - lastFrameNs
                    if (elapsedNs >= MIN_REVEAL_FRAME_STEP_NS) {
                        val dtSec = elapsedNs / 1_000_000_000f
                        lastFrameNs = frameNs
                        revealPos.floatValue = stepSmoothReveal(
                            currentPos = revealPos.floatValue,
                            targetLen = renderedTotalLen,
                            dtSec = dtSec,
                            isActivelyStreaming = isActivelyStreaming,
                            pace = pace
                        )
                    }
                }
            }
        }
    }

    return revealPos.floatValue
}

@Composable
internal fun SmoothPlainText(
    text: String,
    style: TextStyle,
    revealKey: Any,
    isActivelyStreaming: Boolean,
    pace: StreamingRevealPace = StreamingRevealPace.NORMAL,
    modifier: Modifier = Modifier
) {
    val revealPos = rememberSmoothRevealPosition(
        revealKey = revealKey,
        targetText = text,
        renderedTotalLen = text.length,
        isActivelyStreaming = isActivelyStreaming,
        pace = pace
    )
    val base = remember(text) { AnnotatedString(text) }
    val display = applyTrailingRevealFade(
        src = base,
        localRevealPos = revealPos,
        defaultColor = style.color
    )
    Text(
        text = display,
        style = style,
        modifier = modifier
    )
}
