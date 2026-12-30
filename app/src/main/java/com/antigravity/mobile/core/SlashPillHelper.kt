package com.antigravity.mobile.core

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

data class SlashCommandSpan(
    val start: Int,
    val end: Int,
    val command: String
)

private fun isAsciiLetter(ch: Char): Boolean =
    (ch in 'a'..'z') || (ch in 'A'..'Z')

private fun isSlashNameChar(ch: Char): Boolean =
    isAsciiLetter(ch) || (ch in '0'..'9') || ch == '_' || ch == '-'

/**
 * Finds consecutive leading `/command` tokens at the start of [text].
 * Stops at the first non-command word, path (e.g. `/etc/hosts`), URL, or invalid token.
 */
fun findLeadingSlashCommandSpans(
    text: String,
    requireTrailingSpace: Boolean
): List<SlashCommandSpan> {
    val n = text.length
    if (n < 2) return emptyList()
    val result = mutableListOf<SlashCommandSpan>()
    var i = 0
    while (i < n) {
        while (i < n && (text[i] == ' ' || text[i] == '\t')) i++
        if (i >= n || text[i] != '/') break
        val start = i
        val nameStart = i + 1
        if (nameStart >= n || !isAsciiLetter(text[nameStart])) break
        var j = nameStart + 1
        while (j < n && isSlashNameChar(text[j]) && (j - nameStart) < 32) {
            j++
        }
        val nameLen = j - nameStart
        if (nameLen <= 0 || nameLen > 32) break
        if (j < n) {
            val next = text[j]
            if (isSlashNameChar(next)) break // exceeded max name length
            if (next != ' ' && next != '\t' && next != '\n' && next != '\r') {
                // Path/URL/punctuation directly attached (e.g. /data/local/tmp, /foo.kt)
                break
            }
        } else if (requireTrailingSpace) {
            break
        }
        result.add(SlashCommandSpan(start = start, end = j, command = text.substring(start, j)))
        i = j
    }
    return result
}

/**
 * Handles atomic single-backspace deletion and boundary cursor snapping for committed
 * leading `/command ` pills while never interfering with active IME composition.
 */
fun applySlashPillEdit(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    if (old.composition != null || new.composition != null) return new
    val oldSpans = findLeadingSlashCommandSpans(old.text, requireTrailingSpace = true)
    if (oldSpans.isEmpty()) return new

    // Single-character backspace inside or right after a committed pill deletes the entire pill
    if (old.selection.collapsed &&
        new.selection.collapsed &&
        new.text.length == old.text.length - 1
    ) {
        val deletedIndex = new.selection.start
        if (deletedIndex in 0 until old.text.length &&
            old.text.removeRange(deletedIndex, deletedIndex + 1) == new.text
        ) {
            val hit = oldSpans.firstOrNull { deletedIndex in it.start..it.end }
            if (hit != null) {
                val removeEnd = if (hit.end < old.text.length && old.text[hit.end] == ' ') {
                    hit.end + 1
                } else {
                    hit.end
                }
                val nextText = old.text.removeRange(hit.start, removeEnd)
                return TextFieldValue(text = nextText, selection = TextRange(hit.start))
            }
        }
    }

    // Pure cursor move landing strictly inside a committed pill snaps to the closer outer boundary
    if (new.text == old.text && new.selection.collapsed) {
        val pos = new.selection.start
        val inside = oldSpans.firstOrNull { pos > it.start && pos < it.end }
        if (inside != null) {
            val snapEnd = if (inside.end < new.text.length && new.text[inside.end] == ' ') {
                inside.end + 1
            } else {
                inside.end
            }
            val target = if (pos - inside.start < inside.end - pos) inside.start else snapEnd
            return new.copy(selection = TextRange(target))
        }
    }

    return new
}
