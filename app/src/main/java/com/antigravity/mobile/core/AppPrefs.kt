package com.antigravity.mobile.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CapsuleAnchor(
    val isCustom: Boolean = false,
    val centerAligned: Boolean = true,
    val xFraction: Float = 0.5f,
    val yPx: Int = -1
)

enum class ExecutionMode(val label: String) {
    NORMAL("普通"),
    ROOT("ROOT");
    fun label(isEn: Boolean): String = if (isEn && this == NORMAL) "Standard" else label
}

enum class ThemeMode(val label: String) {
    DARK("深色"),
    LIGHT("浅色"),
    SYSTEM("跟随系统");
    fun label(isEn: Boolean): String = if (!isEn) label else when (this) {
        DARK -> "Dark"
        LIGHT -> "Light"
        SYSTEM -> "System"
    }
}

enum class ParticleScope(val label: String) {
    OFF("关闭"),
    WELCOME_ONLY("仅欢迎主页"),
    ALL_CHAT("主页 + 对话");
    fun label(isEn: Boolean): String = if (!isEn) label else when (this) {
        OFF -> "Off"
        WELCOME_ONLY -> "Home Only"
        ALL_CHAT -> "Home + Chat"
    }
}

enum class OverlayConflictMode(val label: String, val shortHint: String) {
    WARN_CLOSE("提示关闭", "浮窗开着时提示 AI 请你关闭，并拦住普通截图/坐标操作"),
    PASSTHROUGH("穿透避让", "无需关闭浮窗，点击/截图瞬间自动穿透或透视底层画面");
    fun label(isEn: Boolean): String = if (!isEn) label else when (this) {
        WARN_CLOSE -> "Ask to Close"
        PASSTHROUGH -> "Pass-through"
    }
    fun shortHint(isEn: Boolean): String = if (!isEn) shortHint else when (this) {
        WARN_CLOSE -> "Ask you to close the overlay when open and block plain taps/shots"
        PASSTHROUGH -> "Temporarily pass through the overlay during taps and screenshots"
    }
}

enum class VoiceTriggerMode(val label: String, val shortHint: String) {
    HOLD_TO_TALK("按住说话", "按住麦克风说话，松开发送，上滑取消"),
    TAP_TO_TOGGLE("点击开始/发送", "点一下开始录音，再点一下发送");
    fun label(isEn: Boolean): String = if (!isEn) label else when (this) {
        HOLD_TO_TALK -> "Hold to Talk"
        TAP_TO_TOGGLE -> "Tap to Record"
    }
    fun shortHint(isEn: Boolean): String = if (!isEn) shortHint else when (this) {
        HOLD_TO_TALK -> "Hold mic to record, release to send, slide up to cancel"
        TAP_TO_TOGGLE -> "Tap once to start recording, tap again to send"
    }
}

data class ParticleBackgroundConfig(
    val scope: ParticleScope = ParticleScope.WELCOME_ONLY,
    val presetId: String = "official",
    val color1Argb: Long = 0L,
    val color2Argb: Long = 0L,
    val color3Argb: Long = 0L,
    val chatAlpha: Float = 0.42f,
    val showInOverlay: Boolean = false
)

data class ModeColorPalette(
    val presetId: String = "default",
    val accentArgb: Long = 0L,
    val bgArgb: Long = 0L,
    val surfaceArgb: Long = 0L
) {
    val isDefault: Boolean
        get() = presetId == "default" && accentArgb == 0L && bgArgb == 0L && surfaceArgb == 0L
}

data class PersistedElicitationStep(
    val toolCallId: String,
    val title: String,
    val status: String,
    val input: String,
    val output: String,
    val assistantIndex: Int,
    val blockIndex: Int = -1,
    val afterAskToolHint: String = "",
    val timestampMs: Long = 0L
)

data class SavedApiKeyEntry(
    val id: String,
    val name: String,
    val key: String
)

data class SavedGoogleAccount(
    val id: String,
    val email: String,
    val displayName: String,
    val tierName: String = "",
    val avatarUrl: String = "",
    val lastUsedMs: Long = 0L
)

