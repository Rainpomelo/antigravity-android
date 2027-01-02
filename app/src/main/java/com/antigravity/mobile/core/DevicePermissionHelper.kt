package com.antigravity.mobile.core

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class DevicePermissionItem(
    val id: String,
    val title: String,
    val purpose: String,
    val granted: Boolean?,
    val grantedLabel: String = AppI18n.tr("已授权", "Granted"),
    val deniedLabel: String = AppI18n.tr("未授权", "Not granted"),
    val unknownLabel: String = AppI18n.tr("去设置", "Open Settings")
)

object DevicePermissionHelper {

    internal fun shouldAutoRestoreAccessibility(
        autoKeepAccessibility: Boolean,
        mode: ExecutionMode,
        hasWriteSecureSettings: Boolean,
        isServiceRunning: Boolean
    ): Boolean = autoKeepAccessibility &&
        !isServiceRunning &&
        (mode == ExecutionMode.ROOT || hasWriteSecureSettings)

    const val ID_ACCESSIBILITY = "accessibility"
    const val ID_WRITE_SETTINGS = "write_settings"
    const val ID_DND_POLICY = "dnd_policy"
    const val ID_MICROPHONE = "microphone"
    const val ID_INSTALL_PACKAGES = "install_packages"
    const val ADB_GRANT_SECURE_SETTINGS_CMD =
        "adb shell pm grant com.antigravity.mobile android.permission.WRITE_SECURE_SETTINGS"

    private const val ID_NOTIFICATIONS = "notifications"
    private const val ID_PROMOTED_NOTIFICATIONS = "promoted_notifications"
    private const val ID_BATTERY = "battery"
    private const val ID_STORAGE = "storage"
    private const val ID_MIUI_AUTOSTART = "miui_autostart"
    private const val ID_MIUI_BG_POPUP = "miui_bg_popup"
    private const val ID_ROOT = "root"

    private const val OP_MIUI_AUTO_START = 10008
    private const val OP_MIUI_BACKGROUND_START_ACTIVITY = 10021
    private const val ACTION_MIUI_AUTO_START = "miui.intent.action.OP_AUTO_START"
    private const val ACTION_MIUI_APP_PERM_EDITOR = "miui.intent.action.APP_PERM_EDITOR"
    private const val ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS =
        "android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS"

    private val accRestoreMutex = Mutex()

    private val ROOT_MANAGER_PACKAGES = listOf(
        "com.sukisu.nova",
        "com.rifsxd.ksunext",
        "me.weishu.kernelsu",
        "com.topjohnwu.magisk",
        "me.bmax.apatch"
    )

    fun inspectSyncPermissions(
        context: Context,
        rootGranted: Boolean? = null,
        autoKeepEnabled: Boolean = true
    ): List<DevicePermissionItem> {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val pkg = context.packageName

        val items = mutableListOf<DevicePermissionItem>()

        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED && (nm?.areNotificationsEnabled() != false)
        } else {
            nm?.areNotificationsEnabled() ?: true
        }
        items += DevicePermissionItem(
            id = ID_NOTIFICATIONS,
            title = AppI18n.tr("通知权限", "Notifications"),
            purpose = AppI18n.tr(
                "用于显示任务完成提醒、前台引擎运行状态及超级岛通知通道",
                "Shows task completion alerts, engine status, and Super Island live updates"
            ),
            granted = notifGranted
        )

        if (Build.VERSION.SDK_INT >= 36) {
            val promotedGranted = runCatching { nm?.canPostPromotedNotifications() }.getOrNull()
            items += DevicePermissionItem(
                id = ID_PROMOTED_NOTIFICATIONS,
                title = AppI18n.tr("超级岛 / 实时焦点通知", "Super Island / Live Updates"),
                purpose = AppI18n.tr(
                    "用于在状态栏与锁屏展示超级岛实时胶囊进度，随时点击呼出浮窗",
                    "Displays live capsule progress on the status bar and lock screen for quick overlay access"
                ),
                granted = promotedGranted
            )
        }

        val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        items += DevicePermissionItem(
            id = ID_MICROPHONE,
            title = AppI18n.tr("麦克风权限", "Microphone"),
            purpose = AppI18n.tr(
                "用于浮窗语音直发（16kHz 原生音频），不抢占底层应用音频与窗口焦点",
                "Enables direct voice messages from the overlay (16kHz WAV) without stealing audio or window focus"
            ),
            granted = micGranted
        )

