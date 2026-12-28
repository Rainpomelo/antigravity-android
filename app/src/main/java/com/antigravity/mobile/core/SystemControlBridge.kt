package com.antigravity.mobile.core

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Cross-OEM Android system control controller shared by:
 * - HTTP endpoint POST /sys (backed by PhoneControlServer, used by `phone-ctl sys`)
 * - MCP tool `phone_sys` (PhoneMcpHandler)
 *
 * Works across HyperOS/MIUI, OneUI, ColorOS, OriginOS, and AOSP/Pixel using standard Android APIs
 * with dynamic stream/brightness scale detection and Root shell upgrades when active.
 * Connectivity-breaking or lock actions (`airplane on`, `wifi off`, `mobile_data off`, `lock`)
 * are hard-gated by server-side `confirm=true` (HTTP 409 CONFIRMATION_REQUIRED otherwise).
 */
object SystemControlBridge {

    @Volatile private var torchCallbackRegistered = false
    @Volatile private var torchCameraId: String? = null
    @Volatile private var torchOn: Boolean? = null

    private fun ensureTorchCallback(context: Context) {
        if (torchCallbackRegistered) return
        synchronized(this) {
            if (torchCallbackRegistered) return
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            val camId = findRearFlashCameraId(cm)
            torchCameraId = camId
            runCatching {
                cm.registerTorchCallback(
                    object : CameraManager.TorchCallback() {
                        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                            if (cameraId == torchCameraId) {
                                torchOn = enabled
                            }
                        }

                        override fun onTorchModeUnavailable(cameraId: String) {
                            if (cameraId == torchCameraId) {
                                torchOn = null
                            }
                        }
                    },
                    Handler(Looper.getMainLooper())
                )
                torchCallbackRegistered = true
            }
        }
    }

    private fun findRearFlashCameraId(cm: CameraManager): String? {
        return runCatching {
            val ids = cm.cameraIdList
            var fallback: String? = null
            for (id in ids) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) return@runCatching id
                if (fallback == null) fallback = id
            }
            fallback
        }.getOrNull()
    }

    fun handleHttp(context: Context, query: Map<String, String>, body: ByteArray): Pair<Int, String> {
        val rawBody = body.toString(StandardCharsets.UTF_8).trim()
        val args = if (rawBody.startsWith("{")) {
            runCatching { JSONObject(rawBody) }.getOrElse { JSONObject() }
        } else {
            JSONObject()
        }
        // Merge query params as fallbacks for CLI callers
        query["action"]?.takeIf { it.isNotBlank() && !args.has("action") }?.let { args.put("action", it) }
        query["sub"]?.takeIf { it.isNotBlank() && !args.has("action") }?.let { args.put("action", it) }
        query["val"]?.takeIf { it.isNotBlank() && !args.has("value") }?.let { args.put("value", it) }
        query["value"]?.takeIf { it.isNotBlank() && !args.has("value") }?.let { args.put("value", it) }
        query["stream"]?.takeIf { it.isNotBlank() && !args.has("stream") }?.let { args.put("stream", it) }
        query["percent"]?.toIntOrNull()?.let { if (!args.has("percent")) args.put("percent", it) }
        query["confirm"]?.let {
            if (!args.has("confirm")) args.put("confirm", it.equals("true", true) || it == "1")
        }
        query["page"]?.takeIf { it.isNotBlank() && !args.has("page") }?.let { args.put("page", it) }
        query["text"]?.takeIf { it.isNotBlank() && !args.has("text") }?.let { args.put("text", it) }
        val (code, obj) = execute(context, args)
        return code to obj.toString()
    }

    fun handleMcp(context: Context, args: JSONObject): JSONObject {
        val (code, obj) = execute(context, args)
        return JSONObject().apply {
            put("content", JSONArray().put(JSONObject().apply {
                put("type", "text")
                put("text", obj.toString())
            }))
            if (code >= 400) put("isError", true)
        }
    }

    private fun execute(context: Context, args: JSONObject): Pair<Int, JSONObject> {
        val rawAction = args.optString("action").ifBlank { args.optString("sub") }.trim().lowercase(Locale.ROOT)
        if (rawAction.isEmpty()) {
            return err(400, "Missing action. Supported: status, flashlight, volume, ringer, dnd, brightness, auto_rotate, screen_timeout, wifi, bluetooth, mobile_data, airplane, nfc, location, battery_saver, dark_mode, lock, alarm, timer, calendar, clipboard, open_settings")
        }
        val rawVal = args.optString("value").ifBlank { args.optString("val") }.trim().lowercase(Locale.ROOT)
        val confirm = args.optBoolean("confirm", false)
        val isRoot = AppPrefs(context).executionMode == ExecutionMode.ROOT

        // Server-side safety confirmation gate for connectivity-breaking or lock actions
        val needsConfirm = when (rawAction) {
            "airplane" -> isOnToken(rawVal)
            "wifi" -> isOffToken(rawVal)
            "mobile_data", "data" -> isOffToken(rawVal)
            "lock", "screen_off" -> true
            else -> false
        }
        if (needsConfirm && !confirm) {
            return 409 to JSONObject().apply {
                put("ok", false)
                put("confirmationRequired", true)
                put("action", rawAction)
                if (rawVal.isNotEmpty()) put("value", rawVal)
                put(
                    "error",
                    "CONFIRMATION_REQUIRED: 该操作会导致断网或锁屏，请先向用户二次确认，用户明确同意后再传 confirm=true 重新调用。"
                )
            }
        }

        return runCatching {
            when (rawAction) {
                "status" -> 200 to buildStatus(context, isRoot)
                "flashlight", "torch" -> handleFlashlight(context, rawVal)
                "volume" -> handleVolume(context, args, rawVal)
                "ringer" -> handleRinger(context, rawVal, isRoot)
                "dnd" -> handleDnd(context, rawVal, isRoot)
                "brightness" -> handleBrightness(context, args, rawVal, isRoot)
                "auto_rotate", "rotate" -> handleAutoRotate(context, rawVal, isRoot)
                "screen_timeout", "timeout" -> handleScreenTimeout(context, args, rawVal, isRoot)
                "wifi" -> handleWifi(context, rawVal, isRoot)
                "bluetooth", "bt" -> handleBluetooth(context, rawVal, isRoot)
                "mobile_data", "data" -> handleMobileData(context, rawVal, isRoot)
                "airplane" -> handleAirplane(context, rawVal, isRoot)
                "nfc" -> handleNfc(context, rawVal, isRoot)
                "location", "gps" -> handleLocation(context, rawVal, isRoot)
                "battery_saver", "power_saver" -> handleBatterySaver(context, rawVal, isRoot)
                "dark_mode", "night_mode" -> handleDarkMode(context, rawVal, isRoot)
                "lock", "screen_off" -> handleLock(context, isRoot)
                "alarm" -> handleAlarm(context, args)
                "timer" -> handleTimer(context, args)
                "calendar" -> handleCalendar(context, args)
                "clipboard" -> handleClipboard(context, args, rawVal)
                "open_settings", "settings" -> handleOpenSettings(context, args.optString("page").ifBlank { rawVal })
                else -> err(400, "Unknown action '$rawAction'")
            }
        }.getOrElse { e ->
            err(500, e.message ?: "System control failed")
        }
    }

    private fun buildStatus(context: Context, isRoot: Boolean): JSONObject {
        ensureTorchCallback(context)
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val camId = torchCameraId ?: cm?.let { findRearFlashCameraId(it) }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0

        val conn = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNet = conn.activeNetwork
        val caps = activeNet?.let { conn.getNetworkCapabilities(it) }
        val wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val cellConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val airplaneMode = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        }.getOrDefault(false)

        val actMgr = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actMgr.getMemoryInfo(memInfo)

        val statFs = StatFs(Environment.getDataDirectory().path)
        val freeGb = (statFs.availableBytes / (1024.0 * 1024.0 * 1024.0) * 10.0).roundToInt() / 10.0
        val totalGb = (statFs.totalBytes / (1024.0 * 1024.0 * 1024.0) * 10.0).roundToInt() / 10.0

        val cr = context.contentResolver
        val brightnessRaw = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(-1)
        val autoBrightness = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1 }.getOrDefault(false)
        val autoRotate = runCatching { Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) == 1 }.getOrDefault(false)
        val timeoutSec = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, 0) / 1000 }.getOrDefault(0)
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val darkMode = nightMask == Configuration.UI_MODE_NIGHT_YES

        val ringerName = when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else -> "normal"
        }
        val dndName = when (nm.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_NONE -> "none"
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "priority"
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> "alarms"
            else -> "off"
        }

        fun streamObj(streamType: Int): JSONObject {
            val cur = am.getStreamVolume(streamType)
            val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
            return JSONObject().apply {
                put("cur", cur)
                put("max", max)
                put("pct", ((cur * 100f) / max).roundToInt())
            }
        }

        return JSONObject().apply {
            put("ok", true)
            put("action", "status")
            put("battery", JSONObject().apply {
                put("level", if (level >= 0) (level * 100) / scale else -1)
                put("charging", charging)
                put("tempC", tempTenths / 10.0)
                put("voltageMv", voltageMv)
            })
            put("audio", JSONObject().apply {
                put("ringerMode", ringerName)
                put("dnd", dndName)
                put("volumes", JSONObject().apply {
                    put("music", streamObj(AudioManager.STREAM_MUSIC))
                    put("ring", streamObj(AudioManager.STREAM_RING))
                    put("alarm", streamObj(AudioManager.STREAM_ALARM))
                    put("call", streamObj(AudioManager.STREAM_VOICE_CALL))
                })
            })
            put("display", JSONObject().apply {
                put("brightnessRaw", brightnessRaw)
                put("autoBrightness", autoBrightness)
                put("autoRotate", autoRotate)
                put("screenTimeoutSec", timeoutSec)
                put("darkMode", darkMode)
            })
            put("connectivity", JSONObject().apply {
                put("wifiConnected", wifiConnected)
                put("cellularConnected", cellConnected)
                put("vpnActive", vpnActive)
                put("airplaneMode", airplaneMode)
            })
            put("torch", JSONObject().apply {
                put("available", camId != null)
                put("on", torchOn ?: JSONObject.NULL)
            })
            put("memory", JSONObject().apply {
                put("availMb", memInfo.availMem / (1024L * 1024L))
                put("totalMb", memInfo.totalMem / (1024L * 1024L))
                put("lowMemory", memInfo.lowMemory)
            })
            put("storage", JSONObject().apply {
                put("freeGb", freeGb)
                put("totalGb", totalGb)
            })
            put("permissions", JSONObject().apply {
                put("isRootMode", isRoot)
                put("canWriteSettings", Settings.System.canWrite(context))
                put("canAccessDnd", nm.isNotificationPolicyAccessGranted)
                put("accessibilityEnabled", DevicePermissionHelper.isAccessibilityEnabled(context))
            })
        }
    }

    private fun handleFlashlight(context: Context, value: String): Pair<Int, JSONObject> {
        ensureTorchCallback(context)
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return err(500, "CameraManager unavailable")
        val camId = torchCameraId ?: findRearFlashCameraId(cm)
            ?: return err(404, "No camera flash hardware available on this device")
        torchCameraId = camId
        val target = when {
            isOnToken(value) -> true
            isOffToken(value) -> false
            value == "toggle" || value.isEmpty() -> !(torchOn ?: false)
            else -> return err(400, "Usage: flashlight on|off|toggle")
        }
        return runCatching {
            cm.setTorchMode(camId, target)
            torchOn = target
            200 to JSONObject().apply {
                put("ok", true)
                put("action", "flashlight")
                put("on", target)
                put("cameraId", camId)
            }
        }.getOrElse { e ->
            err(500, "setTorchMode failed: ${e.message}")
        }
    }

    private fun handleVolume(context: Context, args: JSONObject, rawVal: String): Pair<Int, JSONObject> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streamName = args.optString("stream", "music").trim().lowercase(Locale.ROOT).ifBlank { "music" }
        val streamType = when (streamName) {
            "music", "media" -> AudioManager.STREAM_MUSIC
            "ring", "ringer" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "call", "voice" -> AudioManager.STREAM_VOICE_CALL
            "notification", "notif" -> AudioManager.STREAM_NOTIFICATION
            else -> return err(400, "Unknown stream '$streamName'. Use music|ring|alarm|call|notification")
        }
        val maxVol = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val curVol = am.getStreamVolume(streamType)
        val targetVol = when {
            args.has("percent") -> ((args.optInt("percent").coerceIn(0, 100) * maxVol) / 100f).roundToInt()
            rawVal.endsWith("%") -> {
                val pct = rawVal.dropLast(1).toFloatOrNull() ?: return err(400, "Invalid volume percent: $rawVal")
                ((pct.coerceIn(0f, 100f) * maxVol) / 100f).roundToInt()
            }
            rawVal == "up" -> (curVol + (maxVol / 10f).roundToInt().coerceAtLeast(1)).coerceAtMost(maxVol)
            rawVal == "down" -> (curVol - (maxVol / 10f).roundToInt().coerceAtLeast(1)).coerceAtLeast(0)
            rawVal == "mute" -> 0
            rawVal == "unmute" -> (maxVol * 0.4f).roundToInt().coerceAtLeast(1)
            else -> rawVal.toIntOrNull()?.coerceIn(0, maxVol)
                ?: return err(400, "Usage: volume stream=<music|ring|alarm|call|notification> percent=<0..100> | value=<0..$maxVol|up|down|mute|unmute>")
        }
        am.setStreamVolume(streamType, targetVol, 0)
        val finalVol = am.getStreamVolume(streamType)
        return 200 to JSONObject().apply {
            put("ok", true)
            put("action", "volume")
            put("stream", streamName)
            put("val", finalVol)
            put("max", maxVol)
            put("pct", ((finalVol * 100f) / maxVol).roundToInt())
        }
    }

    private fun handleRinger(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val target = when (value) {
            "normal", "ring", "sound" -> AudioManager.RINGER_MODE_NORMAL
            "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
            "silent", "mute" -> AudioManager.RINGER_MODE_SILENT
            else -> return err(400, "Usage: ringer normal|vibrate|silent")
        }
        if (target == AudioManager.RINGER_MODE_SILENT && !isRoot && !nm.isNotificationPolicyAccessGranted) {
            return missingPerm(
                "dnd_policy",
                "普通模式切换完全静音需要开启「勿扰权限」，请在「设置 → 权限」中授权，或改用 vibrate（震动）"
            )
        }
        if (isRoot && target == AudioManager.RINGER_MODE_SILENT && !nm.isNotificationPolicyAccessGranted) {
            val (rc, out) = runSu("settings put global mode_ringer 0 && cmd audio set-ringer-mode SILENT 2>/dev/null || true")
            return if (rc == 0) okAction("ringer", value) else err(500, out.ifBlank { "Failed to set silent mode" })
        }
        am.ringerMode = target
        return okAction("ringer", value)
    }

    private fun handleDnd(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val (zenCode, filter, dndCmd) = when (value) {
            "on", "enable", "true", "priority" -> Triple(1, NotificationManager.INTERRUPTION_FILTER_PRIORITY, "on")
            "alarms" -> Triple(3, NotificationManager.INTERRUPTION_FILTER_ALARMS, "alarms")
            "none", "total" -> Triple(2, NotificationManager.INTERRUPTION_FILTER_NONE, "on")
            "off", "disable", "false", "all" -> Triple(0, NotificationManager.INTERRUPTION_FILTER_ALL, "off")
            else -> return err(400, "Usage: dnd on|off|priority|alarms|none")
        }
        if (isRoot) {
            val (rc, out) = runSu("cmd notification set_dnd $dndCmd 2>/dev/null || settings put global zen_mode $zenCode")
            return if (rc == 0) okAction("dnd", value) else err(500, out.ifBlank { "DND command failed" })
        }
        if (!nm.isNotificationPolicyAccessGranted) {
            return missingPerm(
                "dnd_policy",
                "普通模式切换勿扰需要开启「勿扰权限」，请在「设置 → 权限」中授权"
            )
        }
        nm.setInterruptionFilter(filter)
        return okAction("dnd", value)
    }

    private fun handleBrightness(context: Context, args: JSONObject, rawVal: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val setAuto = when {
            args.has("auto") -> args.optBoolean("auto")
            rawVal == "auto" -> true
            rawVal == "manual" -> false
            else -> null
        }
        if (setAuto != null && rawVal in listOf("auto", "manual", "") && !args.has("percent")) {
            val modeVal = if (setAuto) 1 else 0
            return if (isRoot) {
                val (rc, out) = runSu("settings put system screen_brightness_mode $modeVal")
                if (rc == 0) okAction("brightness", if (setAuto) "auto" else "manual") else err(500, out)
            } else {
                if (!Settings.System.canWrite(context)) {
                    return missingPerm("write_settings", "普通模式修改屏幕亮度需要开启「修改系统设置」权限，请在「设置 → 权限」中授权")
                }
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, modeVal)
                okAction("brightness", if (setAuto) "auto" else "manual")
            }
        }
        val pct = when {
            args.has("percent") -> args.optInt("percent")
            rawVal.endsWith("%") -> rawVal.dropLast(1).toIntOrNull()
            else -> rawVal.toIntOrNull()
        }?.coerceIn(0, 100) ?: return err(400, "Usage: brightness <0..100|auto|manual>")
        val norm = String.format(Locale.US, "%.2f", pct / 100f)

        return if (isRoot) {
            val int255 = (pct * 255 / 100f).roundToInt().coerceIn(0, 255)
            val (rc, out) = runSu(
                "settings put system screen_brightness_mode 0; " +
                    "(cmd display set-brightness $norm 2>/dev/null || " +
                    "settings put system screen_brightness_float $norm 2>/dev/null || " +
                    "settings put system screen_brightness $int255)"
            )
            if (rc == 0) {
                200 to JSONObject().apply {
                    put("ok", true)
                    put("action", "brightness")
                    put("percent", pct)
                }
            } else err(500, out.ifBlank { "Brightness command failed" })
        } else {
            if (!Settings.System.canWrite(context)) {
                return missingPerm("write_settings", "普通模式修改屏幕亮度需要开启「修改系统设置」权限，请在「设置 → 权限」中授权")
            }
            val cr = context.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            val maxScale = detectMaxBrightnessScale(context)
            val rawTarget = ((pct * maxScale) / 100f).roundToInt().coerceIn(1, maxScale)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, rawTarget)
            200 to JSONObject().apply {
                put("ok", true)
                put("action", "brightness")
                put("percent", pct)
                put("raw", rawTarget)
                put("maxScale", maxScale)
            }
        }
    }

    private fun detectMaxBrightnessScale(context: Context): Int {
        val sysRes = context.resources
        val resId = sysRes.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        val cfgMax = if (resId > 0) runCatching { sysRes.getInteger(resId) }.getOrDefault(255) else 255
        val cur = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        }.getOrDefault(128)
        return maxOf(255, cfgMax, cur)
    }

    private fun handleAutoRotate(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val on = parseOnOff(value) ?: return err(400, "Usage: auto_rotate on|off")
        val v = if (on) 1 else 0
        return if (isRoot) {
            val (rc, out) = runSu("settings put system accelerometer_rotation $v")
            if (rc == 0) okAction("auto_rotate", if (on) "on" else "off") else err(500, out)
        } else {
            if (!Settings.System.canWrite(context)) {
                return missingPerm("write_settings", "普通模式切换自动旋转需要开启「修改系统设置」权限，请在「设置 → 权限」中授权")
            }
            Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, v)
            okAction("auto_rotate", if (on) "on" else "off")
        }
    }

    private fun handleScreenTimeout(context: Context, args: JSONObject, rawVal: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val sec = when {
            args.has("seconds") -> args.optInt("seconds")
            else -> rawVal.removeSuffix("s").toIntOrNull()
        }?.coerceIn(15, 1800) ?: return err(400, "Usage: screen_timeout <15..1800 seconds>")
        val ms = sec * 1000
        return if (isRoot) {
            val (rc, out) = runSu("settings put system screen_off_timeout $ms")
            if (rc == 0) {
                200 to JSONObject().apply {
                    put("ok", true)
                    put("action", "screen_timeout")
                    put("seconds", sec)
                }
            } else err(500, out)
        } else {
            if (!Settings.System.canWrite(context)) {
                return missingPerm("write_settings", "普通模式修改熄屏时间需要开启「修改系统设置」权限，请在「设置 → 权限」中授权")
            }
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
            200 to JSONObject().apply {
                put("ok", true)
                put("action", "screen_timeout")
                put("seconds", sec)
            }
        }
    }

    private fun handleWifi(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val on = parseOnOff(value) ?: return err(400, "Usage: wifi on|off")
        if (isRoot) {
            val (rc, out) = runSu("/system/bin/svc wifi ${if (on) "enable" else "disable"}")
            return if (rc == 0) okAction("wifi", if (on) "on" else "off") else err(500, out)
        }
        val intents = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            listOf(Intent(Settings.Panel.ACTION_WIFI), Intent(Settings.ACTION_WIFI_SETTINGS))
        } else {
            listOf(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
        return openSettingsFallback(context, "wifi", if (on) "on" else "off", intents, "opened_settings_panel")
    }

    private fun handleBluetooth(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val on = parseOnOff(value) ?: return err(400, "Usage: bluetooth on|off")
        if (isRoot) {
            val op = if (on) "enable" else "disable"
            val (rc, out) = runSu("/system/bin/svc bluetooth $op 2>/dev/null || /system/bin/cmd bluetooth_manager $op")
            return if (rc == 0) okAction("bluetooth", if (on) "on" else "off") else err(500, out)
        }
        return openSettingsFallback(
            context,
            "bluetooth",
            if (on) "on" else "off",
            listOf(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)),
            "opened_settings"
        )
    }

    private fun handleMobileData(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val on = parseOnOff(value) ?: return err(400, "Usage: mobile_data on|off")
        if (isRoot) {
            val (rc, out) = runSu("/system/bin/svc data ${if (on) "enable" else "disable"}")
            return if (rc == 0) okAction("mobile_data", if (on) "on" else "off") else err(500, out)
        }
        val intents = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            listOf(
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY),
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
                Intent(Settings.ACTION_WIRELESS_SETTINGS)
            )
        } else {
            listOf(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
        return openSettingsFallback(context, "mobile_data", if (on) "on" else "off", intents, "opened_settings_panel")
    }

    private fun handleAirplane(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val on = parseOnOff(value) ?: return err(400, "Usage: airplane on|off")
        if (isRoot) {
            val op = if (on) "enable" else "disable"
            val flag = if (on) 1 else 0
            val (rc, out) = runSu(
                "/system/bin/cmd connectivity airplane-mode $op 2>/dev/null || " +
                    "(/system/bin/settings put global airplane_mode_on $flag && am broadcast -a android.intent.action.AIRPLANE_MODE --ez state $on)"
            )
            return if (rc == 0) okAction("airplane", if (on) "on" else "off") else err(500, out)
        }
        return openSettingsFallback(
            context,
            "airplane",
            if (on) "on" else "off",
            listOf(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)),
            "opened_settings"
        )
    }

    private fun handleNfc(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val on = parseOnOff(value) ?: return err(400, "Usage: nfc on|off")
        if (isRoot) {
            val op = if (on) "enable" else "disable"
            val (rc, out) = runSu("/system/bin/svc nfc $op 2>/dev/null || /system/bin/cmd nfc $op")
            return if (rc == 0) okAction("nfc", if (on) "on" else "off") else err(500, out)
        }
        return openSettingsFallback(
            context,
            "nfc",
            if (on) "on" else "off",
            listOf(Intent(Settings.ACTION_NFC_SETTINGS), Intent(Settings.ACTION_WIRELESS_SETTINGS)),
            "opened_settings"
        )
    }

    private fun handleLocation(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val on = parseOnOff(value) ?: return err(400, "Usage: location on|off")
        if (isRoot) {
            val mode = if (on) 3 else 0
            val (rc, out) = runSu(
                "/system/bin/cmd location set-location-enabled $on 2>/dev/null || /system/bin/settings put secure location_mode $mode"
            )
            return if (rc == 0) okAction("location", if (on) "on" else "off") else err(500, out)
        }
        return openSettingsFallback(
            context,
            "location",
            if (on) "on" else "off",
            listOf(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)),
            "opened_settings"
        )
    }

    private fun handleBatterySaver(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val on = parseOnOff(value) ?: return err(400, "Usage: battery_saver on|off")
        if (isRoot) {
            val v = if (on) 1 else 0
            val (rc, out) = runSu(
                "/system/bin/cmd power set-mode $v 2>/dev/null || /system/bin/settings put global low_power $v"
            )
            return if (rc == 0) okAction("battery_saver", if (on) "on" else "off") else err(500, out)
        }
        return openSettingsFallback(
            context,
            "battery_saver",
            if (on) "on" else "off",
            listOf(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), Intent(Settings.ACTION_SETTINGS)),
            "opened_settings"
        )
    }

    private fun handleDarkMode(context: Context, value: String, isRoot: Boolean): Pair<Int, JSONObject> {
        val mode = when (value) {
            "on", "yes", "dark", "enable", "true" -> "yes"
            "off", "no", "light", "disable", "false" -> "no"
            "auto", "system" -> "auto"
            else -> return err(400, "Usage: dark_mode on|off|auto")
        }
        if (isRoot) {
            val (rc, out) = runSu("/system/bin/cmd uimode night $mode")
            return if (rc == 0) okAction("dark_mode", value) else err(500, out)
        }
        return openSettingsFallback(
            context,
            "dark_mode",
            value,
            listOf(Intent(Settings.ACTION_DISPLAY_SETTINGS)),
            "opened_settings"
        )
    }

    private fun handleLock(context: Context, isRoot: Boolean): Pair<Int, JSONObject> {
        if (isRoot) {
            val (rc, out) = runSu("/system/bin/input keyevent 223")
            return if (rc == 0) okAction("lock", "done") else err(500, out)
        }
        val acc = AgyAccessibilityService.instance
            ?: return missingPerm("accessibility", "普通模式锁屏需要开启无障碍服务")
        val ok = runCatching { acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false)
        return if (ok) okAction("lock", "done") else err(500, "GLOBAL_ACTION_LOCK_SCREEN failed")
    }

    private fun handleAlarm(context: Context, args: JSONObject): Pair<Int, JSONObject> {
        val hour = args.optInt("hour", -1)
        val minute = args.optInt("minute", -1)
        if (hour !in 0..23 || minute !in 0..59) {
            return err(400, "Usage: alarm hour=<0..23> minute=<0..59> [label=...] [skip_ui=true]")
        }
        val label = args.optString("label").trim()
        val skipUi = args.optBoolean("skip_ui", true)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            if (label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, skipUi)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { context.startActivity(intent); true }.getOrDefault(false)
        return if (launched) {
            200 to JSONObject().apply {
                put("ok", true)
                put("action", "alarm")
                put("hour", hour)
                put("minute", minute)
                if (label.isNotEmpty()) put("label", label)
            }
        } else err(500, "No clock app handles ACTION_SET_ALARM")
    }

    private fun handleTimer(context: Context, args: JSONObject): Pair<Int, JSONObject> {
        val seconds = args.optInt("seconds", -1)
        if (seconds !in 1..86400) {
            return err(400, "Usage: timer seconds=<1..86400> [label=...] [skip_ui=true]")
        }
        val label = args.optString("label").trim()
        val skipUi = args.optBoolean("skip_ui", true)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            if (label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, skipUi)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { context.startActivity(intent); true }.getOrDefault(false)
        return if (launched) {
            200 to JSONObject().apply {
                put("ok", true)
                put("action", "timer")
                put("seconds", seconds)
                if (label.isNotEmpty()) put("label", label)
            }
        } else err(500, "No clock app handles ACTION_SET_TIMER")
    }

    private fun handleCalendar(context: Context, args: JSONObject): Pair<Int, JSONObject> {
        val title = args.optString("title").trim()
        if (title.isEmpty()) return err(400, "Usage: calendar title=<...> start_ms=<epoch_ms> [duration_min=60]")
        val startMs = when {
            args.has("start_ms") && args.optLong("start_ms") > 0L -> args.optLong("start_ms")
            args.optString("start_iso").isNotBlank() -> {
                val iso = args.optString("start_iso").trim()
                runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }
                    .getOrElse { runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(0L) }
            }
            else -> System.currentTimeMillis() + 3600_000L
        }
        val durationMin = args.optInt("duration_min", 60).coerceIn(5, 1440)
        val endMs = args.optLong("end_ms", startMs + durationMin * 60_000L).coerceAtLeast(startMs + 60_000L)
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, args.optBoolean("all_day", false))
            args.optString("location").takeIf { it.isNotBlank() }?.let { putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
            args.optString("description").takeIf { it.isNotBlank() }?.let { putExtra(CalendarContract.Events.DESCRIPTION, it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { context.startActivity(intent); true }.getOrDefault(false)
        return if (launched) {
            200 to JSONObject().apply {
                put("ok", true)
                put("action", "calendar")
                put("title", title)
                put("startMs", startMs)
                put("endMs", endMs)
            }
        } else err(500, "No calendar app handles ACTION_INSERT")
    }

    private fun handleClipboard(context: Context, args: JSONObject, rawVal: String): Pair<Int, JSONObject> {
        val sub = args.optString("sub").ifBlank { rawVal }.trim().lowercase(Locale.ROOT)
        val latch = CountDownLatch(1)
        var result: Pair<Int, JSONObject>? = null
        Handler(Looper.getMainLooper()).post {
            result = runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                when (sub) {
                    "get", "read", "" -> {
                        val clip = cm.primaryClip
                        val text = if (clip != null && clip.itemCount > 0) {
                            clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
                        } else ""
                        200 to JSONObject().apply {
                            put("ok", true)
                            put("action", "clipboard")
                            put("sub", "get")
                            put("text", text)
                        }
                    }
                    "set", "write", "copy" -> {
                        val txt = args.optString("text")
                        cm.setPrimaryClip(ClipData.newPlainText("antigravity", txt))
                        200 to JSONObject().apply {
                            put("ok", true)
                            put("action", "clipboard")
                            put("sub", "set")
                            put("length", txt.length)
                        }
                    }
                    else -> err(400, "Usage: clipboard sub=<get|set> [text=...]")
                }
            }.getOrElse { e -> err(500, e.message ?: "Clipboard error") }
            latch.countDown()
        }
        latch.await(1500L, TimeUnit.MILLISECONDS)
        return result ?: err(500, "Clipboard timed out")
    }

    private fun handleOpenSettings(context: Context, page: String): Pair<Int, JSONObject> {
        val key = page.trim().lowercase(Locale.ROOT).ifBlank { "main" }
        val action = when (key) {
            "main", "settings" -> Settings.ACTION_SETTINGS
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth", "bt" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "screen" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "audio" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "location", "gps" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "nfc" -> Settings.ACTION_NFC_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "dnd" -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            "date", "time" -> Settings.ACTION_DATE_SETTINGS
            "developer" -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
            "security" -> Settings.ACTION_SECURITY_SETTINGS
            "language" -> Settings.ACTION_LOCALE_SETTINGS
            "data" -> Settings.ACTION_DATA_ROAMING_SETTINGS
            "hotspot" -> Settings.ACTION_WIRELESS_SETTINGS
            "write_settings" -> Settings.ACTION_MANAGE_WRITE_SETTINGS
            else -> return err(400, "Unknown settings page '$key'")
        }
        val intent = Intent(action).apply {
            if (action == Settings.ACTION_MANAGE_WRITE_SETTINGS) {
                data = android.net.Uri.parse("package:${context.packageName}")
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { context.startActivity(intent); true }.getOrDefault(false)
        return if (launched) okAction("open_settings", key) else err(500, "Unable to open settings page '$key'")
    }

    private fun openSettingsFallback(
        context: Context,
        action: String,
        requested: String,
        candidates: List<Intent>,
        fallbackKind: String
    ): Pair<Int, JSONObject> {
        for (i in candidates) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching { context.startActivity(i); true }.getOrDefault(false)
            if (ok) {
                return 200 to JSONObject().apply {
                    put("ok", true)
                    put("action", action)
                    put("requested", requested)
                    put("fallback", fallbackKind)
                    put("message", "普通模式无法静默切换此系统开关，已为你打开对应系统设置面板，可配合无障碍点击切换。")
                }
            }
        }
        return err(500, "No settings activity available for $action")
    }

    private fun okAction(action: String, value: String): Pair<Int, JSONObject> =
        200 to JSONObject().apply {
            put("ok", true)
            put("action", action)
            put("val", value)
        }

    private fun missingPerm(permId: String, msg: String): Pair<Int, JSONObject> =
        403 to JSONObject().apply {
            put("ok", false)
            put("missingPermission", permId)
            put("error", msg)
        }

    private fun err(code: Int, msg: String): Pair<Int, JSONObject> =
        code to JSONObject().apply {
            put("ok", false)
            put("error", msg)
        }

    private fun isOnToken(v: String): Boolean = v in setOf("on", "1", "true", "enable", "yes")
    private fun isOffToken(v: String): Boolean = v in setOf("off", "0", "false", "disable", "no")
    private fun parseOnOff(v: String): Boolean? = when {
        isOnToken(v) -> true
        isOffToken(v) -> false
        else -> null
    }

    private fun runSu(cmd: String, timeoutMs: Long = 5000L): Pair<Int, String> {
        return runCatching {
            val proc = ProcessBuilder("/system/bin/su", "-c", cmd).redirectErrorStream(true).start()
            val reader = BufferedReader(InputStreamReader(proc.inputStream, StandardCharsets.UTF_8))
            val sb = StringBuilder()
            val readThread = Thread {
                runCatching {
                    val buf = CharArray(1024)
                    var n: Int
                    while (reader.read(buf).also { n = it } >= 0) {
                        sb.append(buf, 0, n)
                    }
                }
            }.also { it.start() }
            val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return@runCatching -1 to "Root command timed out"
            }
            readThread.join(300L)
            proc.exitValue() to sb.toString().trim()
        }.getOrElse { e ->
            -1 to (e.message ?: "su failed")
        }
    }
}
