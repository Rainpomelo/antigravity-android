package com.antigravity.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteAndSideAskTest {

    @Test
    fun formatPromptWithQuotes_returnsOriginalWhenEmptyOrBlank() {
        assertEquals("hello", formatPromptWithQuotes(emptyList(), "hello"))
        assertEquals(
            "hello",
            formatPromptWithQuotes(listOf(QuotedSnippet(text = "   ")), "hello")
        )
    }

    @Test
    fun formatPromptWithQuotes_formatsSingleAndMultipleQuotes() {
        val single = formatPromptWithQuotes(
            listOf(QuotedSnippet(text = "first excerpt")),
            "Explain this"
        )
        assertEquals(
            "<quoted_text>\nfirst excerpt\n</quoted_text>\n\nExplain this",
            single
        )

        val multi = formatPromptWithQuotes(
            listOf(
                QuotedSnippet(text = "one"),
                QuotedSnippet(text = "  two\nline2  ")
            ),
            "Compare"
        )
        assertEquals(
            "<quoted_text>\none\n</quoted_text>\n<quoted_text>\ntwo\nline2\n</quoted_text>\n\nCompare",
            multi
        )

        val quoteOnly = formatPromptWithQuotes(
            listOf(QuotedSnippet(text = "only quote")),
            "   "
        )
        assertEquals("<quoted_text>\nonly quote\n</quoted_text>", quoteOnly)
    }

    @Test
    fun formatSideQuestionFirstPrompt_omitsSurroundingWhenIdenticalOrEmpty() {
        val sameCtx = formatSideQuestionFirstPrompt(
            selectedText = "token",
            surroundingContext = "token",
            question = "What does it mean?"
        )
        assertEquals(
            "<side_question_context>\n<highlighted_excerpt>\ntoken\n</highlighted_excerpt>\n</side_question_context>\n\nWhat does it mean?",
            sameCtx
        )

        val emptyCtx = formatSideQuestionFirstPrompt(
            selectedText = "token",
            surroundingContext = "   ",
            question = ""
        )
        assertEquals(
            "<side_question_context>\n<highlighted_excerpt>\ntoken\n</highlighted_excerpt>\n</side_question_context>",
            emptyCtx
        )
    }

    @Test
    fun formatSideQuestionFirstPrompt_includesTruncatedSurroundingMessage() {
        val longCtx = "A".repeat(3000)
        val prompt = formatSideQuestionFirstPrompt(
            selectedText = "highlight",
            surroundingContext = longCtx,
            question = "Why?"
        )
        assertTrue(prompt.contains("<surrounding_message>\n${"A".repeat(2400)}\n</surrounding_message>"))
        assertTrue(prompt.endsWith("</side_question_context>\n\nWhy?"))
    }

    @Test
    fun parseQuotedUserMessage_handlesPlainSingleMultiAndCodeMarkdown() {
        val plain = parseQuotedUserMessage("just a normal message")
        assertTrue(plain.quotes.isEmpty())
        assertEquals("just a normal message", plain.body)

        val unclosed = parseQuotedUserMessage("<quoted_text>\nnot closed")
        assertTrue(unclosed.quotes.isEmpty())
        assertEquals("<quoted_text>\nnot closed", unclosed.body)

        val single = parseQuotedUserMessage(
            formatPromptWithQuotes(
                listOf(QuotedSnippet(text = "```kotlin\nval x = 1 < 2\n```")),
                "Fix this"
            )
        )
        assertEquals(listOf("```kotlin\nval x = 1 < 2\n```"), single.quotes)
        assertEquals("Fix this", single.body)

        val multi = parseQuotedUserMessage(
            formatPromptWithQuotes(
                listOf(
                    QuotedSnippet(text = "first"),
                    QuotedSnippet(text = "second\n**bold**")
                ),
                "Compare both"
            )
        )
        assertEquals(listOf("first", "second\n**bold**"), multi.quotes)
        assertEquals("Compare both", multi.body)
    }

    @Test
    fun parseQuotedUserMessage_roundTripsSideQuestionContext() {
        val firstPrompt = formatSideQuestionFirstPrompt(
            selectedText = "ICU regex `\\b?`",
            surroundingContext = "Android ART throws PatternSyntaxException on ICU regex `\\b?`.",
            question = "Is this safe on JDK?"
        )
        val parsed = parseQuotedUserMessage(firstPrompt)
        assertEquals(listOf("ICU regex `\\b?`"), parsed.quotes)
        assertEquals("Is this safe on JDK?", parsed.body)
    }
}
