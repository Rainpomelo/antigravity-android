package com.antigravity.mobile.core

data class OrchestratorFamily(
    val baseId: String,
    val displayName: String,
    val shortName: String,
    val efforts: List<String>,
    val defaultEffort: String
)

object OrchestratorModelCatalog {

    private val EFFORT_ORDER = listOf("none", "low", "medium", "high", "xhigh", "max")
    private val ID_EFFORT_REGEX = Regex("^(.*)-(none|low|medium|high|xhigh|extra|max)$", RegexOption.IGNORE_CASE)
    private val LABEL_EFFORT_SUFFIX_REGEX = Regex("\\s*\\((none|low|medium|high|xhigh|extra|max)\\)\\s*$", RegexOption.IGNORE_CASE)

    val PLANNER_FAMILIES: List<OrchestratorFamily> = listOf(
        OrchestratorFamily(
            baseId = "gemini-4-neon",
            displayName = "Gemini Neon",
            shortName = "Neon",
            efforts = listOf("low", "medium", "high", "xhigh"),
            defaultEffort = "high"
        ),
        OrchestratorFamily(
            baseId = "gemini-4-carbon",
            displayName = "Gemini Carbon",
            shortName = "Carbon",
            efforts = listOf("low", "medium", "high"),
            defaultEffort = "high"
        ),
        OrchestratorFamily(
            baseId = "claude-opus-5-5",
            displayName = "Claude Opus 5.5",
            shortName = "Opus 5.5",
            efforts = listOf("low", "medium", "high"),
            defaultEffort = "high"
        )
    )

    val EXECUTOR_FAMILIES: List<OrchestratorFamily> = listOf(
        OrchestratorFamily(
            baseId = "gemini-helium",
            displayName = "Gemini Helium",
            shortName = "Helium",
            efforts = listOf("low", "medium", "high", "xhigh"),
            defaultEffort = "medium"
        ),
        OrchestratorFamily(
            baseId = "gemini-4-hydrogen",
            displayName = "Gemini Hydrogen",
            shortName = "Hydrogen",
            efforts = listOf("low", "medium", "high", "xhigh"),
            defaultEffort = "medium"
        ),
        OrchestratorFamily(
            baseId = "gemini-4-neon",
            displayName = "Gemini Neon",
            shortName = "Neon",
            efforts = listOf("low", "medium", "high", "xhigh"),
            defaultEffort = "medium"
        ),
        OrchestratorFamily(
            baseId = "claude-sonnet-5-5",
            displayName = "Claude Sonnet 5.5",
            shortName = "Sonnet 5.5",
            efforts = listOf("low", "medium", "high"),
            defaultEffort = "medium"
        )
    )

    private val ALL_KNOWN_BASES: Set<String> = (PLANNER_FAMILIES + EXECUTOR_FAMILIES)
        .map { it.baseId.lowercase() }
        .toSet()

    fun isOrchestratorModel(value: String, name: String = ""): Boolean {
        return value.contains("orchestrator", ignoreCase = true) ||
            name.contains("Orchestrator", ignoreCase = true)
    }

    fun splitModelEffort(rawId: String): Pair<String, String> {
        val trimmed = rawId.trim()
        if (trimmed.isEmpty()) return "" to ""
        val match = ID_EFFORT_REGEX.matchEntire(trimmed) ?: return trimmed to ""
        val base = match.groupValues[1].trim()
        val rawEff = match.groupValues[2].lowercase()
        val normEff = if (rawEff == "extra") "xhigh" else rawEff
        return base to normEff
    }

    fun effortDisplayName(effort: String): String = when (effort.trim().lowercase()) {
        "none" -> "None"
        "low" -> "Low"
        "medium" -> "Medium"
        "high" -> "High"
        "xhigh", "extra" -> "Extra"
        "max" -> "Max"
        else -> effort.trim().replaceFirstChar { it.uppercaseChar() }
    }

    private fun sortedDistinctEfforts(efforts: Iterable<String>): List<String> {
        return efforts
            .map { it.trim().lowercase().let { e -> if (e == "extra") "xhigh" else e } }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedBy { e -> EFFORT_ORDER.indexOf(e).let { if (it >= 0) it else Int.MAX_VALUE } }
    }

