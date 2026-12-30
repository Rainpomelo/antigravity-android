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
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.wifi.WifiManager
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
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure JVM-testable foreground-service retention policy for Live Voice.
 * Ensures `FOREGROUND_SERVICE_TYPE_MICROPHONE` is promoted promptly, retried if an earlier
 * background start fell back to `SPECIAL_USE`, and NEVER torn down while a Live Voice call is active.
 */
internal object LiveVoiceForegroundPolicy {
    fun shouldAllowCancelForegroundNotifications(liveVoiceActive: Boolean, force: Boolean): Boolean =
        !liveVoiceActive || force

    fun shouldBlockNonVoiceForegroundNotification(liveVoiceActive: Boolean): Boolean =
        liveVoiceActive

    fun shouldAttemptMicrophoneFgsPromotion(
        isInForegroundMode: Boolean,
        foregroundNotifId: Int,
        liveVoiceNotifId: Int,
        hasMicPermission: Boolean,
        hasMicrophoneFgs: Boolean
    ): Boolean = !isInForegroundMode ||
        foregroundNotifId != liveVoiceNotifId ||
        (hasMicPermission && !hasMicrophoneFgs)

    fun shouldIgnoreTaskRemoved(
        rootComponentClassName: String?,
        mainActivityClassName: String,
        isMainForeground: Boolean,
        recentlyActivated: Boolean,
        liveVoiceActive: Boolean
    ): Boolean {
        if (isMainForeground || recentlyActivated || liveVoiceActive) return true
        if (!rootComponentClassName.isNullOrBlank() && rootComponentClassName != mainActivityClassName) {
            return true
        }
        return false
    }

    fun shouldIgnoreStaleVoiceEventSeq(intentSeq: Long, latestSeq: Long): Boolean =
        intentSeq > 0L && intentSeq < latestSeq

    fun needsStaleStartForegroundSatisfaction(
        intentWasLiveVoiceStart: Boolean,
        startedAsForegroundService: Boolean,
        isAlreadyInForegroundMode: Boolean
    ): Boolean = !isAlreadyInForegroundMode && (intentWasLiveVoiceStart || startedAsForegroundService)
}