class AppPrefs(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("agy_mobile_prefs", Context.MODE_PRIVATE)

    var executionMode: ExecutionMode
        get() = runCatching {
            ExecutionMode.valueOf(prefs.getString("execution_mode", ExecutionMode.NORMAL.name)!!)
        }.getOrDefault(ExecutionMode.NORMAL)
        set(value) {
            val editor = prefs.edit().putString("execution_mode", value.name)
            if (value == ExecutionMode.ROOT) {
                editor.putBoolean("has_used_root_mode", true)
            }
            editor.commit()
        }

    var hasUsedRootMode: Boolean
        get() = prefs.getBoolean("has_used_root_mode", false) || executionMode == ExecutionMode.ROOT
        set(value) = prefs.edit().putBoolean("has_used_root_mode", value).apply()

    var workspaceCwd: String
        get() = prefs.getString("workspace_cwd", "/sdcard") ?: "/sdcard"
        set(value) = prefs.edit().putString("workspace_cwd", value.trim().ifEmpty { "/sdcard" }).apply()

    var autoApprovePermissions: Boolean
        get() = prefs.getBoolean("auto_approve", true)
        set(value) = prefs.edit().putBoolean("auto_approve", value).apply()

    var enableTerminalSandbox: Boolean
        get() = prefs.getBoolean("enable_terminal_sandbox", false)
        set(value) = prefs.edit().putBoolean("enable_terminal_sandbox", value).apply()

    var proxyUrl: String
        get() = prefs.getString("proxy_url", "") ?: ""
        set(value) = prefs.edit().putString("proxy_url", value.trim()).apply()

    var apiKey: String
        get() = prefs.getString("api_key", "") ?: ""
        set(value) = prefs.edit().putString("api_key", value.trim()).apply()

    var fastControlUseDirectApi: Boolean
        get() = prefs.getBoolean("fast_control_use_direct_api", false)
        set(value) = prefs.edit().putBoolean("fast_control_use_direct_api", value).apply()

    var fastControlModel: String
        get() = prefs.getString("fast_control_model", "") ?: ""
        set(value) = prefs.edit().putString("fast_control_model", value.trim()).apply()

    var fastControlDirectApiModel: String
        get() = prefs.getString("fast_control_direct_api_model", "") ?: ""
        set(value) = prefs.edit().putString("fast_control_direct_api_model", value.trim()).apply()

    var liveVoiceFullDuplex: Boolean
        get() = prefs.getBoolean("live_voice_full_duplex", true)
        set(value) = prefs.edit().putBoolean("live_voice_full_duplex", value).apply()

    var liveVoicePrewarm: Boolean
        get() = prefs.getBoolean("live_voice_prewarm", true)
        set(value) = prefs.edit().putBoolean("live_voice_prewarm", value).apply()

    var liveVoiceSpeaker: String
        get() = prefs.getString("live_voice_speaker", "Fola") ?: "Fola"
        set(value) = prefs.edit().putString("live_voice_speaker", value.trim().ifEmpty { "Fola" }).apply()

    var showControlPointer: Boolean
        get() = prefs.getBoolean("show_control_pointer", true)
        set(value) = prefs.edit().putBoolean("show_control_pointer", value).apply()

    var preferBackgroundVd: Boolean
        get() = prefs.getBoolean("prefer_background_vd", false)
        set(value) = prefs.edit().putBoolean("prefer_background_vd", value).apply()

    var vdMutedPackages: Set<String>
        get() = prefs.getStringSet("vd_muted_packages", emptySet())?.toSet().orEmpty()
        set(value) {
            // Synchronous commit so muted package tracking survives hard process kills for startup self-healing.
            prefs.edit().putStringSet("vd_muted_packages", value.toSet()).commit()
        }

    var themeMode: ThemeMode
        get() = runCatching {
            ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.DARK.name)!!)
        }.getOrDefault(ThemeMode.DARK)
        set(value) = prefs.edit().putString("theme_mode", value.name).apply()

    var appLanguage: AppLanguage
        get() = AppLanguage.fromCode(prefs.getString("app_language", AppLanguage.SYSTEM.code))
        set(value) = prefs.edit().putString("app_language", value.code).apply()

    var defaultAgent: String
        get() = prefs.getString("default_agent", "") ?: ""
        set(value) = prefs.edit().putString("default_agent", value.trim()).apply()

    var additionalDirectories: List<String>
        get() = (prefs.getString("additional_dirs", "") ?: "")
            .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
        set(value) = prefs.edit().putString("additional_dirs", value.joinToString("\n")).apply()

    var gcpProject: String
        get() = prefs.getString("gcp_project", "") ?: ""
        set(value) = prefs.edit().putString("gcp_project", value.trim()).apply()

    var gcpLocation: String
        get() = prefs.getString("gcp_location", "global") ?: "global"
        set(value) = prefs.edit().putString("gcp_location", value.trim().ifEmpty { "global" }).apply()

    var useDynamicColor: Boolean
        get() = prefs.getBoolean("use_dynamic_color", false)
        set(value) = prefs.edit().putBoolean("use_dynamic_color", value).apply()

    var alwaysShowSuperIsland: Boolean
        get() = prefs.getBoolean("always_show_super_island", false)
        set(value) = prefs.edit().putBoolean("always_show_super_island", value).apply()

    var alwaysShowFloatingCapsule: Boolean
        get() = prefs.getBoolean("always_show_floating_capsule", false)
        set(value) = prefs.edit().putBoolean("always_show_floating_capsule", value).apply()

    fun getCapsuleAnchor(landscape: Boolean): CapsuleAnchor {
        val sfx = if (landscape) "land" else "port"
        val isCustom = prefs.getBoolean("capsule_anchor_custom_$sfx", false)
        if (!isCustom) return CapsuleAnchor()
        return CapsuleAnchor(
            isCustom = true,
            centerAligned = prefs.getBoolean("capsule_anchor_center_$sfx", true),
            xFraction = prefs.getFloat("capsule_anchor_x_frac_$sfx", 0.5f).coerceIn(0f, 1f),
            yPx = prefs.getInt("capsule_anchor_y_px_$sfx", -1)
        )
    }

    fun setCapsuleAnchor(landscape: Boolean, anchor: CapsuleAnchor) {
        val sfx = if (landscape) "land" else "port"
        prefs.edit()
            .putBoolean("capsule_anchor_custom_$sfx", anchor.isCustom)
            .putBoolean("capsule_anchor_center_$sfx", anchor.centerAligned)
            .putFloat("capsule_anchor_x_frac_$sfx", anchor.xFraction.coerceIn(0f, 1f))
            .putInt("capsule_anchor_y_px_$sfx", anchor.yPx)
            .apply()
    }

    fun clearCapsuleAnchor(landscape: Boolean) {
        val sfx = if (landscape) "land" else "port"
        prefs.edit()
            .putBoolean("capsule_anchor_custom_$sfx", false)
            .putBoolean("capsule_anchor_center_$sfx", true)
            .putFloat("capsule_anchor_x_frac_$sfx", 0.5f)
            .putInt("capsule_anchor_y_px_$sfx", -1)
            .apply()
    }

    var showContextIndicator: Boolean
        get() = prefs.getBoolean("show_context_indicator", true)
        set(value) = prefs.edit().putBoolean("show_context_indicator", value).apply()

    var autoExpandThinking: Boolean
        get() = prefs.getBoolean("auto_expand_thinking", false)
        set(value) = prefs.edit().putBoolean("auto_expand_thinking", value).apply()

    var autoKeepAccessibility: Boolean
        get() = prefs.getBoolean("auto_keep_accessibility", true)
        set(value) = prefs.edit().putBoolean("auto_keep_accessibility", value).apply()

    var learnedInlineMediaLimitMb: Int
        get() = prefs.getInt("learned_inline_media_limit_mb", 0)
        set(value) = prefs.edit().putInt("learned_inline_media_limit_mb", value).apply()

    @Suppress("UNUSED_PARAMETER")
    fun getOverlayConflictMode(mode: ExecutionMode): OverlayConflictMode {
        return OverlayConflictMode.PASSTHROUGH
    }

    fun setOverlayConflictMode(mode: ExecutionMode, value: OverlayConflictMode) {
        val key = if (mode == ExecutionMode.ROOT) "overlay_conflict_root" else "overlay_conflict_normal"
        prefs.edit().putString(key, OverlayConflictMode.PASSTHROUGH.name).apply()
    }

    var voiceTriggerMode: VoiceTriggerMode
        get() = runCatching {
            VoiceTriggerMode.valueOf(prefs.getString("voice_trigger_mode", VoiceTriggerMode.HOLD_TO_TALK.name)!!)
        }.getOrDefault(VoiceTriggerMode.HOLD_TO_TALK)
        set(value) = prefs.edit().putString("voice_trigger_mode", value.name).apply()

    var overlayPosX: Int
        get() = prefs.getInt("overlay_pos_x", -1)
        set(value) = prefs.edit().putInt("overlay_pos_x", value).apply()

    var overlayPosY: Int
        get() = prefs.getInt("overlay_pos_y", -1)
        set(value) = prefs.edit().putInt("overlay_pos_y", value).apply()

    fun getOverlayPosX(landscape: Boolean): Int =
        prefs.getInt(if (landscape) "overlay_pos_x_land" else "overlay_pos_x", -1)

    fun getOverlayPosY(landscape: Boolean): Int =
        prefs.getInt(if (landscape) "overlay_pos_y_land" else "overlay_pos_y", -1)

    fun setOverlayPos(landscape: Boolean, x: Int, y: Int) {
        if (landscape) {
            prefs.edit().putInt("overlay_pos_x_land", x).putInt("overlay_pos_y_land", y).apply()
        } else {
            prefs.edit().putInt("overlay_pos_x", x).putInt("overlay_pos_y", y).apply()
        }
    }

    fun getOverlayWidthPx(landscape: Boolean): Int =
        prefs.getInt(if (landscape) "overlay_width_land" else "overlay_width_port", -1)

    fun getOverlayChatHeightDp(landscape: Boolean): Int =
        prefs.getInt(if (landscape) "overlay_chat_h_dp_land" else "overlay_chat_h_dp_port", -1)

    fun setOverlaySize(landscape: Boolean, widthPx: Int, chatHeightDp: Int) {
        val wKey = if (landscape) "overlay_width_land" else "overlay_width_port"
        val hKey = if (landscape) "overlay_chat_h_dp_land" else "overlay_chat_h_dp_port"
        prefs.edit().putInt(wKey, widthPx).putInt(hKey, chatHeightDp).apply()
    }

    var lightPalette: ModeColorPalette
        get() = readPalette("custom_light_palette")
        set(value) = writePalette("custom_light_palette", value)

    var darkPalette: ModeColorPalette
        get() = readPalette("custom_dark_palette")
        set(value) = writePalette("custom_dark_palette", value)

    var particleConfig: ParticleBackgroundConfig
        get() {
            val raw = prefs.getString("particle_bg_config", null) ?: return ParticleBackgroundConfig()
            return runCatching {
                val obj = JSONObject(raw)
                val scope = runCatching {
                    ParticleScope.valueOf(obj.optString("scope", ParticleScope.WELCOME_ONLY.name))
                }.getOrDefault(ParticleScope.WELCOME_ONLY)
                ParticleBackgroundConfig(
                    scope = scope,
                    presetId = obj.optString("presetId", "official").ifBlank { "official" },
                    color1Argb = obj.optLong("color1Argb", 0L),
                    color2Argb = obj.optLong("color2Argb", 0L),
                    color3Argb = obj.optLong("color3Argb", 0L),
                    chatAlpha = obj.optDouble("chatAlpha", 0.42).toFloat().coerceIn(0.15f, 1.0f),
                    showInOverlay = obj.optBoolean("showInOverlay", false)
                )
            }.getOrDefault(ParticleBackgroundConfig())
        }
        set(value) {
            val obj = JSONObject().apply {
                put("scope", value.scope.name)
                put("presetId", value.presetId)
                put("color1Argb", value.color1Argb)
                put("color2Argb", value.color2Argb)
                put("color3Argb", value.color3Argb)
                put("chatAlpha", value.chatAlpha.toDouble())
                put("showInOverlay", value.showInOverlay)
            }
            prefs.edit().putString("particle_bg_config", obj.toString()).apply()
        }

    private fun readPalette(key: String): ModeColorPalette {
        val raw = prefs.getString(key, null) ?: return ModeColorPalette()
        return runCatching {
            val obj = JSONObject(raw)
            ModeColorPalette(
                presetId = obj.optString("presetId", "default").ifBlank { "default" },
                accentArgb = obj.optLong("accentArgb", 0L),
                bgArgb = obj.optLong("bgArgb", 0L),
                surfaceArgb = obj.optLong("surfaceArgb", 0L)
            )
        }.getOrDefault(ModeColorPalette())
    }

    private fun writePalette(key: String, value: ModeColorPalette) {
        if (value.isDefault) {
            prefs.edit().remove(key).apply()
            return
        }
        val obj = JSONObject().apply {
            put("presetId", value.presetId)
            put("accentArgb", value.accentArgb)
            put("bgArgb", value.bgArgb)
            put("surfaceArgb", value.surfaceArgb)
        }
        prefs.edit().putString(key, obj.toString()).apply()
    }

    var pinnedSessionIds: Set<String>
        get() = prefs.getStringSet("pinned_session_ids", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("pinned_session_ids", HashSet(value)).apply()

    var deletedSessionIds: Set<String>
        get() = prefs.getStringSet("deleted_session_ids", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("deleted_session_ids", HashSet(value)).apply()

    var sessionCustomTitles: Map<String, String>
        get() = runCatching {
            val raw = prefs.getString("session_custom_titles", "{}") ?: "{}"
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { k ->
                    val v = obj.optString(k)
                    if (v.isNotBlank()) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
        set(value) {
            val obj = JSONObject()
            value.forEach { (k, v) -> if (v.isNotBlank()) obj.put(k, v) }
            prefs.edit().putString("session_custom_titles", obj.toString()).apply()
        }

    var groupSessionsByWorkspace: Boolean
        get() = prefs.getBoolean("group_sessions_by_workspace", true)
        set(value) = prefs.edit().putBoolean("group_sessions_by_workspace", value).apply()

    fun getModelEffort(modelId: String): String? {
        val key = modelId.trim().lowercase()
        if (key.isEmpty()) return null
        return runCatching {
            val raw = prefs.getString("model_effort_map", "{}") ?: "{}"
            JSONObject(raw).optString(key, "").trim().ifEmpty { null }
        }.getOrNull()
    }

    fun saveModelEffort(modelId: String, effort: String) {
        val key = modelId.trim().lowercase()
        val eff = effort.trim().lowercase()
        if (key.isEmpty() || eff.isEmpty()) return
        runCatching {
            val raw = prefs.getString("model_effort_map", "{}") ?: "{}"
            val obj = if (raw.trim().startsWith("{")) JSONObject(raw) else JSONObject()
            obj.put(key, eff)
            prefs.edit().putString("model_effort_map", obj.toString()).apply()
        }
    }

    private fun modeKey(mode: ExecutionMode): String = mode.name.lowercase()

    private fun avatarCacheFile(mode: ExecutionMode): File =
        File(appContext.filesDir, "avatar_${modeKey(mode)}.img")

    fun loadCachedAccountProfile(mode: ExecutionMode): AccountProfile {
        val k = modeKey(mode)
        val raw = prefs.getString("account_cache_$k", null) ?: return AccountProfile()
        return runCatching {
            val obj = JSONObject(raw)
            val avatarFile = avatarCacheFile(mode)
            val avatarBytes = if (avatarFile.exists() && avatarFile.length() in 1L..(2L * 1024L * 1024L)) {
                runCatching { avatarFile.readBytes() }.getOrNull()
            } else {
                null
            }
            AccountProfile(
                displayName = obj.optString("displayName", ""),
                email = obj.optString("email", ""),
                avatarUrl = obj.optString("avatarUrl", ""),
                avatarBytes = avatarBytes,
                tierName = obj.optString("tierName", ""),
                authMethod = obj.optString("authMethod", "")
            )
        }.getOrDefault(AccountProfile())
    }

    fun saveCachedAccountProfile(mode: ExecutionMode, profile: AccountProfile) {
        if (profile.email.isBlank() && profile.displayName.isBlank()) return
        val k = modeKey(mode)
        val obj = JSONObject().apply {
            put("displayName", profile.displayName)
            put("email", profile.email)
            put("avatarUrl", profile.avatarUrl)
            put("tierName", profile.tierName)
            put("authMethod", profile.authMethod)
        }
        prefs.edit().putString("account_cache_$k", obj.toString()).apply()
        val bytes = profile.avatarBytes
        if (bytes != null && bytes.isNotEmpty() && bytes.size <= 2 * 1024 * 1024) {
            runCatching { avatarCacheFile(mode).writeBytes(bytes) }
        }
    }

    private fun bucketToJson(b: QuotaBucket): JSONObject = JSONObject().apply {
        put("windowType", b.windowType)
        put("label", b.label)
        put("remainingPercent", b.remainingPercent)
        put("resetIso", b.resetIso)
    }

    private fun jsonToBucket(obj: JSONObject?): QuotaBucket? {
        if (obj == null) return null
        return QuotaBucket(
            windowType = obj.optString("windowType", ""),
            label = obj.optString("label", ""),
            remainingPercent = obj.optInt("remainingPercent", 0).coerceIn(0, 100),
            resetIso = obj.optString("resetIso", "")
        )
    }

    fun loadCachedQuotaSummary(mode: ExecutionMode): QuotaSummary {
        val k = modeKey(mode)
        val raw = prefs.getString("quota_cache_$k", null) ?: return QuotaSummary()
        return runCatching {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("groups") ?: JSONArray()
            val groups = buildList {
                for (i in 0 until arr.length()) {
                    val g = arr.optJSONObject(i) ?: continue
                    val extrasArr = g.optJSONArray("extraBuckets") ?: JSONArray()
                    val extras = buildList {
                        for (j in 0 until extrasArr.length()) {
                            jsonToBucket(extrasArr.optJSONObject(j))?.let { add(it) }
                        }
                    }
                    add(
                        ModelQuotaGroup(
                            groupName = g.optString("groupName", ""),
                            displayName = g.optString("displayName", ""),
                            fiveHour = jsonToBucket(g.optJSONObject("fiveHour")),
                            weekly = jsonToBucket(g.optJSONObject("weekly")),
                            extraBuckets = extras
                        )
                    )
                }
            }
            val credits = if (obj.has("remainingCredits") && !obj.isNull("remainingCredits")) {
                obj.optLong("remainingCredits")
            } else {
                null
            }
            QuotaSummary(
                groups = groups,
                remainingCredits = credits,
                updatedAtMs = obj.optLong("updatedAtMs", 0L),
                isLoading = false,
                error = null
            )
        }.getOrDefault(QuotaSummary())
    }

    fun saveCachedQuotaSummary(mode: ExecutionMode, quota: QuotaSummary) {
        val k = modeKey(mode)
        val groupsArr = JSONArray()
        quota.groups.forEach { g ->
            val extrasArr = JSONArray()
            g.extraBuckets.forEach { extrasArr.put(bucketToJson(it)) }
            groupsArr.put(
                JSONObject().apply {
                    put("groupName", g.groupName)
                    put("displayName", g.displayName)
                    g.fiveHour?.let { put("fiveHour", bucketToJson(it)) }
                    g.weekly?.let { put("weekly", bucketToJson(it)) }
                    put("extraBuckets", extrasArr)
                }
            )
        }
        val obj = JSONObject().apply {
            put("groups", groupsArr)
            if (quota.remainingCredits != null) {
                put("remainingCredits", quota.remainingCredits)
            }
            put("updatedAtMs", quota.updatedAtMs)
        }
        prefs.edit().putString("quota_cache_$k", obj.toString()).apply()
    }

    fun clearAccountQuotaCache(mode: ExecutionMode) {
        val k = modeKey(mode)
        prefs.edit()
            .remove("account_cache_$k")
            .remove("quota_cache_$k")
            .apply()
        runCatching { avatarCacheFile(mode).delete() }
    }

    fun getSessionConfig(sessionId: String): Map<String, String> {
        val sid = sessionId.trim()
        if (sid.isEmpty()) return emptyMap()
        return runCatching {
            val root = JSONObject(prefs.getString("session_config_overrides", "{}") ?: "{}")
            val obj = root.optJSONObject(sid) ?: return emptyMap()
            buildMap {
                obj.keys().forEach { k ->
                    val v = obj.optString(k, "").trim()
                    if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveSessionConfig(sessionId: String, config: Map<String, String>) {
        val sid = sessionId.trim()
        if (sid.isEmpty()) return
        val clean = config.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
        val root = runCatching {
            JSONObject(prefs.getString("session_config_overrides", "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        root.remove(sid)
        if (clean.isNotEmpty()) {
            val entry = JSONObject()
            clean.forEach { (k, v) -> entry.put(k, v) }
            root.put(sid, entry)
        }
        val keys = root.keys().asSequence().toList()
        if (keys.size > 200) {
            keys.take(keys.size - 200).forEach { root.remove(it) }
        }
        prefs.edit().putString("session_config_overrides", root.toString()).apply()
    }

    fun removeSessionConfig(sessionId: String) {
        val sid = sessionId.trim()
        if (sid.isEmpty()) return
        val root = runCatching {
            JSONObject(prefs.getString("session_config_overrides", "{}") ?: "{}")
        }.getOrNull() ?: return
        if (root.has(sid)) {
            root.remove(sid)
            prefs.edit().putString("session_config_overrides", root.toString()).apply()
        }
    }

    fun getCachedZhChangelog(version: String): List<String>? {
        val ver = version.trim()
        if (ver.isEmpty()) return null
        return runCatching {
            val root = JSONObject(prefs.getString("cli_changelog_zh_cache_v2", "{}") ?: "{}")
            val arr = root.optJSONArray(ver) ?: return null
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "").trim()
                    if (s.isNotEmpty()) add(s)
                }
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun saveCachedZhChangelog(version: String, items: List<String>) {
        val ver = version.trim()
        if (ver.isEmpty() || items.isEmpty()) return
        val root = runCatching {
            JSONObject(prefs.getString("cli_changelog_zh_cache_v2", "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        root.remove(ver)
        val arr = JSONArray()
        items.forEach { if (it.isNotBlank()) arr.put(it.trim()) }
        if (arr.length() == 0) return
        root.put(ver, arr)
        val keys = root.keys().asSequence().toList()
        if (keys.size > 15) {
            keys.take(keys.size - 15).forEach { root.remove(it) }
        }
        prefs.edit()
            .remove("cli_changelog_zh_cache")
            .putString("cli_changelog_zh_cache_v2", root.toString())
            .apply()
    }

    fun loadSessionUsageStats(sessionId: String): TurnUsageStats {
        val sid = sessionId.trim()
        if (sid.isEmpty()) return TurnUsageStats()
        val raw = prefs.getString("session_usage_stats_map", null) ?: return TurnUsageStats()
        return runCatching {
            val root = JSONObject(raw)
            val obj = root.optJSONObject(sid) ?: return TurnUsageStats()
            val lastSpeed = obj.optDouble("lastTokensPerSec", 0.0).takeIf { !it.isNaN() } ?: 0.0
            val lastTtft = obj.optLong("lastTtftMs", 0L)
            val speedStatsVer = obj.optInt("speedStatsVersion", 0)
            val savedWeightedToks = obj.optDouble("weightedSpeedTokens", 0.0)
                .takeIf { !it.isNaN() && it > 0.0 } ?: 0.0
            val savedWeightedMs = obj.optLong("weightedSpeedMs", 0L).coerceAtLeast(0L)
            val hasValidWeighted = speedStatsVer >= 3 && savedWeightedMs > 0L && savedWeightedToks > 0.0
            val effLastSpeed = if (speedStatsVer >= 3) lastSpeed else 0.0
            val savedSpeedCount = obj.optInt("speedCount", 0).coerceAtLeast(0)
            val effSpeedCount = if (hasValidWeighted) maxOf(savedSpeedCount, 1) else 0
            val effWeightedToks = if (hasValidWeighted) savedWeightedToks else 0.0
            val effWeightedMs = if (hasValidWeighted) savedWeightedMs else 0L
            val savedTtftCount = obj.optInt("ttftCount", 0).coerceAtLeast(0)
            val savedTtftSum = obj.optLong("ttftSumMs", 0L).coerceAtLeast(0L)
            val effTtftCount = if (savedTtftCount > 0) savedTtftCount else if (lastTtft > 0L) 1 else 0
            val effTtftSum = if (savedTtftCount > 0) savedTtftSum else if (lastTtft > 0L) lastTtft else 0L
            TurnUsageStats(
                lastInputTokens = obj.optLong("lastInputTokens", 0L),
                lastOutputTokens = obj.optLong("lastOutputTokens", 0L),
                lastCachedReadTokens = obj.optLong("lastCachedReadTokens", 0L),
                lastThoughtTokens = obj.optLong("lastThoughtTokens", 0L),
                lastTotalTokens = obj.optLong("lastTotalTokens", 0L),
                sessionInputTokens = obj.optLong("sessionInputTokens", 0L),
                sessionOutputTokens = obj.optLong("sessionOutputTokens", 0L),
                sessionTotalTokens = obj.optLong("sessionTotalTokens", 0L),
                lastTokensPerSec = effLastSpeed,
                lastTtftMs = lastTtft,
                lastDurationMs = obj.optLong("lastDurationMs", 0L),
                speedIsEstimated = obj.optBoolean("speedIsEstimated", false),
                speedSum = 0.0,
                speedCount = effSpeedCount,
                weightedSpeedTokens = effWeightedToks,
                weightedSpeedMs = effWeightedMs,
                ttftSumMs = effTtftSum,
                ttftCount = effTtftCount
            )
        }.getOrDefault(TurnUsageStats())
    }

    fun saveSessionUsageStats(sessionId: String, stats: TurnUsageStats) {
        val sid = sessionId.trim()
        if (sid.isEmpty()) return
        if (stats.lastDurationMs <= 0L && stats.lastOutputTokens <= 0L && stats.lastTokensPerSec <= 0.0) {
            return
        }
        val root = runCatching {
            JSONObject(prefs.getString("session_usage_stats_map", "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        root.remove(sid)
        root.put(sid, JSONObject().apply {
            put("lastInputTokens", stats.lastInputTokens)
            put("lastOutputTokens", stats.lastOutputTokens)
            put("lastCachedReadTokens", stats.lastCachedReadTokens)
            put("lastThoughtTokens", stats.lastThoughtTokens)
            put("lastTotalTokens", stats.lastTotalTokens)
            put("sessionInputTokens", stats.sessionInputTokens)
            put("sessionOutputTokens", stats.sessionOutputTokens)
            put("sessionTotalTokens", stats.sessionTotalTokens)
            put("lastTokensPerSec", stats.lastTokensPerSec)
            put("lastTtftMs", stats.lastTtftMs)
            put("lastDurationMs", stats.lastDurationMs)
            put("speedIsEstimated", stats.speedIsEstimated)
            put("speedStatsVersion", 3)
            put("speedCount", stats.speedCount)
            put("weightedSpeedTokens", stats.weightedSpeedTokens)
            put("weightedSpeedMs", stats.weightedSpeedMs)
            put("ttftSumMs", stats.ttftSumMs)
            put("ttftCount", stats.ttftCount)
        })
        val keys = root.keys().asSequence().toList()
        if (keys.size > 60) {
            keys.take(keys.size - 60).forEach { root.remove(it) }
        }
        prefs.edit()
            .remove("last_turn_usage_stats")
            .putString("session_usage_stats_map", root.toString())
            .apply()
    }

    fun loadSessionTurnDurations(sessionId: String): List<Long> {
        val sid = sessionId.trim()
        if (sid.isEmpty()) return emptyList()
        val raw = prefs.getString("session_turn_durations_map", null) ?: return emptyList()
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray(sid) ?: return emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    add(arr.optLong(i, 0L).coerceAtLeast(0L))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveSessionTurnDurations(sessionId: String, durations: List<Long>) {
        val sid = sessionId.trim()
        if (sid.isEmpty() || durations.none { it > 0L }) return
        val root = runCatching {
            JSONObject(prefs.getString("session_turn_durations_map", "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        val arr = JSONArray()
        durations.forEach { arr.put(it.coerceAtLeast(0L)) }
        root.remove(sid)
        root.put(sid, arr)
        val keys = root.keys().asSequence().toList()
        if (keys.size > 120) {
            keys.take(keys.size - 120).forEach { root.remove(it) }
        }
        prefs.edit()
            .putString("session_turn_durations_map", root.toString())
            .apply()
    }

    fun loadSessionElicitationSteps(sessionId: String): List<PersistedElicitationStep> {
        val sid = sessionId.trim()
        if (sid.isEmpty()) return emptyList()
        val raw = prefs.getString("session_elicitation_steps_map", null) ?: return emptyList()
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray(sid) ?: return emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isEmpty()) continue
                    add(
                        PersistedElicitationStep(
                            toolCallId = id,
                            title = obj.optString("title"),
                            status = obj.optString("status", "completed"),
                            input = obj.optString("input"),
                            output = obj.optString("output"),
                            assistantIndex = obj.optInt("assistantIndex", -1),
                            blockIndex = obj.optInt("blockIndex", -1),
                            afterAskToolHint = obj.optString("hint"),
                            timestampMs = obj.optLong("ts", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun appendSessionElicitationStep(sessionId: String, step: PersistedElicitationStep) {
        val sid = sessionId.trim()
        if (sid.isEmpty() || step.toolCallId.isBlank()) return
        val root = runCatching {
            JSONObject(prefs.getString("session_elicitation_steps_map", "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        val existing = root.optJSONArray(sid) ?: JSONArray()
        val kept = mutableListOf<JSONObject>()
        for (i in 0 until existing.length()) {
            val obj = existing.optJSONObject(i) ?: continue
            if (obj.optString("id") != step.toolCallId) kept.add(obj)
        }
        kept.add(JSONObject().apply {
            put("id", step.toolCallId)
            put("title", step.title.take(240))
            put("status", step.status.ifBlank { "completed" })
            put("input", step.input.take(2000))
            put("output", step.output.take(2000))
            put("assistantIndex", step.assistantIndex)
            put("blockIndex", step.blockIndex)
            put("hint", step.afterAskToolHint.take(80))
            put("ts", step.timestampMs)
        })
        val nextArr = JSONArray()
        kept.takeLast(30).forEach { nextArr.put(it) }
        root.remove(sid)
        root.put(sid, nextArr)
        val keys = root.keys().asSequence().toList()
        if (keys.size > 60) {
            keys.take(keys.size - 60).forEach { root.remove(it) }
        }
        prefs.edit()
            .putString("session_elicitation_steps_map", root.toString())
            .apply()
    }

    fun removeSessionUsageStats(sessionId: String) {
        val sid = sessionId.trim()
        if (sid.isEmpty()) return
        val editor = prefs.edit()
        var dirty = false
        prefs.getString("session_usage_stats_map", null)?.let { raw ->
            val root = runCatching { JSONObject(raw) }.getOrNull()
            if (root != null && root.has(sid)) {
                root.remove(sid)
                editor.putString("session_usage_stats_map", root.toString())
                dirty = true
            }
        }
        prefs.getString("session_turn_durations_map", null)?.let { raw ->
            val root = runCatching { JSONObject(raw) }.getOrNull()
            if (root != null && root.has(sid)) {
                root.remove(sid)
                editor.putString("session_turn_durations_map", root.toString())
                dirty = true
            }
        }
        prefs.getString("session_elicitation_steps_map", null)?.let { raw ->
            val root = runCatching { JSONObject(raw) }.getOrNull()
            if (root != null && root.has(sid)) {
                root.remove(sid)
                editor.putString("session_elicitation_steps_map", root.toString())
                dirty = true
            }
        }
        if (dirty) editor.apply()
    }

    var savedApiKeys: List<SavedApiKeyEntry>
        get() {
            if (!prefs.contains("saved_api_keys_json")) {
                val legacy = apiKey.trim()
                return if (legacy.isNotEmpty()) {
                    listOf(
                        SavedApiKeyEntry(
                            id = "legacy_default",
                            name = AppI18n.tr("默认 Key", "Default Key"),
                            key = legacy
                        )
                    )
                } else {
                    emptyList()
                }
            }
            val raw = prefs.getString("saved_api_keys_json", "[]") ?: "[]"
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        val key = obj.optString("key", "").trim()
                        if (id.isEmpty() || key.isEmpty()) continue
                        val name = obj.optString("name", "").trim().ifEmpty { "Key ${size + 1}" }
                        add(SavedApiKeyEntry(id = id, name = name, key = key))
                    }
                }
            }.getOrDefault(emptyList())
        }
        set(value) {
            val arr = JSONArray()
            value.forEach { entry ->
                val k = entry.key.trim()
                if (entry.id.isNotBlank() && k.isNotEmpty()) {
                    arr.put(JSONObject().apply {
                        put("id", entry.id.trim())
                        put("name", entry.name.trim().ifEmpty { "Key" })
                        put("key", k)
                    })
                }
            }
            prefs.edit().putString("saved_api_keys_json", arr.toString()).apply()
        }

    var activeAccountId: String
        get() = prefs.getString("active_saved_account_id", "") ?: ""
        set(value) = prefs.edit().putString("active_saved_account_id", value.trim()).apply()

    var savedAccounts: List<SavedGoogleAccount>
        get() {
            val raw = prefs.getString("saved_google_accounts_json", "[]") ?: "[]"
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        val email = obj.optString("email", "").trim()
                        if (id.isEmpty() || email.isEmpty()) continue
                        add(
                            SavedGoogleAccount(
                                id = id,
                                email = email,
                                displayName = obj.optString("displayName", ""),
                                tierName = obj.optString("tierName", ""),
                                avatarUrl = obj.optString("avatarUrl", ""),
                                lastUsedMs = obj.optLong("lastUsedMs", 0L)
                            )
                        )
                    }
                }.sortedByDescending { it.lastUsedMs }
            }.getOrDefault(emptyList())
        }
        private set(value) {
            val arr = JSONArray()
            value.sortedByDescending { it.lastUsedMs }.forEach { acc ->
                arr.put(JSONObject().apply {
                    put("id", acc.id)
                    put("email", acc.email)
                    put("displayName", acc.displayName)
                    put("tierName", acc.tierName)
                    put("avatarUrl", acc.avatarUrl)
                    put("lastUsedMs", acc.lastUsedMs)
                })
            }
            prefs.edit().putString("saved_google_accounts_json", arr.toString()).apply()
        }

    fun upsertSavedAccount(account: SavedGoogleAccount) {
        if (account.id.isBlank() || account.email.isBlank()) return
        val existing = savedAccounts.filterNot {
            it.id == account.id || it.email.equals(account.email, ignoreCase = true)
        }
        savedAccounts = existing + account
    }

    fun removeSavedAccount(id: String) {
        val next = savedAccounts.filterNot { it.id == id }
        savedAccounts = next
        if (activeAccountId == id) {
            activeAccountId = ""
        }
        runCatching { savedAccountAvatarFile(id).delete() }
    }

    private fun savedAccountAvatarFile(id: String): java.io.File {
        val safe = id.replace(Regex("[^a-zA-Z0-9_-]"), "")
        val dir = java.io.File(appContext.filesDir, "saved_accounts").apply { mkdirs() }
        return java.io.File(dir, "avatar_$safe.bin")
    }

    fun saveSavedAccountAvatar(id: String, bytes: ByteArray?) {
        if (id.isBlank() || bytes == null || bytes.isEmpty() || bytes.size > 2 * 1024 * 1024) return
        runCatching { savedAccountAvatarFile(id).writeBytes(bytes) }
    }

    fun loadSavedAccountAvatar(id: String): ByteArray? {
        if (id.isBlank()) return null
        val f = savedAccountAvatarFile(id)
        return if (f.isFile && f.length() in 1L..(2L * 1024L * 1024L)) {
            runCatching { f.readBytes() }.getOrNull()
        } else null
    }
}
