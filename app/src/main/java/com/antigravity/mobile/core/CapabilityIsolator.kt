package com.antigravity.mobile.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Single source of truth for Standard vs Root runtime capability boundaries.
 * - Never moves or deletes user skills or custom AGENTS.md blocks.
 * - Classifies installed skills and custom AGENTS.md blocks via explicit
 *   `requires_root: true/false` override or precise Root-execution signatures.
 * - Generates a fresh runtime capability manifest written into AGENTS.md on
 *   every startup so the agent always knows what works vs what is [ROOT-ONLY].
 */
object CapabilityIsolator {

    const val MANIFEST_MARKER = "<!-- agy-capability-manifest-v1 -->"

    private val OVERRIDE_FALSE_REGEX = Regex("""(?im)^\s*(?:<!--\s*)?requires_root\s*:\s*false\b""")
    private val OVERRIDE_TRUE_REGEX = Regex("""(?im)^\s*(?:<!--\s*)?requires_root\s*:\s*true\b""")

    private val ROOT_SIGNATURE_REGEX = Regex(
        """(?im)(?:\bsu\s+-(?:c|M)\b|/system/bin/su\b|/data/adb/|\bchroot\b|\b(?:magisk|kernelsu|ksud|apatch)\b|\bsvc\s+(?:wifi|bluetooth|data)\b|\bsettings\s+put\s+(?:global|secure|system)\b|\bsetprop\b|\bip6?tables\b|\bmount\s+-o\s+remount\b|\brm\s+-rf\s+/data/|\s--vd\b|\bshot\s+--app\b|需要\s*root\s*权限|\broot\s*only\b)"""
    )

    private val CUSTOM_BLOCK_REGEX = Regex(
        """<!--\s*([A-Z0-9_]+)_BEGIN\s*-->([\s\S]*?)<!--\s*\1_END\s*-->"""
    )

    data class ScanResult(
        val rootOnlySkills: List<String> = emptyList(),
        val availableSkills: List<String> = emptyList(),
        val rootOnlyBlocks: List<String> = emptyList()
    )

    fun isRootOnlyText(raw: String): Boolean {
        if (raw.isBlank()) return false
        if (OVERRIDE_FALSE_REGEX.containsMatchIn(raw)) return false
        if (OVERRIDE_TRUE_REGEX.containsMatchIn(raw)) return true
        return ROOT_SIGNATURE_REGEX.containsMatchIn(raw)
    }

    private fun readSkillText(skillDir: File): String {
        val primary = File(skillDir, "SKILL.md")
        if (primary.isFile) {
            return runCatching { primary.readText(Charsets.UTF_8) }.getOrDefault("")
        }
        return skillDir.listFiles { f -> f.isFile && f.extension.equals("md", ignoreCase = true) }
            ?.take(3)
            ?.joinToString("\n") { runCatching { it.readText(Charsets.UTF_8) }.getOrDefault("") }
            .orEmpty()
    }

    fun scanHomeAssets(homeDir: File): ScanResult {
        val geminiDir = File(homeDir, ".gemini")
        val skillsDir = File(geminiDir, "config/skills")
        val rootOnlySkills = mutableListOf<String>()
        val availableSkills = mutableListOf<String>()

        if (skillsDir.isDirectory) {
            skillsDir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                ?.forEach { dir ->
                    if (isRootOnlyText(readSkillText(dir))) {
                        rootOnlySkills += dir.name
                    } else {
                        availableSkills += dir.name
                    }
                }
        }

        val rootOnlyBlocks = mutableListOf<String>()
        val agentsFile = File(geminiDir, "AGENTS.md")
        if (agentsFile.isFile) {
            val content = runCatching { agentsFile.readText(Charsets.UTF_8) }.getOrDefault("")
            CUSTOM_BLOCK_REGEX.findAll(content).forEach { match ->
                val blockId = match.groupValues[1]
                val fullBlock = match.value
                val refsRootSkill = rootOnlySkills.any { s -> fullBlock.contains(s, ignoreCase = true) }
                if (isRootOnlyText(fullBlock) || refsRootSkill) {
                    rootOnlyBlocks += blockId
                }
            }
        }

        return ScanResult(
            rootOnlySkills = rootOnlySkills,
            availableSkills = availableSkills,
            rootOnlyBlocks = rootOnlyBlocks.distinct()
        )
    }

