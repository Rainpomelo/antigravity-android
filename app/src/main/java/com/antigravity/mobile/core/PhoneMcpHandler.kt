package com.antigravity.mobile.core

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Minimal stateless Streamable HTTP MCP endpoint (/mcp) backed by PhoneControlServer.
 * Main purpose: let GUI actions return the updated screenshot JPEG inline in a single MCP
 * tool response so the model sees the new screen immediately without a second read_file turn.
 */
class PhoneMcpHandler(
    private val context: Context,
    private val server: PhoneControlServer
) {

    fun handle(method: String, body: ByteArray, writeHttp: (Int, String, String, Map<String, String>) -> Unit) {
        val headers = mapOf("Mcp-Session-Id" to SESSION_ID)
        when (method) {
            "GET" -> writeHttp(405, "application/json", """{"error":"SSE not supported on this endpoint"}""", headers)
            "DELETE" -> writeHttp(200, "application/json", "{}", headers)
            "POST" -> {
                val raw = body.toString(Charsets.UTF_8).trim()
                if (raw.isEmpty()) {
                    writeHttp(400, "application/json", """{"jsonrpc":"2.0","error":{"code":-32700,"message":"Empty body"}}""", headers)
                    return
                }
                val req = runCatching { JSONObject(raw) }.getOrNull()
                if (req == null) {
                    writeHttp(400, "application/json", """{"jsonrpc":"2.0","error":{"code":-32700,"message":"Invalid JSON"}}""", headers)
                    return
                }
                val rpcMethod = req.optString("method")
                val hasId = req.has("id") && !req.isNull("id")
                val idVal = if (hasId) req.get("id") else JSONObject.NULL
                Log.i(TAG, "MCP POST method=$rpcMethod hasId=$hasId")

                // Notifications (e.g. notifications/initialized) must return 202 Accepted with empty body
                if (!hasId) {
                    writeHttp(202, "text/plain", "", headers)
                    return
                }

                val resp = when (rpcMethod) {
                    "initialize" -> {
                        val clientVer = req.optJSONObject("params")?.optString("protocolVersion").orEmpty()
                        val ver = clientVer.ifBlank { "2025-03-26" }
                        ok(idVal, JSONObject().apply {
                            put("protocolVersion", ver)
                            put("capabilities", JSONObject().apply {
                                put("tools", JSONObject())
                            })
                            put("serverInfo", JSONObject().apply {
                                put("name", "agy-phone")
                                put("version", "1.0.0")
                            })
                        })
                    }
                    "ping" -> ok(idVal, JSONObject())
                    "tools/list" -> ok(idVal, JSONObject().apply {
                        put("tools", buildToolDefs())
                    })
                    "tools/call" -> {
                        val params = req.optJSONObject("params") ?: JSONObject()
                        val toolName = params.optString("name")
                        val args = params.optJSONObject("arguments") ?: JSONObject()
                        Log.i(TAG, "MCP tools/call name=$toolName args=${sanitizeArgsForLog(toolName, args)}")
                        val toolResult = runCatching { dispatchTool(toolName, args) }
                            .getOrElse { e -> textResult("ERROR: ${e.message ?: "tool failed"}", isError = true) }
                        ok(idVal, toolResult)
                    }
                    else -> err(idVal, -32601, "Method not found: $rpcMethod")
                }
                writeHttp(200, "application/json", resp.toString(), headers)
            }
            else -> writeHttp(405, "application/json", """{"error":"method not allowed"}""", headers)
        }
    }

    private fun buildToolDefs(): JSONArray {
        val isRoot = AppPrefs(context).executionMode == ExecutionMode.ROOT
        val modeNote = if (isRoot) "Current mode: ROOT (uid=0)." else "Current mode: Standard (non-Root; use Accessibility actions)."
        return JSONArray().apply {
        put(JSONObject().apply {
            put("name", "phone_auto")
            put("description", "FAST autonomous device-control sub-executor ($modeNote). PREFERRED for multi-step UI tasks (opening apps, searching, navigating settings, reading info, filling forms). Runs an isolated ephemeral fast model loop with inline screenshots (completely bypasses media_0.jpg read_file round trips!) and returns ONE compact report. Stops automatically at payment/order/transfer/send/delete/uninstall/CAPTCHA screens returning STATUS: NEED_CONFIRM or BLOCKED. Reuses your existing signed-in account at zero extra cost by default.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("goal", JSONObject().apply {
                        put("type", "string")
                        put("description", "Clear Chinese or English goal describing what to accomplish on the phone.")
                    })
                    put("max_steps", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Optional step limit 1..12 (default 8).")
                    })
                    put("mode", JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray().put("auto").put("tree").put("vision"))
                        put("description", "Perception mode: \"auto\" (default adaptive hybrid: fast tree, attaches inline image only when needed), \"tree\" (UI tree only), or \"vision\" (attach image every step).")
                    })
                    if (isRoot) {
                        put("background", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: run inside a background virtual display without disturbing the main screen (defaults to Settings -> Prefer Background Virtual Display).")
                        })
                        put("mute", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: mute app audio & block audio focus stealing while running on background virtual display (default true).")
                        })
                        put("keep_vd_on_done", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: keep the background virtual display alive after DONE instead of auto-closing and unmuting (default false; set true when finding/opening a seller, item, or page in background for the user to inspect afterwards).")
                        })
                    }
                })
                put("required", JSONArray().put("goal"))
            })
        })
        put(JSONObject().apply {
            put("name", "phone_shot")
            put("description", "Capture the current Android main screen (or background virtual display when background=true in ROOT mode) as a compressed JPEG. $modeNote In ROOT mode with floating overlay open, automatically tries zero-flicker app-layer capture first (TaskLayerCapture) and falls back to full-screen capture if unavailable; pass fullScreen=true only when you need system dialogs/IME/notifications. Use ONLY when phone_tree lacks needed visual details (product photos, icons, canvas/game UI) — prefer phone_tree (~80ms, 1 round trip) for text/prices/lists.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("maxW", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Optional max width in pixels (default 600, range 320..900).")
                    })
                    if (isRoot) {
                        put("appOnly", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: strictly capture underlying app layer omitting floating overlays (uses TaskLayerCapture).")
                        })
                        put("fullScreen", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: force full-screen capture (includes system dialogs/IME/notifications; temporarily hides overlay).")
                        })
                        put("background", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: capture the active background virtual display instead of the main screen.")
                        })
                    }
                })
            })
        })
        put(JSONObject().apply {
            put("name", "phone_tree")
            put("description", "Dump visible interactive Android UI nodes [id] (cx,cy) with labels and flags (~80ms, no image tokens). Prefer this when text labels suffice.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("all", JSONObject().apply {
                        put("type", "boolean")
                        put("description", "Include overlays if true (default false).")
                    })
                    if (isRoot) {
                        put("background", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: read the UI tree from the background virtual display instead of the main screen.")
                        })
                    }
                })
            })
        })
        put(JSONObject().apply {
            put("name", "phone_act")
            put("description", "For multi-step app tasks (2+ actions like open+search+sort), ALWAYS call phone_auto instead of looping phone_act. Execute one or more Android GUI actions in a SINGLE call. Steps: tap <x> <y>, tap-norm <0..1000> <0..1000>, click <node_id>, click-text <label>, click-text-exact <label>, wait-text <label> [timeout_ms], wait-idle [max_ms], swipe <x1> <y1> <x2> <y2> [ms], scroll <up|down|left|right>, scroll-node <up|down> [id], type <utf8 text>, key <back|home|enter|recents|del|wakeup>, open <app>, url <uri>, shortcut <name> [arg] (use \"shortcut list\"), wait <ms>. ALWAYS prefer shortcut + wait-idle/wait-text (NEVER hardcode wait 2000/2500)! Defaults to return_mode=\"tree\" (~38ms + event-driven settle wait).")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("steps", JSONObject().apply {
                        put("type", "array")
                        put("items", JSONObject().apply { put("type", "string") })
                        put("description", "Sequence of steps, e.g. [\"shortcut taobao_search 耳机\", \"wait-text 价格\"] or [\"click-text 搜索\", \"type 6000 C28\", \"key enter\", \"wait-idle\"].")
                    })
                    put("wait_ms", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Optional explicit trailing sleep (omit to use fast event-driven UI settle wait automatically).")
                    })
                    put("return_mode", JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray().put("tree").put("shot").put("none"))
                        put("description", "What to return after actions: \"tree\" (default, fastest — 1 round trip), \"shot\" (JPEG for visual-only UI), or \"none\".")
                    })
                    put("maxW", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Max screenshot width when return_mode=\"shot\" (default 600).")
                    })
                    if (isRoot) {
                        put("appOnly", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: strictly capture underlying app layer without overlays when return_mode=\"shot\".")
                        })
                        put("fullScreen", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: force full-screen capture (for system dialogs/IME/notifications) when return_mode=\"shot\".")
                        })
                        put("background", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: execute steps on a background virtual display without disturbing the main screen.")
                        })
                        put("mute", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Root only: mute app audio & block audio focus stealing on the background virtual display (default true).")
                        })
                    }
                })
                put("required", JSONArray().put("steps"))
            })
        })
        if (isRoot) {
            put(JSONObject().apply {
                put("name", "phone_vd")
                put("description", "Manage the ROOT background virtual display (muted by default with automatic audio restore on stop/to_front/main-screen return).")
                put("inputSchema", JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("action", JSONObject().apply {
                            put("type", "string")
                            put("enum", JSONArray().put("status").put("start").put("stop").put("to_front").put("to_bg"))
                            put("description", "status | start | stop | to_front | to_bg")
                        })
                        put("target", JSONObject().apply {
                            put("type", "string")
                            put("description", "For action=to_bg: app name or package to move from main screen/background into VD (optional; defaults to current main-screen app or last inspected VD app).")
                        })
                        put("mute", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "Mute launched apps & block audio focus stealing when starting (default true).")
                        })
                        put("stop_after", JSONObject().apply {
                            put("type", "boolean")
                            put("description", "For action=to_front: stop the virtual display after handing over the app to the main screen (default true).")
                        })
                    })
                    put("required", JSONArray().put("action"))
                })
            })
        }
        put(JSONObject().apply {
            put("name", "phone_island")
            put("description", "Update the HyperOS Super Island live capsule status/progress text instantly.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("status", JSONObject().apply { put("type", "string") })
                    put("detail", JSONObject().apply { put("type", "string") })
                    put("progress", JSONObject().apply { put("type", "integer") })
                })
                put("required", JSONArray().put("status").put("detail"))
            })
        })
        put(JSONObject().apply {
            put("name", "app_self")
            val cleanCats = if (isRoot) "cache|sessions|accounts|root_env|cli_kernel|all" else "cache|sessions|accounts|cli_kernel|all"
            put("description", "Inspect and control Antigravity itself ($modeNote Live settings, theme/palette/particles, language, model/effort, workspace, proxy, doctor health/permission diagnostics, storage breakdown + dry-run + session disk ranking, cleanup, reset/undo, saved accounts metadata, sessions pin/rename/delete, redacted logs, engine restart/stop/mode switch, open Settings tab, toast). Never returns raw OAuth tokens or API keys.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("action", JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray(listOf("status", "doctor", "set", "reset", "undo", "storage", "sessions-disk", "clean", "accounts", "account", "sessions", "session", "logs", "engine", "ui")))
                        put("description", "Self-control action.")
                    })
                    put("sub", JSONObject().apply {
                        put("type", "string")
                        put("description", "Sub-action for account (switch|delete|logout), session (pin|rename|delete), engine (restart|stop|connect|mode), ui (open-settings|toast).")
                    })
                    put("key", JSONObject().apply {
                        put("type", "string")
                        put("description", "Setting key for action=set (theme|language|workspace|add_dirs|auto_approve|sandbox|proxy|default_agent|gcp_project|gcp_location|dynamic_color|super_island|context_indicator|auto_expand_thinking|auto_keep_accessibility|overlay_conflict|voice_trigger|group_sessions|particle|palette|model|effort|api_key_add|api_key_delete|api_key_select).")
                    })
                    put("value", JSONObject().apply {
                        put("type", "string")
                        put("description", "Value for action=set (or mode normal|root for engine sub=mode).")
                    })
                    put("id", JSONObject().apply {
                        put("type", "string")
                        put("description", "Target account/session/key id.")
                    })
                    put("title", JSONObject().apply {
                        put("type", "string")
                        put("description", "New title for session sub=rename.")
                    })
                    put("pinned", JSONObject().apply {
                        put("type", "boolean")
                        put("description", "Pin state for session sub=pin.")
                    })
                    put("cats", JSONObject().apply {
                        put("type", "string")
                        put("description", "Comma-separated cleanup categories for action=clean ($cleanCats). Never touches /sdcard.")
                    })
                    put("confirm", JSONObject().apply {
                        put("type", "boolean")
                        put("description", "Required true for destructive actions.")
                    })
                    put("dry_run", JSONObject().apply {
                        put("type", "boolean")
                        put("description", "Preview exact estimated freed bytes for action=clean without deleting.")
                    })
                    put("sort", JSONObject().apply {
                        put("type", "string")
                        put("description", "Sort order for sessions-disk: size|age|recent.")
                    })
                    put("limit", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Max items for sessions-disk (default 20).")
                    })
                    put("tab", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Settings tab index 0..6 for ui sub=open-settings.")
                    })
                    put("tail", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Line count for action=logs (default 40).")
                    })
                    put("msg", JSONObject().apply {
                        put("type", "string")
                        put("description", "Toast message for ui sub=toast.")
                    })
                })
                put("required", JSONArray().put("action"))
            })
        })
        put(JSONObject().apply {
            put("name", "phone_sys")
            put(
                "description",
                if (isRoot) {
                    "Cross-OEM Android system control & status (ROOT mode: full direct control without touching screen). Actions: status, flashlight (on|off|toggle), volume (stream=music|ring|alarm|call|notification, percent=0..100 or value=up|down|mute|unmute|<int>), ringer (normal|vibrate|silent), dnd (on|off|priority|alarms|none), brightness (percent=0..100 or value=auto|manual), auto_rotate (on|off), screen_timeout (seconds=15..1800), wifi (on|off), bluetooth (on|off), mobile_data (on|off), airplane (on|off), nfc (on|off), location (on|off), battery_saver (on|off), dark_mode (on|off|auto), lock, alarm (hour,minute,label), timer (seconds,label), calendar (title,start_ms,duration_min), clipboard (sub=get|set,text), open_settings (page=...). SAFETY GATE: airplane on, wifi off, mobile_data off, and lock require confirm=true AFTER asking the user to confirm explicitly."
                } else {
                    "Cross-OEM Android system control & status (Standard mode). Direct actions: status, flashlight (on|off|toggle), volume (stream=music|ring|alarm|call|notification, percent=0..100 or value=up|down|mute|unmute|<int>), ringer (normal|vibrate|silent*), dnd*, brightness*, auto_rotate*, screen_timeout*, alarm, timer, calendar, clipboard (sub=get|set,text), open_settings, lock (Accessibility). (*requires Write Settings or DND Access in Settings -> Permissions). System-locked toggles (wifi/bluetooth/mobile_data/airplane/nfc/location/battery_saver/dark_mode) automatically open the matching system Settings panel instead of calling Root commands. SAFETY GATE: airplane on, wifi off, mobile_data off, and lock require confirm=true AFTER asking the user to confirm explicitly."
                }
            )
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("action", JSONObject().apply {
                        put("type", "string")
                        put("description", "status|flashlight|volume|ringer|dnd|brightness|auto_rotate|screen_timeout|wifi|bluetooth|mobile_data|airplane|nfc|location|battery_saver|dark_mode|lock|alarm|timer|calendar|clipboard|open_settings")
                    })
                    put("value", JSONObject().apply { put("type", "string"); put("description", "Action value such as on|off|toggle|auto|manual|up|down|mute|silent|vibrate|normal.") })
                    put("sub", JSONObject().apply { put("type", "string"); put("description", "Subcommand for clipboard (get|set).") })
                    put("stream", JSONObject().apply { put("type", "string"); put("description", "Audio stream for volume: music|ring|alarm|call|notification.") })
                    put("percent", JSONObject().apply { put("type", "integer"); put("description", "Percentage 0..100 for volume or brightness.") })
                    put("auto", JSONObject().apply { put("type", "boolean"); put("description", "Toggle auto-brightness.") })
                    put("confirm", JSONObject().apply { put("type", "boolean"); put("description", "Required true ONLY after explicit user confirmation for airplane on, wifi off, mobile_data off, or lock.") })
                    put("hour", JSONObject().apply { put("type", "integer"); put("description", "Alarm hour 0..23.") })
                    put("minute", JSONObject().apply { put("type", "integer"); put("description", "Alarm minute 0..59.") })
                    put("seconds", JSONObject().apply { put("type", "integer"); put("description", "Duration in seconds for timer (1..86400) or screen_timeout (15..1800).") })
                    put("label", JSONObject().apply { put("type", "string"); put("description", "Optional label for alarm or timer.") })
                    put("title", JSONObject().apply { put("type", "string"); put("description", "Event title for calendar.") })
                    put("start_ms", JSONObject().apply { put("type", "integer"); put("description", "Event start epoch ms for calendar.") })
                    put("duration_min", JSONObject().apply { put("type", "integer"); put("description", "Event duration in minutes (default 60).") })
                    put("location", JSONObject().apply { put("type", "string"); put("description", "Optional event location.") })
                    put("description", JSONObject().apply { put("type", "string"); put("description", "Optional event description.") })
                    put("all_day", JSONObject().apply { put("type", "boolean"); put("description", "All-day calendar event.") })
                    put("skip_ui", JSONObject().apply { put("type", "boolean"); put("description", "Skip clock UI for alarm/timer (default true).") })
                    put("text", JSONObject().apply { put("type", "string"); put("description", "Text payload for clipboard set.") })
                    put("page", JSONObject().apply { put("type", "string"); put("description", "Settings page key for open_settings.") })
                })
                put("required", JSONArray().put("action"))
            })
        })
        put(JSONObject().apply {
            put("name", "ssh_list_servers")
            put("description", "List enabled SSH servers configured in Settings -> SSH (returns id, name, host, port, username, authType, note). Never exposes passwords, private keys, or passphrases.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject())
            })
        })
        put(JSONObject().apply {
            put("name", "ssh_exec")
            put("description", "Execute a shell command on a configured SSH server via pure-JVM SSH. High-risk/destructive commands (rm -rf, reboot/shutdown, mkfs/dd, DROP TABLE, firewall flush, stopping sshd, etc.) automatically pause for explicit user confirmation on the phone UI before running.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("server", JSONObject().apply {
                        put("type", "string")
                        put("description", "Server id or name from ssh_list_servers.")
                    })
                    put("command", JSONObject().apply {
                        put("type", "string")
                        put("description", "Shell command to execute on the remote server.")
                    })
                    put("timeout_sec", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Optional timeout in seconds (1..300, default 30).")
                    })
                    put("max_output_bytes", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Optional max stdout+stderr bytes returned (1024..262144, default 32768).")
                    })
                })
                put("required", JSONArray().put("server").put("command"))
            })
        })
        put(JSONObject().apply {
            put("name", "ssh_read_file")
            put("description", "Read a UTF-8 text file from a configured SSH server over SFTP.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("server", JSONObject().apply {
                        put("type", "string")
                        put("description", "Server id or name from ssh_list_servers.")
                    })
                    put("path", JSONObject().apply {
                        put("type", "string")
                        put("description", "Remote file path to read (must not contain '..').")
                    })
                    put("max_bytes", JSONObject().apply {
                        put("type", "integer")
                        put("description", "Optional max bytes to read (default 65536).")
                    })
                })
                put("required", JSONArray().put("server").put("path"))
            })
        })
        put(JSONObject().apply {
            put("name", "ssh_write_file")
            put("description", "Write or append UTF-8 text content to a remote file over SFTP. Writing critical system paths (/etc/passwd, /etc/shadow, /etc/sudoers, /etc/ssh/sshd_config, /boot/*) requires explicit user confirmation.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("server", JSONObject().apply {
                        put("type", "string")
                        put("description", "Server id or name from ssh_list_servers.")
                    })
                    put("path", JSONObject().apply {
                        put("type", "string")
                        put("description", "Remote destination file path (must not contain '..').")
                    })
                    put("content", JSONObject().apply {
                        put("type", "string")
                        put("description", "UTF-8 text content to write.")
                    })
                    put("append", JSONObject().apply {
                        put("type", "boolean")
                        put("description", "Append to file instead of overwriting (default false).")
                    })
                })
                put("required", JSONArray().put("server").put("path").put("content"))
            })
        })
        put(JSONObject().apply {
            put("name", "ssh_upload")
            put("description", "Upload a local file from the phone to a configured SSH server over SFTP.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("server", JSONObject().apply {
                        put("type", "string")
                        put("description", "Server id or name from ssh_list_servers.")
                    })
                    put("local_path", JSONObject().apply {
                        put("type", "string")
                        put("description", "Local file path on the phone.")
                    })
                    put("remote_path", JSONObject().apply {
                        put("type", "string")
                        put("description", "Destination file path on the remote server.")
                    })
                })
                put("required", JSONArray().put("server").put("local_path").put("remote_path"))
            })
        })
        put(JSONObject().apply {
            put("name", "ssh_download")
            put("description", "Download a remote file from a configured SSH server to the phone over SFTP.")
            put("inputSchema", JSONObject().apply {
                put("type", "object")
                put("properties", JSONObject().apply {
                    put("server", JSONObject().apply {
                        put("type", "string")
                        put("description", "Server id or name from ssh_list_servers.")
                    })
                    put("remote_path", JSONObject().apply {
                        put("type", "string")
                        put("description", "Source file path on the remote server.")
                    })
                    put("local_path", JSONObject().apply {
                        put("type", "string")
                        put("description", "Destination file path on the phone.")
                    })
                })
                put("required", JSONArray().put("server").put("remote_path").put("local_path"))
            })
        })
    }
    }

    private fun dispatchTool(name: String, args: JSONObject): JSONObject {
        return when (name) {
        "phone_vd" -> {
            if (AppPrefs(context).executionMode != ExecutionMode.ROOT) {
                return textResult("ERROR: phone_vd is only available in ROOT mode.", isError = true)
            }
            val action = args.optString("action", "status").trim().lowercase()
            when (action) {
                "status" -> {
                    val did = server.activeVirtualDisplayId()
                    textResult("VD displayId=$did trusted=${server.isVirtualDisplayTrusted()} muted=${server.isVdMuteEnabled()} mutedPackages=${server.mutedPackageCount()}")
                }
                "start" -> {
                    val mute = args.optBoolean("mute", true)
                    val (okStart, did, err) = server.startOrReuseVirtualDisplay(muteAudio = mute)
                    if (okStart) {
                        textResult("VD_STARTED displayId=$did trusted=${server.isVirtualDisplayTrusted()} muted=${server.isVdMuteEnabled()}")
                    } else {
                        textResult("ERROR: ${err ?: "virtual display start failed"}", isError = true)
                    }
                }
                "stop" -> {
                    server.stopVirtualDisplay()
                    textResult("VD_STOPPED unmuted=true")
                }
                "to_front" -> {
                    val stopAfter = args.optBoolean("stop_after", true)
                    val (okMove, msg) = server.moveVdToFront(stopVd = stopAfter)
                    textResult(if (okMove) msg else "ERROR: $msg", isError = !okMove)
                }
                "to_bg" -> {
                    val target = args.optString("target", "").trim()
                    val mute = args.optBoolean("mute", true)
                    val (okMove, msg) = server.moveTargetToVd(target = target, muteVd = mute)
                    textResult(if (okMove) msg else "ERROR: $msg", isError = !okMove)
                }
                else -> textResult("ERROR: Unknown phone_vd action: $action", isError = true)
            }
        }
        "phone_shot" -> {
            val maxW = args.optInt("maxW", 600).coerceIn(320, 900)
            val appOnly = args.optBoolean("appOnly", false)
            val fullScreen = args.optBoolean("fullScreen", false)
            val background = args.optBoolean("background", false)
            val isRoot = AppPrefs(context).executionMode == ExecutionMode.ROOT
            if ((appOnly || background) && !isRoot) {
                return textResult("ERROR: appOnly/background capture is only available in ROOT mode.", isError = true)
            }
            val targetDisplayId = if (background) {
                val did = server.activeVirtualDisplayId()
                if (did <= 0) return textResult("ERROR: Virtual display is not started. Call phone_vd(action=\"start\") or phone_auto(background=true) first.", isError = true)
                did
            } else 0
            captureInlineShot(maxW = maxW, appOnly = appOnly, forceFullScreen = fullScreen, prefix = "", displayId = targetDisplayId)
        }
        "phone_tree" -> {
            val all = args.optBoolean("all", false)
            val background = args.optBoolean("background", false)
            if (background && AppPrefs(context).executionMode != ExecutionMode.ROOT) {
                return textResult("ERROR: background tree is only available in ROOT mode.", isError = true)
            }
            val targetDisplayId = if (background) {
                val did = server.activeVirtualDisplayId()
                if (did <= 0) return textResult("ERROR: Virtual display is not started. Call phone_vd(action=\"start\") or phone_auto(background=true) first.", isError = true)
                did
            } else 0
            val tree = server.dumpTreeForMcp(all, displayId = targetDisplayId)
            textResult(tree)
        }
        "phone_island" -> {
            val st = args.optString("status", "执行中").ifBlank { "执行中" }
            val dt = args.optString("detail", "正在操控手机").ifBlank { "正在操控手机" }
            val pg = args.optInt("progress", 50).coerceIn(0, 100)
            server.updateIslandForMcp(st, dt, pg)
            textResult("OK island status=$st progress=$pg")
        }
        "app_self" -> AppSelfBridge.handleMcp(context, args)
        "phone_sys" -> SystemControlBridge.handleMcp(context, args)
        "phone_auto" -> {
            val goal = args.optString("goal", "").trim()
            val maxSteps = args.optInt("max_steps", 8).coerceIn(1, 12)
            val mode = args.optString("mode", "auto")
            val prefs = AppPrefs(context)
            val isRoot = prefs.executionMode == ExecutionMode.ROOT
            val useBackground = if (isRoot) {
                if (args.has("background")) args.optBoolean("background", false) else prefs.preferBackgroundVd
            } else false
            val muteVd = args.optBoolean("mute", true)
            val keepVdOnDone = args.optBoolean("keep_vd_on_done", false)
            val report = FastPhoneExecutor.run(
                context = context,
                server = server,
                mcpHandler = this,
                goal = goal,
                maxSteps = maxSteps,
                mode = mode,
                background = useBackground,
                muteVd = muteVd,
                keepVdOnDone = keepVdOnDone
            )
            val isErr = report.startsWith("STATUS: BLOCKED") && report.contains("无法启动")
            textResult(report, isError = isErr)
        }
        "phone_act" -> {
            val stepsArr = args.optJSONArray("steps") ?: JSONArray()
            val returnMode = args.optString("return_mode", "tree").lowercase()
            val hasExplicitWait = args.has("wait_ms")
            val waitMs = args.optInt("wait_ms", if (returnMode == "tree") 250 else 400).coerceIn(0, 5000)
            val maxW = args.optInt("maxW", 600).coerceIn(320, 900)
            val appOnly = args.optBoolean("appOnly", false)
            val fullScreen = args.optBoolean("fullScreen", false)
            val background = args.optBoolean("background", false)
            val muteVd = args.optBoolean("mute", true)
            val isRoot = AppPrefs(context).executionMode == ExecutionMode.ROOT

            if (background && !isRoot) {
                return textResult("ERROR: background execution is only available in ROOT mode.", isError = true)
            }
            val targetDisplayId = if (background) {
                val (okStart, did, err) = server.startOrReuseVirtualDisplay(muteAudio = muteVd)
                if (!okStart || did <= 0) {
                    return textResult("ERROR: ${err ?: "virtual display start failed"}", isError = true)
                }
                did
            } else 0

            if (targetDisplayId == 0) {
                val blockedMsg = server.checkOverlayWarnCloseMsg()
                if (blockedMsg != null && returnMode != "tree") {
                    return textResult(blockedMsg, isError = true)
                }
            }

            val stepList = buildList {
                for (i in 0 until stepsArr.length()) {
                    val s = stepsArr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
            val execRes = executeStepsForExecutor(
                stepList = stepList,
                waitForSettle = (!hasExplicitWait && returnMode != "none"),
                maxSettleMs = if (returnMode == "tree") 700L else 900L,
                displayId = targetDisplayId,
                muteVd = muteVd
            )
            if (hasExplicitWait && waitMs > 0 && stepList.isNotEmpty() && returnMode != "none" && !execRes.lastStepWasWait) {
                Thread.sleep(waitMs.toLong())
            }
            val summary = execRes.logLines.joinToString("\n").ifBlank { "NO_STEPS" }
            when (returnMode) {
                "none" -> textResult(summary)
                "tree" -> textResult("$summary\n=== TREE ===\n${server.dumpTreeForMcp(false, displayId = targetDisplayId)}")
                else -> captureInlineShot(maxW = maxW, appOnly = appOnly, forceFullScreen = fullScreen, prefix = summary + "\n", displayId = targetDisplayId)
            }
        }
        "ssh_list_servers" -> handleSshListServers()
        "ssh_exec" -> handleSshExec(args)
        "ssh_read_file" -> handleSshReadFile(args)
        "ssh_write_file" -> handleSshWriteFile(args)
        "ssh_upload" -> handleSshUpload(args)
        "ssh_download" -> handleSshDownload(args)
        else -> textResult("Unknown tool: $name", isError = true)
        }
    }

    private fun resolveEnabledSshServer(serverRef: String): Pair<SshServerConfig?, JSONObject?> {
        SshClientEngine.init(context)
        val trimmed = serverRef.trim()
        if (trimmed.isEmpty()) {
            return null to textResult("ERROR: Missing required 'server' parameter. Call ssh_list_servers first.", isError = true)
        }
        val config = SshServerStore.getByIdOrName(context, trimmed)
            ?: return null to textResult("ERROR: SSH server not found: '$trimmed'. Call ssh_list_servers to list configured servers.", isError = true)
        if (!config.enabled) {
            return null to textResult("ERROR: SSH server '${config.name}' is currently disabled in Settings -> SSH.", isError = true)
        }
        return config to null
    }

    private fun handleSshListServers(): JSONObject {
        SshClientEngine.init(context)
        val enabledServers = SshServerStore.list(context).filter { it.enabled }
        val arr = JSONArray()
        for (srv in enabledServers) {
            arr.put(SshServerStore.toSanitizedJson(srv))
        }
        val payload = JSONObject().apply {
            put("count", enabledServers.size)
            put("servers", arr)
        }
        return textResult(payload.toString())
    }

    private fun handleSshExec(args: JSONObject): JSONObject {
        val (config, errObj) = resolveEnabledSshServer(args.optString("server", ""))
        if (errObj != null || config == null) return errObj!!

        val command = args.optString("command", "").trim()
        if (command.isEmpty()) {
            return textResult("ERROR: Missing required 'command' parameter.", isError = true)
        }
        val timeoutSec = args.optInt("timeout_sec", 30).coerceIn(1, 300)
        val maxOutputBytes = args.optInt("max_output_bytes", 32_768).coerceIn(1_024, 262_144)

        val danger = assessDangerousSshCommand(command)
        if (danger != null) {
            val req = SshConfirmRequest(
                id = UUID.randomUUID().toString(),
                serverName = config.name,
                host = config.host,
                username = config.username,
                command = command,
                reason = danger.reason
            )
            val approved = runBlocking { SshConfirmBridge.requestConfirmation(req) }
            if (!approved) {
                return textResult(
                    "ERROR: 高危 SSH 命令已被用户拒绝或确认超时，未执行 (${danger.reason})。",
                    isError = true
                )
            }
        }

        val result = runBlocking {
            SshClientEngine.exec(
                config = config,
                command = command,
                timeoutSec = timeoutSec,
                maxOutputBytes = maxOutputBytes
            )
        }
        return result.fold(
            onSuccess = { res ->
                val out = buildString {
                    append("exit_code=").append(res.exitCode)
                    append(" duration_ms=").append(res.durationMs)
                    if (res.truncated) append(" truncated=true")
                    if (res.stdout.isNotEmpty()) {
                        append("\n--- stdout ---\n").append(res.stdout)
                    }
                    if (res.stderr.isNotEmpty()) {
                        append("\n--- stderr ---\n").append(res.stderr)
                    }
                }
                textResult(out, isError = false)
            },
            onFailure = { e ->
                textResult("ERROR: ${e.message ?: "SSH exec failed"}", isError = true)
            }
        )
    }

    private fun handleSshReadFile(args: JSONObject): JSONObject {
        val (config, errObj) = resolveEnabledSshServer(args.optString("server", ""))
        if (errObj != null || config == null) return errObj!!

        val path = args.optString("path", "").trim()
        val maxBytes = args.optInt("max_bytes", 65_536).coerceIn(1, 2_097_152)
        val result = runBlocking { SshClientEngine.readFile(config, path, maxBytes) }
        return result.fold(
            onSuccess = { content -> textResult(content) },
            onFailure = { e -> textResult("ERROR: ${e.message ?: "SSH read_file failed"}", isError = true) }
        )
    }

    private fun handleSshWriteFile(args: JSONObject): JSONObject {
        val (config, errObj) = resolveEnabledSshServer(args.optString("server", ""))
        if (errObj != null || config == null) return errObj!!

        val path = args.optString("path", "").trim()
        if (!args.has("content")) {
            return textResult("ERROR: Missing required 'content' parameter.", isError = true)
        }
        val content = args.optString("content", "")
        val append = args.optBoolean("append", false)

        val sensitive = assessSensitiveRemotePath(path)
        if (sensitive != null) {
            val byteLen = content.toByteArray(Charsets.UTF_8).size
            val req = SshConfirmRequest(
                id = UUID.randomUUID().toString(),
                serverName = config.name,
                host = config.host,
                username = config.username,
                command = "${if (append) "ssh_write_file (append)" else "ssh_write_file (overwrite)"} $path ($byteLen bytes)",
                reason = sensitive.reason
            )
            val approved = runBlocking { SshConfirmBridge.requestConfirmation(req) }
            if (!approved) {
                return textResult(
                    "ERROR: 写入敏感系统路径已被用户拒绝或确认超时，未执行 (${sensitive.reason})。",
                    isError = true
                )
            }
        }

        val result = runBlocking { SshClientEngine.writeFile(config, path, content, append) }
        return result.fold(
            onSuccess = { bytes -> textResult("OK wrote $bytes bytes to $path (append=$append)") },
            onFailure = { e -> textResult("ERROR: ${e.message ?: "SSH write_file failed"}", isError = true) }
        )
    }

    private fun handleSshUpload(args: JSONObject): JSONObject {
        val (config, errObj) = resolveEnabledSshServer(args.optString("server", ""))
        if (errObj != null || config == null) return errObj!!

        val localPath = args.optString("local_path", "").trim()
        val remotePath = args.optString("remote_path", "").trim()
        localTransferBlockedMessage(localPath)?.let { return textResult(it, isError = true) }

        val sensitive = assessSensitiveRemotePath(remotePath)
        if (sensitive != null) {
            val req = SshConfirmRequest(
                id = UUID.randomUUID().toString(),
                serverName = config.name,
                host = config.host,
                username = config.username,
                command = "ssh_upload $localPath -> $remotePath",
                reason = sensitive.reason
            )
            val approved = runBlocking { SshConfirmBridge.requestConfirmation(req) }
            if (!approved) {
                return textResult(
                    "ERROR: 上传覆盖敏感系统路径已被用户拒绝或确认超时，未执行 (${sensitive.reason})。",
                    isError = true
                )
            }
        }

        val result = runBlocking { SshClientEngine.uploadFile(config, localPath, remotePath) }
        return result.fold(
            onSuccess = { bytes -> textResult("OK uploaded $bytes bytes: $localPath -> $remotePath") },
            onFailure = { e -> textResult("ERROR: ${e.message ?: "SSH upload failed"}", isError = true) }
        )
    }

    private fun handleSshDownload(args: JSONObject): JSONObject {
        val (config, errObj) = resolveEnabledSshServer(args.optString("server", ""))
        if (errObj != null || config == null) return errObj!!

        val remotePath = args.optString("remote_path", "").trim()
        val localPath = args.optString("local_path", "").trim()
        localTransferBlockedMessage(localPath)?.let { return textResult(it, isError = true) }
        val result = runBlocking { SshClientEngine.downloadFile(config, remotePath, localPath) }
        return result.fold(
            onSuccess = { bytes -> textResult("OK downloaded $bytes bytes: $remotePath -> $localPath") },
            onFailure = { e -> textResult("ERROR: ${e.message ?: "SSH download failed"}", isError = true) }
        )
    }

    private fun localTransferBlockedMessage(localPath: String): String? {
        if (localPath.isBlank()) return null // engine reports empty-path error
        val pkg = context.packageName
        val dataDirs = buildList {
            runCatching { context.dataDir }.getOrNull()?.let { d ->
                add(d.absolutePath)
                runCatching { add(d.canonicalPath) }
            }
            add("/data/data/$pkg")
            add("/data/user/0/$pkg")
            add("/data/user_de/0/$pkg")
        }.distinct()
        val allowed = buildList {
            dataDirs.forEach { root ->
                add("$root/files/home")
                add("$root/cache")
            }
        }
        val canonical = runCatching { File(localPath).canonicalPath }.getOrDefault(localPath)
        val blocked = isProtectedLocalTransferPath(localPath, dataDirs, allowed) ||
            isProtectedLocalTransferPath(canonical, dataDirs, allowed)
        return if (blocked) {
            "ERROR: local_path points to protected app-private data (credentials, settings, or SSH keys) and cannot be used for SSH transfer: $localPath"
        } else null
    }

    private fun sanitizeArgsForLog(toolName: String, args: JSONObject): String {
        if (!toolName.startsWith("ssh_")) return args.toString()
        val copy = JSONObject()
        args.keys().forEach { k ->
            when (k) {
                // Commands/content may embed inline secrets (e.g. mysql -pXXX); never log them verbatim.
                "content", "command" -> copy.put(k, "<${args.optString(k).length} chars>")
                "password", "privateKey", "passphrase" -> copy.put(k, "[REDACTED]")
                else -> copy.put(k, args.opt(k))
            }
        }
        return copy.toString()
    }

    internal data class ActionExecResult(
        val logLines: List<String>,
        val lastUiSeq: Long,
        val lastStepWasWait: Boolean
    )

    internal fun runAutoForHttp(goal: String, maxSteps: Int = 8, mode: String = "auto"): String {
        return FastPhoneExecutor.run(
            context = context,
            server = server,
            mcpHandler = this,
            goal = goal,
            maxSteps = maxSteps,
            mode = mode
        )
    }

    internal fun executeStepsForExecutor(
        stepList: List<String>,
        waitForSettle: Boolean = true,
        maxSettleMs: Long = 700L,
        displayId: Int = 0,
        muteVd: Boolean = true
    ): ActionExecResult {
        val logLines = mutableListOf<String>()
        val prefs = AppPrefs(context)
        val isRoot = prefs.executionMode == ExecutionMode.ROOT
        val isVd = displayId > 0
        val (sw, sh) = server.getDisplaySizeForMcp(displayId)
        val acc = AgyAccessibilityService.instance

        val needsTouchPt = !isVd && stepList.any { step -> stepOverlapsOverlay(step, sw, sh) }
        val ptActive = if (needsTouchPt && acc != null && prefs.getOverlayConflictMode(prefs.executionMode) == OverlayConflictMode.PASSTHROUGH) {
            acc.setOverlayPassthrough(true, false)
        } else false

        var lastUiSeq = acc?.currentUiEventSeq() ?: 0L
        var pendingLaunchPrevPkg: String? = null
        var stepWasLaunch = false
        var stepWasSearchShortcut = false
        var needSyncVdMute = false
        if (isVd) server.beginVdAiSession()
        try {
            for (rawStep in stepList) {
                lastUiSeq = acc?.currentUiEventSeq() ?: lastUiSeq
                val sp = rawStep.indexOf(' ')
                val cmd = (if (sp < 0) rawStep else rawStep.substring(0, sp)).lowercase()
                val arg = if (sp < 0) "" else rawStep.substring(sp + 1).trim()
                if (cmd == "open" || cmd == "shortcut" || cmd == "url") {
                    pendingLaunchPrevPkg = acc?.currentFocusPackage(displayId)
                    stepWasLaunch = true
                    stepWasSearchShortcut = (cmd == "shortcut" && arg.lowercase().contains("_search"))
                    if (isVd && muteVd) needSyncVdMute = true
                }
                val resLine = when (cmd) {
                    "tap" -> {
                        val parts = arg.split(Regex("\\s+"))
                        val x = parts.getOrNull(0)?.toFloatOrNull() ?: error("invalid tap: $rawStep")
                        val y = parts.getOrNull(1)?.toFloatOrNull() ?: error("invalid tap: $rawStep")
                        if (!isVd) ControlPointerOverlay.showTap(context, x, y)
                        server.execTapForMcp(isRoot, x, y, displayId = displayId)
                        "TAP ${x.toInt()} ${y.toInt()}"
                    }
                    "tap-norm" -> {
                        val parts = arg.split(Regex("\\s+"))
                        val nx = parts.getOrNull(0)?.toFloatOrNull() ?: error("invalid tap-norm: $rawStep")
                        val ny = parts.getOrNull(1)?.toFloatOrNull() ?: error("invalid tap-norm: $rawStep")
                        val px = nx * sw / 1000f
                        val py = ny * sh / 1000f
                        if (!isVd) ControlPointerOverlay.showTap(context, px, py)
                        server.execTapForMcp(isRoot, px, py, displayId = displayId)
                        "TAP_NORM (${nx.toInt()},${ny.toInt()}) -> ${px.toInt()},${py.toInt()}"
                    }
                    "click" -> {
                        val nid = arg.toIntOrNull() ?: error("invalid click id: $rawStep")
                        val service = acc ?: error("Accessibility disabled")
                        val preCenter = service.getNodeCenter(nid, displayId)
                        if (!isVd && preCenter != null) {
                            ControlPointerOverlay.showTap(context, preCenter.first.toFloat(), preCenter.second.toFloat())
                        }
                        val (okClick, detail) = service.clickNode(nid, displayId)
                        if (okClick) {
                            if (isVd && muteVd) needSyncVdMute = true
                            "CLICK [$nid]"
                        } else {
                            val center = preCenter ?: service.getNodeCenter(nid, displayId)
                                ?: error("click [$nid] failed: $detail")
                            val (cx, cy) = center
                            if (!isVd && preCenter == null) {
                                ControlPointerOverlay.showTap(context, cx.toFloat(), cy.toFloat())
                            }
                            if (!isVd && !ptActive &&
                                prefs.getOverlayConflictMode(prefs.executionMode) == OverlayConflictMode.PASSTHROUGH &&
                                server.rectOverlapsOverlay(cx, cy, cx, cy)
                            ) {
                                val tempPt = service.setOverlayPassthrough(true, false)
                                try {
                                    server.execTapForMcp(isRoot, cx.toFloat(), cy.toFloat(), displayId = displayId)
                                } finally {
                                    if (tempPt) service.setOverlayPassthrough(false, false)
                                }
                            } else {
                                if (!isVd) {
                                    val blocked = server.checkOverlayWarnCloseMsg()
                                    if (blocked != null) error(blocked)
                                }
                                server.execTapForMcp(isRoot, cx.toFloat(), cy.toFloat(), displayId = displayId)
                            }
                            if (isVd && muteVd) needSyncVdMute = true
                            "CLICK [$nid] -> TAP $cx,$cy"
                        }
                    }
                    "scroll-node" -> {
                        val parts = arg.split(Regex("\\s+"))
                        val forward = parts.getOrNull(0)?.lowercase() != "up"
                        val nid = parts.getOrNull(1)?.toIntOrNull() ?: -1
                        val service = acc ?: error("Accessibility disabled")
                        if (!isVd) {
                            val (cx, cy) = (if (nid >= 0) service.getNodeCenter(nid, displayId) else null) ?: ((sw / 2) to (sh / 2))
                            ControlPointerOverlay.showSwipe(
                                context,
                                cx.toFloat(),
                                if (forward) cy + 180f else cy - 180f,
                                cx.toFloat(),
                                if (forward) cy - 180f else cy + 180f,
                                280L
                            )
                        }
                        val (okScr, detail) = service.scrollNode(nid, forward, displayId)
                        if (!okScr) error("scroll-node failed: $detail")
                        "SCROLL_NODE ${if (forward) "down" else "up"}"
                    }
                    "swipe" -> {
                        val p = arg.split(Regex("\\s+"))
                        val x1 = p.getOrNull(0)?.toFloatOrNull() ?: error("invalid swipe: $rawStep")
                        val y1 = p.getOrNull(1)?.toFloatOrNull() ?: error("invalid swipe: $rawStep")
                        val x2 = p.getOrNull(2)?.toFloatOrNull() ?: error("invalid swipe: $rawStep")
                        val y2 = p.getOrNull(3)?.toFloatOrNull() ?: error("invalid swipe: $rawStep")
                        val ms = p.getOrNull(4)?.toLongOrNull() ?: 320L
                        if (!isVd) ControlPointerOverlay.showSwipe(context, x1, y1, x2, y2, ms)
                        server.execSwipeForMcp(isRoot, x1, y1, x2, y2, ms, displayId = displayId)
                        "SWIPE ${x1.toInt()},${y1.toInt()}->${x2.toInt()},${y2.toInt()}"
                    }
                    "scroll" -> {
                        val dir = arg.lowercase().ifBlank { "down" }
                        val cx = sw / 2f; val cy = sh / 2f
                        val (x1, y1, x2, y2, ms) = when (dir) {
                            "down" -> listOf(cx, sh * 0.72f, cx, sh * 0.28f, 320f)
                            "up" -> listOf(cx, sh * 0.28f, cx, sh * 0.72f, 320f)
                            "left" -> listOf(sw * 0.82f, cy, sw * 0.18f, cy, 300f)
                            "right" -> listOf(sw * 0.18f, cy, sw * 0.82f, cy, 300f)
                            else -> error("unknown scroll dir: $dir")
                        }
                        if (!isVd) ControlPointerOverlay.showSwipe(context, x1, y1, x2, y2, ms.toLong())
                        server.execSwipeForMcp(isRoot, x1, y1, x2, y2, ms.toLong(), displayId = displayId)
                        "SCROLL $dir"
                    }
                    "type" -> {
                        server.execTypeForMcp(isRoot, arg, displayId = displayId)
                        "TYPED ${arg.take(30)}"
                    }
                    "key" -> {
                        server.execKeyForMcp(isRoot, arg.lowercase(), displayId = displayId)
                        "KEY $arg"
                    }
                    "click-text", "click-text-exact" -> {
                        if (arg.isEmpty()) error("missing text for $cmd")
                        val service = acc ?: error("Accessibility disabled")
                        val exact = cmd == "click-text-exact"
                        val (okClick, labelOrErr, center) = service.clickByText(arg, exact = exact, displayId = displayId)
                        if (center == null) error("$cmd not found: $arg")
                        if (!isVd) ControlPointerOverlay.showTap(context, center.first.toFloat(), center.second.toFloat())
                        if (okClick) {
                            if (isVd && muteVd) needSyncVdMute = true
                            "CLICK_TEXT \"$labelOrErr\""
                        } else {
                            val (cx, cy) = center
                            if (!isVd && !ptActive &&
                                prefs.getOverlayConflictMode(prefs.executionMode) == OverlayConflictMode.PASSTHROUGH &&
                                server.rectOverlapsOverlay(cx, cy, cx, cy)
                            ) {
                                val tempPt = service.setOverlayPassthrough(true, false)
                                try {
                                    server.execTapForMcp(isRoot, cx.toFloat(), cy.toFloat(), displayId = displayId)
                                } finally {
                                    if (tempPt) service.setOverlayPassthrough(false, false)
                                }
                            } else {
                                if (!isVd) {
                                    val blocked = server.checkOverlayWarnCloseMsg()
                                    if (blocked != null) error(blocked)
                                }
                                server.execTapForMcp(isRoot, cx.toFloat(), cy.toFloat(), displayId = displayId)
                            }
                            if (isVd && muteVd) needSyncVdMute = true
                            "CLICK_TEXT \"$labelOrErr\" -> TAP $cx,$cy"
                        }
                    }
                    "wait-text" -> {
                        if (arg.isEmpty()) error("missing text for wait-text")
                        val service = acc ?: error("Accessibility disabled")
                        val lastSp = arg.lastIndexOf(' ')
                        val trailingNum = if (lastSp > 0) arg.substring(lastSp + 1).toLongOrNull() else null
                        val (queryText, timeoutMs) = if (trailingNum != null && trailingNum in 200L..15_000L) {
                            arg.substring(0, lastSp).trim() to trailingNum
                        } else {
                            arg to 3500L
                        }
                        val (found, waited) = service.waitForText(queryText, timeoutMs = timeoutMs, displayId = displayId)
                        if (!found) error("wait-text timed out (${waited}ms): $queryText")
                        "WAIT_TEXT \"$queryText\" (${waited}ms)"
                    }
                    "wait-idle" -> {
                        val service = acc
                        val waited = if (service != null && stepWasLaunch) {
                            val defaultMax = if (stepWasSearchShortcut) 3200L else 2600L
                            val minNodes = if (stepWasSearchShortcut) 6 else 5
                            val launchMax = (arg.toLongOrNull() ?: defaultMax).coerceIn(400L, 4500L)
                            stepWasLaunch = false
                            stepWasSearchShortcut = false
                            service.waitForAppLaunchSettle(
                                sinceSeq = lastUiSeq,
                                prevPackage = pendingLaunchPrevPkg,
                                quietMs = 220L,
                                maxWaitMs = launchMax,
                                initialChangeWaitMs = 1600L,
                                minLabeledNodes = minNodes,
                                displayId = displayId
                            )
                        } else if (service != null) {
                            val maxMs = (arg.toLongOrNull() ?: 900L).coerceIn(150L, 4000L)
                            service.waitForUiSettle(sinceSeq = lastUiSeq, quietMs = 130L, maxWaitMs = maxMs, initialChangeWaitMs = 200L)
                        } else {
                            val maxMs = (arg.toLongOrNull() ?: 900L).coerceIn(150L, 4000L)
                            Thread.sleep(maxMs.coerceAtMost(250L))
                            maxMs.coerceAtMost(250L)
                        }
                        "WAIT_IDLE ${waited}ms"
                    }
                    "url" -> {
                        if (arg.isEmpty()) error("missing uri for url")
                        val (okUrl, info) = server.execOpenUrlForMcp(arg, displayId = displayId, muteVd = muteVd)
                        if (!okUrl) error("url failed: $info")
                        "URL $info"
                    }
                    "shortcut" -> {
                        val sp2 = arg.indexOf(' ')
                        val sName = if (sp2 < 0) arg else arg.substring(0, sp2)
                        val sArg = if (sp2 < 0) "" else arg.substring(sp2 + 1).trim()
                        val (okSc, info) = server.execShortcutForMcp(sName, sArg, displayId = displayId, muteVd = muteVd)
                        if (!okSc) error("shortcut failed: $info")
                        info
                    }
                    "open" -> {
                        val (okOpen, info) = server.execOpenForMcp(arg, displayId = displayId, muteVd = muteVd)
                        if (!okOpen) error("open failed: $info")
                        "OPENED $info"
                    }
                    "wait" -> {
                        val w = (arg.toLongOrNull() ?: 250L).coerceIn(0L, 5000L)
                        if (w > 0L) Thread.sleep(w)
                        "WAIT ${w}ms"
                    }
                    else -> error("Unknown step: $rawStep")
                }
                logLines.add(resLine)
            }
        } finally {
            if (isVd) {
                server.endVdAiSession(settleMs = 400L)
            }
            if (ptActive && acc != null) {
                acc.setOverlayPassthrough(false, false)
            }
        }

        val lastCmd = stepList.lastOrNull()?.lowercase()?.substringBefore(' ').orEmpty()
        val lastStepWasWait = lastCmd == "wait" || lastCmd == "wait-idle" || lastCmd == "wait-text"
        if (waitForSettle && stepList.isNotEmpty() && !lastStepWasWait) {
            if (acc != null && stepWasLaunch) {
                acc.waitForAppLaunchSettle(
                    sinceSeq = lastUiSeq,
                    prevPackage = pendingLaunchPrevPkg,
                    quietMs = 220L,
                    maxWaitMs = if (stepWasSearchShortcut) 3200L else 2600L,
                    initialChangeWaitMs = 1600L,
                    minLabeledNodes = if (stepWasSearchShortcut) 6 else 5,
                    displayId = displayId
                )
            } else if (acc != null) {
                acc.waitForUiSettle(
                    sinceSeq = lastUiSeq,
                    quietMs = 130L,
                    maxWaitMs = maxSettleMs,
                    initialChangeWaitMs = 200L
                )
            } else {
                Thread.sleep(200L)
            }
        }
        if (isVd && muteVd && needSyncVdMute) {
            server.syncActiveVdPackageMute()
        }
        return ActionExecResult(logLines = logLines, lastUiSeq = lastUiSeq, lastStepWasWait = lastStepWasWait)
    }

    private fun stepOverlapsOverlay(rawStep: String, sw: Int, sh: Int): Boolean {
        val sp = rawStep.indexOf(' ')
        val cmd = (if (sp < 0) rawStep else rawStep.substring(0, sp)).lowercase()
        val arg = if (sp < 0) "" else rawStep.substring(sp + 1).trim()
        val p = arg.split(Regex("\\s+"))
        return when (cmd) {
            "tap" -> {
                val x = p.getOrNull(0)?.toIntOrNull() ?: return true
                val y = p.getOrNull(1)?.toIntOrNull() ?: return true
                server.rectOverlapsOverlay(x, y, x, y)
            }
            "tap-norm" -> {
                val nx = p.getOrNull(0)?.toIntOrNull() ?: return true
                val ny = p.getOrNull(1)?.toIntOrNull() ?: return true
                val px = nx * sw / 1000
                val py = ny * sh / 1000
                server.rectOverlapsOverlay(px, py, px, py)
            }
            "swipe" -> {
                val x1 = p.getOrNull(0)?.toIntOrNull() ?: return true
                val y1 = p.getOrNull(1)?.toIntOrNull() ?: return true
                val x2 = p.getOrNull(2)?.toIntOrNull() ?: return true
                val y2 = p.getOrNull(3)?.toIntOrNull() ?: return true
                server.rectOverlapsOverlay(x1, y1, x2, y2)
            }
            "scroll" -> true
            else -> false
        }
    }

    private fun captureInlineShot(
        maxW: Int,
        appOnly: Boolean,
        forceFullScreen: Boolean = false,
        prefix: String,
        displayId: Int = 0
    ): JSONObject {
        val res = server.captureMainJpegBytesForMcp(
            maxW = maxW,
            appOnly = appOnly,
            forceFullScreen = forceFullScreen,
            displayId = displayId
        )
        return res.fold(
            onSuccess = { (jpegBytes, meta) ->
                val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                JSONObject().apply {
                    put("content", JSONArray().apply {
                        put(JSONObject().apply {
                            put("type", "text")
                            put("text", "${prefix}$meta (JPEG ${jpegBytes.size / 1024}KB)")
                        })
                        put(JSONObject().apply {
                            put("type", "image")
                            put("data", b64)
                            put("mimeType", "image/jpeg")
                        })
                    })
                    put("isError", false)
                }
            },
            onFailure = { e ->
                textResult("${prefix}SHOT_ERROR: ${e.message ?: "failed"}", isError = true)
            }
        )
    }

    private fun textResult(text: String, isError: Boolean = false): JSONObject = JSONObject().apply {
        put("content", JSONArray().apply {
            put(JSONObject().apply {
                put("type", "text")
                put("text", text)
            })
        })
        put("isError", isError)
    }

    private fun ok(id: Any, result: JSONObject): JSONObject = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }

    private fun err(id: Any, code: Int, message: String): JSONObject = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id)
        put("error", JSONObject().apply {
            put("code", code)
            put("message", message)
        })
    }

    companion object {
        private const val TAG = "PhoneMcpHandler"
        private const val SESSION_ID = "agy-phone-mcp-1"
    }
}