    fun familiesForRole(
        isPlanner: Boolean,
        availableModels: List<ModelOption> = emptyList()
    ): List<OrchestratorFamily> {
        val baseList = if (isPlanner) PLANNER_FAMILIES.toMutableList() else EXECUTOR_FAMILIES.toMutableList()
        if (availableModels.isEmpty()) return baseList

        // Group all non-Orchestrator live models by baseId
        val groupedLive = LinkedHashMap<String, MutableList<Pair<ModelOption, String>>>()
        availableModels.forEach { m ->
            if (isOrchestratorModel(m.id, m.label)) return@forEach
            val (mBase, mEff) = splitModelEffort(m.id)
            val key = mBase.lowercase()
            if (key.isEmpty()) return@forEach
            groupedLive.getOrPut(key) { mutableListOf() }.add(m to mEff)
        }

        if (isPlanner && groupedLive.containsKey("gemini-4-argon") &&
            baseList.none { it.baseId.equals("gemini-4-argon", ignoreCase = true) }
        ) {
            baseList.add(
                OrchestratorFamily(
                    baseId = "gemini-4-argon",
                    displayName = "Gemini Argon",
                    shortName = "Argon",
                    efforts = listOf("low", "medium", "high"),
                    defaultEffort = "high"
                )
            )
        }

        val updatedBuiltIns = baseList.map { fam ->
            val liveEntries = groupedLive[fam.baseId.lowercase()].orEmpty()
            val matchedEfforts = sortedDistinctEfforts(liveEntries.map { it.second })
            if (matchedEfforts.isNotEmpty()) {
                val def = if (fam.defaultEffort in matchedEfforts) fam.defaultEffort else matchedEfforts.last()
                fam.copy(efforts = matchedEfforts, defaultEffort = def)
            } else {
                fam
            }
        }

        val preferredDefault = if (isPlanner) "high" else "medium"
        val dynamicFamilies = groupedLive.entries
            .filter { (key, _) -> key !in ALL_KNOWN_BASES && key != "gemini-4-argon" }
            .map { (_, entries) ->
                val sample = entries.first().first
                val baseId = splitModelEffort(sample.id).first
                val displayName = sample.label
                    .replace(LABEL_EFFORT_SUFFIX_REGEX, "")
                    .trim()
                    .ifBlank { baseId }
                val shortName = displayName
                    .removePrefix("Gemini ")
                    .removePrefix("Claude ")
                    .trim()
                    .ifBlank { displayName }
                val liveEfforts = sortedDistinctEfforts(entries.map { it.second })
                val defEffort = when {
                    preferredDefault in liveEfforts -> preferredDefault
                    else -> liveEfforts.lastOrNull().orEmpty()
                }
                OrchestratorFamily(
                    baseId = baseId,
                    displayName = displayName,
                    shortName = shortName,
                    efforts = liveEfforts,
                    defaultEffort = defEffort
                )
            }

        return updatedBuiltIns + dynamicFamilies
    }

    fun findFamily(
        baseId: String,
        availableModels: List<ModelOption> = emptyList()
    ): OrchestratorFamily? {
        val all = familiesForRole(isPlanner = true, availableModels = availableModels) +
            familiesForRole(isPlanner = false, availableModels = availableModels)
        return all.firstOrNull { it.baseId.equals(baseId.trim(), ignoreCase = true) }
    }

    fun resolvePlannerBase(selectedOrchValue: String, configuredPlanner: String): String {
        val cfgBase = splitModelEffort(configuredPlanner).first
        if (cfgBase.isNotEmpty()) return cfgBase
        return if (selectedOrchValue.equals("gemini-pro-orchestrator", ignoreCase = true)) {
            "gemini-4-carbon"
        } else {
            "gemini-4-neon"
        }
    }

    fun resolvePlannerEffort(
        configuredPlanner: String,
        baseId: String,
        availableModels: List<ModelOption> = emptyList()
    ): String {
        val fam = findFamily(baseId, availableModels)
        val efforts = fam?.efforts?.takeIf { it.isNotEmpty() } ?: listOf("low", "medium", "high")
        val fallback = fam?.defaultEffort?.takeIf { it.isNotEmpty() } ?: "high"
        val (cfgBase, cfgEff) = splitModelEffort(configuredPlanner)
        if (cfgBase.equals(baseId, ignoreCase = true) && cfgEff.isNotEmpty()) {
            if (cfgEff in efforts) return cfgEff
            if (cfgEff == "max") {
                if ("xhigh" in efforts) return "xhigh"
                if ("high" in efforts) return "high"
            }
            if (cfgEff == "xhigh" && "high" in efforts) return "high"
            return fallback
        }
        return if (fallback in efforts) fallback else efforts.last()
    }

    fun effortChoicesForBase(
        baseId: String,
        availableModels: List<ModelOption> = emptyList()
    ): List<ConfigChoice> {
        val fam = findFamily(baseId, availableModels)
        val efforts = fam?.efforts?.takeIf { it.isNotEmpty() } ?: listOf("low", "medium", "high")
        return efforts.map { e -> ConfigChoice(value = e, name = effortDisplayName(e)) }
    }

    fun formatModelWithEffort(
        rawId: String,
        defaultLabel: String,
        compact: Boolean = false,
        availableModels: List<ModelOption> = emptyList()
    ): String {
        val trimmed = rawId.trim()
        if (trimmed.isEmpty()) return defaultLabel
        val (base, eff) = splitModelEffort(trimmed)
        val fam = findFamily(base, availableModels)
        val label = if (fam != null) {
            if (compact) fam.shortName else fam.displayName
        } else {
            base
        }
        return if (eff.isNotEmpty()) {
            val effName = effortDisplayName(eff)
            if (compact) "$label $effName" else "$label · $effName"
        } else {
            label
        }
    }
}
