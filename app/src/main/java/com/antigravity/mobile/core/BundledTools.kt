package com.antigravity.mobile.core

import android.content.Context
import android.system.Os
import java.io.File
import java.nio.file.Files

object BundledTools {

    private val DIRECT_TOOLS = listOf(
        "bash" to "libbash.so",
        "jq" to "libjq.so",
        "rg" to "librg.so",
        "busybox" to "libbusybox.so"
    )

    // Applets missing from stock Android /system/bin; avoids shadowing curl, sh, tar, ps, ip, etc.
    private val BUSYBOX_APPLETS = listOf(
        "awk", "wget", "unzip", "xz", "xzcat", "unxz",
        "bzip2", "bunzip2", "patch", "tree", "less", "strings", "vi"
    )

    private fun ensureSymlink(linkFile: File, targetFile: File) {
        if (!targetFile.exists()) return
        runCatching {
            val path = linkFile.toPath()
            if (Files.isSymbolicLink(path) || !linkFile.exists()) {
                Files.deleteIfExists(path)
                Os.symlink(targetFile.absolutePath, linkFile.absolutePath)
            }
        }
    }

    fun ensureNormalToolsBin(context: Context, homeDir: File): File {
        val binDir = File(homeDir, "bin").apply { mkdirs() }
        val libDir = File(context.applicationInfo.nativeLibraryDir)
        DIRECT_TOOLS.forEach { (cmdName, soName) ->
            ensureSymlink(File(binDir, cmdName), File(libDir, soName))
        }
        val busyboxLib = File(libDir, "libbusybox.so")
        BUSYBOX_APPLETS.forEach { applet ->
            ensureSymlink(File(binDir, applet), busyboxLib)
        }

        val bashPath = File(libDir, "libbash.so").absolutePath
        val phoneCtlScriptFile = File(binDir, "phone-ctl.sh")
        writeIfChanged(phoneCtlScriptFile, buildPhoneCtlScript(bashPath), executable = false)

        val phoneCtlBin = File(binDir, "phone-ctl")
        if (phoneCtlBin.exists() && !Files.isSymbolicLink(phoneCtlBin.toPath())) {
            runCatching { phoneCtlBin.delete() }
        }
        ensureSymlink(phoneCtlBin, File(libDir, "libphonectl.so"))

        val staleXdgOpenScript = File(binDir, "xdg-open.sh")
        if (staleXdgOpenScript.exists()) {
            runCatching { staleXdgOpenScript.delete() }
        }

        val xdgOpenBin = File(binDir, "xdg-open")
        if (xdgOpenBin.exists() && !Files.isSymbolicLink(xdgOpenBin.toPath())) {
            runCatching { xdgOpenBin.delete() }
        }
        ensureSymlink(xdgOpenBin, File(libDir, "libphonectl.so"))

        val staleBashEnv = File(binDir, ".bash_env")
        if (staleBashEnv.exists()) {
            runCatching { staleBashEnv.delete() }
        }

        ensureNormalDefaultAgentsMd(homeDir)
        return binDir
    }

    private fun writeIfChanged(file: File, content: String, executable: Boolean) {
        val existing = runCatching {
            if (file.exists()) file.readText(Charsets.UTF_8) else ""
        }.getOrDefault("")
        if (existing != content) {
            file.writeText(content, Charsets.UTF_8)
        }
        file.setReadable(true, false)
        if (executable) {
            file.setExecutable(true, false)
        }
    }

    private fun ensureNormalDefaultAgentsMd(homeDir: File) {
        runCatching {
            val geminiDir = File(homeDir, ".gemini").apply { mkdirs() }
            val agentsFile = File(geminiDir, "AGENTS.md")
            if (!agentsFile.exists() || agentsFile.readText(Charsets.UTF_8).isBlank()) {
                agentsFile.writeText(NORMAL_DEFAULT_AGENTS_MD, Charsets.UTF_8)
            } else {
                val cur = CapabilityIsolator.stripManifestSection(agentsFile.readText(Charsets.UTF_8))
                if (cur.contains("You ARE running with full Root control")) {
                    val base = NORMAL_DEFAULT_AGENTS_MD.substringBefore(SELF_CONTROL_DOC_MARKER).trimEnd()
                    val customMarkerIdx = cur.indexOf("<!--")
                    val preserved = if (customMarkerIdx >= 0) {
                        val tail = cur.substring(customMarkerIdx)
                        val withoutOldSelf = tail.substringBefore("<!-- agy-self-control").trim()
                        if (withoutOldSelf.isNotEmpty()) "\n\n$withoutOldSelf" else ""
                    } else ""
                    agentsFile.writeText(base + preserved + "\n\n" + SELF_CONTROL_DOC_SECTION, Charsets.UTF_8)
                } else if (!cur.contains(SELF_CONTROL_DOC_MARKER)) {
                    val base = cur.substringBefore("<!-- agy-self-control").trimEnd()
                    agentsFile.writeText(base + "\n\n" + SELF_CONTROL_DOC_SECTION, Charsets.UTF_8)
                }
            }
            CapabilityIsolator.upsertManifestInAgentsMd(agentsFile, ExecutionMode.NORMAL, homeDir)
        }
    }

    fun ensureSelfControlDocStageFile(context: Context): File {
        val stageFile = File(context.filesDir, "agy-self-doc.md")
        writeIfChanged(stageFile, SELF_CONTROL_DOC_SECTION, executable = false)
        return stageFile
    }

    fun ensurePhoneCtlStageFile(context: Context): File {
        val stageFile = File(context.filesDir, "phone-ctl.sh")
        val content = buildPhoneCtlScript("/data/adb/agy-root/bin/bash")
        writeIfChanged(stageFile, content, executable = true)
        return stageFile
    }

    fun ensureXdgOpenStageFile(context: Context): File {
        val stageFile = File(context.filesDir, "xdg-open")
        writeIfChanged(stageFile, buildXdgOpenScript(), executable = true)
        return stageFile
    }

    fun rootToolsInitShellSnippet(context: Context, shellEscape: (String) -> String): String {
        val libDir = context.applicationInfo.nativeLibraryDir
        val phoneCtlStage = ensurePhoneCtlStageFile(context)
        val xdgOpenStage = ensureXdgOpenStageFile(context)
        val pairs = buildList {
            DIRECT_TOOLS.forEach { (cmdName, soName) ->
                add(cmdName to File(libDir, soName).absolutePath)
            }
            val busyboxPath = File(libDir, "libbusybox.so").absolutePath
            BUSYBOX_APPLETS.forEach { applet ->
                add(applet to busyboxPath)
            }
        }
        val linkSnippets = pairs.joinToString("; ") { (cmdName, targetPath) ->
            val dst = shellEscape("/data/adb/agy-root/bin/$cmdName")
            val src = shellEscape(targetPath)
            "if [ -x $src ]; then if [ ! -e $dst ] || [ -L $dst ]; then ln -sf $src $dst; fi; fi"
        }
        val phoneCtlSrc = shellEscape(phoneCtlStage.absolutePath)
        val phoneCtlDst = shellEscape("/data/adb/agy-root/bin/phone-ctl")
        val xdgSrc = shellEscape(xdgOpenStage.absolutePath)
        val xdgDst = shellEscape("/data/adb/agy-root/bin/xdg-open")
        val selfDocStage = ensureSelfControlDocStageFile(context)
        val selfDocSrc = shellEscape(selfDocStage.absolutePath)
        val rootAgentsDst = shellEscape("/data/adb/agy-root/.gemini/AGENTS.md")
        val selfDocMarkerEsc = shellEscape(SELF_CONTROL_DOC_MARKER)
        val stamp = "$libDir:${buildPhoneCtlScript("/data/adb/agy-root/bin/bash").hashCode()}:${buildXdgOpenScript().hashCode()}:${SELF_CONTROL_DOC_SECTION.hashCode()}"
        val stampEsc = shellEscape(stamp)
        val stampFile = shellEscape("/data/adb/agy-root/bin/.tools_stamp")
        val selfDocSnippet = "if [ -f $selfDocSrc ]; then mkdir -p /data/adb/agy-root/.gemini; if [ ! -f $rootAgentsDst ]; then cp -f $selfDocSrc $rootAgentsDst; elif ! grep -qF $selfDocMarkerEsc $rootAgentsDst 2>/dev/null; then sed -i '/<!-- agy-self-control/,\$d' $rootAgentsDst 2>/dev/null || true; printf '\\n\\n' >> $rootAgentsDst && cat $selfDocSrc >> $rootAgentsDst; fi; fi"
        val rootManifestSnippet = "if [ -f $rootAgentsDst ]; then " +
            "AWK_BIN=''; if [ -x /data/adb/agy-root/bin/busybox ]; then AWK_BIN='/data/adb/agy-root/bin/busybox awk'; elif [ -x /data/adb/agy-root/bin/awk ]; then AWK_BIN='/data/adb/agy-root/bin/awk'; elif command -v awk >/dev/null 2>&1; then AWK_BIN='awk'; fi; " +
            "if [ -n \"\$AWK_BIN\" ]; then " +
            "\$AWK_BIN 'BEGIN{skip=0; bl=0; out=0} /<!-- agy-capability-manifest-v/{skip=1; next} /## Phone MCP Fast-Call Cheat Sheet/{skip=1; next} /<!-- agy-capability-manifest-end -->/{skip=0; next} skip{next} /^- \\*\\*Root Skills Available\\*\\*:/{next} /^[[:space:]]*$/{bl++; next} {if(bl>0 && out>0) print \"\"; bl=0; print; out++}' $rootAgentsDst > ${rootAgentsDst}.tmp && mv -f ${rootAgentsDst}.tmp $rootAgentsDst; " +
            "else " +
            "sed -i '/<!-- agy-capability-manifest-v/,/<!-- agy-capability-manifest-end -->/d' $rootAgentsDst 2>/dev/null || true; " +
            "sed -i '/## Phone MCP Fast-Call Cheat Sheet/,/<!-- agy-capability-manifest-end -->/d' $rootAgentsDst 2>/dev/null || true; " +
            "fi; " +
            "R_SKILLS=''; if [ -d /data/adb/agy-root/.gemini/config/skills ]; then " +
            "for sd in /data/adb/agy-root/.gemini/config/skills/*; do [ -f \"\$sd/SKILL.md\" ] || continue; " +
            "if grep -qiE 'requires_root:[[:space:]]*true|su[[:space:]]+-(c|M)|/data/adb/|chroot|magisk|kernelsu|ksud|apatch|svc[[:space:]]+(wifi|bluetooth)|settings[[:space:]]+put|setprop' \"\$sd/SKILL.md\" 2>/dev/null; then " +
            "sn=\"\$(basename \"\$sd\")\"; R_SKILLS=\"\${R_SKILLS:+\$R_SKILLS, }\"'`'\"\$sn\"'`'; fi; done; fi; " +
            "printf '\\n%s\\n## Runtime Capability Manifest (Auto-Generated on Startup)\\n- **Active Session Privilege**: `ROOT (uid=0)` — full device & rootfs access.\\n- **Built-in Tools**: all `phone-ctl` commands (`--vd`, `--app`, `shortcut`, `sys` full hardware/settings/status/alarm/clipboard control, `tree`, `click`, `shot`, `type`, `key`, `batch`, `island`, `self`), MCP `phone_shot` (`appOnly` supported), `phone_tree`, `phone_act`, `phone_sys` (full direct control; `airplane on`/`wifi off`/`mobile_data off`/`lock` require user confirmation + `confirm=true`), `phone_island`, `app_self` (including `root_env`).\\n' '${CapabilityIsolator.MANIFEST_MARKER}' >> $rootAgentsDst; " +
            "if [ -n \"\$R_SKILLS\" ]; then printf -- '- **Root Skills Available**: %s.\\n' \"\$R_SKILLS\" >> $rootAgentsDst; fi; " +
            "printf '\\n## Phone MCP Fast-Call Cheat Sheet (ServerName=\"phone\")\\n- **MANDATORY ROUTING (Supersedes older workflow notes above)**:\\n  - Multi-step GUI tasks (2+ actions: open app + search/sort/read/navigate/fill) -> **MUST call `phone_auto` in ONE call first** instead of looping `phone_act`/`phone_island`/`phone_shot`.\\n  - **No Main-Model Rework**: When `phone_auto` returns `STATUS: DONE` or `STATUS: NEED_CONFIRM`, trust its report and reply directly to the user — do **NOT** call follow-up `phone_tree`/`phone_shot`/`phone_act` unless `phone_auto` returned `PARTIAL`/`BLOCKED` or the user explicitly asked for visual details missing from its summary.\\n  - **Background Virtual Display**: When the user asks to run in background / quietly / without disturbing the main screen, pass `background:true` to `phone_auto` (muted by default; auto-closes and restores sound on `DONE` for pure info lookups, pass `keep_vd_on_done:true` when leaving a page/seller/item in background for the user to inspect afterwards; kept alive on `NEED_CONFIRM` for `phone_vd(action=\"to_front\")`). `phone_auto(background=true)` / `open <app>` / `phone_vd(action=\"to_bg\")` automatically moves an existing live app task from the main screen (foreground or background) into VD preserving its exact page without resetting.\\n  - **Explicit Sticker/Safety Goal**: When the user asks for 表情包/贴纸/sticker/meme in comments/chat, tell `phone_auto` to open the custom/image sticker tab (`自定义表情`/`图片表情`) rather than classic yellow emojis, and stop at that panel before sending (`NEED_CONFIRM`).\\n  - Single-step controls -> `phone_sys` or 1 `phone_tree`/`phone_act` directly.\\n  - When calling `phone_act`, use `shortcut <name> <arg>` and `wait-idle` / `wait-text <q>`; **NEVER** hardcode `wait 2000`/`wait 2500`.\\n- Call `call_mcp_tool(ServerName=\"phone\", ToolName=..., Arguments=...)` directly — do **NOT** waste Turn 1 calling `read_file` on `mcp/phone/*.json`.\\n- `phone_auto` (**PREFERRED for multi-step UI tasks**): `{goal:string, max_steps?:1..12, mode?:\"auto\"|\"tree\"|\"vision\", background?:bool, mute?:bool, keep_vd_on_done?:bool}` — fast isolated low-effort executor with inline images (zero `media_0.jpg` double round-trip!).\\n- `phone_tree`: `{all?:bool, background?:bool}` (~37ms; includes `chk/radio/sw/et/tab`, `checked/sel/dis/foc`, `state=\"...\"`, `hint:...`).\\n- `phone_act`: `{steps:string[], return_mode?:\"tree\"|\"shot\"|\"none\", wait_ms?:int, maxW?:int, appOnly?:bool, fullScreen?:bool, background?:bool, mute?:bool}` — steps: `click <id>`, `click-text <q>`, `click-text-exact <q>`, `wait-text <q> [ms]`, `wait-idle [ms]`, `tap <x> <y>`, `tap-norm <0..1000> <0..1000>`, `swipe <x1> <y1> <x2> <y2> [ms]`, `scroll <up|down|left|right>`, `scroll-node <up|down> [id]`, `type <text>`, `key <back|home|enter|recents|del|wakeup>`, `open <app>`, `url <uri>`, `shortcut <name> [arg]` (`shortcut list`), `wait <ms>`.\\n- `phone_shot`: `{maxW?:int, appOnly?:bool, fullScreen?:bool, background?:bool}` — JPEG only when `phone_tree` lacks needed visuals.\\n- `phone_vd`: `{action:\"status\"|\"start\"|\"stop\"|\"to_front\"|\"to_bg\", target?:string, mute?:bool, stop_after?:bool}` — control background virtual display & bidirectional app handover.\\n- `phone_sys`: `{action, value?, sub?, stream?, percent?, auto?, confirm?, hour?, minute?, seconds?, label?, title?, start_ms?, duration_min?, text?, page?}`.\\n- `phone_island`: `{status, detail, progress?:int}`.\\n- `app_self`: `{action, sub?, key?, value?, id?, title?, pinned?, cats?, confirm?, dry_run?, sort?, limit?, tab?, tail?, msg?}`.\\n%s\\n' '<!-- agy-capability-manifest-end -->' >> $rootAgentsDst; fi"
        return "if [ \"\$(cat $stampFile 2>/dev/null)\" != $stampEsc ] || [ ! -x $phoneCtlDst ] || [ ! -x $xdgDst ]; then $linkSnippets; if [ -f $phoneCtlSrc ]; then cp -f $phoneCtlSrc $phoneCtlDst && chmod 755 $phoneCtlDst; fi; if [ -f $xdgSrc ]; then cp -f $xdgSrc $xdgDst && chmod 755 $xdgDst; fi; $selfDocSnippet; printf '%s' $stampEsc > $stampFile; fi; $rootManifestSnippet"
    }

