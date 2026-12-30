package com.antigravity.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveVoicePipelineTest {

    @Test
    fun upgradesHandoffReplyToRichMarkdownAndDropsDuplicateParaphrase() {
        val richMarkdown = "告诉你：你说的应该是 **Skydive**，这是 OpenAI 本月中旬刚发布的实时桌面操控智能体。\n\n" +
            "- **实时视频流 + 全双工语音**：直接看你的实时画面、听你口头下指令。\n" +
            "- **既能替你干活，也能教你操作**：跨软件点击、打字、画圈标注。\n" +
            "- **随时可打断 + 安全暂停**：敏感动作会自动停下来等你确认。"

        val rawLines = listOf(
            LiveVoiceTranscriptLine("ROLE_USER", "Skydive 是什么？", ""),
            LiveVoiceTranscriptLine("ROLE_USER", "OpenAI Skydive release date features", ""),
            LiveVoiceTranscriptLine("ROLE_VOICE", "查到确切信息了，核对后我马上同步给你。", ""),
            LiveVoiceTranscriptLine("ROLE_TOOL", "OpenAI Skydive December 2026", "", toolKind = "search", isActive = false),
            LiveVoiceTranscriptLine(
                "ROLE_VOICE",
                "告诉你：你说的应该是 Skydive，这是 OpenAI 本月中旬刚发布的实时桌面操控智能体。实时视频流 + 全双工语音：直接看你的实时画面。",
                ""
            ),
            LiveVoiceTranscriptLine(
                "ROLE_VOICE",
                "告诉你，你说的应该是 Skydive。它采用实时视频流加全双工语音，速度更快，敏感动作还会自动暂停。",
                ""
            ),
            // Next user turn should NOT be suppressed
            LiveVoiceTranscriptLine("ROLE_USER", "好的谢谢", ""),
            LiveVoiceTranscriptLine("ROLE_VOICE", "不客气，随时喊我。", "")
        )

        val out = applyTranscriptInsights(
            lines = rawLines,
            syntheticQueries = setOf(normalizeVoiceQueryKey("OpenAI Skydive release date features")),
            plannerAnswers = listOf(richMarkdown)
        )

        // Synthetic query dropped + duplicate spoken paraphrase dropped
        assertEquals(6, out.size)
        assertEquals("Skydive 是什么？", out[0].text)
        assertEquals("查到确切信息了，核对后我马上同步给你。", out[1].text)
        assertFalse(out[1].isBackendWritten)
        assertEquals("ROLE_TOOL", out[2].role)
        assertEquals("ROLE_VOICE", out[3].role)
        assertTrue(out[3].isBackendWritten)
        assertEquals(richMarkdown, out[3].text)
        assertEquals("好的谢谢", out[4].text)
        assertEquals("不客气，随时喊我。", out[5].text)
        assertFalse(out[5].isBackendWritten)
    }

    @Test
    fun leavesPureCasualChatUntouched() {
        val rawLines = listOf(
            LiveVoiceTranscriptLine("ROLE_USER", "今天心情不错", ""),
            LiveVoiceTranscriptLine("ROLE_VOICE", "那挺好的，有什么想聊的吗？", "")
        )
        val out = applyTranscriptInsights(
            lines = rawLines,
            syntheticQueries = emptySet(),
            plannerAnswers = listOf("这是一段完全无关的后台长篇 Markdown 回答，用来确认闲聊不会误匹配替换。")
        )
        assertEquals(rawLines, out)
    }

    @Test
    fun doubleTalkThresholdScalesWithAiEnvelope() {
        val quiet = LiveVoiceAudioBridge.computeDoubleTalkThreshold(0f, inActiveTail = false)
        val tail = LiveVoiceAudioBridge.computeDoubleTalkThreshold(0f, inActiveTail = true)
        val loud = LiveVoiceAudioBridge.computeDoubleTalkThreshold(0.6f, inActiveTail = true)
        assertTrue(tail > quiet)
        assertTrue(loud > tail)
        assertTrue(loud <= 0.48f)
    }

    @Test
    fun attenuatePcm16ReducesLevelAndClampsSafely() {
        // Two S16_LE samples: +20000 and -32768
        val pcm = byteArrayOf(
            (20000 and 0xFF).toByte(),
            ((20000 shr 8) and 0xFF).toByte(),
            0x00,
            0x80.toByte()
        )
        LiveVoiceAudioBridge.attenuatePcm16InPlace(pcm, pcm.size, 0.03f)
        val s0 = ((pcm[1].toInt()) shl 8) or (pcm[0].toInt() and 0xFF)
        val s1 = ((pcm[3].toInt()) shl 8) or (pcm[2].toInt() and 0xFF)
        assertEquals(600, s0)
        assertEquals(-983, s1)
    }

    @Test
    fun parsesTranscriptHandoffTurnsWithThoughtsToolsAndOutputs() {
        val jsonl = listOf(
            """{"step_index":89,"source":"MODEL","type":"PLANNER_RESPONSE","status":"DONE","created_at":"2026-12-30T02:57:40Z","thinking":"Ignored outside handoff","content":"Old text"}""",
            """{"step_index":94,"source":"USER_EXPLICIT","type":"USER_INPUT","status":"DONE","created_at":"2026-12-30T03:00:59Z","content":"<USER_REQUEST>\n<talker_agent_context>\n[2026-12-29T19:00:56-08:00] user: \"打开闲鱼\"\n</talker_agent_context>\n</USER_REQUEST>"}""",
            """{"step_index":95,"source":"MODEL","type":"PLANNER_RESPONSE","status":"DONE","created_at":"2026-12-30T03:00:59Z","thinking":"Reviewing capabilities confirms direct device control.","tool_calls":[{"name":"call_mcp_tool","args":{"Arguments":"{\"return_mode\":\"tree\",\"steps\":[\"open 闲鱼\"]}","ServerName":"\"phone\"","ToolName":"\"phone_act\""}}]}""",
            """{"step_index":96,"source":"MODEL","type":"GENERIC","status":"DONE","created_at":"2026-12-30T03:01:15Z","content":"Created At: 2026-12-30T11:01:15+08:00\nCompleted At: 2026-12-30T11:01:18+08:00\nOPENED com.taobao.idlefish"}""",
            """{"step_index":99,"source":"MODEL","type":"PLANNER_RESPONSE","status":"DONE","created_at":"2026-12-30T03:01:28Z","content":"已经把手机上的**闲鱼**打开了。"}""",
            """{"step_index":100,"source":"USER_EXPLICIT","type":"USER_INPUT","status":"DONE","created_at":"2026-12-30T03:01:50Z","content":"<USER_REQUEST>\n<talker_agent_context>\n[2026-12-29T19:01:47-08:00] user: \"搜索小米 17 Pro Max\"\n</talker_agent_context>\n</USER_REQUEST>"}""",
            """{"step_index":101,"source":"MODEL","type":"PLANNER_RESPONSE","status":"DONE","created_at":"2026-12-30T03:01:50Z","thinking":"Executing unified automation sequence.","tool_calls":[{"name":"call_mcp_tool","args":{"Arguments":"{\"goal\":\"在闲鱼搜索小米17 Pro Max\",\"max_steps\":8}","ServerName":"\"phone\"","ToolName":"\"phone_auto\""}}]}""",
            """{"step_index":102,"source":"MODEL","type":"GENERIC","status":"DONE","created_at":"2026-12-30T03:02:01Z","content":"Created At: 2026-12-30T11:02:01+08:00\nCompleted At: 2026-12-30T11:02:13+08:00\nDuration: 11s\nSTATUS: DONE\nSUMMARY: 已搜小米17PM，4159-4450元"}""",
            """{"step_index":103,"source":"MODEL","type":"PLANNER_RESPONSE","status":"DONE","created_at":"2026-12-30T03:02:14Z","content":"已经帮你在闲鱼搜好了 **小米17 Pro Max**，价格区间 4159–4450 元。"}"""
        ).joinToString("\n")

        val turns = parseTranscriptHandoffTurns(jsonl)
        assertEquals(2, turns.size)

        val (u0, a0) = turns[0]
        assertTrue(u0.text.contains("<talker_agent_context>"))
        assertEquals(3, a0.blocks.size)
        val t0 = a0.blocks[0] as AssistantBlock.ThoughtBlock
        assertEquals("Reviewing capabilities confirms direct device control.", t0.text)
        assertEquals(16_000L, t0.durationMs)
        val tc0 = a0.blocks[1] as AssistantBlock.ToolCallBlock
        assertEquals("disk_tc_95_0", tc0.toolCallId)
        assertEquals("mcp", tc0.kind)
        assertEquals("completed", tc0.status)
        assertTrue(tc0.title.contains("phone_act"))
        assertEquals("OPENED com.taobao.idlefish", tc0.output)
        assertEquals(3_000L, tc0.durationMs)
        val tx0 = a0.blocks[2] as AssistantBlock.TextBlock
        assertEquals("已经把手机上的**闲鱼**打开了。", tx0.text)

        val (_, a1) = turns[1]
        assertEquals(3, a1.blocks.size)
        val t1 = a1.blocks[0] as AssistantBlock.ThoughtBlock
        assertEquals(11_000L, t1.durationMs)
        val tc1 = a1.blocks[1] as AssistantBlock.ToolCallBlock
        assertEquals("disk_tc_101_0", tc1.toolCallId)
        assertEquals("mcp", tc1.kind)
        assertTrue(tc1.title.contains("phone_auto"))
        assertFalse(tc1.output.contains("Created At:"))
        assertFalse(tc1.output.contains("Completed At:"))
        assertTrue(tc1.output.contains("已搜小米17PM"))
        assertEquals(12_000L, tc1.durationMs)
        val tx1 = a1.blocks[2] as AssistantBlock.TextBlock
        assertTrue(tx1.text.contains("**小米17 Pro Max**"))
    }
}
