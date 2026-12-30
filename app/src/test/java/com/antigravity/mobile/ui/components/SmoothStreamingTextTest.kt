package com.antigravity.mobile.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothStreamingTextTest {

    @Test
    fun stepSmoothRevealAcceleratesWithBacklogAndDrainsFaster() {
        val dt = 0.016f
        val smallNormal = stepSmoothReveal(0f, 10, dt, isActivelyStreaming = true, pace = StreamingRevealPace.NORMAL)
        val largeNormal = stepSmoothReveal(0f, 120, dt, isActivelyStreaming = true, pace = StreamingRevealPace.NORMAL)
        assertTrue("larger backlog should move faster", largeNormal > smallNormal * 4f)

        val normalStream = stepSmoothReveal(0f, 60, dt, isActivelyStreaming = true, pace = StreamingRevealPace.NORMAL)
        val voiceStream = stepSmoothReveal(0f, 60, dt, isActivelyStreaming = true, pace = StreamingRevealPace.LIVE_VOICE)
        val normalDrain = stepSmoothReveal(0f, 60, dt, isActivelyStreaming = false, pace = StreamingRevealPace.NORMAL)
        assertTrue("live voice should catch up faster than normal", voiceStream > normalStream)
        assertTrue("drain after completion should be faster than active stream", normalDrain > normalStream)

        var pos = 0f
        repeat(60) {
            pos = stepSmoothReveal(pos, 20, dt, isActivelyStreaming = false, pace = StreamingRevealPace.LIVE_VOICE)
        }
        assertEquals(20f + STREAM_FADE_WINDOW_CHARS, pos, 0.001f)
    }

    @Test
    fun applyTrailingRevealFadeReturnsOriginalWhenSettledAndPreservesSpans() {
        val base = buildAnnotatedString {
            append("Hello ")
            withStyle(SpanStyle(color = Color.Red, fontWeight = FontWeight.Bold)) {
                append("World")
            }
            append("!")
        }

        val settled = applyTrailingRevealFade(base, base.length + STREAM_FADE_WINDOW_CHARS, Color.White)
        assertSame(base, settled)

        val partial = applyTrailingRevealFade(base, 10f, Color.White, fadeWindow = 5f)
        assertEquals("Hello Worl", partial.text)
        assertTrue(partial.spanStyles.any { it.item.fontWeight == FontWeight.Bold })

        val alphasByIndex = (6 until 10).map { idx ->
            val matching = partial.spanStyles.lastOrNull {
                idx in it.start until it.end && it.item.color != Color.Unspecified
            }
            matching!!.item.color.alpha
        }
        // Earlier characters in the fade window must be more opaque than newer tail chars
        for (i in 0 until alphasByIndex.size - 1) {
            assertTrue("alpha should decrease toward tail: $alphasByIndex", alphasByIndex[i] > alphasByIndex[i + 1])
        }
        assertTrue(alphasByIndex.last() > 0f && alphasByIndex.last() < 1f)
    }

    @Test
    fun surrogatePairsAreNeverSplit() {
        val emojiText = "A😀B"
        assertEquals(3, safeSliceLength(emojiText, 2))
        assertEquals(1, commonPrefixLength("A😀B", "A😁B"))

        val src = AnnotatedString(emojiText)
        val sliced = applyTrailingRevealFade(src, 2f, Color.White, fadeWindow = 5f)
        assertEquals("A😀", sliced.text)
    }

    @Test
    fun commonPrefixLengthTracksEdits() {
        assertEquals(0, commonPrefixLength("abc", "xyz"))
        assertEquals(2, commonPrefixLength("你好世界", "你好朋友"))
        assertEquals(3, commonPrefixLength("abc", "abcdef"))
    }
}