    private fun buildXdgOpenScript(): String = """
#!/system/bin/sh
URL="${'$'}{1:-}"
[ -z "${'$'}URL" ] && exit 1

SCRIPT_DIR="${'$'}(cd "${'$'}(dirname "${'$'}0")" 2>/dev/null && pwd || echo "")"
EP_FILE="${'$'}{AGY_PHONE_CTL_EP:-/data/data/com.antigravity.mobile/cache/phone_ctl_endpoint.json}"
if [ -n "${'$'}SCRIPT_DIR" ] && [ -x "${'$'}SCRIPT_DIR/jq" ]; then
  JQ="${'$'}SCRIPT_DIR/jq"
elif [ -n "${'$'}{AGY_JQ:-}" ] && [ -x "${'$'}AGY_JQ" ]; then
  JQ="${'$'}AGY_JQ"
elif command -v jq >/dev/null 2>&1; then
  JQ="${'$'}(command -v jq)"
else
  JQ=""
fi

if command -v curl >/dev/null 2>&1; then
  CURL="${'$'}(command -v curl)"
else
  CURL="/system/bin/curl"
fi

if [ -f "${'$'}EP_FILE" ] && [ -n "${'$'}JQ" ]; then
  PORT="${'$'}("${'$'}JQ" -r '.port // empty' "${'$'}EP_FILE" 2>/dev/null || true)"
  TOKEN="${'$'}("${'$'}JQ" -r '.token // empty' "${'$'}EP_FILE" 2>/dev/null || true)"
  if [ -n "${'$'}PORT" ] && [ -n "${'$'}TOKEN" ]; then
    ENC="${'$'}("${'$'}JQ" -rn --arg v "${'$'}URL" '${'$'}v|@uri' 2>/dev/null || true)"
    if [ -n "${'$'}ENC" ]; then
      if [ -x "${'$'}CURL" ]; then
        CODE="${'$'}("${'$'}CURL" -sS --noproxy '127.0.0.1,localhost' -m 3 -o /dev/null -w "%{http_code}" -X POST -H "X-Agy-Token: ${'$'}TOKEN" "http://127.0.0.1:${'$'}PORT/url?uri=${'$'}ENC" 2>/dev/null || echo 000)"
        if [ "${'$'}CODE" = "200" ]; then
          exit 0
        fi
      fi
      if [ -n "${'$'}SCRIPT_DIR" ] && [ -x "${'$'}SCRIPT_DIR/wget" ]; then
        WGET_OUT="${'$'}(HTTP_PROXY="" HTTPS_PROXY="" ALL_PROXY="" http_proxy="" https_proxy="" all_proxy="" "${'$'}SCRIPT_DIR/wget" --header="X-Agy-Token: ${'$'}TOKEN" --post-data="" -qO- "http://127.0.0.1:${'$'}PORT/url?uri=${'$'}ENC" 2>/dev/null || true)"
        case "${'$'}WGET_OUT" in
          *'"ok":true'*) exit 0 ;;
        esac
      elif [ -n "${'$'}{AGY_BUSYBOX:-}" ] && [ -x "${'$'}AGY_BUSYBOX" ]; then
        WGET_OUT="${'$'}(HTTP_PROXY="" HTTPS_PROXY="" ALL_PROXY="" http_proxy="" https_proxy="" all_proxy="" "${'$'}AGY_BUSYBOX" wget --header="X-Agy-Token: ${'$'}TOKEN" --post-data="" -qO- "http://127.0.0.1:${'$'}PORT/url?uri=${'$'}ENC" 2>/dev/null || true)"
        case "${'$'}WGET_OUT" in
          *'"ok":true'*) exit 0 ;;
        esac
      fi
    fi
  fi
fi

printf '%s\n' "${'$'}URL" >&2
if [ "${'$'}(id -u 2>/dev/null || echo 1)" -eq 0 ]; then
  /system/bin/am start -a android.intent.action.VIEW -d "${'$'}URL" >/dev/null 2>&1 || true
fi
exit 0
""".trimStart()

