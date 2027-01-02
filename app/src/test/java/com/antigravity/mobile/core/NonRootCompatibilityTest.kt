package com.antigravity.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NonRootCompatibilityTest {

    @Test
    fun buildDefaultRemoteHostname_formatsManufacturerAndModelCleanly() {
        assertEquals(
            "Xiaomi-M098FE-app",
            buildDefaultRemoteHostname(ExecutionMode.NORMAL, manufacturer = "Xiaomi", model = "M098FE")
        )
        assertEquals(
            "Xiaomi-M098FE-root",
            buildDefaultRemoteHostname(ExecutionMode.ROOT, manufacturer = "Xiaomi", model = "M098FE")
        )
        assertEquals(
            "Google-Pixel-9-Pro-app",
            buildDefaultRemoteHostname(ExecutionMode.NORMAL, manufacturer = "Google", model = "Google Pixel 9 Pro")
        )
        assertEquals(
            "SM-S928B-app",
            buildDefaultRemoteHostname(ExecutionMode.NORMAL, manufacturer = "", model = "SM S928B!")
        )
        assertEquals(
            "Android-app",
            buildDefaultRemoteHostname(ExecutionMode.NORMAL, manufacturer = "  ", model = "")
        )
    }

    @Test
    fun shouldAutoRestoreAccessibility_gatesRootFallbackInNormalMode() {
        assertFalse(
            DevicePermissionHelper.shouldAutoRestoreAccessibility(
                autoKeepAccessibility = false,
                mode = ExecutionMode.ROOT,
                hasWriteSecureSettings = true,
                isServiceRunning = false
            )
        )
        assertFalse(
            DevicePermissionHelper.shouldAutoRestoreAccessibility(
                autoKeepAccessibility = true,
                mode = ExecutionMode.ROOT,
                hasWriteSecureSettings = false,
                isServiceRunning = true
            )
        )
        assertFalse(
            DevicePermissionHelper.shouldAutoRestoreAccessibility(
                autoKeepAccessibility = true,
                mode = ExecutionMode.NORMAL,
                hasWriteSecureSettings = false,
                isServiceRunning = false
            )
        )
        assertTrue(
            DevicePermissionHelper.shouldAutoRestoreAccessibility(
                autoKeepAccessibility = true,
                mode = ExecutionMode.NORMAL,
                hasWriteSecureSettings = true,
                isServiceRunning = false
            )
        )
        assertTrue(
            DevicePermissionHelper.shouldAutoRestoreAccessibility(
                autoKeepAccessibility = true,
                mode = ExecutionMode.ROOT,
                hasWriteSecureSettings = false,
                isServiceRunning = false
            )
        )
    }

    @Test
    fun shouldAccessRootTokenStore_skipsRootForPureNormalUsers() {
        assertFalse(shouldAccessRootTokenStore(ExecutionMode.NORMAL, hasUsedRootMode = false))
        assertTrue(shouldAccessRootTokenStore(ExecutionMode.NORMAL, hasUsedRootMode = true))
        assertTrue(shouldAccessRootTokenStore(ExecutionMode.ROOT, hasUsedRootMode = false))
    }

    @Test
    fun resolvePostRestartCliStatusMessage_updatesOnlyStaleRestartMessages() {
        AppI18n.apply(AppLanguage.ZH)
        val stale = "已安装 v1.6.7，正在重启本地引擎..."
        assertEquals(
            "已安装 v1.6.7，本地引擎已就绪",
            resolvePostRestartCliStatusMessage(stale, "1.6.7", ConnectionState.READY)
        )
        assertEquals(
            "已安装 v1.6.7，请登录账号后开始使用",
            resolvePostRestartCliStatusMessage(stale, "v1.6.7", ConnectionState.AUTH_REQUIRED)
        )
        assertEquals(
            "",
            resolvePostRestartCliStatusMessage(stale, "1.6.7", ConnectionState.ERROR)
        )
        assertEquals(
            "已是最新",
            resolvePostRestartCliStatusMessage("已是最新", "1.6.7", ConnectionState.READY)
        )
    }
}
