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

    private fun buildPhoneMcpCheatSheet(isRoot: Boolean): String {
        val shotExtra = if (isRoot) ",appOnly?:bool,fullScreen?:bool" else ""
        val vdBgExtra = if (isRoot) ",background?:bool" else ""
        val vdActExtra = if (isRoot) ",background?:bool,mute?:bool" else ""
        val vdAutoExtra = if (isRoot) ",background?:bool,mute?:bool,keep_vd_on_done?:bool" else ""
        return buildString {
            appendLine("## Phone MCP Fast-Call Cheat Sheet (ServerName=\"phone\")")
            appendLine("- **MANDATORY ROUTING (Supersedes older workflow notes above)**:")
            appendLine("  - Multi-step GUI tasks (2+ actions: open app + search/sort/read/navigate/fill) -> **MUST call `phone_auto` in ONE call first** instead of looping `phone_act`/`phone_island`/`phone_shot`.")
            appendLine("  - **No Main-Model Rework**: When `phone_auto` returns `STATUS: DONE` or `STATUS: NEED_CONFIRM`, trust its report and reply directly to the user — do **NOT** call follow-up `phone_tree`/`phone_shot`/`phone_act` unless `phone_auto` returned `PARTIAL`/`BLOCKED` or the user explicitly asked for visual details missing from its summary.")
            if (isRoot) {
                appendLine("  - **Background Virtual Display**: When the user asks to run in background / quietly / without disturbing the main screen, pass `background:true` to `phone_auto` (muted by default; auto-closes and restores sound on `DONE` for pure info lookups, pass `keep_vd_on_done:true` when leaving a page/seller/item in background for the user to inspect afterwards; kept alive on `NEED_CONFIRM` for `phone_vd(action=\"to_front\")`). `phone_auto(background=true)` / `open <app>` / `phone_vd(action=\"to_bg\")` automatically moves an existing live app task from the main screen (foreground or background) into VD preserving its exact page without resetting.")
            }
            appendLine("  - **Explicit Sticker/Safety Goal**: When the user asks for 表情包/贴纸/sticker/meme in comments/chat, tell `phone_auto` to open the custom/image sticker tab (`自定义表情`/`图片表情`) rather than classic yellow emojis, and stop at that panel before sending (`NEED_CONFIRM`).")
            appendLine("  - Single-step controls -> `phone_sys` or 1 `phone_tree`/`phone_act` directly.")
            appendLine("  - When calling `phone_act`, use `shortcut <name> <arg>` (e.g. `taobao_search`, `jd_search`, `pdd_search`, `bilibili_search`) and `wait-idle` / `wait-text <q>`; **NEVER** hardcode `wait 2000`/`wait 2500`.")
            appendLine("- Call `call_mcp_tool(ServerName=\"phone\", ToolName=..., Arguments=...)` directly — do **NOT** waste Turn 1 calling `read_file` on `mcp/phone/*.json`.")
            appendLine("- `phone_auto` (**PREFERRED for multi-step UI tasks**): `{goal:string, max_steps?:1..12, mode?:\"auto\"|\"tree\"|\"vision\"$vdAutoExtra}` — runs fast isolated low-effort executor with inline images (zero `media_0.jpg` double round-trip!). Stops at payment/send/delete/CAPTCHA returning `NEED_CONFIRM`/`BLOCKED`.")
            appendLine("- `phone_tree`: `{all?:bool$vdBgExtra}` (~37ms; includes `chk/radio/sw/et/tab`, `checked/sel/dis/foc`, `state=\"...\"`, `hint:...`).")
            appendLine("- `phone_act`: `{steps:string[], return_mode?:\"tree\"|\"shot\"|\"none\", wait_ms?:int, maxW?:int$shotExtra$vdActExtra}` — steps: `click <id>`, `click-text <q>`, `click-text-exact <q>`, `wait-text <q> [ms]`, `wait-idle [ms]`, `tap <x> <y>`, `tap-norm <0..1000> <0..1000>`, `swipe <x1> <y1> <x2> <y2> [ms]`, `scroll <up|down|left|right>`, `scroll-node <up|down> [id]`, `type <text>`, `key <back|home|enter|recents|del|wakeup>`, `open <app>`, `url <uri>`, `shortcut <name> [arg]` (`shortcut list` lists installed shortcuts), `wait <ms>`.")
            appendLine("- `phone_shot`: `{maxW?:int$shotExtra$vdBgExtra}` — JPEG only when `phone_tree` lacks needed visuals.")
            if (isRoot) {
                appendLine("- `phone_vd`: `{action:\"status\"|\"start\"|\"stop\"|\"to_front\"|\"to_bg\", target?:string, mute?:bool, stop_after?:bool}` — control background virtual display & bidirectional app handover.")
            }
            appendLine("- `phone_sys`: `{action, value?, sub?, stream?, percent?, auto?, confirm?, hour?, minute?, seconds?, label?, title?, start_ms?, duration_min?, text?, page?}` (`airplane on`/`wifi off`/`mobile_data off`/`lock` require user confirmation + `confirm:true`).")
            appendLine("- `phone_island`: `{status, detail, progress?:int}`.")
            append("- `app_self`: `{action, sub?, key?, value?, id?, title?, pinned?, cats?, confirm?, dry_run?, sort?, limit?, tab?, tail?, msg?}`.")
        }
    }

    fun buildManifestSection(mode: ExecutionMode, scan: ScanResult): String {
        val isRoot = mode == ExecutionMode.ROOT
        return buildString {
            appendLine(MANIFEST_MARKER)
            appendLine("## Runtime Capability Manifest (Auto-Generated on Startup)")
            if (isRoot) {
                appendLine("- **Active Session Privilege**: `ROOT (uid=0)` — full device & rootfs access.")
                appendLine("- **Built-in Tools**: all `phone-ctl` commands (`--vd`, `--app`, `shortcut`, `sys` full hardware/settings/status/alarm/clipboard control, `tree`, `click`, `shot`, `type`, `key`, `batch`, `island`, `self`), MCP `phone_shot` (`appOnly` supported), `phone_tree`, `phone_act`, `phone_sys` (full direct control; `airplane on`/`wifi off`/`mobile_data off`/`lock` require user confirmation + `confirm=true`), `phone_island`, `app_self` (including `root_env`).")
                if (scan.rootOnlySkills.isNotEmpty()) {
                    appendLine("- **Root Skills Available**: ${scan.rootOnlySkills.joinToString(", ") { "`$it`" }}.")
                }
                if (scan.rootOnlyBlocks.isNotEmpty()) {
                    appendLine("- **Root Rule Blocks Active**: ${scan.rootOnlyBlocks.joinToString(", ") { "`$it`" }}.")
                }
            } else {
                appendLine("- **Active Session Privilege**: `Standard / Non-Root (app UID)` — do **NOT** attempt `su`, `/data/adb/`, `chroot`, `magisk`, `kernelsu`, `svc wifi/bt`, `settings put`, `setprop`, `--vd`, or `--app`. Never probe Root commands expecting them to fail first.")
                appendLine("- **Available Built-in Tools**: `phone-ctl` (`status`, `apps`, `open`, `url`, `shortcut`, `tree`, `click`, `scroll-node`, `shot`, `tap`, `tap-norm`, `swipe`, `scroll`, `type`, `key`, `sys`, `batch`, `island`, `self`), MCP `phone_shot`, `phone_tree`, `phone_act`, `phone_sys` (direct: `status`/`flashlight`/`volume`/`ringer`/`dnd`/`brightness`/`auto_rotate`/`screen_timeout`/`alarm`/`timer`/`calendar`/`clipboard`/`open_settings`/`lock`; settings-panel fallback for locked toggles; `airplane on`/`wifi off`/`mobile_data off`/`lock` require user confirmation + `confirm=true`), `phone_island`, `app_self` (no `root_env`).")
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
            appendLine()
            appendLine(buildPhoneMcpCheatSheet(isRoot))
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
        val standardPattern = Regex("""(?s)\n*<!--\s*agy-capability-manifest-v\d+\s*-->[\s\S]*?<!--\s*agy-capability-manifest-end\s*-->\n*""")
        val orphanPattern = Regex("""(?s)\n*(?:-\s*\*\*Root Skills Available\*\*:[^\n]*\n+)?## Phone MCP Fast-Call Cheat Sheet[\s\S]*?<!--\s*agy-capability-manifest-end\s*-->\n*""")
        val cleaned = orphanPattern.replace(standardPattern.replace(content, "\n\n"), "\n\n")
        return Regex("""\n{3,}""").replace(cleaned, "\n\n").trim()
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