    private fun buildPhoneCtlScript(bashPath: String): String = """
#!$bashPath
set -u

IS_ROOT=0
if [ "${'$'}(id -u 2>/dev/null || echo 1)" -eq 0 ]; then
  IS_ROOT=1
fi

SCRIPT_DIR="${'$'}(cd "${'$'}(dirname "${'$'}{BASH_SOURCE[0]:-${'$'}0}")" 2>/dev/null && pwd || echo "")"
EP_FILE="${'$'}{AGY_PHONE_CTL_EP:-/data/data/com.antigravity.mobile/cache/phone_ctl_endpoint.json}"
if [ -n "${'$'}SCRIPT_DIR" ] && [ -x "${'$'}SCRIPT_DIR/jq" ]; then
  JQ="${'$'}SCRIPT_DIR/jq"
elif [ -n "${'$'}{AGY_JQ:-}" ] && [ -x "${'$'}AGY_JQ" ]; then
  JQ="${'$'}AGY_JQ"
elif command -v jq >/dev/null 2>&1; then
  JQ="${'$'}(command -v jq)"
elif command -v libjq.so >/dev/null 2>&1; then
  JQ="${'$'}(command -v libjq.so)"
elif [ "${'$'}IS_ROOT" -eq 1 ]; then
  JQ="/data/adb/agy-root/bin/jq"
else
  echo "ERROR: jq binary not found" >&2
  exit 1
fi

if command -v curl >/dev/null 2>&1; then
  CURL="${'$'}(command -v curl)"
else
  CURL="/system/bin/curl"
fi

die() {
  echo "ERROR: $*" >&2
  exit 1
}

die_resp() {
  local prefix="${'$'}1"
  local err
  err=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.error // empty' 2>/dev/null || true)
  if [ -n "${'$'}err" ]; then
    die "${'$'}err"
  elif [ -n "${'$'}RESP_BODY" ]; then
    die "${'$'}RESP_BODY"
  else
    die "${'$'}prefix (HTTP ${'$'}RESP_CODE)"
  fi
}

read_ep() {
  if [ ! -f "${'$'}EP_FILE" ]; then
    die "PhoneControlServer not running (missing ${'$'}EP_FILE). Open Antigravity app first."
  fi
  PORT=${'$'}("${'$'}JQ" -r '.port // empty' "${'$'}EP_FILE")
  TOKEN=${'$'}("${'$'}JQ" -r '.token // empty' "${'$'}EP_FILE")
  if [ -z "${'$'}PORT" ] || [ -z "${'$'}TOKEN" ]; then
    die "Invalid endpoint metadata in ${'$'}EP_FILE"
  fi
}

api_get() {
  read_ep
  "${'$'}CURL" -sS --noproxy '127.0.0.1,localhost' -w "\n%{http_code}" -H "X-Agy-Token: ${'$'}TOKEN" "http://127.0.0.1:${'$'}PORT${'$'}1"
}

api_post() {
  read_ep
  local path="${'$'}1"
  local body="${'$'}{2:-}"
  "${'$'}CURL" -sS --noproxy '127.0.0.1,localhost' -w "\n%{http_code}" -X POST -H "X-Agy-Token: ${'$'}TOKEN" -H "Content-Type: text/plain; charset=utf-8" --data-binary "${'$'}body" "http://127.0.0.1:${'$'}PORT${'$'}path"
}

split_resp() {
  local raw="${'$'}1"
  RESP_CODE="${'$'}{raw##*${'$'}'\n'}"
  RESP_BODY="${'$'}{raw%${'$'}'\n'*}"
  if [ "${'$'}RESP_CODE" = "${'$'}raw" ]; then
    RESP_BODY=""
  fi
}

url_enc() {
  "${'$'}JQ" -rn --arg v "${'$'}1" '${'$'}v|@uri'
}

get_vd_id() {
  local resp
  resp=${'$'}(api_get "/health") || return 1
  split_resp "${'$'}resp"
  [ "${'$'}RESP_CODE" = "200" ] || return 1
  local id
  id=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.vdDisplayId // -1')
  echo "${'$'}id"
}

ensure_vd() {
  local cur
  cur=${'$'}(get_vd_id 2>/dev/null || echo "-1")
  if [ -n "${'$'}cur" ] && [ "${'$'}cur" -ge 1 ] 2>/dev/null; then
    echo "${'$'}cur"
    return 0
  fi
  local resp
  resp=${'$'}(api_post "/vd/start?mute=${'$'}VD_MUTE" "") || die "Failed to start virtual display"
  split_resp "${'$'}resp"
  [ "${'$'}RESP_CODE" = "200" ] || die "VD start failed (${'$'}RESP_CODE): ${'$'}RESP_BODY"
  printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.displayId'
}

resolve_main_size() {
  if [ "${'$'}IS_ROOT" -eq 1 ]; then
    local line
    line=${'$'}(/system/bin/wm size 2>/dev/null | tail -n 1 || true)
    if [[ "${'$'}line" =~ ([0-9]+)x([0-9]+) ]]; then
      echo "${'$'}{BASH_REMATCH[1]} ${'$'}{BASH_REMATCH[2]}"
      return 0
    fi
  fi
  local resp sw sh
  resp=${'$'}(api_get "/health" 2>/dev/null || true)
  split_resp "${'$'}resp"
  if [ "${'$'}RESP_CODE" = "200" ]; then
    sw=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.screenWidth // empty' 2>/dev/null || true)
    sh=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.screenHeight // empty' 2>/dev/null || true)
    if [ -n "${'$'}sw" ] && [ -n "${'$'}sh" ]; then
      echo "${'$'}sw ${'$'}sh"
      return 0
    fi
  fi
  echo "1200 2608"
}

OVERLAY_PT_ACTIVE=0
OVERLAY_PT_HIDE=0
overlay_root_prepare() {
  local action_label="${'$'}1"
  local hide_vis="${'$'}2"
  local is_key="${'$'}{3:-0}"
  local bx1="${'$'}{4:-}"
  local by1="${'$'}{5:-}"
  local bx2="${'$'}{6:-}"
  local by2="${'$'}{7:-}"
  OVERLAY_PT_ACTIVE=0
  OVERLAY_PT_HIDE="${'$'}hide_vis"
  local resp vis is_true pol ol ot orr ob rminx rmaxx rminy rmaxy
  resp=${'$'}(api_get "/overlay/state" 2>/dev/null || true)
  split_resp "${'$'}resp"
  [ "${'$'}RESP_CODE" = "200" ] || return 0
  vis=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.visible // false' 2>/dev/null || echo "false")
  [ "${'$'}vis" = "true" ] || return 0
  is_true=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.isTrueOverlay // false' 2>/dev/null || echo "false")
  pol=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.policy // "warn_close"' 2>/dev/null || echo "warn_close")
  if [ "${'$'}pol" = "warn_close" ]; then
    if [ "${'$'}is_key" = "1" ] && [ "${'$'}is_true" = "true" ]; then
      return 0
    fi
    die "OVERLAY_OPEN: 悬浮窗当前已打开，画面与操作会被遮挡，请提示用户先关闭悬浮窗后再执行${'$'}action_label。"
  fi
  if [ "${'$'}pol" = "passthrough" ] && [ "${'$'}is_true" = "true" ] && [ "${'$'}is_key" != "1" ]; then
    # When touch bounds are given and do NOT overlap the overlay card, keep the overlay touchable so user scrolling never leaks through!
    if [ "${'$'}hide_vis" = "0" ] && [ -n "${'$'}bx1" ] && [ -n "${'$'}by1" ]; then
      read -r ol ot orr ob <<< "${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '[.left,.top,.right,.bottom] | map(tostring) | join(" ")' 2>/dev/null || echo "0 0 0 0")"
      if [ "${'$'}orr" -gt "${'$'}ol" ] 2>/dev/null && [ "${'$'}ob" -gt "${'$'}ot" ] 2>/dev/null; then
        [ -z "${'$'}bx2" ] && bx2="${'$'}bx1"
        [ -z "${'$'}by2" ] && by2="${'$'}by1"
        rminx=$(( bx1 < bx2 ? bx1 : bx2 ))
        rmaxx=$(( bx1 > bx2 ? bx1 : bx2 ))
        rminy=$(( by1 < by2 ? by1 : by2 ))
        rmaxy=$(( by1 > by2 ? by1 : by2 ))
        if [ "${'$'}rmaxx" -lt $(( ol - 36 )) ] || [ "${'$'}rminx" -gt $(( orr + 36 )) ] || [ "${'$'}rmaxy" -lt $(( ot - 36 )) ] || [ "${'$'}rminy" -gt $(( ob + 36 )) ]; then
          return 0
        fi
      fi
    fi
    api_post "/overlay/passthrough?enable=1&hide=${'$'}hide_vis" "" >/dev/null 2>&1 || true
    OVERLAY_PT_ACTIVE=1
  fi
}

overlay_root_finish() {
  if [ "${'$'}OVERLAY_PT_ACTIVE" -eq 1 ]; then
    api_post "/overlay/passthrough?enable=0&hide=0" "" >/dev/null 2>&1 || true
    OVERLAY_PT_ACTIVE=0
  fi
}

USE_VD=0
VD_MUTE=1
VD_STOP=0
USE_APP=0
USE_FULL=0
USE_ALL=0
WITH_TREE=0
WITH_SHOT=0
BATCH_WAIT_MS=-1
NODE_ID=""
ARGS=()
SKIP_NEXT=0
raw_args=("${'$'}@")
idx=0
while [ "${'$'}idx" -lt "${'$'}{#raw_args[@]}" ]; do
  a="${'$'}{raw_args[${'$'}idx]}"
  case "${'$'}a" in
    --vd)        USE_VD=1 ;;
    --audio)     VD_MUTE=0 ;;
    --stop)      VD_STOP=1 ;;
    --app)       USE_APP=1 ;;
    --full)      USE_FULL=1 ;;
    --all)       USE_ALL=1 ;;
    --with-tree) WITH_TREE=1 ;;
    --with-shot) WITH_SHOT=1 ;;
    --wait=*)    BATCH_WAIT_MS="${'$'}{a#--wait=}" ;;
    --wait)
      idx=$((idx + 1))
      BATCH_WAIT_MS="${'$'}{raw_args[${'$'}idx]:-0}"
      ;;
    --id=*)      NODE_ID="${'$'}{a#--id=}" ;;
    --id)
      idx=$((idx + 1))
      NODE_ID="${'$'}{raw_args[${'$'}idx]:-}"
      ;;
    *) ARGS+=("${'$'}a") ;;
  esac
  idx=$((idx + 1))
done

sleep_ms() {
  local ms="${'$'}{1:-0}"
  [ "${'$'}ms" -gt 0 ] 2>/dev/null || return 0
  local sec
  sec=${'$'}(awk -v m="${'$'}ms" 'BEGIN{printf "%.3f", m/1000}' 2>/dev/null || echo "0.15")
  sleep "${'$'}sec"
}

try_root_app_layer_shot() {
  local out_path="${'$'}1"
  local max_w="${'$'}{2:-600}"
  local resp vis is_true apk_path info e_out meta
  [ "${'$'}IS_ROOT" -eq 1 ] || return 1
  resp=${'$'}(api_get "/overlay/state" 2>/dev/null || true)
  split_resp "${'$'}resp"
  [ "${'$'}RESP_CODE" = "200" ] || return 1
  vis=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.visible // false' 2>/dev/null || echo "false")
  is_true=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.isTrueOverlay // false' 2>/dev/null || echo "false")
  [ "${'$'}vis" = "true" ] && [ "${'$'}is_true" = "true" ] || return 1
  # Fast path: reuse persistent warm TaskLayerCapture daemon via PhoneControlServer
  e_out=${'$'}(url_enc "${'$'}out_path")
  resp=${'$'}(api_post "/app-shot?maxW=${'$'}max_w&out=${'$'}e_out" "" 2>/dev/null || true)
  split_resp "${'$'}resp"
  if [ "${'$'}RESP_CODE" = "200" ] && [ -s "${'$'}out_path" ]; then
    meta=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.meta // "OK"' 2>/dev/null || echo "OK")
    chmod 644 "${'$'}out_path" 2>/dev/null || true
    echo "${'$'}meta (auto zero-flicker app layer; pass --full for system dialogs/IME)"
    return 0
  fi
  apk_path=${'$'}(/system/bin/pm path com.antigravity.mobile 2>/dev/null | head -n 1 | cut -d: -f2 | tr -d '\r')
  [ -n "${'$'}apk_path" ] && [ -f "${'$'}apk_path" ] || return 1
  info=${'$'}(CLASSPATH="${'$'}apk_path" /system/bin/app_process /system/bin com.antigravity.mobile.core.TaskLayerCapture 0 "${'$'}out_path" "${'$'}max_w" 2>/dev/null) || return 1
  [ -s "${'$'}out_path" ] || return 1
  chmod 644 "${'$'}out_path" 2>/dev/null || true
  echo "${'$'}info (auto zero-flicker app layer; pass --full for system dialogs/IME)"
  return 0
}

capture_root_main_shot() {
  local out_path="${'$'}1"
  local max_w="${'$'}{2:-600}"
  local raw_file="/data/data/com.antigravity.mobile/cache/raw_shot.raw"
  local raw_png="/data/data/com.antigravity.mobile/cache/raw_shot.png"
  local enc_src resp comp_path imgW imgH origW origH
  local ok=0
  if /system/bin/screencap "${'$'}raw_file" 2>/dev/null && [ -s "${'$'}raw_file" ]; then
    chmod 644 "${'$'}raw_file" 2>/dev/null || true
    enc_src=${'$'}(url_enc "${'$'}raw_file")
    resp=${'$'}(api_post "/compress?src=${'$'}enc_src&maxW=${'$'}max_w&q=74" "" 2>/dev/null || true)
    split_resp "${'$'}resp"
    rm -f "${'$'}raw_file"
    if [ "${'$'}RESP_CODE" = "200" ]; then
      ok=1
    fi
  else
    rm -f "${'$'}raw_file"
  fi
  if [ "${'$'}ok" -ne 1 ]; then
    /system/bin/screencap -p "${'$'}raw_png" || return 1
    chmod 644 "${'$'}raw_png" 2>/dev/null || true
    enc_src=${'$'}(url_enc "${'$'}raw_png")
    resp=${'$'}(api_post "/compress?src=${'$'}enc_src&maxW=${'$'}max_w&q=74" "") || { rm -f "${'$'}raw_png"; return 1; }
    split_resp "${'$'}resp"
    rm -f "${'$'}raw_png"
    [ "${'$'}RESP_CODE" = "200" ] || return 1
  fi
  comp_path=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.path')
  imgW=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.imgW')
  imgH=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.imgH')
  origW=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.origW')
  origH=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.origH')
  if [ "${'$'}comp_path" != "${'$'}out_path" ]; then
    cp -f "${'$'}comp_path" "${'$'}out_path"
  fi
  chmod 644 "${'$'}out_path" 2>/dev/null || true
  echo "OK path=${'$'}out_path display=0 size=${'$'}{origW}x${'$'}{origH} image=${'$'}{imgW}x${'$'}{imgH} (use tap-norm 0..1000 or display pixel coords)"
}

CMD="${'$'}{ARGS[0]:-help}"

if [ "${'$'}USE_VD" -eq 1 ] && [ "${'$'}IS_ROOT" -eq 0 ]; then
  die "后台虚拟屏 (--vd) 仅支持 ROOT 模式，普通模式请去掉 --vd 直接操作主屏"
fi

if [ "${'$'}USE_APP" -eq 1 ] && [ "${'$'}IS_ROOT" -eq 0 ]; then
  die "单图层透视截图 (--app) 仅支持 ROOT 模式；普通模式请用 phone-ctl tree + phone-ctl click <编号> 穿透浮窗和通知"
fi

case "${'$'}CMD" in
  status)
    resp=${'$'}(api_get "/health") || die "Bridge unreachable"
    split_resp "${'$'}resp"
    [ "${'$'}RESP_CODE" = "200" ] || die_resp "Bridge error"
    echo "mode: $([ "${'$'}IS_ROOT" -eq 1 ] && echo "root" || echo "normal")"
    echo "bridge: ${'$'}RESP_BODY"
    read -r MW MH <<< "${'$'}(resolve_main_size)"
    echo "main_display: 0 (${'$'}{MW}x${'$'}{MH})"
    if [ "${'$'}IS_ROOT" -eq 1 ]; then
      focus=${'$'}(/system/bin/dumpsys window displays 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | head -n 2)
      if [ -n "${'$'}focus" ]; then
        echo "${'$'}focus"
      fi
    else
      focus_pkg=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.focusPackage // empty' 2>/dev/null || true)
      if [ -n "${'$'}focus_pkg" ]; then
        echo "focus_package: ${'$'}focus_pkg"
      fi
    fi
    ;;
  apps)
    q="${'$'}{ARGS[1]:-}"
    enc=${'$'}(url_enc "${'$'}q")
    resp=${'$'}(api_get "/apps?q=${'$'}enc") || die "Failed to query apps"
    split_resp "${'$'}resp"
    [ "${'$'}RESP_CODE" = "200" ] || die "Error (${'$'}RESP_CODE): ${'$'}RESP_BODY"
    if [ -z "${'$'}RESP_BODY" ]; then
      echo "(no matching apps)"
    else
      printf '%s\n' "${'$'}RESP_BODY" | awk -F'\t' '{printf "%s | %s | %s\n", ${'$'}1, ${'$'}2, ${'$'}3}'
    fi
    ;;
  open)
    target="${'$'}{ARGS[1]:-}"
    [ -n "${'$'}target" ] || die "Usage: phone-ctl open <app_name_or_pkg> [--vd]"
    comp=""
    if [[ "${'$'}target" == *"/"* ]]; then
      comp="${'$'}target"
    elif [[ "${'$'}target" == *.* ]]; then
      enc=${'$'}(url_enc "${'$'}target")
      resp=${'$'}(api_get "/apps?q=${'$'}enc") || true
      split_resp "${'$'}resp"
      comp=${'$'}(printf '%s\n' "${'$'}RESP_BODY" | awk -F'\t' -v p="${'$'}target" '${'$'}2==p {print ${'$'}3; exit}')
      [ -z "${'$'}comp" ] && comp="${'$'}(printf '%s\n' "${'$'}RESP_BODY" | head -n 1 | cut -f3)"
    else
      enc=${'$'}(url_enc "${'$'}target")
      resp=${'$'}(api_get "/apps?q=${'$'}enc") || die "Failed to query apps"
      split_resp "${'$'}resp"
      comp=${'$'}(printf '%s\n' "${'$'}RESP_BODY" | awk -F'\t' -v q="${'$'}target" '${'$'}1==q {print ${'$'}3; exit}')
      [ -z "${'$'}comp" ] && comp=${'$'}(printf '%s\n' "${'$'}RESP_BODY" | head -n 1 | cut -f3)
    fi
    if [ "${'$'}IS_ROOT" -eq 0 ]; then
      e_t=${'$'}(url_enc "${'$'}target")
      e_c=${'$'}(url_enc "${'$'}comp")
      resp=${'$'}(api_post "/open?target=${'$'}e_t&comp=${'$'}e_c" "") || die "open request failed"
      split_resp "${'$'}resp"
      [ "${'$'}RESP_CODE" = "200" ] || die_resp "open failed"
      opened=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.target // empty' 2>/dev/null || true)
      echo "OPENED target=${'$'}{opened:-${'$'}{comp:-${'$'}target}} display=0"
    elif [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(ensure_vd) || exit 1
      if [ "${'$'}VD_MUTE" -eq 1 ]; then
        vd_pkg="${'$'}{comp%%/*}"
        [ -z "${'$'}vd_pkg" ] && [[ "${'$'}target" == *.* ]] && vd_pkg="${'$'}target"
        if [ -n "${'$'}vd_pkg" ]; then
          e_pkg=${'$'}(url_enc "${'$'}vd_pkg")
          api_post "/vd/mute?pkg=${'$'}e_pkg&mute=1" "" >/dev/null 2>&1 || true
        fi
      fi
      if [ -n "${'$'}comp" ]; then
        /system/bin/am start --display "${'$'}DID" -n "${'$'}comp" >/dev/null
      else
        /system/bin/am start --display "${'$'}DID" "${'$'}target" >/dev/null
      fi
      echo "OPENED target=${'$'}{comp:-${'$'}target} display=${'$'}DID (vd, muted=${'$'}VD_MUTE)"
    else
      /system/bin/input keyevent 224 2>/dev/null || true
      if [ -n "${'$'}comp" ]; then
        /system/bin/am start --display 0 -n "${'$'}comp" >/dev/null
      elif [[ "${'$'}target" == *.* ]]; then
        /system/bin/monkey -p "${'$'}target" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || /system/bin/am start -a android.intent.action.MAIN -p "${'$'}target" >/dev/null
      else
        die "App not found: ${'$'}target"
      fi
      echo "OPENED target=${'$'}{comp:-${'$'}target} display=0"
    fi
    ;;
  shortcut)
    sname="${'$'}{ARGS[1]:-list}"
    sarg="${'$'}{ARGS[*]:2}"
    e_n=${'$'}(url_enc "${'$'}sname")
    e_a=${'$'}(url_enc "${'$'}sarg")
    resp=${'$'}(api_post "/shortcut?name=${'$'}e_n&arg=${'$'}e_a" "") || die "shortcut request failed"
    split_resp "${'$'}resp"
    if [ "${'$'}RESP_CODE" = "200" ]; then
      printf '%s\n' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.result // "OK"'
    else
      die_resp "shortcut failed"
    fi
    ;;
  url)
    uri="${'$'}{ARGS[1]:-}"
    [ -n "${'$'}uri" ] || die "Usage: phone-ctl url <uri> [--vd]"
    if [ "${'$'}IS_ROOT" -eq 0 ]; then
      e_u=${'$'}(url_enc "${'$'}uri")
      resp=${'$'}(api_post "/url?uri=${'$'}e_u" "") || die "url request failed"
      split_resp "${'$'}resp"
      [ "${'$'}RESP_CODE" = "200" ] || die_resp "open url failed"
      echo "OPENED url=${'$'}uri display=0"
    elif [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(ensure_vd) || exit 1
      if [ "${'$'}VD_MUTE" -eq 1 ]; then
        resolved_pkg=${'$'}(/system/bin/cmd package resolve-activity --brief -a android.intent.action.VIEW -d "${'$'}uri" 2>/dev/null | tail -n 1 | cut -d/ -f1 | tr -d '\r')
        if [ -n "${'$'}resolved_pkg" ] && [[ "${'$'}resolved_pkg" == *.* ]]; then
          e_pkg=${'$'}(url_enc "${'$'}resolved_pkg")
          api_post "/vd/mute?pkg=${'$'}e_pkg&mute=1" "" >/dev/null 2>&1 || true
        fi
      fi
      /system/bin/am start --display "${'$'}DID" -a android.intent.action.VIEW -d "${'$'}uri" >/dev/null
      echo "OPENED url=${'$'}uri display=${'$'}DID (vd, muted=${'$'}VD_MUTE)"
    else
      /system/bin/input keyevent 224 2>/dev/null || true
      /system/bin/am start --display 0 -a android.intent.action.VIEW -d "${'$'}uri" >/dev/null
      echo "OPENED url=${'$'}uri display=0"
    fi
    ;;
  shot)
    if [ "${'$'}IS_ROOT" -eq 1 ]; then
      default_out="/data/adb/agy-root/tmp/screen.jpg"
    else
      default_out="${'$'}{TMPDIR:-${'$'}HOME/tmp}/screen.jpg"
    fi
    out="${'$'}{ARGS[1]:-${'$'}default_out}"
    mkdir -p "${'$'}(dirname "${'$'}out")"
    if [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay is not started. Run phone-ctl vd start or open <app> --vd first."
      resp=${'$'}(api_post "/vd/shot" "") || die "Failed vd shot"
      split_resp "${'$'}resp"
      [ "${'$'}RESP_CODE" = "200" ] || die "vd shot failed (${'$'}RESP_CODE): ${'$'}RESP_BODY"
      src_path=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.path')
      cp -f "${'$'}src_path" "${'$'}out"
      chmod 644 "${'$'}out"
      echo "OK path=${'$'}out display=${'$'}DID size=720x1560 (vd)"
    elif [ "${'$'}USE_APP" -eq 1 ]; then
      apk_path=${'$'}(/system/bin/pm path com.antigravity.mobile 2>/dev/null | head -n 1 | cut -d: -f2 | tr -d '\r')
      [ -n "${'$'}apk_path" ] && [ -f "${'$'}apk_path" ] || die "无法定位 Antigravity APK 路径"
      CLASSPATH="${'$'}apk_path" /system/bin/app_process /system/bin com.antigravity.mobile.core.TaskLayerCapture 0 "${'$'}out" 600 || die "单图层透视截图失败"
      chmod 644 "${'$'}out" 2>/dev/null || true
    elif [ "${'$'}IS_ROOT" -eq 0 ]; then
      resp=${'$'}(api_post "/shot?maxW=600" "") || die "shot request failed"
      split_resp "${'$'}resp"
      [ "${'$'}RESP_CODE" = "200" ] || die_resp "shot failed"
      comp_path=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.path')
      imgW=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.imgW')
      imgH=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.imgH')
      origW=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.origW')
      origH=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.origH')
      if [ "${'$'}comp_path" != "${'$'}out" ]; then
        cp -f "${'$'}comp_path" "${'$'}out"
      fi
      chmod 644 "${'$'}out" 2>/dev/null || true
      echo "OK path=${'$'}out display=0 size=${'$'}{origW}x${'$'}{origH} image=${'$'}{imgW}x${'$'}{imgH} (use tap-norm 0..1000 or display pixel coords)"
    else
      if [ "${'$'}USE_FULL" -eq 0 ] && try_root_app_layer_shot "${'$'}out" 600; then
        :
      else
        overlay_root_prepare "截屏" 1 0
        capture_root_main_shot "${'$'}out" 600
        sc_rc=${'$'}?
        overlay_root_finish
        [ "${'$'}sc_rc" -eq 0 ] || die "shot failed"
      fi
    fi
    ;;
  tree)
    DID=0
    if [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay is not started"
    fi
    resp=${'$'}(api_get "/tree?display=${'$'}DID&all=${'$'}USE_ALL") || die "tree request failed"
    split_resp "${'$'}resp"
    if [ "${'$'}RESP_CODE" != "200" ]; then
      echo "${'$'}RESP_BODY" >&2
      exit 1
    fi
    printf '%s\n' "${'$'}RESP_BODY"
    ;;
  click)
    nid="${'$'}{ARGS[1]:-}"
    [ -n "${'$'}nid" ] || die "Usage: phone-ctl click <node_id> [--vd]"
    DID=0
    if [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay is not started"
    fi
    resp=${'$'}(api_post "/click?id=${'$'}nid&display=${'$'}DID" "") || die "click request failed"
    split_resp "${'$'}resp"
    [ "${'$'}RESP_CODE" = "200" ] || die_resp "click failed"
    echo "CLICK [${'$'}nid]"
    ;;
  scroll-node)
    sdir="${'$'}{ARGS[1]:-down}"
    nid="${'$'}{ARGS[2]:--1}"
    DID=0
    if [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay is not started"
    fi
    resp=${'$'}(api_post "/scroll-node?dir=${'$'}sdir&id=${'$'}nid&display=${'$'}DID" "") || die "scroll-node request failed"
    split_resp "${'$'}resp"
    [ "${'$'}RESP_CODE" = "200" ] || die_resp "scroll-node failed"
    echo "SCROLL_NODE ${'$'}sdir"
    ;;
  tap)
    x="${'$'}{ARGS[1]:-}"
    y="${'$'}{ARGS[2]:-}"
    [ -n "${'$'}x" ] && [ -n "${'$'}y" ] || die "Usage: phone-ctl tap <x> <y> [--vd]"
    if [ "${'$'}IS_ROOT" -eq 0 ]; then
      resp=${'$'}(api_post "/tap?x=${'$'}x&y=${'$'}y" "") || die "tap request failed"
      split_resp "${'$'}resp"
      [ "${'$'}RESP_CODE" = "200" ] || die_resp "tap failed"
    elif [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay not started"
      /system/bin/input -d "${'$'}DID" tap "${'$'}x" "${'$'}y"
    else
      overlay_root_prepare "坐标点击" 0 0 "${'$'}x" "${'$'}y" "${'$'}x" "${'$'}y"
      /system/bin/input tap "${'$'}x" "${'$'}y"
      rc=${'$'}?
      overlay_root_finish
      [ "${'$'}rc" -eq 0 ] || exit "${'$'}rc"
    fi
    echo "TAP ${'$'}x ${'$'}y"
    ;;
  tap-norm)
    nx="${'$'}{ARGS[1]:-}"
    ny="${'$'}{ARGS[2]:-}"
    [ -n "${'$'}nx" ] && [ -n "${'$'}ny" ] || die "Usage: phone-ctl tap-norm <0..1000> <0..1000> [--vd]"
    if [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay not started"
      W=720
      H=1560
      px=$(( nx * W / 1000 ))
      py=$(( ny * H / 1000 ))
      /system/bin/input -d "${'$'}DID" tap "${'$'}px" "${'$'}py"
      echo "TAP_NORM (${'$'}nx,${'$'}ny) -> ${'$'}px,${'$'}py display=${'$'}DID"
    else
      read -r W H <<< "${'$'}(resolve_main_size)"
      px=$(( nx * W / 1000 ))
      py=$(( ny * H / 1000 ))
      if [ "${'$'}IS_ROOT" -eq 0 ]; then
        resp=${'$'}(api_post "/tap?x=${'$'}px&y=${'$'}py" "") || die "tap-norm request failed"
        split_resp "${'$'}resp"
        [ "${'$'}RESP_CODE" = "200" ] || die_resp "tap-norm failed"
      else
        overlay_root_prepare "坐标点击" 0 0 "${'$'}px" "${'$'}py" "${'$'}px" "${'$'}py"
        /system/bin/input tap "${'$'}px" "${'$'}py"
        rc=${'$'}?
        overlay_root_finish
        [ "${'$'}rc" -eq 0 ] || exit "${'$'}rc"
      fi
      echo "TAP_NORM (${'$'}nx,${'$'}ny) -> ${'$'}px,${'$'}py display=0"
    fi
    ;;
  swipe)
    x1="${'$'}{ARGS[1]:-}"
    y1="${'$'}{ARGS[2]:-}"
    x2="${'$'}{ARGS[3]:-}"
    y2="${'$'}{ARGS[4]:-}"
    ms="${'$'}{ARGS[5]:-350}"
    [ -n "${'$'}x1" ] && [ -n "${'$'}y2" ] || die "Usage: phone-ctl swipe <x1> <y1> <x2> <y2> [ms] [--vd]"
    if [ "${'$'}IS_ROOT" -eq 0 ]; then
      resp=${'$'}(api_post "/swipe?x1=${'$'}x1&y1=${'$'}y1&x2=${'$'}x2&y2=${'$'}y2&ms=${'$'}ms" "") || die "swipe request failed"
      split_resp "${'$'}resp"
      [ "${'$'}RESP_CODE" = "200" ] || die_resp "swipe failed"
    elif [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay not started"
      /system/bin/input -d "${'$'}DID" swipe "${'$'}x1" "${'$'}y1" "${'$'}x2" "${'$'}y2" "${'$'}ms"
    else
      overlay_root_prepare "滑动" 0 0 "${'$'}x1" "${'$'}y1" "${'$'}x2" "${'$'}y2"
      /system/bin/input swipe "${'$'}x1" "${'$'}y1" "${'$'}x2" "${'$'}y2" "${'$'}ms"
      rc=${'$'}?
      overlay_root_finish
      [ "${'$'}rc" -eq 0 ] || exit "${'$'}rc"
    fi
    echo "SWIPE ${'$'}x1,${'$'}y1 -> ${'$'}x2,${'$'}y2"
    ;;
  scroll)
    dir="${'$'}{ARGS[1]:-down}"
    if [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay not started"
      W=720; H=1560
      DFLAG="-d ${'$'}DID"
    else
      read -r W H <<< "${'$'}(resolve_main_size)"
      DFLAG=""
    fi
    cx=$(( W / 2 )); cy=$(( H / 2 ))
    case "${'$'}dir" in
      down)  sx1=${'$'}cx; sy1=$(( H * 72 / 100 )); sx2=${'$'}cx; sy2=$(( H * 28 / 100 )); sms=350 ;;
      up)    sx1=${'$'}cx; sy1=$(( H * 28 / 100 )); sx2=${'$'}cx; sy2=$(( H * 72 / 100 )); sms=350 ;;
      left)  sx1=$(( W * 82 / 100 )); sy1=${'$'}cy; sx2=$(( W * 18 / 100 )); sy2=${'$'}cy; sms=320 ;;
      right) sx1=$(( W * 18 / 100 )); sy1=${'$'}cy; sx2=$(( W * 82 / 100 )); sy2=${'$'}cy; sms=320 ;;
      *) die "Unknown scroll dir: ${'$'}dir (use up|down|left|right)" ;;
    esac
    if [ "${'$'}IS_ROOT" -eq 0 ]; then
      resp=${'$'}(api_post "/swipe?x1=${'$'}sx1&y1=${'$'}sy1&x2=${'$'}sx2&y2=${'$'}sy2&ms=${'$'}sms" "") || die "scroll request failed"
      split_resp "${'$'}resp"
      [ "${'$'}RESP_CODE" = "200" ] || die_resp "scroll failed"
    else
      if [ "${'$'}USE_VD" -ne 1 ]; then
        overlay_root_prepare "滑动" 0 0 "${'$'}sx1" "${'$'}sy1" "${'$'}sx2" "${'$'}sy2"
      fi
      /system/bin/input ${'$'}DFLAG swipe "${'$'}sx1" "${'$'}sy1" "${'$'}sx2" "${'$'}sy2" "${'$'}sms"
      rc=${'$'}?
      if [ "${'$'}USE_VD" -ne 1 ]; then
        overlay_root_finish
      fi
      [ "${'$'}rc" -eq 0 ] || exit "${'$'}rc"
    fi
    echo "SCROLL ${'$'}dir"
    ;;
  type)
    txt="${'$'}{ARGS[1]:-}"
    [ -n "${'$'}txt" ] || die "Usage: phone-ctl type <text> [--id <node_id>] [--vd]"
    DID=0
    if [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay not started"
    fi
    type_q="display=${'$'}DID"
    [ -n "${'$'}NODE_ID" ] && type_q="${'$'}type_q&id=${'$'}NODE_ID"
    resp=${'$'}(api_post "/type?${'$'}type_q" "${'$'}txt") || die "type failed"
    split_resp "${'$'}resp"
    [ "${'$'}RESP_CODE" = "200" ] || die "type error (${'$'}RESP_CODE): ${'$'}RESP_BODY"
    meth=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.method')
    if [ "${'$'}meth" = "clipboard" ]; then
      if [ "${'$'}IS_ROOT" -eq 1 ]; then
        sleep 0.15
        if [ "${'$'}USE_VD" -eq 1 ]; then
          /system/bin/input -d "${'$'}DID" keyevent 279
        else
          /system/bin/input keyevent 279
        fi
        echo "TYPED method=clipboard"
      else
        echo "TYPED method=clipboard (文本已复制到剪贴板；开启无障碍服务并聚焦输入框可自动填入)"
      fi
    else
      echo "TYPED method=${'$'}meth"
    fi
    ;;
  key)
    k="${'$'}{ARGS[1]:-}"
    case "${'$'}k" in
      back)    code=4 ;;
      home)    code=3 ;;
      enter)   code=66 ;;
      recents) code=187 ;;
      del)     code=67 ;;
      wakeup)  code=224 ;;
      *) die "Unknown key: ${'$'}k (use back|home|enter|recents|del|wakeup)" ;;
    esac
    if [ "${'$'}IS_ROOT" -eq 0 ]; then
      resp=${'$'}(api_post "/key?k=${'$'}k" "") || die "key request failed"
      split_resp "${'$'}resp"
      [ "${'$'}RESP_CODE" = "200" ] || die_resp "key failed"
      echo "KEY ${'$'}k (accessibility)"
    elif [ "${'$'}USE_VD" -eq 1 ]; then
      DID=${'$'}(get_vd_id)
      [ "${'$'}DID" -ge 1 ] 2>/dev/null || die "VirtualDisplay not started"
      /system/bin/input -d "${'$'}DID" keyevent "${'$'}code"
      echo "KEY ${'$'}k (${'$'}code)"
    else
      if [ "${'$'}k" != "wakeup" ]; then
        overlay_root_prepare "按键 ${'$'}k" 0 1
      fi
      /system/bin/input keyevent "${'$'}code"
      echo "KEY ${'$'}k (${'$'}code)"
    fi
    ;;
  vd)
    if [ "${'$'}IS_ROOT" -eq 0 ]; then
      die "后台虚拟屏 (vd) 仅支持 ROOT 模式"
    fi
    sub="${'$'}{ARGS[1]:-status}"
    case "${'$'}sub" in
      start)
        DID=${'$'}(ensure_vd) || exit 1
        echo "VD_STARTED displayId=${'$'}DID"
        ;;
      stop)
        resp=${'$'}(api_post "/vd/stop" "")
        split_resp "${'$'}resp"
        echo "${'$'}RESP_BODY"
        ;;
      to-front)
        resp=${'$'}(api_post "/vd/to-front?stop=${'$'}VD_STOP" "") || die "vd to-front failed"
        split_resp "${'$'}resp"
        [ "${'$'}RESP_CODE" = "200" ] || die_resp "vd to-front failed"
        printf '%s\n' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.result // "OK"'
        ;;
      status)
        DID=${'$'}(get_vd_id 2>/dev/null || echo "-1")
        echo "VD displayId=${'$'}DID"
        ;;
      *)
        die "Usage: phone-ctl vd <start|stop|to-front|status>"
        ;;
    esac
    ;;
  sys)
    sub="${'$'}{ARGS[1]:-}"
    val=""
    stream=""
    sys_confirm="false"
    for ((i=2; i<${'$'}{#ARGS[@]}; i++)); do
      arg="${'$'}{ARGS[${'$'}i]}"
      case "${'$'}arg" in
        --confirm) sys_confirm="true" ;;
        --stream) i=$((i+1)); stream="${'$'}{ARGS[${'$'}i]:-}" ;;
        *) [ -z "${'$'}val" ] && val="${'$'}arg" || val="${'$'}val ${'$'}arg" ;;
      esac
    done
    [ -n "${'$'}sub" ] || die "Usage: phone-ctl sys <status|flashlight|volume|ringer|dnd|brightness|auto_rotate|screen_timeout|wifi|bluetooth|mobile_data|airplane|nfc|location|battery_saver|dark_mode|lock|clipboard|open_settings> [val] [--stream <s>] [--confirm]"
    e_s=${'$'}(url_enc "${'$'}sub")
    e_v=${'$'}(url_enc "${'$'}val")
    qs="sub=${'$'}e_s&val=${'$'}e_v&confirm=${'$'}sys_confirm"
    if [ -n "${'$'}stream" ]; then
      e_st=${'$'}(url_enc "${'$'}stream")
      qs="${'$'}qs&stream=${'$'}e_st"
    fi
    resp=${'$'}(api_post "/sys?${'$'}qs" "") || die "sys request failed"
    split_resp "${'$'}resp"
    printf '%s\n' "${'$'}RESP_BODY"
    [ "${'$'}RESP_CODE" -lt 400 ] 2>/dev/null || exit 1
    ;;
  batch)
    [ "${'$'}{#ARGS[@]}" -ge 2 ] || die "Usage: phone-ctl batch [--with-tree | --with-shot] [--wait <ms>] [--vd] \"<step1>\" \"<step2>\" ..."
    if [ "${'$'}USE_VD" -eq 1 ]; then
      BDID=${'$'}(get_vd_id)
      [ "${'$'}BDID" -ge 1 ] 2>/dev/null || die "VirtualDisplay not started"
      BW=720; BH=1560
      BDFLAG="-d ${'$'}BDID"
    else
      BDID=0
      read -r BW BH <<< "${'$'}(resolve_main_size)"
      BDFLAG=""
    fi
    if [ "${'$'}IS_ROOT" -eq 1 ]; then
      default_shot_out="/data/adb/agy-root/tmp/screen.jpg"
    else
      default_shot_out="${'$'}{TMPDIR:-${'$'}HOME/tmp}/screen.jpg"
    fi
    if [ "${'$'}IS_ROOT" -eq 1 ] && [ "${'$'}USE_VD" -ne 1 ]; then
      overlay_root_prepare "批量操作" 0 0
      trap overlay_root_finish EXIT
    fi
    step_count=0
    for raw_step in "${'$'}{ARGS[@]:1}"; do
      step_cmd="${'$'}{raw_step%% *}"
      if [ "${'$'}step_cmd" = "${'$'}raw_step" ]; then
        step_arg=""
      else
        step_arg="${'$'}{raw_step#* }"
      fi
      step_count=$((step_count + 1))
      case "${'$'}step_cmd" in
        tap)
          read -r bx by <<< "${'$'}step_arg"
          [ -n "${'$'}bx" ] && [ -n "${'$'}by" ] || die "batch tap invalid: ${'$'}raw_step"
          if [ "${'$'}IS_ROOT" -eq 0 ]; then
            resp=${'$'}(api_post "/tap?x=${'$'}bx&y=${'$'}by" "") || die "batch tap failed"
            split_resp "${'$'}resp"
            [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch tap failed"
          else
            /system/bin/input ${'$'}BDFLAG tap "${'$'}bx" "${'$'}by" || die "batch tap failed"
          fi
          echo "TAP ${'$'}bx ${'$'}by"
          ;;
        tap-norm)
          read -r bnx bny <<< "${'$'}step_arg"
          [ -n "${'$'}bnx" ] && [ -n "${'$'}bny" ] || die "batch tap-norm invalid: ${'$'}raw_step"
          bpx=$(( bnx * BW / 1000 ))
          bpy=$(( bny * BH / 1000 ))
          if [ "${'$'}IS_ROOT" -eq 0 ]; then
            resp=${'$'}(api_post "/tap?x=${'$'}bpx&y=${'$'}bpy" "") || die "batch tap-norm failed"
            split_resp "${'$'}resp"
            [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch tap-norm failed"
          else
            /system/bin/input ${'$'}BDFLAG tap "${'$'}bpx" "${'$'}bpy" || die "batch tap-norm failed"
          fi
          echo "TAP_NORM (${'$'}bnx,${'$'}bny) -> ${'$'}bpx,${'$'}bpy"
          ;;
        click)
          [ -n "${'$'}step_arg" ] || die "batch click missing node id"
          resp=${'$'}(api_post "/click?id=${'$'}step_arg" "") || die "batch click failed"
          split_resp "${'$'}resp"
          [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch click failed"
          echo "CLICK [${'$'}step_arg]"
          ;;
        scroll-node)
          read -r bsdir bsnid <<< "${'$'}step_arg"
          bsdir="${'$'}{bsdir:-down}"
          bsnid="${'$'}{bsnid:--1}"
          resp=${'$'}(api_post "/scroll-node?dir=${'$'}bsdir&id=${'$'}bsnid" "") || die "batch scroll-node failed"
          split_resp "${'$'}resp"
          [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch scroll-node failed"
          echo "SCROLL_NODE ${'$'}bsdir"
          ;;
        swipe)
          read -r bx1 by1 bx2 by2 bms <<< "${'$'}step_arg"
          bms="${'$'}{bms:-320}"
          [ -n "${'$'}bx1" ] && [ -n "${'$'}by2" ] || die "batch swipe invalid: ${'$'}raw_step"
          if [ "${'$'}IS_ROOT" -eq 0 ]; then
            resp=${'$'}(api_post "/swipe?x1=${'$'}bx1&y1=${'$'}by1&x2=${'$'}bx2&y2=${'$'}by2&ms=${'$'}bms" "") || die "batch swipe failed"
            split_resp "${'$'}resp"
            [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch swipe failed"
          else
            /system/bin/input ${'$'}BDFLAG swipe "${'$'}bx1" "${'$'}by1" "${'$'}bx2" "${'$'}by2" "${'$'}bms" || die "batch swipe failed"
          fi
          echo "SWIPE ${'$'}bx1,${'$'}by1 -> ${'$'}bx2,${'$'}by2"
          ;;
        scroll)
          bdir="${'$'}{step_arg:-down}"
          bcx=$(( BW / 2 )); bcy=$(( BH / 2 ))
          case "${'$'}bdir" in
            down)  bsx1=${'$'}bcx; bsy1=$(( BH * 72 / 100 )); bsx2=${'$'}bcx; bsy2=$(( BH * 28 / 100 )); bsms=320 ;;
            up)    bsx1=${'$'}bcx; bsy1=$(( BH * 28 / 100 )); bsx2=${'$'}bcx; bsy2=$(( BH * 72 / 100 )); bsms=320 ;;
            left)  bsx1=$(( BW * 82 / 100 )); bsy1=${'$'}bcy; bsx2=$(( BW * 18 / 100 )); bsy2=${'$'}bcy; bsms=300 ;;
            right) bsx1=$(( BW * 18 / 100 )); bsy1=${'$'}bcy; bsx2=$(( BW * 82 / 100 )); bsy2=${'$'}bcy; bsms=300 ;;
            *) die "batch scroll unknown dir: ${'$'}bdir" ;;
          esac
          if [ "${'$'}IS_ROOT" -eq 0 ]; then
            resp=${'$'}(api_post "/swipe?x1=${'$'}bsx1&y1=${'$'}bsy1&x2=${'$'}bsx2&y2=${'$'}bsy2&ms=${'$'}bsms" "") || die "batch scroll failed"
            split_resp "${'$'}resp"
            [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch scroll failed"
          else
            /system/bin/input ${'$'}BDFLAG swipe "${'$'}bsx1" "${'$'}bsy1" "${'$'}bsx2" "${'$'}bsy2" "${'$'}bsms" || die "batch scroll failed"
          fi
          echo "SCROLL ${'$'}bdir"
          ;;
        type)
          [ -n "${'$'}step_arg" ] || die "batch type missing text"
          resp=${'$'}(api_post "/type?display=${'$'}BDID" "${'$'}step_arg") || die "batch type failed"
          split_resp "${'$'}resp"
          [ "${'$'}RESP_CODE" = "200" ] || die "batch type error (${'$'}RESP_CODE): ${'$'}RESP_BODY"
          bmeth=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.method')
          if [ "${'$'}bmeth" = "clipboard" ] && [ "${'$'}IS_ROOT" -eq 1 ]; then
            sleep 0.12
            /system/bin/input ${'$'}BDFLAG keyevent 279
          fi
          echo "TYPED method=${'$'}bmeth"
          ;;
        key)
          case "${'$'}step_arg" in
            back)    bcode=4 ;;
            home)    bcode=3 ;;
            enter)   bcode=66 ;;
            recents) bcode=187 ;;
            del)     bcode=67 ;;
            wakeup)  bcode=224 ;;
            *) die "batch key unknown: ${'$'}step_arg" ;;
          esac
          if [ "${'$'}IS_ROOT" -eq 0 ]; then
            resp=${'$'}(api_post "/key?k=${'$'}step_arg" "") || die "batch key failed"
            split_resp "${'$'}resp"
            [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch key failed"
          else
            /system/bin/input ${'$'}BDFLAG keyevent "${'$'}bcode" || die "batch key failed"
          fi
          echo "KEY ${'$'}step_arg"
          ;;
        wait)
          sleep_ms "${'$'}{step_arg:-200}"
          echo "WAIT ${'$'}{step_arg:-200}ms"
          ;;
        open)
          [ -n "${'$'}step_arg" ] || die "batch open missing target"
          "${'$'}0" open "${'$'}step_arg" $([ "${'$'}USE_VD" -eq 1 ] && echo "--vd" || true) || die "batch open failed"
          ;;
        tree)
          resp=${'$'}(api_get "/tree?display=${'$'}BDID&all=${'$'}USE_ALL") || die "batch tree failed"
          split_resp "${'$'}resp"
          [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch tree failed"
          printf '%s\n' "${'$'}RESP_BODY"
          ;;
        shot)
          bout="${'$'}{step_arg:-${'$'}default_shot_out}"
          mkdir -p "${'$'}(dirname "${'$'}bout")"
          if [ "${'$'}USE_VD" -eq 1 ]; then
            resp=${'$'}(api_post "/vd/shot" "") || die "batch vd shot failed"
            split_resp "${'$'}resp"
            [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch vd shot failed"
            cp -f "${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.path')" "${'$'}bout"
            chmod 644 "${'$'}bout" 2>/dev/null || true
            echo "OK path=${'$'}bout display=${'$'}BDID size=720x1560 (vd)"
          elif [ "${'$'}IS_ROOT" -eq 0 ]; then
            resp=${'$'}(api_post "/shot?maxW=600" "") || die "batch shot failed"
            split_resp "${'$'}resp"
            [ "${'$'}RESP_CODE" = "200" ] || die_resp "batch shot failed"
            bcomp=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.path')
            [ "${'$'}bcomp" != "${'$'}bout" ] && cp -f "${'$'}bcomp" "${'$'}bout"
            chmod 644 "${'$'}bout" 2>/dev/null || true
            echo "OK path=${'$'}bout display=0"
          else
            if [ "${'$'}USE_FULL" -eq 0 ] && try_root_app_layer_shot "${'$'}bout" 600; then
              :
            else
              [ "${'$'}OVERLAY_PT_ACTIVE" -eq 1 ] && api_post "/overlay/passthrough?enable=1&hide=1" "" >/dev/null 2>&1 || true
              capture_root_main_shot "${'$'}bout" 600
              brc=${'$'}?
              [ "${'$'}OVERLAY_PT_ACTIVE" -eq 1 ] && api_post "/overlay/passthrough?enable=0&hide=0" "" >/dev/null 2>&1 || true
              [ "${'$'}brc" -eq 0 ] || die "batch shot failed"
            fi
          fi
          ;;
        *) die "Unknown batch step: ${'$'}raw_step" ;;
      esac
    done
    if [ "${'$'}WITH_TREE" -eq 1 ]; then
      bw="${'$'}BATCH_WAIT_MS"
      [ "${'$'}bw" -lt 0 ] && bw=150
      sleep_ms "${'$'}bw"
      echo "=== TREE ==="
      resp=${'$'}(api_get "/tree?display=${'$'}BDID&all=${'$'}USE_ALL") || die "tree failed"
      split_resp "${'$'}resp"
      [ "${'$'}RESP_CODE" = "200" ] || die_resp "tree failed"
      printf '%s\n' "${'$'}RESP_BODY"
    fi
    if [ "${'$'}WITH_SHOT" -eq 1 ]; then
      bw="${'$'}BATCH_WAIT_MS"
      [ "${'$'}bw" -lt 0 ] && bw=200
      sleep_ms "${'$'}bw"
      mkdir -p "${'$'}(dirname "${'$'}default_shot_out")"
      echo "=== SHOT ==="
      if [ "${'$'}USE_VD" -eq 1 ]; then
        resp=${'$'}(api_post "/vd/shot" "") || die "vd shot failed"
        split_resp "${'$'}resp"
        [ "${'$'}RESP_CODE" = "200" ] || die_resp "vd shot failed"
        cp -f "${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.path')" "${'$'}default_shot_out"
        chmod 644 "${'$'}default_shot_out" 2>/dev/null || true
        echo "OK path=${'$'}default_shot_out display=${'$'}BDID size=720x1560 (vd)"
      elif [ "${'$'}IS_ROOT" -eq 0 ]; then
        resp=${'$'}(api_post "/shot?maxW=600" "") || die "shot failed"
        split_resp "${'$'}resp"
        [ "${'$'}RESP_CODE" = "200" ] || die_resp "shot failed"
        bcomp=${'$'}(printf '%s' "${'$'}RESP_BODY" | "${'$'}JQ" -r '.path')
        [ "${'$'}bcomp" != "${'$'}default_shot_out" ] && cp -f "${'$'}bcomp" "${'$'}default_shot_out"
        chmod 644 "${'$'}default_shot_out" 2>/dev/null || true
        echo "OK path=${'$'}default_shot_out display=0"
      else
        if [ "${'$'}USE_FULL" -eq 0 ] && try_root_app_layer_shot "${'$'}default_shot_out" 600; then
          :
        else
          [ "${'$'}OVERLAY_PT_ACTIVE" -eq 1 ] && api_post "/overlay/passthrough?enable=1&hide=1" "" >/dev/null 2>&1 || true
          capture_root_main_shot "${'$'}default_shot_out" 600
          brc=${'$'}?
          [ "${'$'}OVERLAY_PT_ACTIVE" -eq 1 ] && api_post "/overlay/passthrough?enable=0&hide=0" "" >/dev/null 2>&1 || true
          [ "${'$'}brc" -eq 0 ] || die "shot failed"
        fi
      fi
    fi
    if [ "${'$'}IS_ROOT" -eq 1 ] && [ "${'$'}USE_VD" -ne 1 ]; then
      overlay_root_finish
      trap - EXIT
    fi
    ;;
  island)
    st="${'$'}{ARGS[1]:-执行中}"
    dt="${'$'}{ARGS[2]:-正在操控手机}"
    pg="${'$'}{ARGS[3]:-55}"
    e_st=${'$'}(url_enc "${'$'}st")
    e_dt=${'$'}(url_enc "${'$'}dt")
    resp=${'$'}(api_post "/island?status=${'$'}e_st&detail=${'$'}e_dt&progress=${'$'}pg" "")
    split_resp "${'$'}resp"
    echo "${'$'}RESP_BODY"
    ;;
  self)
    sub_act="${'$'}{ARGS[1]:-status}"
    confirm_q=""
    filtered_args=()
    for tok in "${'$'}{ARGS[@]:2}"; do
      if [ "${'$'}tok" = "--confirm" ]; then
        confirm_q="&confirm=true"
      else
        filtered_args+=("${'$'}tok")
      fi
    done
    case "${'$'}sub_act" in
      status|doctor|storage|accounts|sessions|undo)
        if [ "${'$'}sub_act" = "undo" ]; then
          resp=${'$'}(api_post "/self/undo" "") || die "self undo failed"
        else
          resp=${'$'}(api_get "/self/${'$'}sub_act") || die "self ${'$'}sub_act failed"
        fi
        ;;
      sessions-disk)
        ssort="${'$'}{filtered_args[0]:-size}"
        slim="${'$'}{filtered_args[1]:-20}"
        e_sort=${'$'}(url_enc "${'$'}ssort")
        resp=${'$'}(api_get "/self/sessions-disk?sort=${'$'}e_sort&limit=${'$'}slim") || die "self sessions-disk failed"
        ;;
      reset)
        rk="${'$'}{filtered_args[0]:-}"
        [ -n "${'$'}rk" ] || die "Usage: phone-ctl self reset <key>"
        e_k=${'$'}(url_enc "${'$'}rk")
        resp=${'$'}(api_post "/self/reset?key=${'$'}e_k" "") || die "self reset failed"
        ;;
      logs)
        lt="${'$'}{filtered_args[0]:-40}"
        resp=${'$'}(api_get "/self/logs?tail=${'$'}lt") || die "self logs failed"
        ;;
      set)
        sk="${'$'}{filtered_args[0]:-}"
        sv="${'$'}{filtered_args[1]:-}"
        [ -n "${'$'}sk" ] || die "Usage: phone-ctl self set <key> <value> [--confirm]"
        e_k=${'$'}(url_enc "${'$'}sk")
        resp=${'$'}(api_post "/self/set?key=${'$'}e_k${'$'}confirm_q" "${'$'}sv") || die "self set failed"
        ;;
      clean)
        scats=""
        dry_q=""
        for tok in "${'$'}{filtered_args[@]}"; do
          if [ "${'$'}tok" = "--dry-run" ]; then
            dry_q="&dry_run=true"
          elif [ -z "${'$'}scats" ]; then
            scats="${'$'}tok"
          fi
        done
        [ -n "${'$'}scats" ] || die "Usage: phone-ctl self clean <cache|sessions|accounts|root_env|cli_kernel|all> [--dry-run] [--confirm]"
        e_c=${'$'}(url_enc "${'$'}scats")
        resp=${'$'}(api_post "/self/clean?cats=${'$'}e_c${'$'}dry_q${'$'}confirm_q" "") || die "self clean failed"
        ;;
      account)
        asub="${'$'}{filtered_args[0]:-}"
        aid="${'$'}{filtered_args[1]:-}"
        e_s=${'$'}(url_enc "${'$'}asub")
        e_i=${'$'}(url_enc "${'$'}aid")
        resp=${'$'}(api_post "/self/account?sub=${'$'}e_s&id=${'$'}e_i${'$'}confirm_q" "") || die "self account failed"
        ;;
      session)
        ssub="${'$'}{filtered_args[0]:-}"
        sid="${'$'}{filtered_args[1]:-}"
        sval="${'$'}{filtered_args[2]:-}"
        e_s=${'$'}(url_enc "${'$'}ssub")
        e_i=${'$'}(url_enc "${'$'}sid")
        if [ "${'$'}ssub" = "pin" ]; then
          e_p=${'$'}(url_enc "${'$'}sval")
          resp=${'$'}(api_post "/self/session?sub=${'$'}e_s&id=${'$'}e_i&pinned=${'$'}e_p${'$'}confirm_q" "") || die "self session failed"
        else
          e_t=${'$'}(url_enc "${'$'}sval")
          resp=${'$'}(api_post "/self/session?sub=${'$'}e_s&id=${'$'}e_i&title=${'$'}e_t${'$'}confirm_q" "") || die "self session failed"
        fi
        ;;
      engine)
        esub="${'$'}{filtered_args[0]:-}"
        eval_arg="${'$'}{filtered_args[1]:-}"
        e_s=${'$'}(url_enc "${'$'}esub")
        e_v=${'$'}(url_enc "${'$'}eval_arg")
        resp=${'$'}(api_post "/self/engine?sub=${'$'}e_s&value=${'$'}e_v" "") || die "self engine failed"
        ;;
      ui)
        usub="${'$'}{filtered_args[0]:-}"
        uval="${'$'}{filtered_args[1]:-}"
        e_s=${'$'}(url_enc "${'$'}usub")
        if [ "${'$'}usub" = "open-settings" ]; then
          e_t=${'$'}(url_enc "${'$'}{uval:-0}")
          resp=${'$'}(api_post "/self/ui?sub=${'$'}e_s&tab=${'$'}e_t" "") || die "self ui failed"
        else
          e_m=${'$'}(url_enc "${'$'}uval")
          resp=${'$'}(api_post "/self/ui?sub=${'$'}e_s&msg=${'$'}e_m" "") || die "self ui failed"
        fi
        ;;
      *)
        die "Usage: phone-ctl self <status|doctor|set|reset|undo|storage|sessions-disk|clean|accounts|account|sessions|session|logs|engine|ui>"
        ;;
    esac
    split_resp "${'$'}resp"
    printf '%s\n' "${'$'}RESP_BODY"
    [ "${'$'}RESP_CODE" -lt 400 ] 2>/dev/null || exit 1
    ;;
  *)
    if [ "${'$'}IS_ROOT" -eq 1 ]; then
      cat << 'EOF'
phone-ctl commands (ROOT mode):
  status
  apps [query]
  open <app_name_or_pkg> [--vd]
  url <uri> [--vd]
  shortcut <name|list> [arg]
  shot [--app | --vd] [out.jpg]
  tree [--all] [--vd]
  click <node_id>
  scroll-node <up|down> [node_id]
  tap <x> <y> [--vd]
  tap-norm <0..1000> <0..1000> [--vd]
  swipe <x1> <y1> <x2> <y2> [ms] [--vd]
  scroll <up|down|left|right> [--vd]
  type <utf8_text> [--id <node_id>] [--vd]
  key <back|home|enter|recents|del|wakeup> [--vd]
  vd <start|stop|to-front|status>
  sys <status|flashlight|volume|ringer|dnd|brightness|auto_rotate|screen_timeout|wifi|bluetooth|mobile_data|airplane|nfc|location|battery_saver|dark_mode|lock|clipboard|open_settings> [val] [--stream <s>] [--confirm]
  batch [--with-tree | --with-shot] [--wait <ms>] [--vd] "<step1>" "<step2>" ...
  island <short_status> <detail> [progress]
  self <status|doctor|set|reset|undo|storage|sessions-disk|clean|accounts|account|sessions|session|logs|engine|ui> [--dry-run] [--confirm]
EOF
    else
      cat << 'EOF'
phone-ctl commands (Standard / non-Root mode):
  status
  apps [query]
  open <app_name_or_pkg>
  url <uri>
  shortcut <name|list> [arg]
  shot [out.jpg]
  tree [--all]
  click <node_id>
  scroll-node <up|down> [node_id]
  tap <x> <y>
  tap-norm <0..1000> <0..1000>
  swipe <x1> <y1> <x2> <y2> [ms]
  scroll <up|down|left|right>
  type <utf8_text> [--id <node_id>]
  key <back|home|enter|recents|del|wakeup>
  sys <status|flashlight|volume|ringer|dnd|brightness|auto_rotate|screen_timeout|open_settings|clipboard|lock> [val] [--stream <s>] [--confirm]
  batch [--with-tree | --with-shot] [--wait <ms>] "<step1>" "<step2>" ...
  island <short_status> <detail> [progress]
  self <status|doctor|set|reset|undo|storage|sessions-disk|clean|accounts|account|sessions|session|logs|engine|ui> [--dry-run] [--confirm]
EOF
    fi
    ;;
esac
""".trimStart()