class AgyEngineService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var liveVoiceWifiLock: WifiManager.WifiLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var phoneControlServer: PhoneControlServer? = null

    private var liveShortStatus: String = ""
    private var liveTitle: String = "Antigravity"
    private var liveDetail: String = ""
    private var liveProgress: Int = -1
    private var liveRunning: Boolean = false
    private var hasUnviewedCompletedReply: Boolean = false
    private var lastPostTimeMs: Long = 0L
    private var isInForegroundMode: Boolean = false
    private var foregroundNotifId: Int = 0
    private var hasMicrophoneFgs: Boolean = false
    private var isOverlayOpen: Boolean = false
    private var capsuleDismissedThisBg: Boolean = false
    private var liveVoiceAutoOpenedCapsule: Boolean = false
    private var liveVoiceActive: Boolean = false
    private var liveVoiceStatus: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        isServiceAlive = true
        AppI18n.apply(AppPrefs(this).appLanguage)
        createChannels()
        ensureWakeLockHeld()
        phoneControlServer = PhoneControlServer(applicationContext) { shortStatus, detail, progress ->
            handleLiveUpdate(shortStatus, "Antigravity", detail, progress, true)
        }.also { it.start() }
        if (pendingLiveVoiceActive) {
            handleLiveVoiceStateChanged(true, pendingLiveVoiceStatus)
        }
    }

    private fun ensureWakeLockHeld() {
        runCatching {
            val wl = wakeLock ?: run {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AntigravityMobile::AcpWakeLock").apply {
                    setReferenceCounted(false)
                }.also { wakeLock = it }
            }
            if (!wl.isHeld) wl.acquire()
        }.onFailure { e ->
            Log.w(TAG, "ensureWakeLockHeld failed: ${e.message}")
        }
    }

    private fun acquireLiveVoiceWifiLock() {
        runCatching {
            val lock = liveVoiceWifiLock ?: run {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wm.createWifiLock(mode, "AntigravityMobile::LiveVoiceWifiLock").apply {
                    setReferenceCounted(false)
                }.also { liveVoiceWifiLock = it }
            }
            if (!lock.isHeld) lock.acquire()
        }.onFailure { e ->
            Log.w(TAG, "acquireLiveVoiceWifiLock failed: ${e.message}")
        }
    }

    private fun releaseLiveVoiceWifiLock() {
        runCatching {
            if (liveVoiceWifiLock?.isHeld == true) {
                liveVoiceWifiLock?.release()
            }
        }
        liveVoiceWifiLock = null
    }

    private fun satisfyStaleForegroundStartContract(allowBackgroundKeepAlive: Boolean) {
        if (isInForegroundMode) return
        if (allowBackgroundKeepAlive && !isMainActivityForeground && !isOverlayOpen && !taskDismissed) {
            handleForegroundChanged(false)
            if (isInForegroundMode) return
        }
        val notif = Notification.Builder(this, KEEPALIVE_CHANNEL_ID)
            .setContentTitle("Antigravity")
            .setContentText(AppI18n.tr("正在同步状态...", "Syncing state..."))
            .setSmallIcon(R.drawable.ic_stat_gemini_star)
            .setOngoing(false)
            .setOnlyAlertOnce(true)
            .build()
        val promoted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(KEEPALIVE_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(KEEPALIVE_NOTIF_ID, notif)
            }
            isInForegroundMode = true
            foregroundNotifId = KEEPALIVE_NOTIF_ID
            hasMicrophoneFgs = false
        }.isSuccess
        if (promoted && !liveVoiceActive) {
            cancelAllForegroundNotifications(force = true)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val startedAsFgs = intent?.getBooleanExtra(EXTRA_STARTED_AS_FGS, false) == true
        val rawLiveVoiceStart = intent?.action == ACTION_LIVE_VOICE_STATE_CHANGED &&
            intent.getBooleanExtra(EXTRA_LIVE_VOICE_ACTIVE, false)
        val isFreshLiveVoiceStart = rawLiveVoiceStart &&
            !LiveVoiceForegroundPolicy.shouldIgnoreStaleVoiceEventSeq(
                intent?.getLongExtra(EXTRA_LIVE_VOICE_SEQ, 0L) ?: 0L,
                liveVoiceEventSeq.get()
            )
        if (isFreshLiveVoiceStart) {
            taskDismissed = false
        }
        if (taskDismissed && intent?.action != ACTION_STOP) {
            if (LiveVoiceForegroundPolicy.needsStaleStartForegroundSatisfaction(
                    intentWasLiveVoiceStart = rawLiveVoiceStart,
                    startedAsForegroundService = startedAsFgs,
                    isAlreadyInForegroundMode = isInForegroundMode
                )
            ) {
                satisfyStaleForegroundStartContract(allowBackgroundKeepAlive = false)
            }
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_STOP -> {
                liveRunning = false
                hasUnviewedCompletedReply = false
                liveVoiceActive = false
                liveVoiceStatus = ""
                pendingLiveVoiceActive = false
                pendingLiveVoiceStatus = ""
                releaseLiveVoiceWifiLock()
                cancelAllForegroundNotifications(force = true)
                onUserStopRequested?.invoke()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_LIVE_UPDATE -> {
                val shortStatus = intent.getStringExtra(EXTRA_SHORT_STATUS)?.ifBlank { null } ?: AppI18n.tr("执行中", "Running")
                val title = intent.getStringExtra(EXTRA_TITLE)?.ifBlank { null } ?: "Antigravity"
                val detail = intent.getStringExtra(EXTRA_DETAIL)?.ifBlank { null } ?: AppI18n.tr("正在处理...", "Working...")
                val progress = intent.getIntExtra(EXTRA_PROGRESS, -1)
                val isRunning = intent.getBooleanExtra(EXTRA_IS_RUNNING, true)
                handleLiveUpdate(shortStatus, title, detail, progress, isRunning)
                return START_NOT_STICKY
            }
            ACTION_FOREGROUND_CHANGED -> {
                val inFg = intent.getBooleanExtra(EXTRA_IN_FOREGROUND, false)
                isMainActivityForeground = inFg
                handleForegroundChanged(inFg)
                if (startedAsFgs && !isInForegroundMode) {
                    satisfyStaleForegroundStartContract(allowBackgroundKeepAlive = false)
                }
                return START_NOT_STICKY
            }
            ACTION_TAKEOVER_TASK, ACTION_STOP_TASK -> {
                liveRunning = false
                hasUnviewedCompletedReply = false
                syncIdleIslandState()
                onTaskCancelRequested?.invoke()
                val activeServer = phoneControlServer
                if (activeServer?.hasActiveVirtualDisplay() == true) {
                    Thread {
                        runCatching { activeServer.moveVdToFront(stopVd = true) }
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
            ACTION_ALWAYS_CAPSULE_CHANGED -> {
                if (!isMainActivityForeground && !taskDismissed) {
                    if (isAlwaysShowCapsuleEnabled() && !isOverlayOpen && !capsuleDismissedThisBg) {
                        val shown = AgyAccessibilityService.instance?.showFloatingOverlay(startCollapsed = true) == true
                        if (shown) {
                            isOverlayOpen = true
                            if (!liveVoiceActive) {
                                cancelAllForegroundNotifications()
                            }
                        } else {
                            syncIdleIslandState()
                        }
                    } else if (!isOverlayOpen) {
                        syncIdleIslandState()
                    }
                }
                return START_NOT_STICKY
            }
            ACTION_FOLLOW_UP_PROMPT -> {
                val prompt = intent.getStringExtra(EXTRA_PROMPT)?.trim().orEmpty()
                onFollowUpPromptRequested?.invoke(prompt)
                return START_NOT_STICKY
            }
            ACTION_SHOW_OVERLAY -> {
                isOverlayOpen = true
                if (!liveVoiceActive) {
                    cancelLiveTaskNotification()
                }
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
            ACTION_LIVE_VOICE_STATE_CHANGED -> {
                val active = intent.getBooleanExtra(EXTRA_LIVE_VOICE_ACTIVE, false)
                val intentSeq = intent.getLongExtra(EXTRA_LIVE_VOICE_SEQ, 0L)
                if (LiveVoiceForegroundPolicy.shouldIgnoreStaleVoiceEventSeq(intentSeq, liveVoiceEventSeq.get())) {
                    Log.i(TAG, "Ignoring stale ACTION_LIVE_VOICE_STATE_CHANGED seq=$intentSeq < ${liveVoiceEventSeq.get()}")
                    if (LiveVoiceForegroundPolicy.needsStaleStartForegroundSatisfaction(
                            intentWasLiveVoiceStart = active,
                            startedAsForegroundService = startedAsFgs,
                            isAlreadyInForegroundMode = isInForegroundMode
                        )
                    ) {
                        satisfyStaleForegroundStartContract(allowBackgroundKeepAlive = true)
                    }
                    return START_NOT_STICKY
                }
                val status = intent.getStringExtra(EXTRA_LIVE_VOICE_STATUS)?.ifBlank { null }.orEmpty()
                handleLiveVoiceStateChanged(active, status)
                if (startedAsFgs && !isInForegroundMode) {
                    satisfyStaleForegroundStartContract(allowBackgroundKeepAlive = false)
                }
                return START_NOT_STICKY
            }
            ACTION_HANGUP_LIVE_VOICE -> {
                onLiveVoiceHangupRequested?.invoke()
                    ?: LiveVoiceSessionManager.stopSession(applicationContext)
                return START_NOT_STICKY
            }
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_ID)
        if (liveVoiceActive) {
            postLiveVoiceNotification(liveVoiceStatus)
        } else if (!isMainActivityForeground && !isOverlayOpen) {
            if (liveRunning || hasUnviewedCompletedReply || isAlwaysShowIslandEnabled()) {
                postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon)
            } else {
                postKeepAliveNotification()
            }
        }
        if (startedAsFgs && !isInForegroundMode) {
            satisfyStaleForegroundStartContract(allowBackgroundKeepAlive = false)
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val recentlyActivated = (android.os.SystemClock.uptimeMillis() - lastMainActiveUptimeMs) in 0L..1_800L
        val voiceNowActive = liveVoiceActive || pendingLiveVoiceActive || LiveVoiceSessionManager.state.value.isActive
        val rootClass = rootIntent?.component?.className
        if (LiveVoiceForegroundPolicy.shouldIgnoreTaskRemoved(
                rootComponentClassName = rootClass,
                mainActivityClassName = MainActivity::class.java.name,
                isMainForeground = isMainActivityForeground,
                recentlyActivated = recentlyActivated,
                liveVoiceActive = voiceNowActive
            )
        ) {
            Log.i(TAG, "Ignoring onTaskRemoved (root=$rootClass, fg=$isMainActivityForeground, recent=$recentlyActivated, voice=$voiceNowActive)")
            return
        }
        taskDismissed = true
        isServiceAlive = false
        liveRunning = false
        hasUnviewedCompletedReply = false
        isOverlayOpen = false
        capsuleDismissedThisBg = false
        liveVoiceAutoOpenedCapsule = false
        liveVoiceActive = false
        liveVoiceStatus = ""
        pendingLiveVoiceActive = false
        pendingLiveVoiceStatus = ""
        releaseLiveVoiceWifiLock()
        runCatching { LiveVoiceSessionManager.shutdownStandby(applicationContext) }
        cancelAllForegroundNotifications(force = true)
        runCatching { AgyAccessibilityService.instance?.hideFloatingOverlay() }
        runCatching { LiveTaskStateHolder.clear() }
        runCatching {
            val cb = onTaskRemovedRequested ?: onUserStopRequested
            cb?.invoke()
        }
        runCatching { phoneControlServer?.stop() }
        phoneControlServer = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        isServiceAlive = false
        liveRunning = false
        hasUnviewedCompletedReply = false
        capsuleDismissedThisBg = false
        liveVoiceActive = false
        liveVoiceStatus = ""
        pendingLiveVoiceActive = false
        pendingLiveVoiceStatus = ""
        releaseLiveVoiceWifiLock()
        runCatching { LiveVoiceSessionManager.shutdownStandby(applicationContext) }
        cancelAllForegroundNotifications(force = true)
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
            AppI18n.tr("Antigravity 实时任务", "Antigravity Live Tasks"),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = AppI18n.tr("展示实时任务进度与超级岛状态", "Shows live task progress and Super Island status")
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        val keepAliveChannel = NotificationChannel(
            KEEPALIVE_CHANNEL_ID,
            AppI18n.tr("Antigravity 后台保活", "Antigravity Background"),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = AppI18n.tr("切到后台时维持本地引擎连接，划掉任务自动退出", "Keeps the local engine connected in the background; swipe away to exit")
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(liveChannel)
        nm.createNotificationChannel(keepAliveChannel)
    }

    private fun isAlwaysShowIslandEnabled(): Boolean = AppPrefs(this).alwaysShowSuperIsland

    private fun isAlwaysShowCapsuleEnabled(): Boolean = AppPrefs(this).alwaysShowFloatingCapsule

    private fun isStandbyIslandMode(): Boolean =
        !liveRunning && !hasUnviewedCompletedReply && isAlwaysShowIslandEnabled()

    private fun handleLiveVoiceStateChanged(active: Boolean, status: String) {
        liveVoiceActive = active
        pendingLiveVoiceActive = active
        if (status.isNotBlank()) {
            liveVoiceStatus = status
            pendingLiveVoiceStatus = status
        }
        if (active) {
            taskDismissed = false
            ensureWakeLockHeld()
            acquireLiveVoiceWifiLock()
            if (liveVoiceStatus.isBlank()) {
                liveVoiceStatus = AppI18n.tr("连接中", "Connecting")
            }
            postLiveVoiceNotification(liveVoiceStatus)
        } else {
            liveVoiceStatus = ""
            pendingLiveVoiceStatus = ""
            releaseLiveVoiceWifiLock()
            val shouldAutoHideCapsule = liveVoiceAutoOpenedCapsule && !isAlwaysShowCapsuleEnabled()
            liveVoiceAutoOpenedCapsule = false
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(LIVE_VOICE_NOTIF_ID)
            if (shouldAutoHideCapsule && !isMainActivityForeground && isOverlayOpen) {
                val hid = AgyAccessibilityService.instance?.hideFloatingOverlayIfCollapsed() == true
                if (hid) {
                    isOverlayOpen = false
                    handleForegroundChanged(false)
                    return
                }
            }
            if (isMainActivityForeground || isOverlayOpen) {
                cancelAllForegroundNotifications(force = true)
            } else {
                handleForegroundChanged(false)
            }
        }
    }

    private fun postLiveVoiceNotification(status: String) {
        if (taskDismissed) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openAppIntent = PendingIntent.getActivity(
            this, 30,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val hangupIntent = PendingIntent.getService(
            this, 31,
            Intent(this, AgyEngineService::class.java).apply { action = ACTION_HANGUP_LIVE_VOICE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val detail = status.ifBlank { AppI18n.tr("通话中", "In call") }
        val notif = Notification.Builder(this, LIVE_CHANNEL_ID)
            .setContentTitle(AppI18n.tr("实时语音", "Live voice"))
            .setContentText(detail)
            .setSmallIcon(R.drawable.ic_stat_gemini_star)
            .setColor(0xFF4285F4.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_CALL)
            .setContentIntent(openAppIntent)
            .addAction(Notification.Action.Builder(null, AppI18n.tr("挂断", "Hang up"), hangupIntent).build())
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }
            .build()

        val hasMicPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            this, android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (LiveVoiceForegroundPolicy.shouldAttemptMicrophoneFgsPromotion(
                isInForegroundMode = isInForegroundMode,
                foregroundNotifId = foregroundNotifId,
                liveVoiceNotifId = LIVE_VOICE_NOTIF_ID,
                hasMicPermission = hasMicPerm,
                hasMicrophoneFgs = hasMicrophoneFgs
            )
        ) {
            val promoted = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val fgsType = if (hasMicPerm) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    }
                    startForeground(LIVE_VOICE_NOTIF_ID, notif, fgsType)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicPerm) {
                    startForeground(LIVE_VOICE_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                } else {
                    startForeground(LIVE_VOICE_NOTIF_ID, notif)
                }
                isInForegroundMode = true
                foregroundNotifId = LIVE_VOICE_NOTIF_ID
                hasMicrophoneFgs = hasMicPerm
                nm.cancel(LIVE_NOTIF_ID)
                nm.cancel(KEEPALIVE_NOTIF_ID)
                Log.i(TAG, "Promoted LiveVoice FGS (hasMicFgs=$hasMicrophoneFgs, mainFg=$isMainActivityForeground)")
            }
            if (promoted.isSuccess) return
            Log.w(TAG, "liveVoice startForeground(microphone) failed, falling back to SPECIAL_USE: ${promoted.exceptionOrNull()?.message}")
            if (!isInForegroundMode || foregroundNotifId != LIVE_VOICE_NOTIF_ID) {
                val fallback = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        startForeground(LIVE_VOICE_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    } else {
                        startForeground(LIVE_VOICE_NOTIF_ID, notif)
                    }
                    isInForegroundMode = true
                    foregroundNotifId = LIVE_VOICE_NOTIF_ID
                    hasMicrophoneFgs = false
                    nm.cancel(LIVE_NOTIF_ID)
                    nm.cancel(KEEPALIVE_NOTIF_ID)
                }
                if (fallback.isSuccess) return
            }
        }
        runCatching { nm.notify(LIVE_VOICE_NOTIF_ID, notif) }
    }

    private fun syncIdleIslandState() {
        if (liveVoiceActive) return
        if (!liveRunning && !hasUnviewedCompletedReply) {
            when {
                isMainActivityForeground || isOverlayOpen -> cancelAllForegroundNotifications()
                isAlwaysShowIslandEnabled() -> postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon, suppressFloat = true)
                else -> postKeepAliveNotification()
            }
        }
    }

    private fun handleOverlayVisibilityChanged(visible: Boolean) {
        if (visible) {
            isOverlayOpen = true
            if (liveVoiceActive) {
                if (!hasMicrophoneFgs || !isInForegroundMode || foregroundNotifId != LIVE_VOICE_NOTIF_ID) {
                    postLiveVoiceNotification(liveVoiceStatus)
                }
            } else {
                cancelAllForegroundNotifications()
            }
        } else {
            isOverlayOpen = false
            liveVoiceAutoOpenedCapsule = false
            if (!isMainActivityForeground) {
                capsuleDismissedThisBg = true
            }
            if (liveVoiceActive) {
                postLiveVoiceNotification(liveVoiceStatus)
                return
            }
            if (!isMainActivityForeground && !taskDismissed) {
                if (liveRunning || hasUnviewedCompletedReply || isAlwaysShowIslandEnabled()) {
                    postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon, suppressFloat = true)
                } else {
                    postKeepAliveNotification()
                }
            }
        }
    }

    private fun handleForegroundChanged(inForeground: Boolean) {
        if (inForeground) {
            hasUnviewedCompletedReply = false
            isOverlayOpen = false
            capsuleDismissedThisBg = false
            liveVoiceAutoOpenedCapsule = false
            AgyAccessibilityService.instance?.hideFloatingOverlay()
            if (liveVoiceActive) {
                // Upgrade to FOREGROUND_SERVICE_TYPE_MICROPHONE now if earlier background start fell back.
                if (!hasMicrophoneFgs || !isInForegroundMode || foregroundNotifId != LIVE_VOICE_NOTIF_ID) {
                    postLiveVoiceNotification(liveVoiceStatus)
                }
            } else {
                cancelAllForegroundNotifications()
            }
        } else if (!taskDismissed) {
            if (liveVoiceActive) {
                postLiveVoiceNotification(liveVoiceStatus)
                if (!isOverlayOpen && !capsuleDismissedThisBg) {
                    val shown = AgyAccessibilityService.instance?.showFloatingOverlay(startCollapsed = true) == true
                    if (shown) {
                        isOverlayOpen = true
                        liveVoiceAutoOpenedCapsule = !isAlwaysShowCapsuleEnabled()
                    }
                }
                return
            }
            if (isOverlayOpen) return
            if (isAlwaysShowCapsuleEnabled() && !capsuleDismissedThisBg) {
                val shown = AgyAccessibilityService.instance?.showFloatingOverlay(startCollapsed = true) == true
                if (shown) {
                    isOverlayOpen = true
                    cancelAllForegroundNotifications()
                    return
                }
            }
            val snap = LiveTaskStateHolder.state.value
            val runningNow = liveRunning || snap.isRunning || snap.hasAnyRunningTask
            val needsLiveIsland = runningNow || hasUnviewedCompletedReply || isAlwaysShowIslandEnabled()
            if (needsLiveIsland) {
                if (runningNow) {
                    liveRunning = true
                    hasUnviewedCompletedReply = false
                    if (liveShortStatus.isBlank()) {
                        liveShortStatus = snap.shortStatus.ifBlank { AppI18n.tr("执行中", "Running") }
                    }
                }
                if (isInForegroundMode && foregroundNotifId == LIVE_NOTIF_ID) return
                postLiveTaskNotification(GeminiRainbowStarRenderer.staticIcon)
            } else {
                if (isInForegroundMode && foregroundNotifId == KEEPALIVE_NOTIF_ID) return
                postKeepAliveNotification()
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

        if (liveVoiceActive) {
            hasUnviewedCompletedReply = !isRunning && !isMainActivityForeground
            return
        }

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

    private fun cancelAllForegroundNotifications(force: Boolean = false) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!LiveVoiceForegroundPolicy.shouldAllowCancelForegroundNotifications(liveVoiceActive, force)) {
            nm.cancel(LIVE_NOTIF_ID)
            nm.cancel(KEEPALIVE_NOTIF_ID)
            nm.cancel(NOTIF_ID)
            return
        }
        if (isInForegroundMode) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            isInForegroundMode = false
            foregroundNotifId = 0
            hasMicrophoneFgs = false
        }
        nm.cancel(LIVE_NOTIF_ID)
        nm.cancel(KEEPALIVE_NOTIF_ID)
        nm.cancel(LIVE_VOICE_NOTIF_ID)
        nm.cancel(NOTIF_ID)
    }

    private fun cancelLiveTaskNotification() {
        cancelAllForegroundNotifications(force = false)
    }

    private fun postKeepAliveNotification() {
        if (taskDismissed || LiveVoiceForegroundPolicy.shouldBlockNonVoiceForegroundNotification(liveVoiceActive)) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openAppIntent = PendingIntent.getActivity(
            this, 20,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val exitIntent = PendingIntent.getService(
            this, 21,
            Intent(this, AgyEngineService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = Notification.Builder(this, KEEPALIVE_CHANNEL_ID)
            .setContentTitle(AppI18n.tr("Antigravity 后台待命中", "Antigravity running in background"))
            .setContentText(AppI18n.tr("切回应用继续对话，从最近任务划掉即退出", "Tap to return to chat; swipe from recents to exit"))
            .setSmallIcon(R.drawable.ic_stat_gemini_star)
            .setColor(0xFF1F2126.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(Notification.Action.Builder(null, AppI18n.tr("退出", "Exit"), exitIntent).build())
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }
            .build()
        if (!isInForegroundMode || foregroundNotifId != KEEPALIVE_NOTIF_ID) {
            val promoted = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(KEEPALIVE_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(KEEPALIVE_NOTIF_ID, notif)
                }
                isInForegroundMode = true
                foregroundNotifId = KEEPALIVE_NOTIF_ID
                hasMicrophoneFgs = false
                nm.cancel(LIVE_NOTIF_ID)
            }
            if (promoted.isSuccess) return
            Log.w(TAG, "keepalive startForeground failed: ${promoted.exceptionOrNull()?.message}")
        }
        runCatching { nm.notify(KEEPALIVE_NOTIF_ID, notif) }
    }

    private fun postLiveTaskNotification(colorBitmap: Bitmap, suppressFloat: Boolean = false) {
        if (taskDismissed || LiveVoiceForegroundPolicy.shouldBlockNonVoiceForegroundNotification(liveVoiceActive)) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = buildSuperIslandNotification(colorBitmap, suppressFloat = suppressFloat)
        if (!isInForegroundMode || foregroundNotifId != LIVE_NOTIF_ID) {
            val promoted = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(LIVE_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(LIVE_NOTIF_ID, notif)
                }
                isInForegroundMode = true
                foregroundNotifId = LIVE_NOTIF_ID
                hasMicrophoneFgs = false
                nm.cancel(KEEPALIVE_NOTIF_ID)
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
        val effectiveShortStatus = if (isStandby) {
            AppI18n.tr("就绪", "Ready")
        } else {
            liveShortStatus.ifBlank { AppI18n.tr("思考中", "Thinking") }
        }
        val snap = LiveTaskStateHolder.state.value
        val (resolvedTitle, resolvedBody) = when {
            isStandby -> "Antigravity" to AppI18n.tr("点击随时发起对话", "Tap anytime to start a chat")
            snap.startedAtMs > 0L -> LiveTaskStateHolder.buildCapsuleLines(snap)
            else -> liveTitle to liveDetail.ifBlank { AppI18n.tr("处理中...", "Working...") }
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
            .setSmallIcon(if (isStandby) colorIcon else Icon.createWithResource(this, R.drawable.ic_stat_gemini_star))
            .setColor(if (isStandby) Color.TRANSPARENT else 0xFF1F2126.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(overlayIntent)
            .addExtras(extras)

        when {
            liveRunning -> {
                builder.addAction(Notification.Action.Builder(null, AppI18n.tr("打断", "Stop"), takeoverIntent).build())
                builder.addAction(Notification.Action.Builder(null, AppI18n.tr("查看思维链", "View"), overlayIntent).build())
            }
            isStandby -> {
                // Standby card omits bottom action button; tapping the card itself opens the overlay.
            }
            else -> {
                builder.addAction(Notification.Action.Builder(null, AppI18n.tr("查看回复", "View Reply"), overlayIntent).build())
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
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
                put("protocol", 3)
                put("business", "antigravity")
                put("enableFloat", true)
                put("updatable", true)
                put("showSmallIcon", false)
                put("islandFirstFloat", !isStandby && !suppressFloat)
                put("ticker", tickerText)
                put("tickerPic", PIC_KEY_STAR)
                put("tickerPicDark", PIC_KEY_STAR)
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
                                put("actionTitle", AppI18n.tr("打断", "Stop"))
                            })
                            put(JSONObject().apply {
                                put("type", 0)
                                put("actionTitle", AppI18n.tr("查看思维链", "View"))
                            })
                        })
                    }
                    isStandby -> {
                        // Clean standby card without bottom button; tapping the card opens the overlay.
                    }
                    else -> {
                        put("actions", JSONArray().apply {
                            put(JSONObject().apply {
                                put("type", 0)
                                put("actionTitle", AppI18n.tr("查看回复", "View Reply"))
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
        private const val KEEPALIVE_CHANNEL_ID = "agy_keepalive_channel"
        private const val NOTIF_ID = 1001
        private const val LIVE_NOTIF_ID = 1002
        private const val KEEPALIVE_NOTIF_ID = 1003
        private const val LIVE_VOICE_NOTIF_ID = 1004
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
        const val ACTION_ALWAYS_CAPSULE_CHANGED = "com.antigravity.mobile.ACTION_ALWAYS_CAPSULE_CHANGED"
        const val ACTION_SHOW_OVERLAY = "com.antigravity.mobile.ACTION_SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.antigravity.mobile.ACTION_HIDE_OVERLAY"
        const val ACTION_OVERLAY_VISIBILITY_CHANGED = "com.antigravity.mobile.ACTION_OVERLAY_VISIBILITY_CHANGED"
        const val ACTION_LIVE_VOICE_STATE_CHANGED = "com.antigravity.mobile.ACTION_LIVE_VOICE_STATE_CHANGED"
        const val ACTION_HANGUP_LIVE_VOICE = "com.antigravity.mobile.ACTION_HANGUP_LIVE_VOICE"

        const val EXTRA_STATUS = "extra_status"
        const val EXTRA_SHORT_STATUS = "extra_short_status"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_DETAIL = "extra_detail"
        const val EXTRA_PROGRESS = "extra_progress"
        const val EXTRA_IS_RUNNING = "extra_is_running"
        const val EXTRA_IN_FOREGROUND = "extra_in_foreground"
        const val EXTRA_OVERLAY_VISIBLE = "extra_overlay_visible"
        const val EXTRA_PROMPT = "extra_prompt"
        const val EXTRA_LIVE_VOICE_ACTIVE = "extra_live_voice_active"
        const val EXTRA_LIVE_VOICE_STATUS = "extra_live_voice_status"
        const val EXTRA_LIVE_VOICE_SEQ = "extra_live_voice_seq"
        const val EXTRA_STARTED_AS_FGS = "extra_started_as_fgs"

        private val liveVoiceEventSeq = AtomicLong(0L)

        @Volatile
        private var activeInstance: AgyEngineService? = null

        @Volatile
        private var pendingLiveVoiceActive: Boolean = false

        @Volatile
        private var pendingLiveVoiceStatus: String = ""

        @Volatile
        var isMainActivityForeground: Boolean = false
            private set

        @Volatile
        var isServiceAlive: Boolean = false
            private set

        @Volatile
        private var taskDismissed: Boolean = false

        @Volatile
        private var lastMainActiveUptimeMs: Long = 0L

        var onUserStopRequested: (() -> Unit)? = null
        var onTaskRemovedRequested: (() -> Unit)? = null

        fun clearTaskDismissed() {
            taskDismissed = false
            lastMainActiveUptimeMs = android.os.SystemClock.uptimeMillis()
        }
        var onTaskCancelRequested: (() -> Unit)? = null
        var onFollowUpPromptRequested: ((String) -> Unit)? = null
        var onAudioPromptRequested: ((AttachedAudio) -> Unit)? = null
        var onAttachImageUriRequested: ((android.net.Uri) -> Unit)? = null
        var onAttachFileUriRequested: ((android.net.Uri) -> Unit)? = null
        var onRemoveAttachedImageRequested: ((Int) -> Unit)? = null
        var onRemoveAttachedFileRequested: ((Int) -> Unit)? = null
        var onSelectSessionRequested: ((SessionSummary) -> Unit)? = null
        var onExitSessionRequested: (() -> Unit)? = null
        var onTogglePinSessionRequested: ((String) -> Unit)? = null
        var onRenameSessionRequested: ((String, String) -> Unit)? = null
        var onDeleteSessionRequested: ((String) -> Unit)? = null
        var onStartLiveVoiceRequested: (() -> Unit)? = null
        var onStopLiveVoiceRequested: (() -> Unit)? = null
        var onLiveVoiceHangupRequested: (() -> Unit)? = null
        var onFocusLiveVoiceSessionRequested: (() -> Unit)? = null
        var onRespondElicitationFromOverlay: ((rpcId: Long, action: String, content: Map<String, Any>) -> Unit)? = null
        var onExitPlanModeFromOverlay: (() -> Unit)? = null
        var onApprovePlanFromOverlay: (() -> Unit)? = null
        var onDismissPlanApprovalFromOverlay: (() -> Unit)? = null
        var onAddQuotedSnippetFromOverlay: ((text: String, sourceRole: String) -> Unit)? = null
        var onRemoveQuotedSnippetFromOverlay: ((id: String) -> Unit)? = null

        fun respondElicitationFromOverlay(rpcId: Long, action: String, content: Map<String, Any> = emptyMap()) {
            val cb = onRespondElicitationFromOverlay ?: return
            Handler(Looper.getMainLooper()).post { cb.invoke(rpcId, action, content) }
        }

        fun exitPlanModeFromOverlay() {
            val cb = onExitPlanModeFromOverlay ?: return
            Handler(Looper.getMainLooper()).post { cb.invoke() }
        }

        fun approvePlanFromOverlay() {
            val cb = onApprovePlanFromOverlay ?: return
            Handler(Looper.getMainLooper()).post { cb.invoke() }
        }

        fun dismissPlanApprovalFromOverlay() {
            val cb = onDismissPlanApprovalFromOverlay ?: return
            Handler(Looper.getMainLooper()).post { cb.invoke() }
        }

        fun addQuotedSnippetFromOverlay(text: String, sourceRole: String) {
            val cb = onAddQuotedSnippetFromOverlay ?: return
            Handler(Looper.getMainLooper()).post { cb.invoke(text, sourceRole) }
        }

        fun removeQuotedSnippetFromOverlay(id: String) {
            val cb = onRemoveQuotedSnippetFromOverlay ?: return
            Handler(Looper.getMainLooper()).post { cb.invoke(id) }
        }

        fun requestFocusLiveVoiceSession() {
            val cb = onFocusLiveVoiceSessionRequested ?: return
            Handler(Looper.getMainLooper()).post { cb.invoke() }
        }

        fun setLiveVoiceActive(context: Context, active: Boolean, status: String = "") {
            val seq = liveVoiceEventSeq.incrementAndGet()
            pendingLiveVoiceActive = active
            if (active) {
                taskDismissed = false
                if (status.isNotBlank()) pendingLiveVoiceStatus = status
            } else {
                pendingLiveVoiceStatus = ""
            }
            val inst = activeInstance
            if (inst != null && Looper.myLooper() == Looper.getMainLooper()) {
                // Apply synchronously on main thread to eliminate async Intent races (both start FGS
                // promotion before MainActivity pauses and rapid hangup -> restart sequencing).
                runCatching { inst.handleLiveVoiceStateChanged(active, status) }
                return
            }
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_LIVE_VOICE_STATE_CHANGED
                putExtra(EXTRA_LIVE_VOICE_ACTIVE, active)
                putExtra(EXTRA_LIVE_VOICE_STATUS, status)
                putExtra(EXTRA_LIVE_VOICE_SEQ, seq)
            }
            if (active) {
                intent.putExtra(EXTRA_STARTED_AS_FGS, true)
                runCatching { context.startForegroundService(intent) }
                    .onFailure {
                        intent.putExtra(EXTRA_STARTED_AS_FGS, false)
                        runCatching { context.startService(intent) }
                    }
            } else if (isServiceAlive) {
                runCatching { context.startService(intent) }
            }
        }

        fun ensureLiveVoiceMicrophoneFgsNow(context: Context) {
            val voiceActive = pendingLiveVoiceActive || LiveVoiceSessionManager.state.value.isActive
            if (!voiceActive) return
            val status = pendingLiveVoiceStatus.ifBlank {
                LiveVoiceSessionManager.state.value.statusDetail.ifBlank { AppI18n.tr("通话中", "In call") }
            }
            val inst = activeInstance
            if (inst != null && Looper.myLooper() == Looper.getMainLooper()) {
                runCatching { inst.handleLiveVoiceStateChanged(true, status) }
            } else {
                setLiveVoiceActive(context, active = true, status = status)
            }
        }

        fun updateLiveVoiceNotification(context: Context, status: String) {
            if (!pendingLiveVoiceActive || !isServiceAlive || taskDismissed) return
            val seq = liveVoiceEventSeq.incrementAndGet()
            if (status.isNotBlank()) pendingLiveVoiceStatus = status
            val inst = activeInstance
            if (inst != null && Looper.myLooper() == Looper.getMainLooper()) {
                runCatching { inst.handleLiveVoiceStateChanged(true, status) }
                return
            }
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_LIVE_VOICE_STATE_CHANGED
                putExtra(EXTRA_LIVE_VOICE_ACTIVE, true)
                putExtra(EXTRA_LIVE_VOICE_STATUS, status)
                putExtra(EXTRA_LIVE_VOICE_SEQ, seq)
            }
            runCatching { context.startService(intent) }
        }

        fun requestStartLiveVoiceFromOverlay(context: Context) {
            val cb = onStartLiveVoiceRequested
            if (cb != null) {
                Handler(Looper.getMainLooper()).post { cb.invoke() }
            } else {
                LiveVoiceSessionManager.startSession(
                    context = context.applicationContext,
                    mode = AppPrefs(context).executionMode
                )
            }
        }

        fun requestStopLiveVoiceFromOverlay(context: Context) {
            val cb = onStopLiveVoiceRequested
            if (cb != null) {
                Handler(Looper.getMainLooper()).post { cb.invoke() }
            } else {
                LiveVoiceSessionManager.stopSession(context.applicationContext)
            }
        }

        fun selectSessionFromOverlay(session: SessionSummary) {
            onSelectSessionRequested?.invoke(session)
        }

        fun exitSessionFromOverlay() {
            onExitSessionRequested?.invoke()
        }

        fun togglePinSessionFromOverlay(sessionId: String) {
            onTogglePinSessionRequested?.invoke(sessionId)
        }

        fun renameSessionFromOverlay(sessionId: String, newTitle: String) {
            onRenameSessionRequested?.invoke(sessionId, newTitle)
        }

        fun deleteSessionFromOverlay(sessionId: String) {
            onDeleteSessionRequested?.invoke(sessionId)
        }

        fun setMainForeground(context: Context, inForeground: Boolean) {
            val voiceActive = pendingLiveVoiceActive || LiveVoiceSessionManager.state.value.isActive
            if (!inForeground && voiceActive) {
                // Lock in FOREGROUND_SERVICE_TYPE_MICROPHONE before MainActivity finishes pausing.
                ensureLiveVoiceMicrophoneFgsNow(context)
            }
            isMainActivityForeground = inForeground
            if (inForeground) {
                taskDismissed = false
                lastMainActiveUptimeMs = android.os.SystemClock.uptimeMillis()
                if (voiceActive) {
                    ensureLiveVoiceMicrophoneFgsNow(context)
                }
            }
            if (!isServiceAlive || (!inForeground && taskDismissed)) return
            val inst = activeInstance
            if (inst != null && Looper.myLooper() == Looper.getMainLooper()) {
                runCatching { inst.handleForegroundChanged(inForeground) }
                return
            }
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_FOREGROUND_CHANGED
                putExtra(EXTRA_IN_FOREGROUND, inForeground)
            }
            runCatching { context.startService(intent) }.onFailure { e ->
                if (!inForeground) {
                    intent.putExtra(EXTRA_STARTED_AS_FGS, true)
                    runCatching { context.startForegroundService(intent) }
                        .onFailure { fe -> Log.w(TAG, "setMainForeground($inForeground) failed: ${fe.message}") }
                } else {
                    Log.w(TAG, "setMainForeground($inForeground) failed: ${e.message}")
                }
            }
        }

        fun setAlwaysShowSuperIsland(context: Context, enabled: Boolean) {
            if (!isServiceAlive) return
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_ALWAYS_ISLAND_CHANGED
            }
            runCatching { context.startService(intent) }
        }

        fun setAlwaysShowFloatingCapsule(context: Context, enabled: Boolean) {
            if (!isServiceAlive) return
            val intent = Intent(context, AgyEngineService::class.java).apply {
                action = ACTION_ALWAYS_CAPSULE_CHANGED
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
            if (taskDismissed) return
            val intent = Intent(context, AgyEngineService::class.java).apply {
                putExtra(EXTRA_STATUS, statusText)
            }
            val needsForegroundStart = !isMainActivityForeground
            if (needsForegroundStart) {
                intent.putExtra(EXTRA_STARTED_AS_FGS, true)
                runCatching { context.startForegroundService(intent) }
                    .onFailure {
                        intent.putExtra(EXTRA_STARTED_AS_FGS, false)
                        runCatching { context.startService(intent) }
                    }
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
            if (taskDismissed) return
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

        fun finishLiveTask(context: Context, summary: String = AppI18n.tr("点击查看回复", "Tap to view reply")) {
            updateLiveTask(
                context = context,
                shortStatus = AppI18n.tr("回答完毕", "Done"),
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

        private const val AUTH_NOTIF_ID = 1005

        fun postAuthContinueNotification(context: Context, url: String) {
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val openIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val pi = PendingIntent.getActivity(
                    context,
                    AUTH_NOTIF_ID,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notif = Notification.Builder(context, LIVE_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_gemini_star)
                    .setContentTitle(AppI18n.tr("继续 Google 登录", "Continue Google Sign-In"))
                    .setContentText(AppI18n.tr("点击打开浏览器完成账号授权", "Tap to open browser and finish signing in"))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_STATUS)
                    .build()
                nm.notify(AUTH_NOTIF_ID, notif)
            }
        }

        fun cancelAuthContinueNotification(context: Context) {
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(AUTH_NOTIF_ID)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AgyEngineService::class.java))
        }
    }
}
