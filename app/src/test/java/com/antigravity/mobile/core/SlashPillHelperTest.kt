package com.antigravity.mobile.core

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.antigravity.mobile.ui.components.buildSlashPillTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlashPillHelperTest {

    @Test
    fun findLeadingSlashCommandSpans_singleAndChained() {
        val committed = findLeadingSlashCommandSpans("/grill-me ", requireTrailingSpace = true)
        assertEquals(listOf(SlashCommandSpan(0, 9, "/grill-me")), committed)

        assertTrue(findLeadingSlashCommandSpans("/grill-me", requireTrailingSpace = true).isEmpty())
        assertEquals(
            listOf(SlashCommandSpan(0, 9, "/grill-me")),
            findLeadingSlashCommandSpans("/grill-me", requireTrailingSpace = false)
        )

        val chained = findLeadingSlashCommandSpans("/swarm /grill-me 看看ui", requireTrailingSpace = true)
        assertEquals(
            listOf(
                SlashCommandSpan(0, 6, "/swarm"),
                SlashCommandSpan(7, 16, "/grill-me")
            ),
            chained
        )
    }

    @Test
    fun findLeadingSlashCommandSpans_ignoresPathsUrlsAndMidSentence() {
        assertTrue(findLeadingSlashCommandSpans("/data/local/tmp", requireTrailingSpace = false).isEmpty())
        assertTrue(findLeadingSlashCommandSpans("/etc/hosts check", requireTrailingSpace = true).isEmpty())
        assertTrue(findLeadingSlashCommandSpans("看看 /grill-me", requireTrailingSpace = false).isEmpty())
        assertTrue(findLeadingSlashCommandSpans("https://a.com/b", requireTrailingSpace = false).isEmpty())
    }

    @Test
    fun applySlashPillEdit_atomicBackspaceAfterPill() {
        val old = TextFieldValue("/grill-me ", TextRange(10))
        val new = TextFieldValue("/grill-me", TextRange(9))
        val res = applySlashPillEdit(old, new)
        assertEquals("", res.text)
        assertEquals(TextRange(0), res.selection)
    }

    @Test
    fun applySlashPillEdit_atomicBackspaceBeforeBody() {
        val old = TextFieldValue("/grill-me 顺便", TextRange(10))
        val new = TextFieldValue("/grill-me顺便", TextRange(9))
        val res = applySlashPillEdit(old, new)
        assertEquals("顺便", res.text)
        assertEquals(TextRange(0), res.selection)
    }

    @Test
    fun applySlashPillEdit_atomicBackspaceSecondCommandInChain() {
        val old = TextFieldValue("/swarm /grill-me 看看", TextRange(17))
        val new = TextFieldValue("/swarm /grill-me看看", TextRange(16))
        val res = applySlashPillEdit(old, new)
        assertEquals("/swarm 看看", res.text)
        assertEquals(TextRange(7), res.selection)
    }

    @Test
    fun applySlashPillEdit_normalDeleteWhenUncommitted() {
        val old = TextFieldValue("/grill", TextRange(6))
        val new = TextFieldValue("/gril", TextRange(5))
        val res = applySlashPillEdit(old, new)
        assertEquals("/gril", res.text)
        assertEquals(TextRange(5), res.selection)
    }

    @Test
    fun applySlashPillEdit_ignoresImeComposition() {
        val old = TextFieldValue("/grill-me ", TextRange(10), composition = TextRange(9, 10))
        val new = TextFieldValue("/grill-me", TextRange(9), composition = TextRange(8, 9))
        val res = applySlashPillEdit(old, new)
        assertEquals(new, res)
    }

    @Test
    fun applySlashPillEdit_snapsCursorOutsidePill() {
        val old = TextFieldValue("/grill-me 看看", TextRange(12))
        val tapNearStart = TextFieldValue("/grill-me 看看", TextRange(2))
        assertEquals(TextRange(0), applySlashPillEdit(old, tapNearStart).selection)

        val tapNearEnd = TextFieldValue("/grill-me 看看", TextRange(7))
        assertEquals(TextRange(10), applySlashPillEdit(old, tapNearEnd).selection)
    }

    @Test
    fun slashPillTransform_roundTripsAllOriginalOffsets() {
        val samples = listOf(
            "/grill-me ",
            "/grill-me 顺便问个问题",
            "/swarm /grill-me 看看ui"
        )
        for (raw in samples) {
            val res = buildSlashPillTransform(AnnotatedString(raw))
            val mapping = res.transformedText.offsetMapping
            for (i in 0..raw.length) {
                val t = mapping.originalToTransformed(i)
                val back = mapping.transformedToOriginal(t)
                assertEquals("Failed round-trip for '$raw' at index $i (t=$t)", i, back)
            }
        }
    }
}