    private const val SELF_CONTROL_DOC_MARKER = "<!-- agy-self-control-v2 -->"

    private val SELF_CONTROL_DOC_SECTION = """
$SELF_CONTROL_DOC_MARKER
## App Self-Control (`phone-ctl self` / MCP `app_self`)

You have direct live control over Antigravity Android itself (never echoes raw OAuth tokens or API keys, never touches `/sdcard` during cleanup):
- `phone-ctl self status` — inspect version, mode, engine state, active model/session, all settings, masked API keys, accounts count, and overlay/accessibility state.
- `phone-ctl self doctor` — check Root, Accessibility, overlay/notification/battery permissions, network/proxy reachability, memory (PSS/heap), free disk, engine child liveness, last connect duration, and recent error count.
- `phone-ctl self set <key> <value> [--confirm]` — live-update settings: `theme` (`dark|light|system`), `language` (`system|zh|en`), `workspace`, `add_dirs`, `auto_approve`, `sandbox`, `proxy`, `default_agent`, `gcp_project`, `gcp_location`, `dynamic_color`, `super_island`, `context_indicator`, `auto_expand_thinking`, `auto_keep_accessibility`, `overlay_conflict` (always `passthrough`), `voice_trigger` (`hold_to_talk|tap_to_toggle`), `group_sessions`, `particle` (`off|welcome|all` or JSON), `palette` (`light:<preset>`/`dark:<preset>` or JSON), `model`, `effort`, `api_key_add` (JSON `{name,key,select}`), `api_key_select` (`<id>` or `clear`), `api_key_delete` (`<id> --confirm`).
- `phone-ctl self reset <key>` / `phone-ctl self undo` — reset a single setting back to default, or undo the last setting change.
- `phone-ctl self storage` — measure deduplicated storage with Normal/Root overlap breakdown.
- `phone-ctl self sessions-disk [size|age|recent] [limit]` — list largest or oldest sessions on disk so you can delete specific bloated chats instead of wiping all.
- `phone-ctl self clean <cache|sessions|accounts|root_env|cli_kernel|all> [--dry-run] [--confirm]` — preview exact freed space (`--dry-run`) or clean internal storage (`cache` needs no confirm; all others require `--confirm`; restart-requiring wipes return OK first and restart ~1s later).
- `phone-ctl self accounts` / `phone-ctl self account <switch|delete|logout> [id] [--confirm]` — manage saved accounts (`delete`/`logout` require `--confirm`).
- `phone-ctl self sessions` / `phone-ctl self session <pin|rename|delete> <id> [value] [--confirm]` — manage conversations (`delete` requires `--confirm`).
- `phone-ctl self logs [tail]` — read redacted runtime logs + last crash report.
- `phone-ctl self engine <restart|stop|connect|mode> [normal|root]` — scheduled ~1s later so the current tool call finishes cleanly.
- `phone-ctl self ui <open-settings [0..6] | toast "<msg>">` — open Settings tab or show a brief toast.
- MCP equivalent: `app_self` with matching JSON parameters (`action`, `sub`, `key`, `value`, `id`, `title`, `pinned`, `cats`, `confirm`, `tab`, `tail`, `msg`).
""".trimStart()