        val accEnabled = isAccessibilityEnabled(context)
        val accModeLabel = when {
            autoKeepEnabled && rootGranted == true -> AppI18n.tr("已开启 · ROOT", "On · ROOT")
            autoKeepEnabled && hasWriteSecureSettings(context) -> AppI18n.tr("已开启 · ADB", "On · ADB")
            else -> AppI18n.tr("已开启 · 手动", "On · Manual")
        }
        items += DevicePermissionItem(
            id = ID_ACCESSIBILITY,
            title = AppI18n.tr("无障碍权限检测", "Accessibility Service"),
            purpose = AppI18n.tr(
                "用于普通模式截屏、点击、滑动、中文输入，以及穿透浮窗和通知读取并直接点击底层控件",
                "Used for screenshots, taps, swipes, text input, and passthrough overlay interaction in Normal mode"
            ),
            granted = accEnabled,
            grantedLabel = accModeLabel,
            deniedLabel = AppI18n.tr("未开启", "Off")
        )

        val canWriteSettings = runCatching { Settings.System.canWrite(context) }.getOrDefault(false)
        items += DevicePermissionItem(
            id = ID_WRITE_SETTINGS,
            title = AppI18n.tr("修改系统设置", "Modify System Settings"),
            purpose = AppI18n.tr(
                "用于普通模式下直接调节屏幕亮度、自动旋转与熄屏时间（手电筒与音量无需此权限）",
                "Allows adjusting brightness, auto-rotate, and screen timeout directly in Normal mode"
            ),
            granted = canWriteSettings
        )

        val dndGranted = runCatching { nm?.isNotificationPolicyAccessGranted == true }.getOrDefault(false)
        items += DevicePermissionItem(
            id = ID_DND_POLICY,
            title = AppI18n.tr("勿扰权限", "Do Not Disturb Access"),
            purpose = AppI18n.tr(
                "用于普通模式下直接开启/关闭勿扰模式与切换完全静音",
                "Allows toggling Do Not Disturb and silent ringer mode directly in Normal mode"
            ),
            granted = dndGranted
        )

        val batteryIgnored = runCatching { pm?.isIgnoringBatteryOptimizations(pkg) == true }.getOrDefault(false)
        items += DevicePermissionItem(
            id = ID_BATTERY,
            title = AppI18n.tr("忽略电池优化（后台保活）", "Battery Optimization Exemption"),
            purpose = AppI18n.tr(
                "用于防止息屏或切后台时系统杀掉本地引擎进程，保障长任务不断连",
                "Prevents the system from killing the local engine during long tasks in the background"
            ),
            granted = batteryIgnored
        )

        val storageGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
        items += DevicePermissionItem(
            id = ID_STORAGE,
            title = AppI18n.tr("所有文件访问权限", "All Files Access"),
            purpose = AppI18n.tr(
                "用于普通模式下直接读写手机存储 (/sdcard) 中的工作区项目与各类文件",
                "Allows reading and writing workspace projects and files under /sdcard in Normal mode"
            ),
            granted = storageGranted
        )

        val installAllowed = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        items += DevicePermissionItem(
            id = ID_INSTALL_PACKAGES,
            title = AppI18n.tr("允许安装未知应用", "Install Unknown Apps"),
            purpose = AppI18n.tr(
                "用于应用内下载新版 APK 后直接拉起系统安装器完成升级",
                "Allows launching the system installer directly after downloading an in-app APK update"
            ),
            granted = installAllowed
        )

        if (hasMiuiPermEditor(context) || canResolveAction(context, ACTION_MIUI_AUTO_START)) {
            items += DevicePermissionItem(
                id = ID_MIUI_AUTOSTART,
                title = AppI18n.tr("自启动（HyperOS / MIUI）", "Autostart (HyperOS / MIUI)"),
                purpose = AppI18n.tr(
                    "允许系统在后台自动拉起本地引擎与无障碍服务，降低被杀后掉线概率",
                    "Allows restarting the local engine and accessibility service automatically in the background"
                ),
                granted = checkMiuiOpAllowed(context, OP_MIUI_AUTO_START)
            )
        }

        if (hasMiuiPermEditor(context)) {
            items += DevicePermissionItem(
                id = ID_MIUI_BG_POPUP,
                title = AppI18n.tr("后台弹出界面（HyperOS / MIUI）", "Background Pop-ups (HyperOS / MIUI)"),
                purpose = AppI18n.tr(
                    "用于任务在后台执行时跨应用拉起目标软件、链接或快捷浮窗",
                    "Allows opening target apps, links, or the quick overlay from background tasks"
                ),
                granted = checkMiuiOpAllowed(context, OP_MIUI_BACKGROUND_START_ACTIVITY)
            )
        }

