package com.antigravity.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PtyVirtualScreenTest {

    private fun realLibPtyExecStartup(): String {
        val rule220 = "─".repeat(220)
        return "ERROR: logging before google.Init: I1230 09:05:07.732403 1 server_zerog.go:64] Initialized Android local timezone to Asia/Shanghai\r\n" +
            "\u001B[?2026\$p\u001B[?2027\$p\u001B]7501;?\u0007\u001B]11;?\u0007\u001B[?5W\u001B[?2004h\u001B[>4;2m\u001B[>5u\u001B[?u\u001B[0 q\r\u001B[J\n" +
            "\u001B[6C\u001B[38;5;179m▄\u001B[38;5;208;48;5;208m▀\u001B[38;5;203;48;5;209m▀\u001B[49m▄\u001B[m        \u001B[94;1mAntigravity CLI 1.6.5\u001B[m\n" +
            "\u001B[34D\u001B[38;5;149;48;5;113m▀▀▀▀▀▀\u001B[m       \u001B[90muser@example.com\u001B[m\r\n\n" +
            "\u001B[90m$rule220\u001B[m\r\n" +
            "\u001B[94m>\u001B[m\r\n" +
            "\u001B[90m$rule220\u001B[m\r\n" +
            "\u001B[90m? for shortcuts\u001B[m\u001B[185X\u001B[185C\u001B[2mGemini Helium · high\r\u001B[m\u001B[2A\u001B[2C\u001B[?25h" +
            "\u001B[?25l\u001B[94m/voice\u001B[m speaker Fola\n\n\u001B[178C\u001B[1K \u001B[2mG\u001B[m\u001B[2A\u001B[180D\u001B[?25h" +
            "\u001B[?25l\u001B[19D\u001B[K\r\n\n\u001B[90m? for shortcuts\u001B[m\u001B[2A\u001B[13D\u001B[?25h" +
            "\u001B[?25l\r\u001BM\u001B[34;1m> /voice speaker Fola\u001B[m\u001B[K\r\n" +
            "\u001B[34;1m  ⎿  \u001B[37;22mVoice set to Fola.\u001B[m\r\n\u001B[K\n" +
            "\u001B[90m$rule220\u001B[m\r\n" +
            "\u001B[94m>\u001B[m\r\n" +
            "\u001B[90m$rule220\u001B[m\r\n" +
            "\u001B[90m? for shortcuts\u001B[m\u001B[185X\u001B[185C\u001B[2mGemini Helium · high\r\u001B[m\u001B[2A\u001B[2C\u001B[?25h"
    }

    /**
     * Real `libptyexec.so` framing (ONLCR disabled by `agy-bin`): `\r\n` = CR+LF, `\n` = pure LF.
     */
    private fun realVoiceCallChunks(cols: Int = 220, stamp: String = "8:41AM", userLine: String = "你好, 我是 Anti-Gravity, 很高兴为你提供帮助。"): List<String> {
        val rule = "─".repeat(cols)
        val statusPad = (cols - 35).coerceAtLeast(10)
        return listOf(
            // Start voice chat banner + live footer
            "\u001B[?25l/voice live\n\n\u001B[${cols - 34}C\u001B[1K G\u001B[2A\u001B[${cols - 32}D\u001B[?25h" +
                "\u001B[?25l\u001B[11D\u001B[K\u001B[?25h\u001B[?25l\r\n\n? for shortcuts\u001B[2A\u001B[13D\u001B[?25h" +
                "\u001B[?25l\r\u001BM> /voice\u001B[K\u001B[?7l\r\n\u001B[K  ⎿  🎤 Started voice chat · $stamp\u001B[?7h\u001B[36G\n" +
                "\u001B[31D\u001B[1K Talk to the agent; typed prompts still work. f6 mutes the microphone; Esc on an empty prompt hangs up.\u001B[K\r\n" +
                "\u001B[K\n$rule\r\n>\r\n$rule\r\n  ● Live 00:00 · starting · f6 mute · esc hang up\r\n$rule\r\n" +
                "? for shortcuts\u001B[${statusPad}X\u001B[${statusPad}CGemini Helium · high\r\u001B[4A\u001B[2C\u001B[?25h" +
                "\u001B[?25l\n\n\u001B[15Clistening · f6 mute · esc hang up\u001B[2A\u001B[48D\u001B[?25h" +
                "\u001B[?25l\n\n\u001B[11C1 \u001B[2A\u001B[13D\u001B[?25h",
            // Partial You #1
            "\u001B[?25l\u001B[?7l\n\n\u001B[27C\u001B[KYou: 你好。 · f6 mute · esc hang up\u001B[?7h\u001B[65G\u001B[2A\u001B[62D\u001B[?25h",
            // Partial You #2
            "\u001B[?25l\n\n\u001B[11C2\u001B[2A\u001B[12D\u001B[?25h" +
                "\u001B[?25l\u001B[?7l\n\n\u001B[36C\u001B[K, 我是 · f6 mute · esc hang up\u001B[?7h\u001B[69G\u001B[2A\u001B[66D\u001B[?25h",
            // Partial You #3
            "\u001B[?25l\n\n\u001B[11C3\u001B[2A\u001B[12D\u001B[?25h" +
                "\u001B[?25l\u001B[?7l\n\n\u001B[42C\u001B[K Anti Gravity。 · f6 mute · esc hang up\u001B[?7h\u001B[84G\u001B[2A\u001B[81D\u001B[?25h",
            // Partial You #4
            "\u001B[?25l\u001B[?7l\n\n\u001B[47C\u001B[K-Gravity, 很 · f6 mute · esc hang up\u001B[?7h\u001B[86G\u001B[2A\u001B[83D\u001B[?25h",
            // Partial You #5
            "\u001B[?25l\u001B[?7l\n\n\u001B[59C\u001B[K高兴为你 · f6 mute · esc hang up\u001B[?7h\u001B[94G\u001B[2A\u001B[91D\u001B[?25h",
            // Partial You #6
            "\u001B[?25l\n\n\u001B[11C4\u001B[2A\u001B[12D\u001B[?25h" +
                "\u001B[?25l\u001B[?7l\n\n\u001B[67C\u001B[K提供 · f6 mute · esc hang up\u001B[?7h\u001B[98G\u001B[2A\u001B[95D\u001B[?25h",
            // Committed user utterance
            "\u001B[?25l\n\n\u001B[11C5\u001B[2A\u001B[12D\u001B[?25h" +
                "\u001B[?25l\u001BM\u001B[58C\u001B[K\u001B[?7l\r\n\u001B[K> $userLine\u001B[?7h\u001B[48G\r\n" +
                "\u001B[K\n\u001B[K$rule\n>\u001B[K\r\n$rule\r\n  ● Live 00:05 · listening · f6 mute · esc hang up\r\n$rule\r\n" +
                "? for shortcuts\u001B[${statusPad}X\u001B[${statusPad}CGemini Helium · high\r\u001B[4A\u001B[2C\u001B[?25h",
            // AI chunk #1
            "\u001B[?25l\u001B[?7l\r\u001BM\u001B[K  你好!很高兴能与你\u001B[?7h\u001B[20G\r\n\u001B[K\n\n>\u001B[K\r\n\n" +
                "  ● Live 00:05 · listening · f6 mute · esc hang up\u001B[K\r\n$rule\r\n" +
                "? for shortcuts\u001B[${statusPad}X\u001B[${statusPad}CGemini Helium · high\r\u001B[4A\u001B[2C\u001B[?25h",
            // AI chunk #2
            "\u001B[?25l\u001B[?7l\u001B[3A\u001B[17C\u001B[K交流,请问\u001B[?7h\u001B[29G\n\n\n\n\n\u001B[11Dspeaki\u001B[P\u001B[2A\u001B[21D\u001B[?25h",
            // AI chunk #3
            "\u001B[?25l\u001B[?7l\u001B[3A\u001B[26C\u001B[K有什么我可以\u001B[?7h\u001B[41G\n\n\n\u001B[38D\u001B[?25h",
            // AI chunk #4
            "\u001B[?25l\u001B[?7l\u001B[3A\u001B[38C\u001B[K帮你的吗?\u001B[?7h\u001B[50G\n\n\n\u001B[47D\u001B[?25h"
        )
    }

    @Test
    fun tracksRealLibPtyExecStartupAndSlashCommandsWithoutDrift() {
        val screen = PtyVirtualScreen(cols = 220, rows = 60) // default stripOnlcr = false
        screen.feed(realLibPtyExecStartup())
        assertEquals(0, screen.countVoiceChatStarts())
        assertTrue(screen.extractLiveVoiceLines(minStartCount = 1).isEmpty())

        // Feed live voice call WITHOUT resetting screen!
        val chunks = realVoiceCallChunks(cols = 220)
        screen.feed(chunks[0])
        assertEquals(1, screen.countVoiceChatStarts())
        assertTrue(screen.extractLiveVoiceLines(minStartCount = 1).isEmpty())

        val expectedPartials = listOf(
            "你好。",
            "你好, 我是",
            "你好, 我是 Anti Gravity。",
            "你好, 我是 Anti-Gravity, 很",
            "你好, 我是 Anti-Gravity, 很高兴为你",
            "你好, 我是 Anti-Gravity, 很高兴为你提供"
        )
        for (i in expectedPartials.indices) {
            screen.feed(chunks[i + 1])
            val lines = screen.extractLiveVoiceLines(minStartCount = 1)
            assertEquals("partial step $i size", 1, lines.size)
            assertEquals("ROLE_USER", lines[0].role)
            assertEquals("partial step $i text", expectedPartials[i], lines[0].text)
        }

        screen.feed(chunks[7])
        val afterUser = screen.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(1, afterUser.size)
        assertEquals("ROLE_USER", afterUser[0].role)
        assertEquals("你好, 我是 Anti-Gravity, 很高兴为你提供帮助。", afterUser[0].text)

        val expectedAiStages = listOf(
            "你好!很高兴能与你",
            "你好!很高兴能与你交流,请问",
            "你好!很高兴能与你交流,请问有什么我可以",
            "你好!很高兴能与你交流,请问有什么我可以帮你的吗?"
        )
        for (i in expectedAiStages.indices) {
            screen.feed(chunks[8 + i])
            val lines = screen.extractLiveVoiceLines(minStartCount = 1)
            assertEquals("ai stage $i size", 2, lines.size)
            assertEquals("ROLE_USER", lines[0].role)
            assertEquals("ROLE_VOICE", lines[1].role)
            assertEquals("ai stage $i text", expectedAiStages[i], lines[1].text)
            assertTrue(lines.none { it.text.contains("────") || it.text.contains("Gemini Helium") || it.text.contains("● Live") })
        }
    }

    @Test
    fun isolatesSecondCallViaMinStartCountWithoutReset() {
        val screen = PtyVirtualScreen(cols = 220, rows = 60)
        val rule = "─".repeat(220)
        // Call #1
        screen.feed(
            "  ⎿  🎤 Started voice chat · 9:00AM\r\n" +
                "> 第一通的问题\r\n" +
                "  第一通的回答\r\n" +
                "$rule\r\n>\r\n$rule\r\n  ● Live 00:08 · listening · f6 mute · esc hang up\r\n"
        )
        val prevCount = screen.countVoiceChatStarts()
        assertEquals(1, prevCount)

        // Before Call #2 marker appears, minStartCount = prevCount + 1 must return empty (no Call #1 leak!)
        assertTrue(screen.extractLiveVoiceLines(minStartCount = prevCount + 1).isEmpty())

        // Call #2 starts on the same warm PTY screen (no reset!)
        screen.feed(
            "  ⎿  🎤 Started voice chat · 9:05AM\r\n" +
                "> 第二通的问题\r\n" +
                "  第二通的回答\r\n" +
                "$rule\r\n>\r\n$rule\r\n  ● Live 00:03 · listening · f6 mute · esc hang up"
        )
        assertEquals(2, screen.countVoiceChatStarts())
        val call2 = screen.extractLiveVoiceLines(minStartCount = prevCount + 1)
        assertEquals(2, call2.size)
        assertEquals("第二通的问题", call2[0].text)
        assertEquals("第二通的回答", call2[1].text)
    }

    @Test
    fun filtersHandoffThoughtToolAndBrailleChrome() {
        val screen = PtyVirtualScreen(cols = 220, rows = 60)
        val rule = "─".repeat(120)
        screen.feed(
            "  ⎿  🎤 Started voice chat · 9:00AM\r\n" +
                "Talk to the agent; typed prompts still work. f6 mutes the microphone; Esc on an empty prompt hangs up.\r\n" +
                "> 谷歌下一个即将发布的模型叫什么?\r\n" +
                "  ○ Thought for 3.7s (Query specifically targets Google's upcoming model\r\n" +
                "  name given a 2026 timeline. Initial assumption points toward the next.)\r\n" +
                "  ○ Explored 1 search (Google next upcoming Gemini AI model release)\r\n" +
                "  ⣿ 截至 2026 年 12 月底，官方尚未正式公布下一代模型名称 esc to cancel\r\n" +
                "\r\n" +
                "  截至目前，谷歌官方还没有正式公布下一个新模型的名称。\r\n" +
                "$rule\r\n>\r\n$rule\r\n  ● Live 00:21 · listening · f6 mute · esc hang up"
        )
        val lines = screen.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(4, lines.size)
        assertEquals("ROLE_USER", lines[0].role)
        assertEquals("谷歌下一个即将发布的模型叫什么?", lines[0].text)
        assertEquals("ROLE_THOUGHT", lines[1].role)
        assertEquals(3700L, lines[1].durationMs)
        assertEquals(false, lines[1].isActive)
        assertTrue(lines[1].text.startsWith("Query specifically targets"))
        assertTrue(lines[1].text.endsWith("toward the next."))
        assertEquals("ROLE_TOOL", lines[2].role)
        assertEquals("search", lines[2].toolKind)
        assertEquals(false, lines[2].isActive)
        assertEquals("Google next upcoming Gemini AI model release", lines[2].text)
        assertEquals("ROLE_VOICE", lines[3].role)
        assertEquals("截至目前，谷歌官方还没有正式公布下一个新模型的名称。", lines[3].text)
    }

    @Test
    fun parsesActiveExploringWithoutMarkerAndDoesNotSwallowReplyWithoutBlankLine() {
        val screen = PtyVirtualScreen(cols = 220, rows = 60)
        val rule = "─".repeat(120)
        screen.feed(
            "  ⎿  🎤 Started voice chat · 9:10AM\r\n" +
                "> 小米玄戒出了什么盒子?\r\n" +
                "  Exploring 1 search (Xiaomi Xuanjie AI Cube 2026)\r\n" +
                "$rule\r\n>\r\n$rule\r\n  ● Live 00:04 · listening · f6 mute · esc hang up"
        )
        val activeLines = screen.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(2, activeLines.size)
        assertEquals("ROLE_TOOL", activeLines[1].role)
        assertEquals("search", activeLines[1].toolKind)
        assertEquals(true, activeLines[1].isActive)
        assertEquals("Xiaomi Xuanjie AI Cube 2026", activeLines[1].text)

        val screen2 = PtyVirtualScreen(cols = 220, rows = 60)
        screen2.feed(
            "  ⎿  🎤 Started voice chat · 9:12AM\r\n" +
                "> 查一下\r\n" +
                "  ○ Explored 1 search (MTT S180 price)\r\n" +
                "  目前还没有公布正式售价。\r\n" +
                "$rule\r\n>\r\n$rule\r\n  ● Live 00:08 · listening · f6 mute · esc hang up"
        )
        val noBlank = screen2.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(3, noBlank.size)
        assertEquals("ROLE_USER", noBlank[0].role)
        assertEquals("ROLE_TOOL", noBlank[1].role)
        assertEquals("ROLE_VOICE", noBlank[2].role)
        assertEquals("目前还没有公布正式售价。", noBlank[2].text)
    }

    @Test
    fun emitsActiveThoughtForStandaloneBrailleSpinnerAndClearsOnReply() {
        val screen = PtyVirtualScreen(cols = 220, rows = 60)
        val rule = "─".repeat(120)
        screen.feed(
            "  ⎿  🎤 Started voice chat · 9:15AM\r\n" +
                "> 帮我查一下\r\n" +
                "  ⣿ 截至 2026 年 12 月底，正在整理结果 esc to cancel\r\n" +
                "$rule\r\n>\r\n$rule\r\n  ● Live 00:05 · thinking · f6 mute · esc hang up"
        )
        val pending = screen.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(2, pending.size)
        assertEquals("ROLE_THOUGHT", pending[1].role)
        assertEquals("", pending[1].text)
        assertEquals(true, pending[1].isActive)
        assertTrue(pending.none { it.text.contains("esc to cancel") })
    }

    @Test
    fun tracksCursorHiddenPrivateModeAndScrollbackEviction() {
        val screen = PtyVirtualScreen(cols = 160, rows = 20)
        assertEquals(false, screen.isCursorHidden())
        screen.feed("\u001B[?25l")
        assertEquals(true, screen.isCursorHidden())
        screen.feed("\u001B[?25h")
        assertEquals(false, screen.isCursorHidden())

        val rule = "─".repeat(60)
        val sb = StringBuilder()
        sb.append("  ⎿  🎤 Started voice chat · 8:00AM\r\n")
        for (i in 1..4050) {
            sb.append("  line $i\r\n")
        }
        sb.append("> 最后一个问题\r\n")
        sb.append("  最后一个回答\r\n")
        sb.append("$rule\r\n>\r\n$rule\r\n  ● Live 59:59 · listening · f6 mute · esc hang up")
        screen.feed(sb.toString())

        assertEquals(1, screen.countVoiceChatStarts())
        val lines = screen.extractLiveVoiceLines(minStartCount = 1)
        assertTrue(lines.any { it.role == "ROLE_USER" && it.text == "最后一个问题" })
        assertTrue(lines.any { it.role == "ROLE_VOICE" && it.text == "最后一个回答" })
    }

    @Test
    fun filtersWrappedCliTipLineWithoutDroppingReply() {
        val screen = PtyVirtualScreen(cols = 220, rows = 60)
        val rule = "─".repeat(120)
        screen.feed(
            "  ⎿  🎤 Started voice chat · 10:22AM\r\n" +
                "> 查一下那个图标\r\n" +
                "  ○ Explored 3 searches (Moore Threads recording icon)\r\n" +
                "  └ Tip: Press ctrl+g to open an external editor for long\r\n" +
                "    prompts.\r\n" +
                "  当时确实出现过录屏图标。\r\n" +
                "$rule\r\n>\r\n$rule\r\n  ● Live 00:52 · listening · f6 mute · esc hang up"
        )
        val lines = screen.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(3, lines.size)
        assertEquals("ROLE_USER", lines[0].role)
        assertEquals("ROLE_TOOL", lines[1].role)
        assertEquals("ROLE_VOICE", lines[2].role)
        assertEquals("当时确实出现过录屏图标。", lines[2].text)
        assertTrue(lines.none { it.text.contains("Tip:") || it.text.contains("prompts.") })
    }

    @Test
    fun stripsTrailingElapsedSuffixFromToolTitle() {
        val screen = PtyVirtualScreen(cols = 220, rows = 60)
        val rule = "─".repeat(120)
        screen.feed(
            "  ⎿  🎤 Started voice chat · 10:32AM\r\n" +
                "> AMD 生态怎么样\r\n" +
                "  Searching web... 9s\r\n" +
                "$rule\r\n>\r\n$rule\r\n  ● Live 01:24 · thinking · f6 mute · esc hang up"
        )
        val lines = screen.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(2, lines.size)
        assertEquals("ROLE_TOOL", lines[1].role)
        assertEquals("search", lines[1].toolKind)
        assertEquals(true, lines[1].isActive)
        assertEquals("web...", lines[1].text)
    }

    @Test
    fun parsesTriangleThoughtWithTokenCountAndPreservesBulletMarkdown() {
        val screen = PtyVirtualScreen(cols = 220, rows = 60)
        val rule = "─".repeat(120)
        screen.feed(
            "  ⎿  🎤 Started voice chat · 10:45AM\r\n" +
                "> Skydive 是什么\r\n" +
                "  ▸ Thought for 7s, 406 tokens\r\n" +
                "  告诉你：你说的应该是 Skydive。\r\n" +
                "  • 实时视频流：直接看屏幕。\r\n" +
                "  • 既能替你干活：跨软件点击。\r\n" +
                "\r\n" +
                "  第二段总结。\r\n" +
                "$rule\r\n>\r\n$rule\r\n  ● Live 02:39 · listening · f6 mute · esc hang up"
        )
        val lines = screen.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(4, lines.size)
        assertEquals("ROLE_USER", lines[0].role)
        assertEquals("ROLE_THOUGHT", lines[1].role)
        assertEquals(7000L, lines[1].durationMs)
        assertEquals(false, lines[1].isActive)
        assertEquals("ROLE_VOICE", lines[2].role)
        assertEquals(
            "告诉你：你说的应该是 Skydive。\n- 实时视频流：直接看屏幕。\n- 既能替你干活：跨软件点击。",
            lines[2].text
        )
        assertEquals("ROLE_VOICE", lines[3].role)
        assertEquals("第二段总结。", lines[3].text)
    }

    @Test
    fun replaysFullRealStreamSplitInto7CharChunks() {
        val screen = PtyVirtualScreen(cols = 220, rows = 60)
        val full = realLibPtyExecStartup() + realVoiceCallChunks(cols = 220).joinToString("")
        var idx = 0
        while (idx < full.length) {
            val end = (idx + 7).coerceAtMost(full.length)
            screen.feed(full.substring(idx, end))
            idx = end
        }
        val lines = screen.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(2, lines.size)
        assertEquals("ROLE_USER", lines[0].role)
        assertEquals("你好, 我是 Anti-Gravity, 很高兴为你提供帮助。", lines[0].text)
        assertEquals("ROLE_VOICE", lines[1].role)
        assertEquals("你好!很高兴能与你交流,请问有什么我可以帮你的吗?", lines[1].text)
    }

    @Test
    fun preservesTranscriptAcrossScrollbackBeyond60Rows() {
        val screen = PtyVirtualScreen(cols = 160, rows = 60)
        val rule = "─".repeat(60)
        val sb = StringBuilder()
        sb.append("  ⎿  🎤 Started voice chat · 8:41AM\r\n")
        sb.append("Talk to the agent; typed prompts still work. f6 mutes the microphone; Esc on an empty prompt hangs up.\r\n")
        for (turn in 1..45) {
            sb.append("> 第${turn}句用户语音\r\n")
            sb.append("  第${turn}句AI回复\r\n")
        }
        sb.append("$rule\r\n>\r\n$rule\r\n  ● Live 03:20 · listening · f6 mute · esc hang up")
        screen.feed(sb.toString())

        val lines = screen.extractLiveVoiceLines(minStartCount = 1)
        assertEquals(90, lines.size)
        assertEquals("ROLE_USER", lines.first().role)
        assertEquals("第1句用户语音", lines.first().text)
        assertEquals("ROLE_VOICE", lines.last().role)
        assertEquals("第45句AI回复", lines.last().text)
    }

    @Test
    fun pureLineFeedPreservesColumn() {
        val screen = PtyVirtualScreen(cols = 40, rows = 10)
        screen.feed("abc\ndef")
        val snap = screen.snapshotLines()
        assertEquals("abc", snap[0])
        assertEquals("   def", snap[1])
    }

    @Test
    fun wideCharOverwriteCleansOrphanedHalf() {
        val screen = PtyVirtualScreen(cols = 20, rows = 4)
        screen.feed("你好世界")
        screen.feed("\r\u001B[3CX") // overwrite second cell of '好' (col 3)
        val row0 = screen.snapshotLines()[0]
        assertTrue(row0.startsWith("你 X世界"))
    }
}