    private val NORMAL_DEFAULT_AGENTS_MD = """
# Android Device Runtime Environment (Normal User Mode)

- **OS**: Android ARM64 (`aarch64`). Termux is NOT installed; there is no `/bin/sh`, `/usr/bin/env`, or glibc.
- **Pre-installed tools on `PATH`**:
  `bash`, `sh`, `curl`, `tar`, `gzip`, `jq`, `rg` (ripgrep), `busybox`, `awk`, `wget`, `unzip`, `xz`, `bzip2`, `patch`, `tree`, `less`, `strings`, `vi`, `phone-ctl`.
- **Running `.sh` scripts**: Always invoke with `bash script.sh` or `sh script.sh` instead of relying on `#!/usr/bin/env` shebangs (`phone-ctl` is a native executable symlink on `PATH` and works directly from any shell).

## Phone GUI Control (`phone-ctl`)

In Normal User Mode, you do **NOT** have Root privileges (no `su`, no `/data/adb`, no `--vd` background VirtualDisplay, no `--app` TaskSnapshot capture, no brightness/Wi-Fi/Bluetooth toggles, no Alpine chroot). `phone-ctl` operates the main screen via Antigravity's foreground bridge + Accessibility Service (`Antigravity 手机操控助手`). When the Accessibility Service is enabled in Android Settings (Settings -> Accessibility -> Downloaded apps -> Antigravity 手机操控助手, or Settings -> General inside Antigravity), you have GUI automation on the main screen:

### Supported Commands
- `phone-ctl status` — check bridge health, screen resolution, and whether the Accessibility service is enabled.
- `phone-ctl apps [query]` — fuzzy-search installed apps by Chinese/English display name or package name.
- `phone-ctl open <app_name_or_pkg>` — launch an app on the main screen.
- `phone-ctl url <uri>` — open a deep link or URL.
- `phone-ctl shortcut <name|list> [arg]` — one-hop high-frequency intents (dial/sms/web/map_search/map_nav/installed CN app shortcuts).
- `phone-ctl tree [--all]` — dump visible interactive UI nodes `[idx]` with `(cx,cy)` and flags; automatically filters out Antigravity's floating overlay & system notifications (pass `--all` to include overlays).
- `phone-ctl click <node_id>` — directly trigger Accessibility `ACTION_CLICK` on node `[node_id]` from `tree`, penetrating any floating overlay or heads-up notification above it without coordinate mis-taps!
- `phone-ctl scroll-node <up|down> [node_id]` — scroll the underlying scrollable container directly without touch coordinate interference.
- `phone-ctl shot [out_path]` — capture compressed JPEG screenshot via Accessibility (Android 11+, ~600px wide, rate-limited ~1s/shot; default saved under `${'$'}TMPDIR/screen.jpg`). Inspect with `read_file`.
- `phone-ctl tap <x> <y>` & `phone-ctl tap-norm <0..1000> <0..1000>` — tap display coordinates or normalized `0..1000` coordinates.
- `phone-ctl swipe <x1> <y1> <x2> <y2> [ms]` & `phone-ctl scroll <up|down|left|right>` — perform touch swipes/scrolls.
- `phone-ctl type "<text>" [--id <node_id>]` — enter UTF-8 / Chinese text directly into focused input fields of the underlying app (or specific `node_id`) via Accessibility (falls back to clipboard if unavailable).
- `phone-ctl key <back|home|enter|recents|del|wakeup>` — global navigation (`back`, `home`, `recents`), IME enter / backspace edit.
- `phone-ctl sys <action> [val]` / MCP `phone_sys` — cross-OEM system control: `status` (battery/temp/memory/storage/volumes/connectivity/torch/permissions), `flashlight on|off|toggle`, `volume <0..max|50%|up|down|mute|unmute> [--stream music|ring|alarm|call|notification]`, `ringer normal|vibrate|silent*`, `dnd on|off*`, `brightness <0..100|auto|manual>*`, `auto_rotate on|off*`, `screen_timeout <15..1800>*`, `alarm`/`timer`/`calendar`/`clipboard`, `open_settings <page>`, `lock` (`*` requires Write Settings or DND Access in Settings -> Permissions). System-locked toggles (`wifi`, `bluetooth`, `mobile_data`, `airplane`, `nfc`, `location`, `battery_saver`, `dark_mode`) open the matching Settings panel in Standard mode so Accessibility can finish the toggle. `airplane on`, `wifi off`, `mobile_data off`, and `lock` ALWAYS require explicit user confirmation + `--confirm` / `confirm=true`.
- `phone-ctl island "<short>" "<detail>" [progress]` — update the live HyperOS Super Island capsule text/progress during multi-step tasks.
- `phone-ctl batch [--with-tree | --with-shot] [--wait <ms>] "<step1>" "<step2>" ...` — execute multiple actions (`click <id>`, `tap <x> <y>`, `tap-norm <nx> <ny>`, `type <text>`, `key <k>`, `scroll <dir>`, `swipe ...`, `wait <ms>`, `open <app>`) in a single call and optionally return the updated UI tree or screenshot right away (cuts LLM round trips in half!).

### Speed Best Practices
- **Delegate multi-step UI tasks to `phone_auto` first**: for any task needing 2+ GUI actions (open app + search/sort/read/navigate/fill), call MCP `phone_auto` in one call instead of looping `phone_act`/`phone_island`/`phone_shot`.
- **Prefer `tree` over `shot`**: `phone-ctl tree` takes ~38ms with no screenshot rate limit or image tokens. Only call `shot` when the UI lacks readable nodes or visual verification is needed.
- **Use `shortcut` & event waits**: prefer `shortcut <name> <arg>` and `wait-idle` / `wait-text` instead of hardcoded `wait 2000` / `wait 2500`. Chain known steps with `batch`.

### Strict Safety Red Lines
- **NEVER** tap Final Payment / Pay Now / Submit Order / Confirm Transfer / Send Message / Delete / Uninstall / Grant Sensitive Permissions without stopping right before that final action and asking the user to confirm!
- Never enter passwords, PINs, or solve CAPTCHAs — stop immediately and hand over to the user.

$SELF_CONTROL_DOC_SECTION
""".trimStart()
}