        return items
    }

    fun buildRootItem(rootGranted: Boolean?): DevicePermissionItem = DevicePermissionItem(
        id = ID_ROOT,
        title = AppI18n.tr("ROOT 超级用户权限", "ROOT Superuser"),
        purpose = AppI18n.tr(
            "用于 ROOT 模式系统级终端、后台虚拟屏 (--vd)、单图层透视截图 (shot --app) 及系统开关控制",
            "Used for Root shell access, background virtual displays (--vd), app-layer screenshots (shot --app), and system toggles"
        ),
        granted = rootGranted,
        unknownLabel = AppI18n.tr("检测中", "Checking")
    )

    suspend fun checkRootGranted(): Boolean = withContext(Dispatchers.IO) {
        val (code, out) = runSuCommand("id", timeoutMs = 1500L)
        code == 0 && out.contains("uid=0")
    }

    /**
     * Ensures AgyAccessibilityService is enabled in Settings.Secure (and bound),
     * preserving all other enabled accessibility services intact.
     * Self-grants WRITE_SECURE_SETTINGS via su once when available so later restores
     * run directly in-process in a few milliseconds.
     */
    suspend fun ensureAccessibilityEnabledViaRoot(
        context: Context,
        allowRootGrant: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        if (AgyAccessibilityService.instance != null && isAccessibilityServiceListedEnabled(context)) {
            return@withContext true
        }
        accRestoreMutex.withLock {
            if (AgyAccessibilityService.instance != null && isAccessibilityServiceListedEnabled(context)) {
                return@withLock true
            }
            val appCtx = context.applicationContext
            val pkg = appCtx.packageName
            val targetEntry = "$pkg/.core.AgyAccessibilityService"
            val targetClass = AgyAccessibilityService::class.java.name

            val raw = Settings.Secure.getString(
                appCtx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()

            val entries = raw.split(':')
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

            val others = entries.filter { entry ->
                val cn = ComponentName.unflattenFromString(entry)
                if (cn != null) cn.packageName != pkg else !entry.startsWith("$pkg/")
            }
            val alreadyListed = entries.any { entry ->
                val cn = ComponentName.unflattenFromString(entry)
                cn != null && cn.packageName == pkg && cn.className == targetClass
            }

            val withoutSelf = others.joinToString(":")
            val withSelf = (others + targetEntry).joinToString(":")

            if (allowRootGrant && !hasWriteSecureSettings(appCtx)) {
                runSuCommand("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")
            }

            if (alreadyListed && AgyAccessibilityService.instance == null) {
                writeSecureAccessibility(
                    appCtx,
                    withoutSelf,
                    enabledFlag = if (others.isNotEmpty()) 1 else 0,
                    allowRootFallback = allowRootGrant
                )
                delay(150L)
            }
            return@withLock writeSecureAccessibility(
                appCtx,
                withSelf,
                enabledFlag = 1,
                allowRootFallback = allowRootGrant
            )
        }
    }

    /**
     * Disables only AgyAccessibilityService while keeping all other accessibility services intact.
     * Returns true if disabled via WRITE_SECURE_SETTINGS or su; false if system Settings UI is needed.
     */
    suspend fun disableAccessibility(context: Context): Boolean = withContext(Dispatchers.IO) {
        accRestoreMutex.withLock {
            val appCtx = context.applicationContext
            val pkg = appCtx.packageName
            val raw = Settings.Secure.getString(
                appCtx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val others = raw.split(':')
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                .filter { entry ->
                    val cn = ComponentName.unflattenFromString(entry)
                    if (cn != null) cn.packageName != pkg else !entry.startsWith("$pkg/")
                }
            val withoutSelf = others.joinToString(":")
            val enabledFlag = if (others.isNotEmpty()) 1 else 0
            writeSecureAccessibility(appCtx, withoutSelf, enabledFlag = enabledFlag)
        }
    }

    fun isAccessibilityEnabled(context: Context): Boolean =
        AgyAccessibilityService.instance != null || isAccessibilityServiceListedEnabled(context)

    fun openPermissionSettings(context: Context, id: String, currentlyGranted: Boolean?) {
        val pkg = context.packageName
        when (id) {
            ID_NOTIFICATIONS -> {
                startFirstResolvableIntent(
                    context,
                    listOf(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
                        appDetailsIntent(pkg)
                    )
                )
            }

            ID_PROMOTED_NOTIFICATIONS -> {
                startFirstResolvableIntent(
                    context,
                    listOf(
                        Intent(ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
                        appDetailsIntent(pkg)
                    )
                )
            }

            ID_MICROPHONE -> {
                startFirstResolvableIntent(context, listOf(appDetailsIntent(pkg)))
            }

            ID_ACCESSIBILITY -> {
                startFirstResolvableIntent(
                    context,
                    listOf(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                        Intent(Settings.ACTION_SETTINGS)
                    )
                )
            }

            ID_WRITE_SETTINGS -> {
                startFirstResolvableIntent(
                    context,
                    listOf(
                        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$pkg")),
                        appDetailsIntent(pkg)
                    )
                )
            }

            ID_DND_POLICY -> {
                startFirstResolvableIntent(
                    context,
                    listOf(
                        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
                        Intent(Settings.ACTION_SOUND_SETTINGS),
                        appDetailsIntent(pkg)
                    )
                )
            }

            ID_BATTERY -> {
                val candidates = if (currentlyGranted != true) {
                    listOf(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")),
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                        appDetailsIntent(pkg)
                    )
                } else {
                    listOf(
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                        appDetailsIntent(pkg)
                    )
                }
                startFirstResolvableIntent(context, candidates)
            }

            ID_STORAGE -> {
                val candidates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    listOf(
                        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$pkg")),
                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
                        appDetailsIntent(pkg)
                    )
                } else {
                    listOf(appDetailsIntent(pkg))
                }
                startFirstResolvableIntent(context, candidates)
            }

            ID_INSTALL_PACKAGES -> {
                startFirstResolvableIntent(
                    context,
                    listOf(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$pkg")),
                        appDetailsIntent(pkg)
                    )
                )
            }

            ID_MIUI_AUTOSTART -> {
                startFirstResolvableIntent(
                    context,
                    listOf(
                        Intent(ACTION_MIUI_AUTO_START),
                        Intent(ACTION_MIUI_APP_PERM_EDITOR).putExtra("extra_pkgname", pkg),
                        appDetailsIntent(pkg)
                    )
                )
            }

            ID_MIUI_BG_POPUP -> {
                startFirstResolvableIntent(
                    context,
                    listOf(
                        Intent(ACTION_MIUI_APP_PERM_EDITOR).putExtra("extra_pkgname", pkg),
                        appDetailsIntent(pkg)
                    )
                )
            }

            ID_ROOT -> {
                val launchIntent = ROOT_MANAGER_PACKAGES.firstNotNullOfOrNull { managerPkg ->
                    runCatching { context.packageManager.getLaunchIntentForPackage(managerPkg) }.getOrNull()
                }
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val launched = runCatching { context.startActivity(launchIntent) }.isSuccess
                    if (launched) return
                }
                Toast.makeText(
                    context,
                    AppI18n.tr(
                        "请在 SukiSU / KernelSU / Magisk 管理器中授予本应用 ROOT 权限",
                        "Please grant ROOT permission in SukiSU / KernelSU / Magisk manager"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun openDeveloperOptions(context: Context) {
        startFirstResolvableIntent(
            context,
            listOf(
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                Intent(Settings.ACTION_DEVICE_INFO_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
        )
    }

    fun hasWriteSecureSettings(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    private fun writeSecureAccessibility(
        context: Context,
        servicesValue: String,
        enabledFlag: Int = 1,
        allowRootFallback: Boolean = true
    ): Boolean {
        if (hasWriteSecureSettings(context)) {
            val directOk = runCatching {
                val putServices = Settings.Secure.putString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    servicesValue
                )
                val putEnabled = Settings.Secure.putInt(
                    context.contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    enabledFlag
                )
                putServices && putEnabled
            }.getOrDefault(false)
            if (directOk) return true
        }
        if (!allowRootFallback) return false
        val escaped = servicesValue.replace("'", "'\\''")
        val (code, _) = runSuCommand(
            "settings put secure enabled_accessibility_services '$escaped' && settings put secure accessibility_enabled $enabledFlag"
        )
        return code == 0
    }

    private fun runSuCommand(command: String, timeoutMs: Long = 1500L): Pair<Int, String> =
        runCatching {
            val proc = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return@runCatching -1 to ""
            }
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            proc.exitValue() to out
        }.getOrDefault(-1 to "")

    private fun isAccessibilityServiceListedEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val targetClass = AgyAccessibilityService::class.java.name
        return enabled.split(':').any { entry ->
            val trimmed = entry.trim()
            if (trimmed.isEmpty()) return@any false
            val cn = ComponentName.unflattenFromString(trimmed)
            cn != null && cn.packageName == context.packageName && cn.className == targetClass
        }
    }

    private fun hasMiuiPermEditor(context: Context): Boolean =
        canResolveAction(context, ACTION_MIUI_APP_PERM_EDITOR)

    private fun canResolveAction(context: Context, action: String): Boolean {
        val intent = Intent(action)
        return runCatching {
            context.packageManager.resolveActivity(intent, 0) != null
        }.getOrDefault(false)
    }

    private fun checkMiuiOpAllowed(context: Context, opCode: Int): Boolean? {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return null
        return runCatching {
            val method = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java
            )
            val mode = method.invoke(appOps, opCode, Process.myUid(), context.packageName) as? Int
                ?: return@runCatching null
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrNull()
    }

    private fun appDetailsIntent(pkg: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))

    private fun startFirstResolvableIntent(context: Context, candidates: List<Intent>) {
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching { context.startActivity(intent) }.isSuccess
            if (launched) return
        }
    }
}
