package com.antigravity.mobile.core

/**
 * Lightweight, thread-safe VT100/ANSI virtual screen buffer tailored for parsing
 * `agy-bin`'s interactive `/voice live` TUI output into real-time transcript lines.
 *
 * Handles East Asian wide characters (display width 2), split UTF-8/escape chunks,
 * deferred right-margin wrap, VT100 `\n` (preserves column), `\r` (column 0),
 * reverse index (`ESC M`), and standard CSI cursor/erase/scroll sequences.
 */
class PtyVirtualScreen(
    val cols: Int = 220,
    val rows: Int = 60,
    private val stripOnlcr: Boolean = false
) {
    private val lock = Any()
    private val grid: Array<Array<String?>> = Array(rows) { arrayOfNulls(cols) }
    private val scrollback = ArrayDeque<String>()

    private var row: Int = 0
    private var col: Int = 0
    private var pendingWrap: Boolean = false
    private var pendingCr: Boolean = false
    private var autoWrap: Boolean = true
    private var savedRow: Int = 0
    private var savedCol: Int = 0
    private var evictedVoiceStartCount: Int = 0
    private var cursorHidden: Boolean = false

    private enum class ParseState {
        GROUND,
        ESC,
        CSI,
        OSC,
        OSC_ESC,
        DCS,
        DCS_ESC,
        CHARSET
    }

    private var state: ParseState = ParseState.GROUND
    private val csiBuf = StringBuilder()
    private var pendingHighSurrogate: Char? = null

    fun reset() {
        synchronized(lock) {
            for (r in 0 until rows) {
                grid[r].fill(null)
            }
            row = 0
            col = 0
            pendingWrap = false
            pendingCr = false
            autoWrap = true
            savedRow = 0
            savedCol = 0
            evictedVoiceStartCount = 0
            cursorHidden = false
            scrollback.clear()
            state = ParseState.GROUND
            csiBuf.setLength(0)
            pendingHighSurrogate = null
        }
    }

    fun feed(text: String) {
        if (text.isEmpty()) return
        synchronized(lock) {
            var i = 0
            while (i < text.length) {
                val ch = text[i]
                if (state == ParseState.GROUND && stripOnlcr) {
                    if (ch == '\r') {
                        if (pendingCr) {
                            col = 0
                            pendingWrap = false
                        }
                        pendingCr = true
                        i++
                        continue
                    } else if (pendingCr) {
                        pendingCr = false
                        if (ch == '\n') {
                            // Linux PTY ONLCR converted pure LF into CR+LF; restore pure VT100 LF
                            cursorDownScroll()
                            pendingWrap = false
                            i++
                            continue
                        } else {
                            col = 0
                            pendingWrap = false
                        }
                    }
                }
                if (state == ParseState.GROUND && ch.isHighSurrogate()) {
                    if (i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                        val cp = Character.toCodePoint(ch, text[i + 1])
                        putCodePoint(cp)
                        i += 2
                        continue
                    } else {
                        pendingHighSurrogate = ch
                        i++
                        continue
                    }
                }
                if (state == ParseState.GROUND && ch.isLowSurrogate() && pendingHighSurrogate != null) {
                    val cp = Character.toCodePoint(pendingHighSurrogate!!, ch)
                    pendingHighSurrogate = null
                    putCodePoint(cp)
                    i++
                    continue
                } else if (pendingHighSurrogate != null) {
                    pendingHighSurrogate = null
                }

                when (state) {
                    ParseState.GROUND -> processGround(ch)
                    ParseState.ESC -> processEsc(ch)
                    ParseState.CSI -> processCsi(ch)
                    ParseState.OSC -> {
                        when (ch) {
                            '\u0007' -> state = ParseState.GROUND
                            '\u001B' -> state = ParseState.OSC_ESC
                        }
                    }
                    ParseState.OSC_ESC -> {
                        state = if (ch == '\\') ParseState.GROUND else ParseState.OSC
                    }
                    ParseState.DCS -> {
                        if (ch == '\u001B') state = ParseState.DCS_ESC
                    }
                    ParseState.DCS_ESC -> {
                        state = if (ch == '\\') ParseState.GROUND else ParseState.DCS
                    }
                    ParseState.CHARSET -> {
                        state = ParseState.GROUND
                    }
                }
                i++
            }
        }
    }

    fun snapshotLines(): List<String> = synchronized(lock) {
        buildList(rows) {
            for (r in 0 until rows) {
                val line = renderRow(r)
                add(line)
            }
        }
    }

    fun snapshotLinesWithScrollback(): List<String> = synchronized(lock) {
        buildList(scrollback.size + rows) {
            addAll(scrollback)
            for (r in 0 until rows) {
                add(renderRow(r))
            }
        }
    }

    fun isCursorHidden(): Boolean = synchronized(lock) { cursorHidden }

    fun countVoiceChatStarts(): Int = synchronized(lock) {
        var count = evictedVoiceStartCount
        for (line in scrollback) {
            if (line.contains("Started voice chat", ignoreCase = true)) count++
        }
        for (r in 0 until rows) {
            if (renderRow(r).contains("Started voice chat", ignoreCase = true)) count++
        }
        count
    }

    private fun snapshotWithEvictedStarts(): Pair<Int, List<String>> = synchronized(lock) {
        val list = buildList(scrollback.size + rows) {
            addAll(scrollback)
            for (r in 0 until rows) {
                add(renderRow(r))
            }
        }
        evictedVoiceStartCount to list
    }

    /**
     * Extracts live voice transcript lines (including structured thought/tool steps) from the
     * TUI screen (including scrollback) between the most recent `Started voice chat` marker
     * and the input-box separator / `● Live` footer. Returns empty if fewer than [minStartCount]
     * start markers exist so reused warm standby PTYs never leak previous calls' transcripts.
     * Appends the partial `You: ...` ASR preview from the status line when present and
     * not already covered by the latest committed user turn.
     */
    fun extractLiveVoiceLines(minStartCount: Int = 1): List<LiveVoiceTranscriptLine> {
        val (evictedStarts, lines) = snapshotWithEvictedStarts()
        var startCount = 0
        var startIdx = -1
        for (i in lines.indices) {
            if (lines[i].contains("Started voice chat", ignoreCase = true)) {
                startCount++
                startIdx = i
            }
        }
        if (evictedStarts + startCount < minStartCount) return emptyList()
        val lowerBound = if (startIdx >= 0) startIdx + 1 else 0

        val statusIdx = lines.indices
            .lastOrNull { it >= lowerBound && lines[it].contains("● Live") }
            ?: -1

        val upperBound = if (statusIdx >= 0) statusIdx else lines.size
        var endIdx = upperBound

        // Locate the input box bounded by two horizontal rule lines (`────\n> ...\n────`)
        val sepBeforeStatus = (upperBound - 1 downTo lowerBound)
            .firstOrNull { isSeparatorLine(lines[it]) }
        if (sepBeforeStatus != null) {
            var candidate = sepBeforeStatus
            val prevNonBlank = (sepBeforeStatus - 1 downTo lowerBound)
                .firstOrNull { lines[it].isNotBlank() }
            if (prevNonBlank != null && isInputPromptLine(lines[prevNonBlank])) {
                val sepAbovePrompt = (prevNonBlank - 1 downTo lowerBound)
                    .firstOrNull { isSeparatorLine(lines[it]) }
                if (sepAbovePrompt != null) {
                    candidate = sepAbovePrompt
                } else {
                    candidate = prevNonBlank
                }
            }
            endIdx = candidate
        }

        val parsed = mutableListOf<LiveVoiceTranscriptLine>()
        var currentRole: String? = null
        val currentText = StringBuilder()
        var currentDurationMs = 0L
        var currentToolKind = ""
        var currentIsActive = false
        var openParens = 0
        var hasPendingBrailleStatus = false
        var inTipChromeBlock = false

        fun flushCurrent() {
            val role = currentRole ?: return
            val rawAccum = currentText.toString().trim()
            when (role) {
                "ROLE_THOUGHT" -> {
                    val cleaned = stripBalancedOuterParens(stripEscToCancel(rawAccum))
                    if (cleaned.isNotEmpty() || currentIsActive || currentDurationMs > 0L) {
                        parsed.add(
                            LiveVoiceTranscriptLine(
                                role = role,
                                text = cleaned,
                                timeIso = "",
                                durationMs = currentDurationMs,
                                isActive = currentIsActive
                            )
                        )
                    }
                }
                "ROLE_TOOL" -> {
                    val cleaned = extractToolDisplayTitle(stripEscToCancel(rawAccum))
                    if (cleaned.isNotEmpty() || currentIsActive) {
                        parsed.add(
                            LiveVoiceTranscriptLine(
                                role = role,
                                text = cleaned,
                                timeIso = "",
                                toolKind = currentToolKind,
                                isActive = currentIsActive
                            )
                        )
                    }
                }
                "ROLE_VOICE" -> {
                    if (rawAccum.isNotEmpty()) {
                        parsed.add(LiveVoiceTranscriptLine(role = role, text = rawAccum, timeIso = ""))
                        hasPendingBrailleStatus = false
                    }
                }
                else -> {
                    if (rawAccum.isNotEmpty()) {
                        parsed.add(LiveVoiceTranscriptLine(role = role, text = rawAccum, timeIso = ""))
                    }
                }
            }
            currentRole = null
            currentText.setLength(0)
            currentDurationMs = 0L
            currentToolKind = ""
            currentIsActive = false
            openParens = 0
        }

        for (i in lowerBound until endIdx) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                flushCurrent()
                inTipChromeBlock = false
                continue
            }
            val promptText = extractPromptLineText(raw)
            if (promptText != null) {
                flushCurrent()
                inTipChromeBlock = false
                if (promptText.isNotEmpty() && !isChromeLine(promptText)) {
                    currentRole = "ROLE_USER"
                    currentText.append(promptText)
                }
                continue
            }
            val thoughtHeader = parseThoughtHeader(trimmed)
            if (thoughtHeader != null) {
                flushCurrent()
                inTipChromeBlock = false
                currentRole = "ROLE_THOUGHT"
                currentDurationMs = thoughtHeader.durationMs
                currentIsActive = thoughtHeader.isActive
                currentText.append(thoughtHeader.body)
                openParens = thoughtHeader.openParens
                if (openParens <= 0) {
                    flushCurrent()
                }
                continue
            }
            val toolHeader = parseToolHeader(trimmed)
            if (toolHeader != null) {
                flushCurrent()
                inTipChromeBlock = false
                currentRole = "ROLE_TOOL"
                currentToolKind = toolHeader.toolKind
                currentIsActive = toolHeader.isActive
                currentText.append(toolHeader.body)
                openParens = toolHeader.openParens
                if (openParens <= 0) {
                    flushCurrent()
                }
                continue
            }
            if (trimmed[0] in '\u2800'..'\u28FF') {
                flushCurrent()
                inTipChromeBlock = false
                hasPendingBrailleStatus = true
                continue
            }
            if (isTipChromeLine(trimmed)) {
                flushCurrent()
                inTipChromeBlock = true
                continue
            }
            if (inTipChromeBlock) {
                if (isChromeLine(trimmed)) {
                    inTipChromeBlock = false
                    continue
                }
                if (trimmed.any { it.code >= 0x2E80 }) {
                    inTipChromeBlock = false
                } else {
                    continue
                }
            }
            if (isChromeLine(trimmed)) {
                flushCurrent()
                continue
            }

            // Continue wrapped multi-line Thought / Tool parenthesized payload until closed
            if ((currentRole == "ROLE_THOUGHT" || currentRole == "ROLE_TOOL") && openParens > 0) {
                val cleanedCont = stripEscToCancel(trimmed)
                val merged = joinWrapped(currentText.toString(), cleanedCont)
                currentText.setLength(0)
                currentText.append(merged)
                openParens += parenDelta(cleanedCont)
                if (openParens <= 0) {
                    flushCurrent()
                }
                continue
            }

            // Indented or continuation lines belong to the AI voice reply
            if (currentRole == "ROLE_VOICE") {
                val prevText = currentText.toString()
                val prevLastLine = prevText.substringAfterLast('\n')
                val normalized = normalizeVoiceMarkdownLine(trimmed)
                val startNewLine = isMarkdownLineStart(trimmed) ||
                    prevLastLine.trimStart().startsWith("|") ||
                    prevLastLine.trimStart().startsWith("```")
                if (startNewLine) {
                    currentText.append('\n').append(normalized)
                } else {
                    val merged = joinWrapped(prevText, normalized)
                    currentText.setLength(0)
                    currentText.append(merged)
                }
            } else if (currentRole == "ROLE_USER" && raw.startsWith("  ")) {
                // `agy-bin` prints AI replies immediately after the `> user` line with 2-space indent
                flushCurrent()
                currentRole = "ROLE_VOICE"
                currentText.append(normalizeVoiceMarkdownLine(trimmed))
            } else {
                flushCurrent()
                currentRole = "ROLE_VOICE"
                currentText.append(normalizeVoiceMarkdownLine(trimmed))
            }
        }
        flushCurrent()

        if (hasPendingBrailleStatus) {
            val last = parsed.lastOrNull()
            val alreadyActive = last != null && last.isActive &&
                (last.role == "ROLE_THOUGHT" || last.role == "ROLE_TOOL")
            if (!alreadyActive) {
                parsed.add(
                    LiveVoiceTranscriptLine(
                        role = "ROLE_THOUGHT",
                        text = "",
                        timeIso = "",
                        durationMs = 0L,
                        isActive = true
                    )
                )
            }
        }

        if (statusIdx >= 0) {
            val partialUser = extractPartialYouText(lines, statusIdx)
            if (partialUser.isNotEmpty()) {
                val lastEntry = parsed.lastOrNull()
                val alreadyCommitted = lastEntry != null &&
                    lastEntry.role == "ROLE_USER" &&
                    isPartialCoveredByCommitted(partialUser, lastEntry.text)
                if (!alreadyCommitted) {
                    parsed.add(LiveVoiceTranscriptLine(role = "ROLE_USER", text = partialUser, timeIso = ""))
                }
            }
        }

        return parsed
    }

    private fun processGround(ch: Char) {
        when (ch) {
            '\u001B' -> state = ParseState.ESC
            '\r' -> {
                col = 0
                pendingWrap = false
            }
            '\n', '\u000B', '\u000C' -> {
                // VT100 LF preserves the current column; CR handles returning to col 0
                cursorDownScroll()
                pendingWrap = false
            }
            '\b' -> {
                if (pendingWrap) {
                    pendingWrap = false
                } else if (col > 0) {
                    col--
                }
            }
            '\t' -> {
                pendingWrap = false
                val nextTab = ((col / 8) + 1) * 8
                col = nextTab.coerceAtMost(cols - 1)
            }
            '\u0007', '\u0000' -> Unit
            else -> {
                if (ch.code >= 0x20 || ch.code >= 0x80) {
                    putCodePoint(ch.code)
                }
            }
        }
    }

    private fun processEsc(ch: Char) {
        when (ch) {
            '[' -> {
                csiBuf.setLength(0)
                state = ParseState.CSI
            }
            ']' -> state = ParseState.OSC
            'P' -> state = ParseState.DCS
            '(', ')', '*', '+' -> state = ParseState.CHARSET
            'M' -> {
                // Reverse index
                pendingWrap = false
                if (row > 0) {
                    row--
                } else {
                    scrollDown()
                }
                state = ParseState.GROUND
            }
            'D' -> {
                pendingWrap = false
                cursorDownScroll()
                state = ParseState.GROUND
            }
            'E' -> {
                pendingWrap = false
                col = 0
                cursorDownScroll()
                state = ParseState.GROUND
            }
            '7' -> {
                savedRow = row
                savedCol = col
                state = ParseState.GROUND
            }
            '8' -> {
                row = savedRow.coerceIn(0, rows - 1)
                col = savedCol.coerceIn(0, cols - 1)
                pendingWrap = false
                state = ParseState.GROUND
            }
            'c' -> {
                reset()
            }
            else -> state = ParseState.GROUND
        }
    }

    private fun processCsi(ch: Char) {
        if (ch.code in 0x40..0x7E) {
            executeCsi(csiBuf.toString(), ch)
            csiBuf.setLength(0)
            state = ParseState.GROUND
        } else {
            if (csiBuf.length < 64) {
                csiBuf.append(ch)
            }
        }
    }

    private fun executeCsi(rawParams: String, finalCh: Char) {
        if (rawParams.startsWith(">") || rawParams.startsWith("<") || rawParams.startsWith("=")) {
            // Ignore Kitty keyboard protocol (\x1b[>5u, \x1b[<1u) and secondary DA sequences
            return
        }
        val isPrivate = rawParams.startsWith("?")
        val clean = if (isPrivate) rawParams.substring(1) else rawParams
        if (clean.any { it !in '0'..'9' && it != ';' }) {
            // Ignore CSI sequences with intermediate bytes (\x1b[?2026$p, \x1b[0 q, etc.)
            return
        }
        val params = if (clean.isEmpty()) emptyList() else clean.split(';').map { it.toIntOrNull() ?: 0 }
        fun p(idx: Int, default: Int): Int {
            val v = params.getOrNull(idx) ?: return default
            return if (v <= 0) default else v
        }

        if (isPrivate) {
            when (finalCh) {
                'h' -> {
                    if (params.contains(7)) autoWrap = true
                    if (params.contains(25)) cursorHidden = false
                }
                'l' -> {
                    if (params.contains(7)) autoWrap = false
                    if (params.contains(25)) cursorHidden = true
                }
            }
            return
        }

        when (finalCh) {
            'A' -> {
                row = (row - p(0, 1)).coerceAtLeast(0)
                pendingWrap = false
            }
            'B' -> {
                row = (row + p(0, 1)).coerceAtMost(rows - 1)
                pendingWrap = false
            }
            'C' -> {
                col = (col + p(0, 1)).coerceAtMost(cols - 1)
                pendingWrap = false
            }
            'D' -> {
                col = (col - p(0, 1)).coerceAtLeast(0)
                pendingWrap = false
            }
            'E' -> {
                row = (row + p(0, 1)).coerceAtMost(rows - 1)
                col = 0
                pendingWrap = false
            }
            'F' -> {
                row = (row - p(0, 1)).coerceAtLeast(0)
                col = 0
                pendingWrap = false
            }
            'G' -> {
                col = (p(0, 1) - 1).coerceIn(0, cols - 1)
                pendingWrap = false
            }
            'd' -> {
                row = (p(0, 1) - 1).coerceIn(0, rows - 1)
                pendingWrap = false
            }
            'H', 'f' -> {
                row = (p(0, 1) - 1).coerceIn(0, rows - 1)
                col = (p(1, 1) - 1).coerceIn(0, cols - 1)
                pendingWrap = false
            }
            'K' -> {
                val mode = params.getOrNull(0) ?: 0
                when (mode) {
                    0 -> eraseRangeInRow(row, col, cols)
                    1 -> eraseRangeInRow(row, 0, (col + 1).coerceAtMost(cols))
                    2 -> eraseRangeInRow(row, 0, cols)
                }
            }
            'J' -> {
                val mode = params.getOrNull(0) ?: 0
                when (mode) {
                    0 -> {
                        eraseRangeInRow(row, col, cols)
                        for (r in (row + 1) until rows) grid[r].fill(null)
                    }
                    1 -> {
                        for (r in 0 until row) grid[r].fill(null)
                        eraseRangeInRow(row, 0, (col + 1).coerceAtMost(cols))
                    }
                    2, 3 -> {
                        for (r in 0 until rows) grid[r].fill(null)
                    }
                }
            }
            'X' -> {
                val count = p(0, 1)
                eraseRangeInRow(row, col, (col + count).coerceAtMost(cols))
            }
            'P' -> {
                val count = p(0, 1).coerceAtMost(cols - col)
                clearWideOverlap(row, col)
                val line = grid[row]
                for (c in col until (cols - count)) {
                    line[c] = line[c + count]
                }
                for (c in (cols - count) until cols) {
                    line[c] = null
                }
                if (col < cols && line[col] == WIDE_CONT) line[col] = null
            }
            '@' -> {
                val count = p(0, 1).coerceAtMost(cols - col)
                clearWideOverlap(row, col)
                val line = grid[row]
                for (c in (cols - 1) downTo (col + count)) {
                    line[c] = line[c - count]
                }
                for (c in col until (col + count)) {
                    line[c] = null
                }
                if (cols > 0 && isWideCell(row, cols - 1)) {
                    // Nothing to do, last cell is valid only if it wasn't orphaned
                }
            }
            'L' -> {
                val count = p(0, 1).coerceAtMost(rows - row)
                for (r in (rows - 1) downTo (row + count)) {
                    System.arraycopy(grid[r - count], 0, grid[r], 0, cols)
                }
                for (r in row until (row + count)) {
                    grid[r].fill(null)
                }
                col = 0
                pendingWrap = false
            }
            'M' -> {
                val count = p(0, 1).coerceAtMost(rows - row)
                for (r in row until (rows - count)) {
                    System.arraycopy(grid[r + count], 0, grid[r], 0, cols)
                }
                for (r in (rows - count) until rows) {
                    grid[r].fill(null)
                }
                col = 0
                pendingWrap = false
            }
            'S' -> repeat(p(0, 1)) { scrollUp() }
            'T' -> repeat(p(0, 1)) { scrollDown() }
            's' -> {
                savedRow = row
                savedCol = col
            }
            'u' -> {
                row = savedRow.coerceIn(0, rows - 1)
                col = savedCol.coerceIn(0, cols - 1)
                pendingWrap = false
            }
            // Intentionally ignore SGR ('m') and other non-text styling sequences
        }
    }

    private fun putCodePoint(cp: Int) {
        val width = charDisplayWidth(cp)
        if (width == 0) return

        if (pendingWrap) {
            if (autoWrap) {
                col = 0
                cursorDownScroll()
            }
            pendingWrap = false
        }

        if (width == 2 && col == cols - 1) {
            if (autoWrap) {
                clearWideOverlap(row, col)
                grid[row][col] = null
                col = 0
                cursorDownScroll()
            } else {
                return
            }
        }

        val text = String(Character.toChars(cp))
        clearWideOverlap(row, col)
        grid[row][col] = text
        if (width == 2 && col + 1 < cols) {
            clearWideOverlap(row, col + 1)
            grid[row][col + 1] = WIDE_CONT
        }

        if (col + width >= cols) {
            col = cols - 1
            pendingWrap = autoWrap
        } else {
            col += width
            pendingWrap = false
        }
    }

    private fun clearWideOverlap(r: Int, c: Int) {
        if (r !in 0 until rows || c !in 0 until cols) return
        val cur = grid[r][c]
        if (cur == WIDE_CONT) {
            if (c > 0) grid[r][c - 1] = null
            grid[r][c] = null
        } else if (cur != null && c + 1 < cols && grid[r][c + 1] == WIDE_CONT) {
            grid[r][c + 1] = null
        }
    }

    private fun isWideCell(r: Int, c: Int): Boolean {
        val v = grid[r][c] ?: return false
        if (v == WIDE_CONT) return false
        return charDisplayWidth(v.codePointAt(0)) == 2
    }

    private fun eraseRangeInRow(r: Int, startInclusive: Int, endExclusive: Int) {
        val s = startInclusive.coerceIn(0, cols)
        val e = endExclusive.coerceIn(s, cols)
        if (s >= e) return
        // Clean orphaned halves at range boundaries
        if (s > 0 && grid[r][s] == WIDE_CONT) {
            grid[r][s - 1] = null
        }
        if (e < cols && grid[r][e] == WIDE_CONT) {
            grid[r][e] = null
        }
        for (c in s until e) {
            grid[r][c] = null
        }
    }

    private fun cursorDownScroll() {
        if (row < rows - 1) {
            row++
        } else {
            scrollUp()
        }
    }

    private fun scrollUp() {
        val evicted = renderRow(0)
        if (evicted.contains("Started voice chat", ignoreCase = true)) {
            evictedVoiceStartCount++
        }
        if (scrollback.size >= MAX_SCROLLBACK_LINES) {
            scrollback.removeFirst()
        }
        scrollback.addLast(evicted)
        val top = grid[0]
        for (r in 0 until rows - 1) {
            grid[r] = grid[r + 1]
        }
        top.fill(null)
        grid[rows - 1] = top
    }

    private fun scrollDown() {
        val bottom = grid[rows - 1]
        for (r in rows - 1 downTo 1) {
            grid[r] = grid[r - 1]
        }
        bottom.fill(null)
        grid[0] = bottom
    }

    private fun renderRow(r: Int): String {
        val line = grid[r]
        var lastNonEmpty = -1
        for (c in cols - 1 downTo 0) {
            val v = line[c]
            if (v != null && v != WIDE_CONT && v != " ") {
                lastNonEmpty = c
                break
            }
        }
        if (lastNonEmpty < 0) return ""
        val sb = StringBuilder(lastNonEmpty + 1)
        for (c in 0..lastNonEmpty) {
            val v = line[c]
            when {
                v == WIDE_CONT -> Unit
                v == null -> sb.append(' ')
                else -> sb.append(v)
            }
        }
        return sb.toString().trimEnd()
    }

    companion object {
        private const val WIDE_CONT = "\u0000"
        private const val MAX_SCROLLBACK_LINES = 4000

        private data class ParsedThoughtHeader(
            val durationMs: Long,
            val body: String,
            val isActive: Boolean,
            val openParens: Int
        )

        private data class ParsedToolHeader(
            val toolKind: String,
            val body: String,
            val isActive: Boolean,
            val openParens: Int
        )

        private val SPINNER_STATUS_REGEX = Regex(
            """^[⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏✻✶✳✢·•*\s]+(Thinking|Working|Listening|Connecting|Preparing|Loading|Running).*""",
            RegexOption.IGNORE_CASE
        )
        private val THOUGHT_HEADER_REGEX = Regex(
            """^([○●◐◑◒◓✓✗✻✶✳✢▸▾▶▼\u2800-\u28FF])?\s*(Thought|Thinking)(?:\s+for\s+([0-9]+(?:\.[0-9]+)?)\s*(ms|s|m))?(?:,\s*[0-9,]+\s+tokens?)?\b(.*)$""",
            RegexOption.IGNORE_CASE
        )
        private val TOOL_HEADER_REGEX = Regex(
            """^([○●◐◑◒◓✓✗✻✶✳✢▸▾▶▼\u2800-\u28FF])?\s*(Explored|Exploring|Searched|Searching|Calling\s+MCP\s+tool|Called|Calling|Ran|Running|Read|Reading|Edited|Editing|Wrote|Writing|Updated|Updating|Created|Creating|Fetched|Fetching)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )
        private val NUMBERED_MD_LINE_REGEX = Regex("""^\d+[.)]\s+""")
        private val TOOL_COUNT_PAYLOAD_REGEX = Regex(
            """^\d+\s+(?:search|searches|file|files|command|commands)\b""",
            RegexOption.IGNORE_CASE
        )
        private val ESC_TO_CANCEL_TAIL_REGEX = Regex(
            """\s*\besc\s+to\s+cancel\b.*$""",
            RegexOption.IGNORE_CASE
        )
        private val MODEL_STATUS_REGEX = Regex(
            """(?:Gemini|Claude)\s+\S+.*·\s*(?:none|low|medium|high|xhigh|extra|max)\b""",
            RegexOption.IGNORE_CASE
        )
        private val DASH_RUN_REGEX = Regex("""[─━═]{10,}""")
        private val YOU_STATUS_REGEX = Regex(
            """You:\s*(.+?)(?:\s*·\s*(?:f6\s+mute|esc\s+hang\s+up|listening|speaking|thinking|muted)|$)""",
            RegexOption.IGNORE_CASE
        )

        fun charDisplayWidth(cp: Int): Int {
            if (cp == 0) return 0
            // Combining marks & variation selectors
            val type = Character.getType(cp)
            if (type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                type == Character.FORMAT.toInt()
            ) {
                return 0
            }
            if (cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF) return 0
            // East Asian Wide / Fullwidth ranges
            if (cp in 0x1100..0x115F ||
                cp == 0x2329 || cp == 0x232A ||
                cp in 0x2E80..0x303E ||
                cp in 0x3040..0x33BF ||
                cp in 0x3400..0x4DBF ||
                cp in 0x4E00..0xA4CF ||
                cp in 0xA960..0xA97F ||
                cp in 0xAC00..0xD7A3 ||
                cp in 0xF900..0xFAFF ||
                cp in 0xFE10..0xFE19 ||
                cp in 0xFE30..0xFE6F ||
                cp in 0xFF01..0xFF60 ||
                cp in 0xFFE0..0xFFE6 ||
                cp in 0x1F300..0x1F64F ||
                cp in 0x1F680..0x1F6FF ||
                cp in 0x1F900..0x1FAFF ||
                cp in 0x20000..0x2FFFD ||
                cp in 0x30000..0x3FFFD
            ) {
                return 2
            }
            return 1
        }

        private fun isSeparatorLine(line: String): Boolean {
            val t = line.trim()
            if (t.length < 10) return false
            if (t.all { it == '─' || it == '━' || it == '-' || it == '═' }) return true
            val boxCount = t.count { it == '─' || it == '━' || it == '═' }
            return boxCount >= 16 && boxCount * 2 >= t.length
        }

        private fun isInputPromptLine(line: String): Boolean {
            val t = line.trim()
            return t == ">" || t == "❯" || t.startsWith("> ") || t.startsWith("❯ ")
        }

        private fun extractPromptLineText(raw: String): String? {
            val t = raw.trimStart()
            val content = when {
                t == ">" || t == "❯" -> ""
                t.startsWith("> ") -> t.substring(2).trim()
                t.startsWith("❯ ") -> t.substring(2).trim()
                else -> return null
            }
            if (content.startsWith("/")) return null
            return content
        }

        private fun stripEscToCancel(text: String): String =
            ESC_TO_CANCEL_TAIL_REGEX.replace(text, "").trim()

        private fun parenDelta(text: String): Int {
            var delta = 0
            for (ch in text) {
                if (ch == '(') delta++
                else if (ch == ')') delta--
            }
            return delta
        }

        private fun stripBalancedOuterParens(text: String): String {
            val t = text.trim()
            if (t.length < 2 || t.first() != '(' || t.last() != ')') return t
            var depth = 0
            for (i in t.indices) {
                val ch = t[i]
                if (ch == '(') depth++
                else if (ch == ')') {
                    depth--
                    if (depth == 0 && i < t.lastIndex) return t
                }
            }
            return if (depth == 0) t.substring(1, t.lastIndex).trim() else t
        }

        private val ELAPSED_SUFFIX_REGEX = Regex("""\s+\d+(?:\.\d+)?(?:ms|s|m)$""", RegexOption.IGNORE_CASE)

        private fun stripElapsedSuffix(text: String): String =
            ELAPSED_SUFFIX_REGEX.replace(text, "").trim()

        private fun extractToolDisplayTitle(text: String): String {
            val cleaned = stripEscToCancel(text)
            val openIdx = cleaned.indexOf('(')
            if (openIdx >= 0) {
                var depth = 0
                var closeIdx = -1
                for (i in openIdx until cleaned.length) {
                    when (cleaned[i]) {
                        '(' -> depth++
                        ')' -> {
                            depth--
                            if (depth == 0) {
                                closeIdx = i
                                break
                            }
                        }
                    }
                }
                val inside = if (closeIdx > openIdx) {
                    cleaned.substring(openIdx + 1, closeIdx).trim()
                } else {
                    cleaned.substring(openIdx + 1).trim()
                }
                if (inside.isNotEmpty()) return stripElapsedSuffix(inside)
            }
            return stripElapsedSuffix(cleaned)
        }

        private fun parseThoughtHeader(trimmed: String): ParsedThoughtHeader? {
            val m = THOUGHT_HEADER_REGEX.matchEntire(trimmed) ?: return null
            val marker = m.groupValues[1]
            val verb = m.groupValues[2]
            val numStr = m.groupValues[3]
            val unitStr = m.groupValues[4].lowercase()
            val restRaw = m.groupValues[5].trim()
            val hasDuration = numStr.isNotEmpty()
            val isThinkingVerb = verb.equals("Thinking", ignoreCase = true)
            val looksLikeThinkingHeader = marker.isNotEmpty() || hasDuration || (
                isThinkingVerb && (
                    restRaw.isEmpty() ||
                        restRaw.startsWith("...") ||
                        restRaw.startsWith("…") ||
                        restRaw.startsWith("(")
                    )
                )
            if (!looksLikeThinkingHeader) return null
            val durationMs = if (hasDuration) {
                val n = numStr.toDoubleOrNull() ?: 0.0
                val mult = when (unitStr) {
                    "ms" -> 1.0
                    "m" -> 60_000.0
                    else -> 1_000.0
                }
                (n * mult).toLong()
            } else 0L
            val isActive = (marker.isNotEmpty() && marker[0] in '\u2800'..'\u28FF') || isThinkingVerb
            val body = stripEscToCancel(restRaw)
            val cleanedBody = if (body == "..." || body == "…") "" else body
            return ParsedThoughtHeader(
                durationMs = durationMs,
                body = cleanedBody,
                isActive = isActive,
                openParens = parenDelta(cleanedBody).coerceAtLeast(0)
            )
        }

        private fun parseToolHeader(trimmed: String): ParsedToolHeader? {
            val m = TOOL_HEADER_REGEX.matchEntire(trimmed) ?: return null
            val marker = m.groupValues[1]
            val verbRaw = m.groupValues[2].replace(Regex("""\s+"""), " ")
            val verbLower = verbRaw.lowercase()
            val rest = stripEscToCancel(m.groupValues[3].trim())
            val isMcp = verbLower.startsWith("calling mcp tool")
            val looksLikeToolHeader = marker.isNotEmpty() || isMcp ||
                rest.contains('(') || TOOL_COUNT_PAYLOAD_REGEX.containsMatchIn(rest) ||
                ELAPSED_SUFFIX_REGEX.containsMatchIn(rest)
            if (!looksLikeToolHeader) return null
            val toolKind = when {
                verbLower == "explored" || verbLower == "exploring" ||
                    verbLower == "searched" || verbLower == "searching" -> {
                    val lowerRest = rest.lowercase()
                    if ((lowerRest.contains("file") || lowerRest.contains("dir")) && !lowerRest.contains("search")) {
                        "read"
                    } else {
                        "search"
                    }
                }
                isMcp || verbLower == "called" || verbLower == "calling" -> "mcp"
                verbLower == "ran" || verbLower == "running" -> "execute"
                verbLower == "read" || verbLower == "reading" -> "read"
                verbLower == "edited" || verbLower == "editing" ||
                    verbLower == "wrote" || verbLower == "writing" ||
                    verbLower == "updated" || verbLower == "updating" ||
                    verbLower == "created" || verbLower == "creating" -> "edit"
                verbLower == "fetched" || verbLower == "fetching" -> "fetch"
                else -> "other"
            }
            val isActive = (marker.isNotEmpty() && marker[0] in '\u2800'..'\u28FF') ||
                isMcp || verbLower.endsWith("ing")
            return ParsedToolHeader(
                toolKind = toolKind,
                body = rest,
                isActive = isActive,
                openParens = parenDelta(rest).coerceAtLeast(0)
            )
        }

        private fun isTipChromeLine(trimmed: String): Boolean {
            return trimmed.startsWith("└") ||
                trimmed.startsWith("├") ||
                trimmed.startsWith("Tip:", ignoreCase = true) ||
                trimmed.contains("Tip: Press ", ignoreCase = true)
        }

        private fun isChromeLine(trimmed: String): Boolean {
            if (isSeparatorLine(trimmed)) return true
            if (trimmed.isNotEmpty() && trimmed[0] in '\u2800'..'\u28FF') return true
            if (DASH_RUN_REGEX.containsMatchIn(trimmed)) return true
            if (trimmed.startsWith("⎿")) return true
            if (trimmed.startsWith("└")) return true
            if (trimmed.startsWith("├")) return true
            if (trimmed.startsWith("Tip:", ignoreCase = true)) return true
            if (trimmed.startsWith("● Live")) return true
            if (trimmed.contains("● Live")) return true
            if (trimmed.contains("f6 mute", ignoreCase = true)) return true
            if (trimmed.contains("esc hang up", ignoreCase = true)) return true
            if (trimmed.contains("esc to cancel", ignoreCase = true)) return true
            if (trimmed.contains("Talk to the agent", ignoreCase = true)) return true
            if (trimmed.contains("f6 mutes the microphone", ignoreCase = true)) return true
            if (trimmed.contains("Esc on an empty prompt hangs up", ignoreCase = true)) return true
            if (trimmed.contains("? for shortcuts", ignoreCase = true)) return true
            if (trimmed.contains("Calling MCP tool", ignoreCase = true)) return true
            if (trimmed.startsWith("Model set to ", ignoreCase = true)) return true
            if (trimmed.startsWith("Voice set to ", ignoreCase = true)) return true
            if (trimmed.startsWith("Full duplex", ignoreCase = true)) return true
            if (MODEL_STATUS_REGEX.containsMatchIn(trimmed)) return true
            if (SPINNER_STATUS_REGEX.matches(trimmed)) return true
            return false
        }

        private fun extractPartialYouText(lines: List<String>, statusIdx: Int): String {
            val statusBlock = buildString {
                for (i in statusIdx until lines.size) {
                    val t = lines[i].trim()
                    if (t.isEmpty()) break
                    if (isSeparatorLine(t)) break
                    if (length > 0) append(' ')
                    append(t)
                }
            }
            val match = YOU_STATUS_REGEX.find(statusBlock) ?: return ""
            val candidate = match.groupValues[1].trim()
            if (candidate.isEmpty() || isChromeLine(candidate)) return ""
            return candidate
        }

        private fun normalizeForCompare(text: String): String {
            val sb = StringBuilder(text.length)
            for (ch in text) {
                if (ch.isLetterOrDigit()) sb.append(ch.lowercaseChar())
            }
            return sb.toString()
        }

        private fun normalizeVoiceMarkdownLine(trimmed: String): String = when {
            trimmed.startsWith("• ") -> "- " + trimmed.substring(2)
            trimmed.startsWith("◦ ") -> "- " + trimmed.substring(2)
            trimmed.startsWith("▪ ") -> "- " + trimmed.substring(2)
            else -> trimmed
        }

        private fun isMarkdownLineStart(trimmed: String): Boolean {
            return trimmed.startsWith("• ") ||
                trimmed.startsWith("◦ ") ||
                trimmed.startsWith("▪ ") ||
                trimmed.startsWith("- ") ||
                trimmed.startsWith("* ") ||
                trimmed.startsWith("#") ||
                trimmed.startsWith("> ") ||
                trimmed.startsWith("|") ||
                trimmed.startsWith("```") ||
                NUMBERED_MD_LINE_REGEX.containsMatchIn(trimmed)
        }

        private fun isPartialCoveredByCommitted(partial: String, committed: String): Boolean {
            val p = normalizeForCompare(partial)
            val c = normalizeForCompare(committed)
            if (p.isEmpty()) return true
            if (c.isEmpty()) return false
            return c == p || c.contains(p) || p.startsWith(c)
        }

        private fun joinWrapped(prev: String, next: String): String {
            if (prev.isEmpty()) return next
            if (next.isEmpty()) return prev
            val lastCh = prev.last()
            val firstCh = next.first()
            val isAsciiWordJoin = lastCh.code < 128 && firstCh.code < 128 &&
                (lastCh.isLetterOrDigit() || lastCh in ",.;:!?") &&
                firstCh.isLetterOrDigit()
            return if (isAsciiWordJoin) "$prev $next" else "$prev$next"
        }
    }
}
