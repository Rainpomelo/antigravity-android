package com.antigravity.mobile.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.antigravity.mobile.LiveTaskOverlayActivity
import com.antigravity.mobile.MainActivity
import com.antigravity.mobile.R
import org.json.JSONArray
import org.json.JSONObject

class AgyEngineService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var phoneControlServer: PhoneControlServer? = null

    private var liveShortStatus: String = "思考中"
    private var liveTitle: String = "Antigravity"
    private var liveDetail: String = "处理中..."
    private var liveProgress: Int = -1
    private var liveRunning: Boolean = false
    private var hasUnviewedCompletedReply: Boolean = false
    private var lastPostTimeMs: Long = 0L
    private var isInForegroundMode: Boolean = false
    private var isOverlayOpen: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceAlive = true
        createChannels()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AntigravityMobile::AcpWakeLock").apply {
            setReferenceCounted(false)
            acquire()
        }
        phoneControlServer = PhoneControlServer(applicationContext) { shortStatus, detail, progress ->
            handleLiveUpdate(shortStatus, "Antigravity", detail, progress, true)
        }.also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                liveRunning = false
                hasUnviewedCompletedReply = false
                isInForegroundMode = false
                cancelLiveTaskNotification()
                onUserStopRequested?.invoke()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_LIVE_UPDATE -> {
                val shortStatus = intent.getStringExtra(EXTRA_SHORT_STATUS)?.ifBlank { null } ?: "执行中"
                val title = intent.getStringExtra(EXTRA_TITLE)?.ifBlank { null } ?: "Antigravity"
                val detail = intent.getStringExtra(EXTRA_DETAIL)?.ifBlank { null } ?: "正在处理..."
                val progress = intent.getIntExtra(EXTRA_PROGRESS, -1)
                val isRunning = intent.getBooleanExtra(EXTRA_IS_RUNNING, true)
                handleLiveUpdate(shortStatus, title, detail, progress, isRunning)
                return START_NOT_STICKY
            }
            ACTION_FOREGROUND_CHANGED -> {
                val inFg = intent.getBooleanExtra(EXTRA_IN_FOREGROUND, false)
                isMainActivityForeground = inFg
                handleForegroundChanged(inFg)
                return START_NOT_STICKY
            }
            ACTION_TAKEOVER_TASK, ACTION_STOP_TASK -> {
                liveRunning = false
                hasUnviewedCompletedReply = false
                syncIdleIslandState()
                onTaskCancelRequested?.invoke()
                if (phoneControlServer?.hasActiveVirtualDisplay() == true) {
                    Thread {
                        runCatching {
                            ProcessBuilder(
                                "/system/bin/su", "-c",
                                "/data/adb/agy-root/bin/phone-ctl vd to-front; /data/adb/agy-root/bin/phone-ctl vd stop"
                            ).start().waitFor()
                        }
                    }.start()
                }
                return START_NOT_STICKY
            }
            ACTION_DISMISS_LIVE -> {
                liveRunning = false
                hasUnviewedCompletedReply = false
                syncIdleIslandState()
                return START_NOT_STICKY
            }
            ACTION_DISMISS_COMPLETED -> {
                if (!liveRunning) {
                    hasUnviewedCompletedReply = false
                    syncIdleIslandState()
                }
                return START_NOT_STICKY
            }
            ACTION_ALWAYS_ISLAND_CHANGED -> {
                syncIdleIslandState()
                return START_NOT_STICKY
            }
            ACTION_FOLLOW_UP_PROMPT -> {
                val prompt = intent.getStringExtra(EXTRA_PROMPT)?.trim().orEmpty()
                onFollowUpPromptRequested?.invoke(prompt)
                return START_NOT_STICKY
            }
            ACTION_SHOW_OVERLAY -> {
                isOverlayOpen = true
                cancelLiveTaskNotification()
                val shownTrue = AgyAccessibilityService.instance?.showFloatingOverlay() == true
                if (!shownTrue) {
                    val launched = runCatching {
                        val fallback = Intent(this, LiveTaskOverlayActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                            )
                        }
                        startActivity(fallback)
                        true
                    }.getOrDefault(false)
                    if (!launched) {
                        handleOverlayVisibilityChanged(false)
                    }
                }
                return START_NOT_STICKY
            }
            ACTION_HIDE_OVERLAY -> {
                AgyAccessibilityService.instance?.hideFloatingOverlay()
                return START_NOT_STICKY
            }
            ACTION_OVERLAY_VISIBILITY_CHANGED -> {
                val visible = intent.getBooleanExtra(EXTRA_OVERLAY_VISIBLE, false)
                handleOverlayVisibilityChanged(visible)
                return START_NOT_STICKY
            }
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_ID)
        if (!isMainActivityForeground && !isOverlayOpen && (liveRunning || hasUnviewedCompletedReply || isAlwaysShowIslandEnabled())) {
            postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isServiceAlive = false
        liveRunning = false
        hasUnviewedCompletedReply = false
        cancelLiveTaskNotification()
        phoneControlServer?.stop()
        phoneControlServer = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        super.onDestroy()
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val liveChannel = NotificationChannel(
            LIVE_CHANNEL_ID,
            "Antigravity 实时任务",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "展示实时任务进度与超级岛状态"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(liveChannel)
    }

    private fun isAlwaysShowIslandEnabled(): Boolean = AppPrefs(this).alwaysShowSuperIsland

    private fun isStandbyIslandMode(): Boolean =
        !liveRunning && !hasUnviewedCompletedReply && isAlwaysShowIslandEnabled()

    private fun syncIdleIslandState() {
        if (!liveRunning && !hasUnviewedCompletedReply) {
            if (!isMainActivityForeground && !isOverlayOpen && isAlwaysShowIslandEnabled()) {
                postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon, suppressFloat = true)
            } else {
                cancelLiveTaskNotification()
            }
        }
    }

    private fun handleOverlayVisibilityChanged(visible: Boolean) {
        if (visible) {
            isOverlayOpen = true
            cancelLiveTaskNotification()
        } else {
            isOverlayOpen = false
            if (!isMainActivityForeground && (liveRunning || hasUnviewedCompletedReply || isAlwaysShowIslandEnabled())) {
                postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon, suppressFloat = true)
            }
        }
    }

    private fun handleForegroundChanged(inForeground: Boolean) {
        if (inForeground) {
            hasUnviewedCompletedReply = false
            isOverlayOpen = false
            AgyAccessibilityService.instance?.hideFloatingOverlay()
            cancelLiveTaskNotification()
        } else if (!isOverlayOpen) {
            val snap = LiveTaskStateHolder.state.value
            val runningNow = liveRunning || snap.isRunning
            if (runningNow) {
                liveRunning = true
                hasUnviewedCompletedReply = false
                if (snap.isRunning && liveShortStatus.isBlank()) {
                    liveShortStatus = snap.shortStatus
                }
                postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon)
            } else if (hasUnviewedCompletedReply) {
                postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon)
            } else if (isAlwaysShowIslandEnabled()) {
                postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon)
            }
        }
    }

    private fun handleLiveUpdate(
        shortStatus: String,
        title: String,
        detail: String,
        progress: Int,
        isRunning: Boolean
    ) {
        val wasRunning = liveRunning
        liveShortStatus = shortStatus
        liveTitle = title
        liveDetail = detail
        liveProgress = progress
        liveRunning = isRunning

        if (isMainActivityForeground) {
            hasUnviewedCompletedReply = false
            cancelLiveTaskNotification()
            return
        }

        if (isOverlayOpen) {
            hasUnviewedCompletedReply = !isRunning
            cancelLiveTaskNotification()
            return
        }

        if (isRunning) {
            hasUnviewedCompletedReply = false
            val now = System.currentTimeMillis()
            if (wasRunning && now - lastPostTimeMs < UPDATE_THROTTLE_MS) {
                return
            }
            postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon)
        } else {
            hasUnviewedCompletedReply = true
            postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon)
        }
    }

    private fun cancelLiveTaskNotification() {
        if (isInForegroundMode) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            isInForegroundMode = false
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(LIVE_NOTIF_ID)
        nm.cancel(NOTIF_ID)
    }

    private fun postLiveTaskNotification(colorBitmap: Bitmap, suppressFloat: Boolean = false) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = buildSuperIslandNotification(colorBitmap, suppressFloat = suppressFloat)
        if (!isInForegroundMode) {
            val promoted = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(LIVE_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(LIVE_NOTIF_ID, notif)
                }
                isInForegroundMode = true
                lastPostTimeMs = System.currentTimeMillis()
            }
            if (promoted.isSuccess) return
            Log.w(TAG, "startForeground failed, falling back to notify: ${promoted.exceptionOrNull()?.message}")
        }
        runCatching {
            nm.notify(LIVE_NOTIF_ID, notif)
            lastPostTimeMs = System.currentTimeMillis()
        }.onFailure { e ->
            Log.w(TAG, "notify failed: ${e.message}")
        }
    }

    private fun buildSuperIslandNotification(colorBitmap: Bitmap, suppressFloat: Boolean = false): Notification {
        val overlayIntent = PendingIntent.getService(
            this, 10,
            Intent(this, AgyEngineService::class.java).apply {
                action = ACTION_SHOW_OVERLAY
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val takeoverIntent = PendingIntent.getService(
            this, 11,
            Intent(this, AgyEngineService::class.java).apply { action = ACTION_TAKEOVER_TASK },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val isStandby = isStandbyIslandMode()
        val effectiveShortStatus = if (isStandby) "就绪" else liveShortStatus
        val snap = LiveTaskStateHolder.state.value
        val (resolvedTitle, resolvedBody) = when {
            isStandby -> "Antigravity" to "点击随时发起对话"
            snap.startedAtMs > 0L -> LiveTaskStateHolder.buildCapsuleLines(snap)
            else -> liveTitle to liveDetail
        }

        val colorIcon = Icon.createWithBitmap(colorBitmap)
        val picsBundle = Bundle().apply {
            putParcelable(PIC_KEY_STAR, colorIcon)
        }
        val extras = Bundle().apply {
            putString("miui.focus.param", buildFocusJson(resolvedTitle, resolvedBody, effectiveShortStatus, isStandby, suppressFloat))
            putBundle("miui.focus.pics", picsBundle)
            putBoolean("android.requestPromotedOngoing", true)
        }

        val builder = Notification.Builder(this, LIVE_CHANNEL_ID)
            .setContentTitle(resolvedTitle)
            .setContentText(resolvedBody.replace('\n', ' '))
            .setStyle(Notification.BigTextStyle().bigText(resolvedBody))
            .setSmallIcon(R.drawable.ic_stat_gemini_star)
            .setColor(0xFF1F2126.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(overlayIntent)
            .addExtras(extras)

        when {
            liveRunning -> {
                builder.addAction(Notification.Action.Builder(null, "打断", takeoverIntent).build())
                builder.addAction(Notification.Action.Builder(null, "查看思维链", overlayIntent).build())
            }
            isStandby -> {
                builder.addAction(Notification.Action.Builder(null, "打开浮窗", overlayIntent).build())
            }
            else -> {
                builder.addAction(Notification.Action.Builder(null, "查看回复", overlayIntent).build())
            }
        }

        if (Build.VERSION.SDK_INT >= 36) {
            runCatching { builder.setShortCriticalText(effectiveShortStatus) }
            if (!isStandby && liveProgress in 0..100) {
                runCatching { builder.setStyle(Notification.ProgressStyle().setProgress(liveProgress)) }
            }
        }

        return builder.build()
    }

    private fun buildFocusJson(
        title: String,
        body: String,
        effectiveShortStatus: String,
        isStandby: Boolean,
        suppressFloat: Boolean = false
    ): String {
        val singleLineBody = body.replace('\n', ' ').take(60)
        val tickerText = if (singleLineBody.isNotBlank()) "$effectiveShortStatus · $singleLineBody" else effectiveShortStatus
        val root = JSONObject().apply {
            put("param_v2", JSONObject().apply {
                put("protocol", 1)
                put("enableFloat", true)
                put("updatable", true)
                put("islandFirstFloat", !isStandby && !suppressFloat)
                put("ticker", tickerText)
                put("tickerPic", PIC_KEY_STAR)
                put("baseInfo", JSONObject().apply {
                    put("type", 1)
                    put("title", title)
                    put("content", singleLineBody)
                })
                put("param_island", JSONObject().apply {
                    put("islandProperty", 1)
                    put("highlightColor", "#4285F4")
                    put("smallIslandArea", JSONObject().apply {
                        put("combinePicInfo", JSONObject().apply {
                            put("picInfo", JSONObject().apply {
                                put("type", 1)
                                put("pic", PIC_KEY_STAR)
                            })
                        })
                    })
                    put("bigIslandArea", JSONObject().apply {
                        put("imageTextInfoLeft", JSONObject().apply {
                            put("type", 1)
                            put("picInfo", JSONObject().apply {
                                put("type", 1)
                                put("pic", PIC_KEY_STAR)
                            })
                            put("textInfo", JSONObject().apply {
                                put("title", effectiveShortStatus)
                                put("showHighlightColor", true)
                            })
                        })
                        put("textInfo", JSONObject().apply {
                            put("title", title)
                            put("content", singleLineBody)
                        })
                    })
                })
                when {
                    liveRunning -> {
                        put("actions", JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", 0)
                                put("actionTitle", "打断")
                            })
                            put(JSONObject().apply {
                                put("type", 0)
                                put("actionTitle", "查看思维链")
                            })
                        })
                    }
                    isStandby -> {
                        put("actions", JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", 0)
                                put("actionTitle", "打开浮窗")
                            })
                        })
                    }
                    else -> {
                        put("actions", JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", 0)
                                put("actionTitle", "查看回复")
                            })
                        })
                    }
                }
            })
        }
        return root.toString()
    }

    companion object {
        private const val TAG = "AgyEngineService"
        private const val LIVE_CHANNEL_ID = "agy_live_task_channel"
        private const val NOTIF_ID = 1001
        private const val LIVE_NOTIF_ID = 1002
        private const val PIC_KEY_STAR = "miui.focus.pic_star"
        private const val UPDATE_THROTTLE_MS = 1500L

        const val ACTION_STOP = "com.antigravity.mobile.ACTION_STOP_ENGINE"
        const val ACTION_LIVE_UPDATE = "com.antigravity.mobile.ACTION_LIVE_UPDATE"
        const val ACTION_FOREGROUND_CHANGED = "com.antigravity.mobile.ACTION_FOREGROUND_CHANGED"
        const val ACTION_STOP_TASK = "com.antigravity.mobile.ACTION_STOP_TASK"
        const val ACTION_TAKEOVER_TASK = "com.antigravity.mobile.ACTION_TAKEOVER_TASK"
        const val ACTION_DISMISS_LIVE = "com.antigravity.mobile.ACTION_DISMISS_LIVE"
        const val ACTION_DISMISS_COMPLETED = "com.antigravity.mobile.ACTION_DISMISS_COMPLETED"
        const val ACTION_FOLLOW_UP_PROMPT = "com.antigravity.mobile.ACTION_FOLLOW_UP_PROMPT"
        const val ACTION_ALWAYS_ISLAND_CHANGED = "com.antigravity.mobile.ACTION_ALWAYS_ISLAND_CHANGED"
        const val ACTION_SHOW_OVERLAY = "com.antigravity.mobile.ACTION_SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.antigravity.mobile.ACTION_HIDE_OVERLAY"
        const val ACTION_OVERLAY_VISIBILITY_CHANGED = "com.antigravity.mobile.ACTION_OVERLAY_VISIBILITY_CHANGED"

        const val EXTRA_STATUS = "extra_status"
        const val EXTRA_SHORT_STATUS = "extra_short_status"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_DETAIL = "extra_detail"
        const val EXTRA_PROGRESS = "extra_progress"
        const val EXTRA_IS_RUNNING = "extra_is_running"
        const val EXTRA_IN_FOREGROUND = "extra_in_foreground"
        const val EXTRA_OVERLAY_VISIBLE = "extra_overlay_visible"
        const val EXTRA_PROMPT = "extra_prompt"

        @Volatile
        var isMainActivityForeground: Boolean = false
            private set

        @Volatile
        private var isServiceAlive: Boolean = false

        var onUserStopRequested: (() -> Unit)? = null
        var onTaskCancelRequested: (() -> Unit)? = null
        var onFollowUpPromptRequested: ((String) -> Unit)? = null
        var onAudioPromptRequested: ((AttachedAudio) -> Unit)? = null
        var onAttachImageUriRequested: ((android.net.Uri) -> Unit)? = null
        var onAttachFileUriRequested: ((android.net.Uri) -> Unit)? = null
        var onRemoveAttachedImageRequested: ((Int) -> Unit)? = null
        var onRemoveAttachedFileRequested: ((Int) -> Unit)? = null

        fun setMainForeground(context: Context, inForeground: Boolean) {
            isMainActivityForeground = inForeground
            if (!isServiceAlive) return
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_FOREGROUND_CHANGED
                putExtra(EXTRA_IN_FOREGROUND, inForeground)
            }
            runCatching { context.startService(intent) }
        }

        fun setAlwaysShowSuperIsland(context: Context, enabled: Boolean) {
            if (!isServiceAlive) return
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_ALWAYS_ISLAND_CHANGED
            }
            runCatching { context.startService(intent) }
        }

        fun notifyOverlayVisibility(context: Context, visible: Boolean) {
            if (!isServiceAlive) return
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_OVERLAY_VISIBILITY_CHANGED
                putExtra(EXTRA_OVERLAY_VISIBLE, visible)
            }
            runCatching { context.startService(intent) }
        }

        fun startOrUpdate(context: Context, statusText: String) {
            val intent = Intent(context, AgyEngineService::class.java).apply {
                putExtra(EXTRA_STATUS, statusText)
            }
            val needsForegroundStart = !isMainActivityForeground &&
                (AppPrefs(context).alwaysShowSuperIsland || LiveTaskStateHolder.state.value.isRunning)
            if (needsForegroundStart) {
                runCatching { context.startForegroundService(intent) }
                    .onFailure { runCatching { context.startService(intent) } }
            } else {
                runCatching { context.startService(intent) }
            }
        }

        fun updateLiveTask(
            context: Context,
            shortStatus: String,
            title: String,
            detail: String,
            progress: Int = -1,
            isRunning: Boolean = true
        ) {
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_LIVE_UPDATE
                putExtra(EXTRA_SHORT_STATUS, shortStatus)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_DETAIL, detail)
                putExtra(EXTRA_PROGRESS, progress)
                putExtra(EXTRA_IS_RUNNING, isRunning)
            }
            runCatching { context.startService(intent) }
        }

        fun finishLiveTask(context: Context, summary: String = "点击查看回复") {
            updateLiveTask(
                context = context,
                shortStatus = "回答完毕",
                title = "Antigravity",
                detail = summary,
                progress = 100,
                isRunning = false
            )
        }

        fun dismissCompletedLiveTask(context: Context) {
            if (!isServiceAlive) return
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_DISMISS_COMPLETED
            }
            runCatching { context.startService(intent) }
        }

        fun takeoverLiveTask(context: Context) {
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_TAKEOVER_TASK
            }
            runCatching { context.startService(intent) }
        }

        fun dismissLiveTask(context: Context) {
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_DISMISS_LIVE
            }
            runCatching { context.startService(intent) }
        }

        fun sendFollowUpPrompt(context: Context, text: String) {
            val clean = text.trim()
            val cb = onFollowUpPromptRequested
            if (cb != null) {
                Handler(Looper.getMainLooper()).post { cb.invoke(clean) }
            } else if (clean.isNotEmpty()) {
                val intent = Intent(context, AgyEngineService::class.java).apply {
                    action = ACTION_FOLLOW_UP_PROMPT
                    putExtra(EXTRA_PROMPT, clean)
                }
                runCatching { context.startService(intent) }
            }
        }

        fun sendAudioPrompt(context: Context, audio: AttachedAudio) {
            val cb = onAudioPromptRequested
            if (cb != null) {
                Handler(Looper.getMainLooper()).post { cb.invoke(audio) }
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AgyEngineService::class.java))
        }
    }
}
