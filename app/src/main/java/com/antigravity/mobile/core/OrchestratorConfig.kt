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
    private val LABEL_EFFORT_PARSE_REGEX = Regex("^(.*?)\\s*\\((none|low|medium|high|xhigh|extra|max)\\)\\s*$", RegexOption.IGNORE_CASE)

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

    fun familiesForDefaultModel(
        availableModels: List<ModelOption> = emptyList(),
        sessionChoices: List<ConfigChoice> = emptyList()
    ): List<OrchestratorFamily> {
        val mergedModels = LinkedHashMap<String, ModelOption>()
        availableModels.forEach { m ->
            val id = m.id.trim()
            if (id.isNotEmpty()) mergedModels.putIfAbsent(id.lowercase(), m)
        }
        sessionChoices.forEach { ch ->
            val id = ch.value.trim()
            if (id.isNotEmpty()) {
                mergedModels.putIfAbsent(id.lowercase(), ModelOption(id = id, label = ch.name.ifBlank { id }))
            }
        }
        val allLive = mergedModels.values.toList()

        val groupedNonOrch = LinkedHashMap<String, MutableList<Pair<ModelOption, String>>>()
        val orchModels = LinkedHashMap<String, ModelOption>()
        allLive.forEach { m ->
            if (isOrchestratorModel(m.id, m.label)) {
                orchModels.putIfAbsent(m.id.trim().lowercase(), m)
            } else {
                val (mBase, mEff) = splitModelEffort(m.id)
                val key = mBase.lowercase()
                if (key.isNotEmpty()) {
                    groupedNonOrch.getOrPut(key) { mutableListOf() }.add(m to mEff)
                }
            }
        }

        val orderedDefaults = listOf(
            OrchestratorFamily("gemini-4-neon", "Gemini Neon", "Neon", listOf("low", "medium", "high", "xhigh"), "high"),
            OrchestratorFamily("gemini-4-carbon", "Gemini Carbon", "Carbon", listOf("low", "medium", "high"), "high"),
            OrchestratorFamily("gemini-helium", "Gemini Helium", "Helium", listOf("low", "medium", "high", "xhigh"), "high"),
            OrchestratorFamily("gemini-4-hydrogen", "Gemini Hydrogen", "Hydrogen", listOf("low", "medium", "high", "xhigh"), "high"),
            OrchestratorFamily("claude-opus-5-5", "Claude Opus 5.5", "Opus 5.5", listOf("low", "medium", "high"), "high"),
            OrchestratorFamily("claude-sonnet-5-5", "Claude Sonnet 5.5", "Sonnet 5.5", listOf("low", "medium", "high"), "medium")
        )
        val result = LinkedHashMap<String, OrchestratorFamily>()

        orderedDefaults.forEach { baseFam ->
            val liveEntries = groupedNonOrch[baseFam.baseId.lowercase()].orEmpty()
            val matchedEfforts = sortedDistinctEfforts(liveEntries.map { it.second })
            val fam = if (matchedEfforts.isNotEmpty()) {
                val def = if (baseFam.defaultEffort in matchedEfforts) baseFam.defaultEffort else matchedEfforts.last()
                baseFam.copy(efforts = matchedEfforts, defaultEffort = def)
            } else {
                baseFam
            }
            result[fam.baseId.lowercase()] = fam
        }

        groupedNonOrch.entries
            .filter { (key, _) -> key !in result }
            .forEach { (_, entries) ->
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
                    "high" in liveEfforts -> "high"
                    "medium" in liveEfforts -> "medium"
                    else -> liveEfforts.lastOrNull().orEmpty()
                }
                result[baseId.lowercase()] = OrchestratorFamily(
                    baseId = baseId,
                    displayName = displayName,
                    shortName = shortName,
                    efforts = liveEfforts,
                    defaultEffort = defEffort
                )
            }

        orchModels.values.forEach { m ->
            val baseId = m.id.trim()
            val displayName = m.label.trim().ifBlank { baseId }
            result.putIfAbsent(
                baseId.lowercase(),
                OrchestratorFamily(
                    baseId = baseId,
                    displayName = displayName,
                    shortName = displayName,
                    efforts = emptyList(),
                    defaultEffort = ""
                )
            )
        }

        return result.values.toList()
    }

    fun resolveModelSelection(
        rawValue: String,
        families: List<OrchestratorFamily>
    ): Pair<String, String> {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return "" to ""

        val directMatch = families.firstOrNull {
            it.baseId.equals(trimmed, ignoreCase = true) ||
                it.displayName.equals(trimmed, ignoreCase = true)
        }
        if (directMatch != null) {
            return directMatch.baseId to ""
        }

        val labelMatch = LABEL_EFFORT_PARSE_REGEX.matchEntire(trimmed)
        if (labelMatch != null) {
            val labelBase = labelMatch.groupValues[1].trim()
            val rawEff = labelMatch.groupValues[2].lowercase()
            val normEff = if (rawEff == "extra") "xhigh" else rawEff
            val fam = families.firstOrNull {
                it.displayName.equals(labelBase, ignoreCase = true) ||
                    it.baseId.equals(labelBase, ignoreCase = true)
            }
            if (fam != null) {
                return fam.baseId to normEff
            }
        }

        val (base, eff) = splitModelEffort(trimmed)
        val fam = families.firstOrNull {
            it.baseId.equals(base, ignoreCase = true) ||
                it.displayName.equals(base, ignoreCase = true)
        }
        return if (fam != null) {
            fam.baseId to eff
        } else {
            base to eff
        }
    }

    fun formatModelWithEffort(
        rawId: String,
        defaultLabel: String,
        compact: Boolean = false,
        availableModels: List<ModelOption> = emptyList()
    ): String {
        val trimmed = rawId.trim()
        if (trimmed.isEmpty()) return defaultLabel
        val labelMatch = LABEL_EFFORT_PARSE_REGEX.matchEntire(trimmed)
        val (base, eff) = if (labelMatch != null && !isOrchestratorModel(trimmed)) {
            val rawEff = labelMatch.groupValues[2].lowercase()
            labelMatch.groupValues[1].trim() to (if (rawEff == "extra") "xhigh" else rawEff)
        } else {
            splitModelEffort(trimmed)
        }
        val fam = findFamily(base, availableModels)
            ?: familiesForDefaultModel(availableModels).firstOrNull {
                it.baseId.equals(base, ignoreCase = true) ||
                    it.displayName.equals(base, ignoreCase = true)
            }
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
