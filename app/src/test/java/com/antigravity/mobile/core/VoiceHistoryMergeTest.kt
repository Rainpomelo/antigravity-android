package com.antigravity.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceHistoryMergeTest {

    private fun ms(iso: String): Long =
        parseIsoTimestampMsCompat(iso) ?: error("Invalid test ISO timestamp: $iso")

    private fun handoffUser(id: String, prompt: String, iso: String): ChatMessage.UserMessage =
        ChatMessage.UserMessage(
            id = id,
            text = "<voice_instructions>\nRelay reply.\n</voice_instructions>\n<talker_agent_context>\n[$iso] user: \"$prompt\"\n</talker_agent_context>",
            timestamp = ms(iso)
        )

    private fun assistantMsg(
        id: String,
        text: String,
        thought: String? = null,
        tools: List<Pair<String, String>> = emptyList(),
        iso: String = ""
    ): ChatMessage.AssistantMessage {
        val ts = if (iso.isNotBlank()) ms(iso) else 0L
        val blocks = buildList<AssistantBlock> {
            if (!thought.isNullOrBlank()) {
                add(AssistantBlock.ThoughtBlock(text = thought, startedAtMs = ts, durationMs = 2_000L))
            }
            tools.forEachIndexed { idx, (kind, title) ->
                add(
                    AssistantBlock.ToolCallBlock(
                        toolCallId = "${id}_tc_$idx",
                        title = title,
                        kind = kind,
                        status = "completed",
                        startedAtMs = ts,
                        durationMs = 1_500L
                    )
                )
            }
            if (text.isNotBlank()) {
                add(AssistantBlock.TextBlock(text))
            }
        }
        return ChatMessage.AssistantMessage(
            id = id,
            blocks = blocks,
            isStreaming = false,
            startedAtMs = ts,
            timestamp = ts
        )
    }

    private fun plainTextOf(msg: ChatMessage): String = when (msg) {
        is ChatMessage.UserMessage -> msg.text
        is ChatMessage.AssistantMessage -> msg.blocks.filterIsInstance<AssistantBlock.TextBlock>().joinToString("\n") { it.text }
    }

    @Test
    fun realSessionF55ebc24TimelinePlacesMidNormalAudioTurnStrictlyBetweenVoiceCalls() {
        // Modeled directly on real device session f55ebc24-8f79-4ca4-aeb0-a210d24daaae:
        // Chat #0 (01:00..01:02, 2 handoffs including deferred paraphrase after user language switch)
        // Chat #1 (01:03..01:04, 1 handoff)
        // Chat #2 & #3 (01:21, pure casual, zero handoffs)
        // Chat #4 (01:30, 1 handoff)
        // Chat #5 (03:47..03:49, casual + 1 handoff)
        // Normal non-voice audio turn step 34 (03:57:16Z, between Chat #5 and Chat #6!)
        // Chat #6 (04:00..04:02, casual + 1 handoff + casual)
        // Chat #7 (04:03, 1 handoff completed after call stopped + follow-up casual question)
        // Chat #8 (04:05, pure casual, zero handoffs)
        val voiceLines = listOf(
            // Chat #0
            LiveVoiceTranscriptLine("ROLE_USER", "谷歌下一个即将发布的模型叫什么?", "2026-12-30T01:00:24.310631516Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "To find the latest details on Google's upcoming model, I'll search the latest announcements.", "2026-12-30T01:00:24.324616152Z"),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", "2026-12-30T01:00:24.946826360Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "你使用中文回复我。", "2026-12-30T01:00:31.789188961Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "没问题，我会全程使用中文与您交流。", "2026-12-30T01:00:31.790219847Z"),
            LiveVoiceTranscriptLine(
                "ROLE_VOICE",
                "截至目前，谷歌官方还没有正式公布下一个新模型的名称或发布时间。不过从近期云端和代码库的泄露记录来看，最受关注的未发布测试标识有两个。一个是Gemini 4 Neon 2，它在Google Cloud配额记录中被发现。另一个是Gemini 4 Cobalt。",
                "2026-12-30T01:00:45.193076196Z"
            ),
            LiveVoiceTranscriptLine("ROLE_USER", "您能帮我打开手机的手电筒吗？", "2026-12-30T01:01:47.871723047Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "抱歉，我无法直接控制手机硬件。", "2026-12-30T01:01:47.872281640Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "你是不是根本就没有看自己有什么工具啊?", "2026-12-30T01:02:02.242849135Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "我非常清楚我的权限和工具范围。", "2026-12-30T01:02:02.264341739Z"),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", "2026-12-30T01:02:02.918439708Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "刚才说错了，我这边确实可以控制手机系统功能——手电筒已经帮您打开了。", "2026-12-30T01:02:15.743554651Z"),

            // Chat #1
            LiveVoiceTranscriptLine("ROLE_USER", "为啥你不看工具就直接拒绝?", "2026-12-30T01:03:57.134262467Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "对于之前的沟通失误我非常抱歉。", "2026-12-30T01:04:04.335646177Z"),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", "2026-12-30T01:04:05.489582332Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "我确实是习惯性按常规排查，忽略了当前环境实际接入的控制权限。刚才主要是因为默认惯性抢答，没先核对工具清单就先拒绝了。", "2026-12-30T01:04:15.130714077Z"),

            // Chat #2 (pure casual)
            LiveVoiceTranscriptLine("ROLE_USER", "你 是 怎 么 控 制 设 备 的 ?", "2026-12-30T01:21:06.478446602Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "我已接入系统控制接口，能直接执行设备指令。", "2026-12-30T01:21:08.434930696Z"),

            // Chat #3 (pure casual)
            LiveVoiceTranscriptLine("ROLE_USER", "你 是 靠 什 么 工 具 控 制 的 设 备 ?", "2026-12-30T01:21:30.521949783Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "我通过专门的系统控制接口与您的设备连接。", "2026-12-30T01:21:30.522958794Z"),

            // Chat #4
            LiveVoiceTranscriptLine("ROLE_USER", "比如说你能怎么控制我的设备?", "2026-12-30T01:30:13.681357552Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "我为您核实当前支持的设备控制功能。", "2026-12-30T01:30:13.685398854Z"),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", "2026-12-30T01:30:15.642255677Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "除了调节音量和亮度，我还可以从四个层面来控制您的设备。", "2026-12-30T01:30:26.829053745Z"),

            // Chat #5
            LiveVoiceTranscriptLine("ROLE_USER", "你清楚自己的应用架构吗?", "2026-12-30T03:47:44.749652494Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "我采用端侧轻量引擎与云端大模型协同的架构。", "2026-12-30T03:47:46.904370244Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "我让你去查, 不是说你糊弄我。", "2026-12-30T03:48:29.648481041Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "我这就核对本地配置与引擎参数。", "2026-12-30T03:48:31.914483110Z"),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", "2026-12-30T03:48:32.414829788Z"),
            LiveVoiceTranscriptLine(
                "ROLE_VOICE",
                "直接说实话，刚才提到的端侧轻量引擎是瞎编的。我核对了本地进程和目录，这台手机里没有任何本地大模型或推理引擎，所有理解与推理全在云端完成。",
                "2026-12-30T03:49:01.180883177Z"
            ),

            // Chat #6 (03:59..04:02 -> AFTER normal step 34 at 03:57:16!)
            LiveVoiceTranscriptLine("ROLE_USER", "那 OpenAI 的 key def 模型它用的是哪个呀？", "2026-12-30T04:00:02.581410582Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "Skydive 使用的是 GPT-4o 系列。", "2026-12-30T04:00:02.586665946Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "你给我实际查查, 你不要跟我胡说。", "2026-12-30T04:00:24.623446719Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "我马上利用网页检索为您核实。", "2026-12-30T04:00:24.624530886Z"),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", "2026-12-30T04:00:25.539126458Z"),
            LiveVoiceTranscriptLine(
                "ROLE_VOICE",
                "刚才说错了，不是 GPT-4o 升级版，你记得是对的：根据 OpenAI 官方信息，Skydive 确实基于 GPT-6 系列，具体模型是 GPT-6.1 Terra。",
                "2026-12-30T04:00:44.728346086Z"
            ),
            LiveVoiceTranscriptLine("ROLE_USER", "这也太夸张了，Gemini 双模型感觉挺性价比的。", "2026-12-30T04:01:39.871048670Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "确实如此，这种解耦设计避免了持续高昂的视频流成本。", "2026-12-30T04:01:39.877996222Z"),

            // Chat #7
            LiveVoiceTranscriptLine("ROLE_USER", "帮我播放音乐。", "2026-12-30T04:03:10.738673831Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "To start your music, I'll access your media controls right now.", "2026-12-30T04:03:11.176410832Z"),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", "2026-12-30T04:03:11.397804620Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "你说这句话是什么意思啊? 用中文跟我说一遍。", "2026-12-30T04:03:23.917144068Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "就是告诉您，为了给您播放音乐，我马上会调用媒体控制权限来处理。", "2026-12-30T04:03:27.322369258Z"),

            // Chat #8 (pure casual)
            LiveVoiceTranscriptLine("ROLE_USER", "你觉得对于 agent 制作东西老是会考虑不周全。", "2026-12-30T04:05:14.710420410Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "这主要是因为 Agent 缺乏世界模型和同理心。", "2026-12-30T04:05:14.714029838Z")
        )

        val step34AudioUser = ChatMessage.UserMessage(
            id = "normal_step_34_u",
            text = "",
            audioPreviews = listOf(AudioAttachmentPreview("/cache/step34.wav", "audio/wav", 18_000L)),
            timestamp = ms("2026-12-30T03:57:16Z")
        )
        val step34Reply = assistantMsg(
            id = "normal_step_34_a",
            text = "你的判断基本完全准确——谷歌 Antigravity 的 **Live** 语音模式走的是 Talker–Thinker 双层解耦架构。",
            thought = "Analyzing user's audio critique of Talker-Thinker architecture.",
            tools = listOf("read" to "SKILL.md", "search" to "Google Antigravity Live Duplex"),
            iso = "2026-12-30T03:57:16Z"
        )

        val baseMessages: List<ChatMessage> = listOf(
            handoffUser("h0_u", "谷歌下一个即将发布的模型叫什么?", "2026-12-30T01:00:24Z"),
            assistantMsg(
                "h0_a",
                "截至目前，谷歌官方还没有正式公布下一个新模型的名称或发布时间。不过从近期云端和代码库的泄露记录来看，最受关注的未发布测试标识有两个：\n\n- **Gemini 4 Neon 2**（`gemini-4-neon-2-qcd`）\n- **Gemini 4 Cobalt**",
                thought = "Searching latest Google Gemini upcoming model announcements.",
                tools = listOf("search" to "Google upcoming Gemini model"),
                iso = "2026-12-30T01:00:24Z"
            ),
            handoffUser("h1_u", "你是不是根本就没有看自己有什么工具啊?", "2026-12-30T01:02:02Z"),
            assistantMsg(
                "h1_a",
                "刚才说错了，我这边确实可以直接控制手机系统功能——手电筒已经帮您打开了。",
                thought = "Checking phone MCP tools to toggle flashlight.",
                tools = listOf("mcp" to "phone.phone_sys"),
                iso = "2026-12-30T01:02:02Z"
            ),
            handoffUser("h2_u", "为啥你不看工具就直接拒绝?", "2026-12-30T01:04:05Z"),
            assistantMsg(
                "h2_a",
                "中先核对实际工具再作答。刚才之所以直接说做不到，主要是两个原因：\n\n1. **默认惯性抢答**\n2. **判断顺序反了**",
                thought = "Explaining tool boundary mistake.",
                iso = "2026-12-30T01:04:05Z"
            ),
            handoffUser("h3_u", "比如说你能怎么控制我的设备?", "2026-12-30T01:30:15Z"),
            assistantMsg(
                "h3_a",
                "设置。除此之外，我还可以从下面四个层面直接控制这台手机：\n\n- **系统与硬件直控**\n- **App 自动操作与后台虚拟屏**",
                thought = "Listing all 4 layers of device control.",
                iso = "2026-12-30T01:30:15Z"
            ),
            handoffUser("h4_u", "我让你去查, 不是说你糊弄我。", "2026-12-30T03:48:33Z"),
            assistantMsg(
                "h4_a",
                "直接说实话：刚才提到的“端侧轻量引擎”是瞎编的。我刚查了进程和目录，这台手机里**没有任何本地大模型或推理引擎**，所有理解与推理都在云端完成。\n\n实查出来的真实架构是这四层：\n- Android 外壳\n- CLI 核心引擎",
                thought = "Inspecting real processes and directories on device.",
                tools = listOf("mcp" to "phone.app_self", "execute" to "ls app bin"),
                iso = "2026-12-30T03:48:33Z"
            ),
            // THE CRITICAL NORMAL TURN RIGHT BETWEEN CHAT #5 (03:49) AND CHAT #6 (04:00)!
            step34AudioUser,
            step34Reply,
            handoffUser("h5_u", "你给我实际查查, 你不要跟我胡说。", "2026-12-30T04:00:25Z"),
            assistantMsg(
                "h5_a",
                "——刚才说错了，不是 GPT-4o 升级版，**你记得是对的**：根据 OpenAI 官方信息，**Skydive** 确实基于 **GPT-6** 系列，具体模型是 **GPT-6.1 Terra**，不走 GPT-4o。",
                thought = "Verifying OpenAI Skydive underlying model.",
                tools = listOf("search" to "OpenAI Skydive GPT-6.1 Terra"),
                iso = "2026-12-30T04:00:25Z"
            ),
            handoffUser("h6_u", "帮我播放音乐。", "2026-12-30T04:03:11Z"),
            assistantMsg(
                "h6_a",
                "已帮您打开网易云音乐并恢复播放《wait a minute》- LOVELI LORI。",
                thought = "Opening NetEase Cloud Music via phone_auto.",
                tools = listOf("execute" to "check music app", "mcp" to "phone.phone_auto"),
                iso = "2026-12-30T04:03:11Z"
            )
        )

        val merged = mergeVoiceHistoryMessages(baseMessages, voiceLines, replaceLivePrefix = false)

        // 1. Locate key milestones and verify strict chronological ordering
        val chat5HandoffIdx = merged.indexOfFirst { plainTextOf(it).contains("没有任何本地大模型或推理引擎") }
        val step34UserIdx = merged.indexOfFirst { it.id == "normal_step_34_u" }
        val step34ReplyIdx = merged.indexOfFirst { it.id == "normal_step_34_a" }
        val chat6FirstUserIdx = merged.indexOfFirst { it is ChatMessage.UserMessage && it.text.contains("key def") }
        val chat6HandoffIdx = merged.indexOfFirst { plainTextOf(it).contains("GPT-6.1 Terra") }
        val chat7HandoffIdx = merged.indexOfFirst { plainTextOf(it).contains("网易云音乐") }
        val chat7FollowUpIdx = merged.indexOfFirst { it is ChatMessage.UserMessage && it.text.contains("用中文跟我说一遍") }
        val chat8CasualIdx = merged.indexOfFirst { it is ChatMessage.UserMessage && it.text.contains("考虑不周全") }

        assertTrue("Chat #5 handoff missing", chat5HandoffIdx >= 0)
        assertTrue("Normal step 34 user missing", step34UserIdx >= 0)
        assertTrue("Normal step 34 reply missing", step34ReplyIdx >= 0)
        assertTrue("Chat #6 first user missing", chat6FirstUserIdx >= 0)
        assertTrue("Chat #6 handoff missing", chat6HandoffIdx >= 0)
        assertTrue("Chat #7 handoff missing", chat7HandoffIdx >= 0)
        assertTrue("Chat #7 follow-up missing", chat7FollowUpIdx >= 0)
        assertTrue("Chat #8 casual user missing", chat8CasualIdx >= 0)

        // CRITICAL: step 34 (03:57:16) MUST land strictly AFTER Chat #5 (03:49) and strictly BEFORE Chat #6 (04:00)!
        assertTrue("step 34 user must come after Chat #5", step34UserIdx > chat5HandoffIdx)
        assertEquals("step 34 reply must immediately follow step 34 user", step34UserIdx + 1, step34ReplyIdx)
        assertTrue("step 34 reply must come BEFORE Chat #6", step34ReplyIdx < chat6FirstUserIdx)
        assertTrue("Chat #6 handoff after Chat #6 start", chat6HandoffIdx > chat6FirstUserIdx)
        assertTrue("Chat #7 handoff after Chat #6", chat7HandoffIdx > chat6HandoffIdx)
        assertTrue("Chat #7 follow-up after Chat #7 handoff", chat7FollowUpIdx > chat7HandoffIdx)
        assertTrue("Chat #8 casual at end after Chat #7", chat8CasualIdx > chat7FollowUpIdx)

        // 2. Verify pure casual Chat #2 and Chat #3 remain strictly between Chat #1 and Chat #4
        val chat1Idx = merged.indexOfFirst { plainTextOf(it).contains("默认惯性抢答") }
        val chat2Idx = merged.indexOfFirst { it is ChatMessage.UserMessage && it.text.contains("你是怎么控制设备的") }
        val chat3Idx = merged.indexOfFirst { it is ChatMessage.UserMessage && it.text.contains("你是靠什么工具控制的设备") }
        val chat4Idx = merged.indexOfFirst { plainTextOf(it).contains("四个层面直接控制这台手机") }
        assertTrue(chat1Idx in 0 until chat2Idx)
        assertTrue(chat2Idx < chat3Idx)
        assertTrue(chat3Idx < chat4Idx)

        // 3. Verify Handoff #1 deferred paraphrase was replaced (ZERO duplicate!) and came AFTER "你使用中文回复我。"
        val langSwitchIdx = merged.indexOfFirst { it is ChatMessage.UserMessage && it.text.contains("你使用中文回复我") }
        val neonMatches = merged.indices.filter { plainTextOf(merged[it]).contains("Gemini 4 Neon 2") }
        assertEquals("Handoff #1 must appear exactly once with zero spoken duplicate", 1, neonMatches.size)
        assertTrue("Handoff #1 answer should appear after user language switch", neonMatches.first() > langSwitchIdx)

        // 4. Verify ZERO duplicate paraphrases across all handoffs and preserved thought + tool blocks
        assertEquals(1, merged.count { plainTextOf(it).contains("手电筒已经帮您打开了") })
        assertEquals(1, merged.count { plainTextOf(it).contains("没有任何本地大模型或推理引擎") })
        assertEquals(1, merged.count { plainTextOf(it).contains("GPT-6.1 Terra") })

        val h0Msg = merged[neonMatches.first()] as ChatMessage.AssistantMessage
        assertTrue(h0Msg.blocks.any { it is AssistantBlock.ThoughtBlock })
        assertTrue(h0Msg.blocks.any { it is AssistantBlock.ToolCallBlock && it.kind == "search" })

        val step34Msg = merged[step34ReplyIdx] as ChatMessage.AssistantMessage
        assertTrue(step34Msg.blocks.any { it is AssistantBlock.ThoughtBlock })
        assertEquals(2, step34Msg.blocks.count { it is AssistantBlock.ToolCallBlock })
        assertEquals(1, (merged[step34UserIdx] as ChatMessage.UserMessage).audioPreviews.size)

        // 5. All message IDs must be unique
        assertEquals(merged.size, merged.map { it.id }.toSet().size)
    }

    @Test
    fun normalTurnsBeforeBetweenAndAfterPureCasualVoiceCallsWithZeroHandoffs() {
        val voiceLines = listOf(
            LiveVoiceTranscriptLine("ROLE_USER", "第一通纯闲聊语音", "2026-12-30T10:05:00Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "第一通纯闲聊回复", "2026-12-30T10:05:02Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "第二通纯闲聊语音", "2026-12-30T10:15:00Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "第二通纯闲聊回复", "2026-12-30T10:15:02Z")
        )
        val baseMessages: List<ChatMessage> = listOf(
            ChatMessage.UserMessage("n0_u", "早上的文字问题", timestamp = ms("2026-12-30T10:00:00Z")),
            assistantMsg("n0_a", "早上的文字回答", iso = "2026-12-30T10:00:05Z"),
            ChatMessage.UserMessage("n1_u", "中间第一条文字", timestamp = ms("2026-12-30T10:10:00Z")),
            assistantMsg("n1_a", "中间第一条回答", iso = "2026-12-30T10:10:05Z"),
            ChatMessage.UserMessage("n2_u", "中间第二条文字", timestamp = ms("2026-12-30T10:12:00Z")),
            assistantMsg("n2_a", "中间第二条回答", iso = "2026-12-30T10:12:05Z"),
            ChatMessage.UserMessage("n3_u", "最后的文字总结", timestamp = ms("2026-12-30T10:20:00Z")),
            assistantMsg("n3_a", "最后的文字回复", iso = "2026-12-30T10:20:05Z")
        )

        val merged = mergeVoiceHistoryMessages(baseMessages, voiceLines, replaceLivePrefix = false)
        val userTexts = merged.filterIsInstance<ChatMessage.UserMessage>().map { it.text }
        assertEquals(
            listOf(
                "早上的文字问题",
                "第一通纯闲聊语音",
                "中间第一条文字",
                "中间第二条文字",
                "第二通纯闲聊语音",
                "最后的文字总结"
            ),
            userTexts
        )
    }

    @Test
    fun casualVoiceBeforeNormalTurnBeforeHandoffAndAfterNormalTurn() {
        // CasualVoice(09:00) -> Normal1(09:05) -> HandoffVoice(09:10) -> Normal2(09:15) -> CasualVoice2(09:20)
        val voiceLines = listOf(
            LiveVoiceTranscriptLine("ROLE_USER", "开头闲聊", "2026-12-30T09:00:00Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "开头闲聊回复", "2026-12-30T09:00:02Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "帮我查天气", "2026-12-30T09:10:00Z"),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", "2026-12-30T09:10:01Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "今天北京晴转多云，最高气温 12 度。", "2026-12-30T09:10:05Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "结尾闲聊", "2026-12-30T09:20:00Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "结尾闲聊回复", "2026-12-30T09:20:02Z")
        )
        val baseMessages: List<ChatMessage> = listOf(
            ChatMessage.UserMessage("n1_u", "中间打字提问A", timestamp = ms("2026-12-30T09:05:00Z")),
            assistantMsg("n1_a", "回答A", iso = "2026-12-30T09:05:05Z"),
            handoffUser("h_u", "帮我查天气", "2026-12-30T09:10:01Z"),
            assistantMsg(
                "h_a",
                "今天北京晴转多云，最高气温 12 度，微风。",
                thought = "Checking weather.",
                tools = listOf("search" to "Beijing weather"),
                iso = "2026-12-30T09:10:01Z"
            ),
            ChatMessage.UserMessage("n2_u", "中间打字提问B", timestamp = ms("2026-12-30T09:15:00Z")),
            assistantMsg("n2_a", "回答B", iso = "2026-12-30T09:15:05Z")
        )

        val merged = mergeVoiceHistoryMessages(baseMessages, voiceLines, replaceLivePrefix = false)
        val userTexts = merged.filterIsInstance<ChatMessage.UserMessage>().map { it.text }
        assertEquals(
            listOf("开头闲聊", "中间打字提问A", "帮我查天气", "中间打字提问B", "结尾闲聊"),
            userTexts
        )
    }

    @Test
    fun missingTimestampsFallbackKeepsMidNormalTurnBoundedBetweenHandoffs() {
        val voiceLines = listOf(
            LiveVoiceTranscriptLine("ROLE_USER", "语音1", ""),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", ""),
            LiveVoiceTranscriptLine("ROLE_VOICE", "工具结果1", ""),
            LiveVoiceTranscriptLine("ROLE_USER", "语音2", ""),
            LiveVoiceTranscriptLine("ROLE_HANDOFF", "", ""),
            LiveVoiceTranscriptLine("ROLE_VOICE", "工具结果2", ""),
            LiveVoiceTranscriptLine("ROLE_USER", "语音3闲聊", ""),
            LiveVoiceTranscriptLine("ROLE_VOICE", "闲聊3回复", "")
        )
        val baseMessages: List<ChatMessage> = listOf(
            ChatMessage.UserMessage("pre_u", "前置文字", timestamp = 0L),
            assistantMsg("pre_a", "前置回答"),
            ChatMessage.UserMessage("h1_u", "<voice_instructions>x</voice_instructions>", timestamp = 0L),
            assistantMsg("h1_a", "工具结果1"),
            ChatMessage.UserMessage("mid_u", "中间文字", timestamp = 0L),
            assistantMsg("mid_a", "中间回答"),
            ChatMessage.UserMessage("h2_u", "<voice_instructions>y</voice_instructions>", timestamp = 0L),
            assistantMsg("h2_a", "工具结果2"),
            ChatMessage.UserMessage("post_u", "后置文字", timestamp = 0L),
            assistantMsg("post_a", "后置回答")
        )

        val merged = mergeVoiceHistoryMessages(baseMessages, voiceLines, replaceLivePrefix = false)
        val userTexts = merged.filterIsInstance<ChatMessage.UserMessage>().map { it.text }
        assertEquals(
            listOf("前置文字", "语音1", "中间文字", "语音2", "语音3闲聊", "后置文字"),
            userTexts
        )
    }

    @Test
    fun liveCallOverlayOnMixedHistoryPreservesTrailingNormalTurnsAndIsolatesConsecutiveCalls() {
        // Existing mixed history: Call #1 (handoff) -> Normal mid -> Call #2 (casual) -> Normal tail
        val call1Start = ms("2026-12-30T10:00:00Z")
        val call2Start = ms("2026-12-30T10:10:00Z")
        val call3Start = ms("2026-12-30T10:20:00Z")

        val historyMessages: List<ChatMessage> = listOf(
            ChatMessage.UserMessage("voice_u_0", "查一下日程", timestamp = call1Start),
            assistantMsg("voice_h_1_h1", "今天下午 3 点有例会。", tools = listOf("mcp" to "calendar"), iso = "2026-12-30T10:00:05Z"),
            ChatMessage.UserMessage("normal_mid_u", "顺便记个待办", timestamp = ms("2026-12-30T10:05:00Z")),
            assistantMsg("normal_mid_a", "好的，已记下待办。", iso = "2026-12-30T10:05:03Z"),
            ChatMessage.UserMessage("voice_u_2", "好的", timestamp = call2Start),
            assistantMsg("voice_a_3", "还有其他事吗？", iso = "2026-12-30T10:10:02Z"),
            ChatMessage.UserMessage("normal_tail_u", "把重点整理成清单", timestamp = ms("2026-12-30T10:15:00Z")),
            assistantMsg("normal_tail_a", "清单已整理完毕。", iso = "2026-12-30T10:15:05Z")
        )

        // Call #3 live overlay arrives: transcriptLines includes historical baseline + new live lines (even repeating "好的"!)
        val liveCall3Lines = listOf(
            LiveVoiceTranscriptLine("ROLE_USER", "查一下日程", "2026-12-30T10:00:00Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "今天下午 3 点有例会。", "2026-12-30T10:00:05Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "好的", "2026-12-30T10:10:00Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "还有其他事吗？", "2026-12-30T10:10:02Z"),
            // Brand-new Call #3 lines (PTY lines have blank timeIso!)
            LiveVoiceTranscriptLine("ROLE_USER", "好的", ""),
            LiveVoiceTranscriptLine("ROLE_THOUGHT", "Preparing quick summary.", "", durationMs = 1200L),
            LiveVoiceTranscriptLine("ROLE_VOICE", "收到，我继续为您跟进。", "")
        )

        val tick1 = mergeVoiceHistoryMessages(
            baseMessages = historyMessages,
            voiceLines = liveCall3Lines,
            replaceLivePrefix = true,
            callStartedAtMs = call3Start
        )

        val usersAfterCall3 = tick1.filterIsInstance<ChatMessage.UserMessage>().map { it.text }
        assertEquals(
            listOf("查一下日程", "顺便记个待办", "好的", "把重点整理成清单", "好的"),
            usersAfterCall3
        )
        assertTrue(tick1.any { it.id == "normal_tail_u" })
        assertTrue(tick1.any { it.id == "normal_tail_a" })
        assertTrue(tick1.any { it.id == "voice_u_2" })

        // Now user sends a normal message after Call #3, then starts Call #4 without reloading session
        val afterNormal4 = tick1 + listOf(
            ChatMessage.UserMessage("normal_after3_u", "谢谢", timestamp = ms("2026-12-30T10:25:00Z")),
            assistantMsg("normal_after3_a", "不客气！", iso = "2026-12-30T10:25:02Z")
        )
        val call4Start = ms("2026-12-30T10:30:00Z")
        val liveCall4Lines = liveCall3Lines.dropLast(3) + listOf(
            LiveVoiceTranscriptLine("ROLE_USER", "好的", "2026-12-30T10:20:10Z"),
            LiveVoiceTranscriptLine("ROLE_VOICE", "收到，我继续为您跟进。", "2026-12-30T10:20:12Z"),
            LiveVoiceTranscriptLine("ROLE_USER", "第四通语音新问题", ""),
            LiveVoiceTranscriptLine("ROLE_VOICE", "第四通语音回复", "")
        )
        val afterCall4 = mergeVoiceHistoryMessages(
            baseMessages = afterNormal4,
            voiceLines = liveCall4Lines,
            replaceLivePrefix = true,
            callStartedAtMs = call4Start
        )
        val usersAfterCall4 = afterCall4.filterIsInstance<ChatMessage.UserMessage>().map { it.text }
        assertEquals(
            listOf("查一下日程", "顺便记个待办", "好的", "把重点整理成清单", "好的", "谢谢", "第四通语音新问题"),
            usersAfterCall4
        )
    }

    @Test
    fun parseVoiceChatJsonWithTimestampsFallsBackToChatStartedAt() {
        val raw = """
            {
              "chats": [
                {
                  "startedAt": "2026-12-30T01:00:13.654Z",
                  "stoppedAt": "2026-12-30T01:02:41.030Z",
                  "lines": [
                    {"role": "ROLE_USER", "text": "带时间线", "time": "2026-12-30T01:00:24.310Z"},
                    {"role": "ROLE_HANDOFF", "text": ""},
                    {"role": "ROLE_VOICE", "text": "缺时间线回退到startedAt"}
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsed = parseVoiceChatJsonWithTimestamps(raw, includeHandoff = true)
        assertEquals(3, parsed.size)
        assertEquals("2026-12-30T01:00:24.310Z", parsed[0].timeIso)
        assertEquals("ROLE_HANDOFF", parsed[1].role)
        assertEquals("2026-12-30T01:00:13.654Z", parsed[1].timeIso)
        assertEquals("2026-12-30T01:00:13.654Z", parsed[2].timeIso)
    }

    @Test
    fun liveTaskStateHolderSyncsSessionStatusSetsAndPreservesAcrossStartTurn() {
        LiveTaskStateHolder.clear()
        val sessions = listOf(
            SessionSummary("s1", "Voice Call", "/sdcard"),
            SessionSummary("s2", "Running Task", "/sdcard"),
            SessionSummary("s3", "Unread Done", "/sdcard")
        )
        LiveTaskStateHolder.syncConversation(
            messages = emptyList(),
            isStreaming = false,
            sessions = sessions,
            currentSessionId = "s1",
            isLoadingSession = false,
            hasAnyRunningTask = true,
            runningSessionIds = setOf("s2"),
            unreadCompletedSessionIds = setOf("s3"),
            liveVoiceSessionIds = setOf("s1")
        )

        val snap1 = LiveTaskStateHolder.state.value
        assertEquals(setOf("s2"), snap1.runningSessionIds)
        assertEquals(setOf("s3"), snap1.unreadCompletedSessionIds)
        assertEquals(setOf("s1"), snap1.liveVoiceSessionIds)
        assertTrue(snap1.hasAnyRunningTask)

        // Starting a foreground turn must not wipe out session badge sets
        LiveTaskStateHolder.startTurn("hello")
        val snap2 = LiveTaskStateHolder.state.value
        assertTrue(snap2.isRunning)
        assertTrue(snap2.hasAnyRunningTask)
        assertEquals(setOf("s2"), snap2.runningSessionIds)
        assertEquals(setOf("s3"), snap2.unreadCompletedSessionIds)
        assertEquals(setOf("s1"), snap2.liveVoiceSessionIds)

        // Clearing unread and ending live voice syncs cleanly
        LiveTaskStateHolder.syncConversation(
            messages = emptyList(),
            isStreaming = false,
            sessions = sessions,
            currentSessionId = "s3",
            isLoadingSession = false,
            hasAnyRunningTask = false,
            runningSessionIds = emptySet(),
            unreadCompletedSessionIds = emptySet(),
            liveVoiceSessionIds = emptySet()
        )
        val snap3 = LiveTaskStateHolder.state.value
        assertTrue(snap3.runningSessionIds.isEmpty())
        assertTrue(snap3.unreadCompletedSessionIds.isEmpty())
        assertTrue(snap3.liveVoiceSessionIds.isEmpty())
        assertFalse(snap3.hasAnyRunningTask)
    }

    @Test
    fun matchReplayUserTurnIndexRecoversTimestampsWhenWhitespaceDiffersAndAudioTurnOmitted() {
        val turnMedia = listOf(
            AgyCliManager.SessionTurnMedia(
                userText = "<voice_instructions>x</voice_instructions>",
                images = emptyList(),
                createdAtMs = ms("2026-12-30T03:48:33Z"),
                isVoiceHandoff = true
            ),
            // Omitted pure-audio turn (causes userCountsAligned == false)
            AgyCliManager.SessionTurnMedia(
                userText = "",
                images = emptyList(),
                audios = listOf(AudioAttachmentPreview("/cache/a.wav", "audio/wav", 5_000L)),
                createdAtMs = ms("2026-12-30T03:55:00Z"),
                isVoiceHandoff = false
            ),
            // Normal text turn with slightly different line breaks/spacing vs ACP replay
            AgyCliManager.SessionTurnMedia(
                userText = "帮我分析一下\n这个双模型架构\n的优缺点",
                images = emptyList(),
                createdAtMs = ms("2026-12-30T03:57:16Z"),
                isVoiceHandoff = false
            ),
            // Second normal text turn with wrapped attachment text in transcript
            AgyCliManager.SessionTurnMedia(
                userText = "看看这份日志里有没有报错\n[attached: crash.log]",
                images = emptyList(),
                createdAtMs = ms("2026-12-30T03:58:40Z"),
                isVoiceHandoff = false
            ),
            AgyCliManager.SessionTurnMedia(
                userText = "<voice_instructions>y</voice_instructions>",
                images = emptyList(),
                createdAtMs = ms("2026-12-30T04:00:25Z"),
                isVoiceHandoff = true
            )
        )

        val replayed = listOf(
            ChatMessage.UserMessage("r0", "<voice_instructions>x</voice_instructions>", timestamp = 0L),
            ChatMessage.UserMessage("r1", "帮我分析一下   这个双模型架构 的优缺点", timestamp = 0L),
            ChatMessage.UserMessage("r2", "看看这份日志里有没有报错", timestamp = 0L),
            ChatMessage.UserMessage("r3", "<voice_instructions>y</voice_instructions>", timestamp = 0L)
        )

        var cursor = 0
        val matchedTimestamps = replayed.map { u ->
            val idx = matchReplayUserTurnIndex(u, turnMedia, cursor)
            assertTrue("Expected match for ${u.id}", idx >= 0)
            cursor = idx + 1
            turnMedia[idx].createdAtMs
        }

        assertEquals(
            listOf(
                ms("2026-12-30T03:48:33Z"),
                ms("2026-12-30T03:57:16Z"),
                ms("2026-12-30T03:58:40Z"),
                ms("2026-12-30T04:00:25Z")
            ),
            matchedTimestamps
        )
    }
}
