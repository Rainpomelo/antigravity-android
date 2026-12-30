package com.antigravity.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorConfigTest {

    @Test
    fun familiesForDefaultModelGroupsEffortsAndIncludesOrchestrators() {
        val models = listOf(
            ModelOption("gemini-4-neon-low", "Gemini Neon (Low)"),
            ModelOption("gemini-4-neon-high", "Gemini Neon (High)"),
            ModelOption("gemini-4-neon-xhigh", "Gemini Neon (Extra)"),
            ModelOption("gemini-helium-medium", "Gemini Helium (Medium)"),
            ModelOption("gemini-helium-high", "Gemini Helium (High)"),
            ModelOption("gemini-pro-orchestrator-neon", "Orchestrator (Neon)"),
            ModelOption("custom-flash-low", "Custom Flash (Low)"),
            ModelOption("custom-flash-high", "Custom Flash (High)")
        )
        val choices = listOf(
            ConfigChoice("gemini-pro-orchestrator", "Orchestrator (Carbon)")
        )

        val families = OrchestratorModelCatalog.familiesForDefaultModel(models, choices)
        val neon = families.first { it.baseId == "gemini-4-neon" }
        assertEquals(listOf("low", "high", "xhigh"), neon.efforts)
        assertEquals("high", neon.defaultEffort)

        val helium = families.first { it.baseId == "gemini-helium" }
        assertEquals(listOf("medium", "high"), helium.efforts)

        val custom = families.first { it.baseId == "custom-flash" }
        assertEquals("Custom Flash", custom.displayName)
        assertEquals(listOf("low", "high"), custom.efforts)

        val orchNeon = families.first { it.baseId == "gemini-pro-orchestrator-neon" }
        assertTrue(orchNeon.efforts.isEmpty())
        val orchCarbon = families.first { it.baseId == "gemini-pro-orchestrator" }
        assertTrue(orchCarbon.efforts.isEmpty())
    }

    @Test
    fun resolveModelSelectionHandlesIdsLabelsExtraOrchestratorsAndBlank() {
        val families = OrchestratorModelCatalog.familiesForDefaultModel(
            availableModels = listOf(
                ModelOption("gemini-pro-orchestrator-neon", "Orchestrator (Neon)"),
                ModelOption("gemini-4-neon-xhigh", "Gemini Neon (Extra)"),
                ModelOption("gemini-helium-high", "Gemini Helium (High)")
            )
        )

        assertEquals("" to "", OrchestratorModelCatalog.resolveModelSelection("", families))
        assertEquals("gemini-helium" to "high", OrchestratorModelCatalog.resolveModelSelection("gemini-helium-high", families))
        assertEquals("gemini-helium" to "high", OrchestratorModelCatalog.resolveModelSelection("Gemini Helium (High)", families))
        assertEquals("gemini-4-neon" to "xhigh", OrchestratorModelCatalog.resolveModelSelection("Gemini Neon (Extra)", families))
        assertEquals("gemini-4-neon" to "xhigh", OrchestratorModelCatalog.resolveModelSelection("Gemini Neon (XHigh)", families))
        assertEquals(
            "gemini-pro-orchestrator-neon" to "",
            OrchestratorModelCatalog.resolveModelSelection("gemini-pro-orchestrator-neon", families)
        )
        assertEquals(
            "gemini-pro-orchestrator-neon" to "",
            OrchestratorModelCatalog.resolveModelSelection("Orchestrator (Neon)", families)
        )
        assertEquals(
            "Gemini Helium · High",
            OrchestratorModelCatalog.formatModelWithEffort("Gemini Helium (High)", "账号默认")
        )
    }
}
