package com.antigravity.mobile.core

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskModeProtocolTest {

    @Test
    fun normalizePlanStepStatus_mapsAllVariantsAccurately() {
        assertEquals("completed", normalizePlanStepStatus("done"))
        assertEquals("completed", normalizePlanStepStatus("completed"))
        assertEquals("completed", normalizePlanStepStatus("  DONE "))
        assertEquals("completed", normalizePlanStepStatus("Completed"))

        assertEquals("in_progress", normalizePlanStepStatus("in_progress"))
        assertEquals("in_progress", normalizePlanStepStatus("in-progress"))
        assertEquals("in_progress", normalizePlanStepStatus("In Progress"))
        assertEquals("in_progress", normalizePlanStepStatus("running"))
        assertEquals("in_progress", normalizePlanStepStatus("ACTIVE"))

        assertEquals("skipped", normalizePlanStepStatus("skipped"))
        assertEquals("skipped", normalizePlanStepStatus("cancelled"))
        assertEquals("skipped", normalizePlanStepStatus("canceled"))

        assertEquals("failed", normalizePlanStepStatus("failed"))
        assertEquals("failed", normalizePlanStepStatus("error"))
        assertEquals("failed", normalizePlanStepStatus("ERROR"))

        assertEquals("pending", normalizePlanStepStatus("pending"))
        assertEquals("pending", normalizePlanStepStatus(""))
        assertEquals("pending", normalizePlanStepStatus("todo"))
        assertEquals("pending", normalizePlanStepStatus("queued"))
    }

    @Test
    fun parsePlanItemsFromJsonArray_acceptsContentOrTitleAndHandlesJsonNull() {
        val arr = JSONArray(
            """
            [
              {"content": "Inspect code", "status": "done", "priority": "high"},
              {"content": null, "title": "Implement protocol", "status": "running"},
              {"title": "Skip old path", "status": "cancelled"},
              {"title": "Broken step", "status": "error"},
              {"title": "Final check"},
              {"title": "   ", "status": "done"}
            ]
            """.trimIndent()
        )
        val items = parsePlanItemsFromJsonArray(arr)
        assertEquals(5, items.size)
        assertEquals(PlanItem("Inspect code", "completed", "high"), items[0])
        assertEquals(PlanItem("Implement protocol", "in_progress", ""), items[1])
        assertEquals(PlanItem("Skip old path", "skipped", ""), items[2])
        assertEquals(PlanItem("Broken step", "failed", ""), items[3])
        assertEquals(PlanItem("Final check", "pending", ""), items[4])
    }

    @Test
    fun parseUpdateStepsFromToolCall_parsesStepsEntriesAndNestedArguments() {
        val stepsInput = """
            {
              "steps": [
                {"title": "Read protocol files", "status": "done"},
                {"content": "Wire ViewModel", "status": "in_progress"},
                {"title": "Run unit tests", "status": "pending"}
              ]
            }
        """.trimIndent()
        val fromSteps = parseUpdateStepsFromToolCall("default_api:update_steps", stepsInput)
        assertNotNull(fromSteps)
        assertEquals(3, fromSteps!!.size)
        assertEquals("completed", fromSteps[0].status)
        assertEquals("Read protocol files", fromSteps[0].content)
        assertEquals("in_progress", fromSteps[1].status)
        assertEquals("Wire ViewModel", fromSteps[1].content)
        assertEquals("pending", fromSteps[2].status)

        val entriesInput = """{"entries":[{"content":"Step A","status":"skipped"},{"title":"Step B","status":"failed"}]}"""
        val fromEntries = parseUpdateStepsFromToolCall("Update Steps", entriesInput)
        assertNotNull(fromEntries)
        assertEquals(2, fromEntries!!.size)
        assertEquals("skipped", fromEntries[0].status)
        assertEquals("failed", fromEntries[1].status)

        val nestedInput = """{"arguments":"{\"steps\":[{\"title\":\"Nested step\",\"status\":\"active\"}]}"}"""
        val fromNested = parseUpdateStepsFromToolCall("updateSteps", nestedInput)
        assertNotNull(fromNested)
        assertEquals(listOf(PlanItem("Nested step", "in_progress")), fromNested)
    }

    @Test
    fun parseUpdateStepsFromToolCall_rejectsUnrelatedOrEmptyPayloads() {
        assertNull(parseUpdateStepsFromToolCall("run_command", """{"steps":[{"title":"x","status":"done"}]}"""))
        assertNull(parseUpdateStepsFromToolCall("read_file /repo/update_steps.kt", """{"steps":[{"title":"x"}]}"""))
        assertNull(parseUpdateStepsFromToolCall("", """{"steps":[{"title":"x"}]}"""))
        assertNull(parseUpdateStepsFromToolCall("update_steps", ""))
        assertNull(parseUpdateStepsFromToolCall("update_steps", "{}"))
        assertNull(parseUpdateStepsFromToolCall("update_steps", """{"steps":[]}"""))
        assertNull(parseUpdateStepsFromToolCall("update_steps", "not-json"))
    }

    @Test
    fun parseUpdateFocusFromToolCall_extractsFocusAndRejectsNoise() {
        assertEquals(
            "Inspecting auth token refresh flow",
            parseUpdateFocusFromToolCall("update_focus", """{"focus":"Inspecting auth token refresh flow"}""")
        )
        assertEquals(
            "Running unit tests",
            parseUpdateFocusFromToolCall("default_api:update_focus", """{"arguments":"{\"focus\":\"Running unit tests\"}"}""")
        )
        assertEquals(
            "Syncing floating overlay",
            parseUpdateFocusFromToolCall("Update Focus: Syncing floating overlay", "{}")
        )
        assertEquals(
            "Checking plan mode",
            parseUpdateFocusFromToolCall("update_focus(Checking plan mode)", "")
        )
        assertEquals(
            "Analyzing logs",
            parseUpdateFocusFromToolCall("Working", """{"tool":"update_focus","focus":"Analyzing logs"}""")
        )
        assertTrue(isUpdateFocusToolCall("Working", "{}", rawName = "update_focus"))
        assertTrue(isUpdateStepsToolCall("Updating steps", """{"steps":[{"title":"A","status":"done"}]}""", rawName = "update_steps"))
        assertTrue(isUpdateStepsToolCall("Step update", """{"tool":"update_steps","steps":[{"title":"A","status":"done"}]}"""))
        assertEquals(
            listOf(PlanItem("A", "completed")),
            parseUpdateStepsFromToolCall("Step update", """{"tool":"update_steps","steps":[{"title":"A","status":"done"}]}""")
        )

        assertNull(parseUpdateFocusFromToolCall("update_focus", """{"focus":"   "}"""))
        assertNull(parseUpdateFocusFromToolCall("update_focus", "{}"))
        assertNull(parseUpdateFocusFromToolCall("edit_file", """{"focus":"Should ignore"}"""))
        assertNull(parseUpdateFocusFromToolCall("read_file update_focus.kt", """{"focus":"Should ignore"}"""))
    }

    @Test
    fun isExitPlanModeToolCall_andSummaryParsingWorkAcrossFormats() {
        assertTrue(isExitPlanModeToolCall("exit_plan_mode", "{}"))
        assertTrue(isExitPlanModeToolCall("default_api:exit_plan_mode", ""))
        assertTrue(isExitPlanModeToolCall("ExitPlanMode", "{}"))
        assertTrue(isExitPlanModeToolCall("Exit Plan Mode", "{}"))
        assertTrue(isExitPlanModeToolCall("", """{"tool":"exit_plan_mode"}"""))

        assertFalse(isExitPlanModeToolCall("run_command", """{"command":"echo exit_plan_mode"}"""))
        assertFalse(isExitPlanModeToolCall("read_file /src/exit_plan_mode.kt", ""))

        assertEquals(
            "Refactor AcpClient and sync LiveTaskStateHolder",
            parseExitPlanSummary("""{"planSummary":"Refactor AcpClient and sync LiveTaskStateHolder"}""")
        )
        assertEquals(
            "Ready to implement 3 files",
            parseExitPlanSummary("""{"arguments":"{\"summary\":\"Ready to implement 3 files\"}"}""")
        )
        assertEquals("Plain plan summary", parseExitPlanSummary("  Plain plan summary  "))
        assertEquals("", parseExitPlanSummary("""{"allowedPrompts":[]}"""))
        assertEquals("", parseExitPlanSummary(""))
    }

    @Test
    fun shouldEmitExitPlanApproval_emitsOncePerToolCallIdWithoutResurrectingOnTrailingUpdates() {
        val seen = mutableMapOf<String, String>()
        val emittedWithSummary = mutableMapOf<String, Boolean>()

        // Initial tool_call with summary emits once
        assertTrue(
            shouldEmitExitPlanApproval(
                toolCallId = "tc_exit_1",
                summary = "Refactor protocol",
                isUpdate = false,
                seenToolCalls = seen,
                emittedWithSummary = emittedWithSummary
            )
        )
        seen["tc_exit_1"] = "exit_plan_mode"

        // Trailing tool_call_update (e.g. status=completed) must NOT re-emit and resurrect dismissed banner
        assertFalse(
            shouldEmitExitPlanApproval(
                toolCallId = "tc_exit_1",
                summary = "Refactor protocol",
                isUpdate = true,
                seenToolCalls = seen,
                emittedWithSummary = emittedWithSummary
            )
        )
        assertFalse(
            shouldEmitExitPlanApproval(
                toolCallId = "tc_exit_1",
                summary = "",
                isUpdate = true,
                seenToolCalls = seen,
                emittedWithSummary = emittedWithSummary
            )
        )

        // Streaming tool_call starts with empty summary, then first update populates summary -> emits summary once, then stops
        assertTrue(
            shouldEmitExitPlanApproval(
                toolCallId = "tc_exit_2",
                summary = "",
                isUpdate = false,
                seenToolCalls = seen,
                emittedWithSummary = emittedWithSummary
            )
        )
        seen["tc_exit_2"] = "exit_plan_mode"
        assertTrue(
            shouldEmitExitPlanApproval(
                toolCallId = "tc_exit_2",
                summary = "Populated summary",
                isUpdate = true,
                seenToolCalls = seen,
                emittedWithSummary = emittedWithSummary
            )
        )
        assertFalse(
            shouldEmitExitPlanApproval(
                toolCallId = "tc_exit_2",
                summary = "Populated summary",
                isUpdate = true,
                seenToolCalls = seen,
                emittedWithSummary = emittedWithSummary
            )
        )
    }

    @Test
    fun slashCommands_mergeDeduplicateAndLocalizeInChineseAndEnglish() {
        val requiredCore = listOf(
            "plan", "grill-me", "goal", "boost", "schedule", "teamwork", "swarm",
            "learn", "browser", "compact", "clear", "diff", "usage", "context",
            "credits", "model"
        )
        val serverPartial = listOf(
            SlashCommand("/Plan", "Server English description"),
            SlashCommand("GOAL", "Server goal"),
            SlashCommand("rewind", "Should be filtered"),
            SlashCommand("my-custom-skill", "Custom deploy helper")
        )

        val mergedZh = AppI18n.mergeAndLocalizeSlashCommands(serverPartial, isEn = false)
        val mergedEn = AppI18n.mergeAndLocalizeSlashCommands(serverPartial, isEn = true)

        assertFalse(mergedZh.any { it.name.equals("rewind", ignoreCase = true) })
        assertEquals(mergedZh.size, mergedZh.map { it.name.lowercase() }.toSet().size)
        assertEquals(mergedEn.size, mergedEn.map { it.name.lowercase() }.toSet().size)

        val zhByName = mergedZh.associateBy { it.name.lowercase() }
        val enByName = mergedEn.associateBy { it.name.lowercase() }

        for (cmdName in requiredCore) {
            val zh = zhByName[cmdName]
            val en = enByName[cmdName]
            assertNotNull("Missing ZH command: $cmdName", zh)
            assertNotNull("Missing EN command: $cmdName", en)
            assertTrue("Blank ZH description for $cmdName", zh!!.description.isNotBlank())
            assertTrue("Blank EN description for $cmdName", en!!.description.isNotBlank())
            assertFalse("ZH/EN descriptions should differ for $cmdName", zh.description == en.description)
        }

        // Custom server skill keeps its own description untouched
        assertEquals("Custom deploy helper", zhByName["my-custom-skill"]?.description)
        assertEquals("Custom deploy helper", enByName["my-custom-skill"]?.description)
        // Leading slash stripped from server command name
        assertEquals("Plan", zhByName["plan"]?.name)
    }

    @Test
    fun upsertPlanBlockInBlocks_updatesInPlaceWithoutDuplicating() {
        val initialBlocks = listOf<AssistantBlock>(
            AssistantBlock.ThoughtBlock("Analyzing architecture"),
            AssistantBlock.ToolCallBlock(
                toolCallId = "tc1",
                title = "read_file",
                kind = "read",
                status = "completed"
            )
        )

        val afterFirst = upsertPlanBlockInBlocks(
            initialBlocks,
            listOf(
                PlanItem("Step 1", "running"),
                PlanItem("Step 2", "pending")
            )
        )
        assertEquals(3, afterFirst.size)
        val firstPlan = afterFirst[2] as AssistantBlock.PlanBlock
        assertEquals("in_progress", firstPlan.items[0].status)
        assertEquals("pending", firstPlan.items[1].status)

        val withTrailingText = afterFirst + AssistantBlock.TextBlock("Working on step 1")
        val afterSecond = upsertPlanBlockInBlocks(
            withTrailingText,
            listOf(
                PlanItem("Step 1", "done"),
                PlanItem("Step 2", "active"),
                PlanItem("Step 3", "skipped")
            )
        )
        assertEquals(4, afterSecond.size)
        assertEquals(1, afterSecond.count { it is AssistantBlock.PlanBlock })
        val updatedPlan = afterSecond[2] as AssistantBlock.PlanBlock
        assertEquals(3, updatedPlan.items.size)
        assertEquals("completed", updatedPlan.items[0].status)
        assertEquals("in_progress", updatedPlan.items[1].status)
        assertEquals("skipped", updatedPlan.items[2].status)
        assertTrue(afterSecond[3] is AssistantBlock.TextBlock)
    }

    @Test
    fun liveTaskStateHolder_syncsAndResetsTaskModeFieldsCleanly() {
        LiveTaskStateHolder.clear()
        val cmds = AppI18n.localizeSlashCommands(AppI18n.DEFAULT_SLASH_COMMANDS, isEn = true)
        val steps = listOf(PlanItem("Outline changes", "done"), PlanItem("Write tests", "in_progress"))
        val approval = PlanApprovalState(sessionId = "s1", summary = "Ready to execute")
        val elicitation = ElicitationRequest(rpcId = 99L, sessionId = "s1", message = "Pick target", fields = emptyList())

        LiveTaskStateHolder.updateTaskModeState(
            focusText = "Drafting plan",
            planItems = steps,
            currentModeId = "plan",
            pendingElicitation = elicitation,
            pendingPlanApproval = approval,
            slashCommands = cmds
        )
        val synced = LiveTaskStateHolder.state.value
        assertEquals("Drafting plan", synced.focusText)
        assertEquals(steps, synced.planItems)
        assertEquals("plan", synced.currentModeId)
        assertEquals(elicitation, synced.pendingElicitation)
        assertEquals(approval, synced.pendingPlanApproval)
        assertEquals(cmds, synced.slashCommands)

        LiveTaskStateHolder.finishTurn("Done")
        val finished = LiveTaskStateHolder.state.value
        assertEquals("", finished.focusText)
        assertEquals(steps, finished.planItems)
        assertEquals("plan", finished.currentModeId)
        assertEquals(approval, finished.pendingPlanApproval)

        LiveTaskStateHolder.startTurn("Next turn")
        val nextTurn = LiveTaskStateHolder.state.value
        assertEquals("", nextTurn.focusText)
        assertTrue(nextTurn.planItems.isEmpty())
        assertNull(nextTurn.pendingPlanApproval)
        assertEquals("plan", nextTurn.currentModeId)
        assertEquals(cmds, nextTurn.slashCommands)

        LiveTaskStateHolder.clear()
    }
}