    fun buildManifestSection(mode: ExecutionMode, scan: ScanResult): String {
        val isRoot = mode == ExecutionMode.ROOT
        return buildString {
            appendLine(MANIFEST_MARKER)
            appendLine("## Runtime Capability Manifest (Auto-Generated on Startup)")
            if (isRoot) {
                appendLine("- **Active Session Privilege**: `ROOT (uid=0)` — full device & rootfs access.")
                appendLine("- **Built-in Tools**: all `phone-ctl` commands (`--vd`, `--app`, `sys` full hardware/settings/status/alarm/clipboard control, `tree`, `click`, `shot`, `type`, `key`, `batch`, `island`, `self`), MCP `phone_shot` (`appOnly` supported), `phone_tree`, `phone_act`, `phone_sys` (full direct control; `airplane on`/`wifi off`/`mobile_data off`/`lock` require user confirmation + `confirm=true`), `phone_island`, `app_self` (including `root_env`).")
                if (scan.rootOnlySkills.isNotEmpty()) {
                    appendLine("- **Root Skills Available**: ${scan.rootOnlySkills.joinToString(", ") { "`$it`" }}.")
                }
                if (scan.rootOnlyBlocks.isNotEmpty()) {
                    appendLine("- **Root Rule Blocks Active**: ${scan.rootOnlyBlocks.joinToString(", ") { "`$it`" }}.")
                }
            } else {
                appendLine("- **Active Session Privilege**: `Standard / Non-Root (app UID)` — do **NOT** attempt `su`, `/data/adb/`, `chroot`, `magisk`, `kernelsu`, `svc wifi/bt`, `settings put`, `setprop`, `--vd`, or `--app`. Never probe Root commands expecting them to fail first.")
                appendLine("- **Available Built-in Tools**: `phone-ctl` (`status`, `apps`, `open`, `url`, `tree`, `click`, `scroll-node`, `shot`, `tap`, `tap-norm`, `swipe`, `scroll`, `type`, `key`, `sys`, `batch`, `island`, `self`), MCP `phone_shot`, `phone_tree`, `phone_act`, `phone_sys` (direct: `status`/`flashlight`/`volume`/`ringer`/`dnd`/`brightness`/`auto_rotate`/`screen_timeout`/`alarm`/`timer`/`calendar`/`clipboard`/`open_settings`/`lock`; settings-panel fallback for locked toggles; `airplane on`/`wifi off`/`mobile_data off`/`lock` require user confirmation + `confirm=true`), `phone_island`, `app_self` (no `root_env`).")
                if (scan.rootOnlySkills.isNotEmpty()) {
                    appendLine("- **[ROOT-ONLY · UNAVAILABLE, DO NOT CALL] Skills**: ${scan.rootOnlySkills.joinToString(", ") { "`$it`" }}.")
                }
                if (scan.rootOnlyBlocks.isNotEmpty()) {
                    appendLine("- **[ROOT-ONLY · UNAVAILABLE, DO NOT CALL] Rule Blocks**: ${scan.rootOnlyBlocks.joinToString(", ") { "`$it`" }} (ignore these blocks while in Standard mode).")
                }
                if (scan.availableSkills.isNotEmpty()) {
                    appendLine("- **Available Skills**: ${scan.availableSkills.joinToString(", ") { "`$it`" }}.")
                }
            }
            append("<!-- agy-capability-manifest-end -->")
        }
    }

    fun upsertManifestInAgentsMd(agentsFile: File, mode: ExecutionMode, homeDir: File) {
        runCatching {
            val scan = scanHomeAssets(homeDir)
            val section = buildManifestSection(mode, scan)
            val cur = if (agentsFile.isFile) agentsFile.readText(Charsets.UTF_8) else ""
            val stripped = stripManifestSection(cur).trimEnd()
            val next = if (stripped.isEmpty()) section + "\n" else stripped + "\n\n" + section + "\n"
            if (next != cur) {
                agentsFile.parentFile?.mkdirs()
                agentsFile.writeText(next, Charsets.UTF_8)
            }
        }
    }

    fun stripManifestSection(content: String): String {
        val pattern = Regex("""(?s)\n*<!--\s*agy-capability-manifest-v\d+\s*-->[\s\S]*?<!--\s*agy-capability-manifest-end\s*-->\n*""")
        return pattern.replace(content, "\n\n").trim()
    }

    fun buildCapabilitiesJson(
        context: Context,
        mode: ExecutionMode,
        appRootAvailable: Boolean? = null
    ): JSONObject {
        val isRoot = mode == ExecutionMode.ROOT
        val scan = if (isRoot) {
            ScanResult()
        } else {
            scanHomeAssets(File(context.filesDir, "home"))
        }
        return JSONObject().apply {
            put("sessionIsRoot", isRoot)
            put("effectiveUidType", if (isRoot) "root_uid_0" else "app_user")
            if (appRootAvailable != null) {
                put("appRootAvailable", appRootAvailable)
            }
            put("phoneCtl", JSONObject().apply {
                put("tree", true)
                put("click", true)
                put("scrollNode", true)
                put("shotMain", true)
                put("tapSwipe", true)
                put("type", true)
                put("keys", true)
                put("volume", true)
                put("island", true)
                put("virtualDisplay", isRoot)
                put("taskSnapshotShot", isRoot)
                put("brightness", isRoot)
                put("wifi", isRoot)
                put("bluetooth", isRoot)
            })
            put("phoneSys", JSONObject().apply {
                put("status", true)
                put("flashlight", true)
                put("volume", true)
                put("ringer", true)
                put("dnd", isRoot || (context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager)?.isNotificationPolicyAccessGranted == true)
                put("brightness", isRoot || android.provider.Settings.System.canWrite(context))
                put("alarmTimerCalendar", true)
                put("clipboard", true)
                put("directHardwareToggles", isRoot)
                put("confirmRequiredForDisruptive", true)
            })
            put("filesystem", JSONObject().apply {
                put("workspaceAndSdcard", true)
                put("appPrivateDir", true)
                put("rootFs", isRoot)
                put("alpineChroot", isRoot)
            })
            put("selfControl", JSONObject().apply {
                put("settings", true)
                put("doctor", true)
                put("storage", true)
                put("cleanCache", true)
                put("cleanRootEnv", isRoot)
                put("sessions", true)
                put("accounts", true)
            })
            if (!isRoot) {
                put("rootOnlySkillsBlocked", JSONArray(scan.rootOnlySkills))
                put("rootOnlyAgentBlocksBlocked", JSONArray(scan.rootOnlyBlocks))
            }
        }
    }
}
