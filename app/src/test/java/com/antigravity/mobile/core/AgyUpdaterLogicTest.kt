package com.antigravity.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class AgyUpdaterLogicTest {

    @Test
    fun resolveArm64LinkerPath_picksArm64LinkerOnX86WhenPresent() {
        assertEquals(
            "/system/bin/arm64/linker64",
            AgyBinaryResolver.resolveArm64LinkerPath(
                supportedAbis = arrayOf("x86_64", "arm64-v8a"),
                arm64LinkerExists = true
            )
        )
        assertEquals(
            "/system/bin/linker64",
            AgyBinaryResolver.resolveArm64LinkerPath(
                supportedAbis = arrayOf("x86_64", "arm64-v8a"),
                arm64LinkerExists = false
            )
        )
        assertEquals(
            "/system/bin/linker64",
            AgyBinaryResolver.resolveArm64LinkerPath(
                supportedAbis = arrayOf("arm64-v8a"),
                arm64LinkerExists = true
            )
        )
    }

    @Test
    fun shouldDeferUpdateForActiveSessions_checksAllSignals() {
        assertFalse(
            shouldDeferUpdateForActiveSessions(
                isStreaming = false,
                runningSessionCount = 0,
                inFlightPromptCount = 0,
                isSideQuestionStreaming = false,
                isLiveVoiceActive = false
            )
        )
        assertTrue(shouldDeferUpdateForActiveSessions(true, 0, 0, false, false))
        assertTrue(shouldDeferUpdateForActiveSessions(false, 1, 0, false, false))
        assertTrue(shouldDeferUpdateForActiveSessions(false, 0, 1, false, false))
        assertTrue(shouldDeferUpdateForActiveSessions(false, 0, 0, true, false))
        assertTrue(shouldDeferUpdateForActiveSessions(false, 0, 0, false, true))
    }

    @Test
    fun promoteStagedBinaryInDir_handlesFreshInstallUpgradeAndMissing() {
        val dir = createTempDirectory("agy_updater_test").toFile()
        try {
            // Missing staged files -> null
            assertNull(AgyBinaryResolver.promoteStagedBinaryInDir(dir, minValidBytes = 4L))

            // Staged file too small -> null
            File(dir, "agy-bin.staged").writeText("a")
            File(dir, "agy-bin.staged.version").writeText("1.6.7")
            assertNull(AgyBinaryResolver.promoteStagedBinaryInDir(dir, minValidBytes = 4L))

            // Fresh install (no existing target)
            File(dir, "agy-bin.staged").writeText("binary-v1.6.6")
            File(dir, "agy-bin.staged.version").writeText("1.6.6")
            assertEquals("1.6.6", AgyBinaryResolver.promoteStagedBinaryInDir(dir, minValidBytes = 4L))
            assertEquals("binary-v1.6.6", File(dir, "agy-bin").readText())
            assertEquals("1.6.6", File(dir, "agy-bin.version").readText())
            assertFalse(File(dir, "agy-bin.staged").exists())
            assertFalse(File(dir, "agy-bin.prev").exists())

            // Upgrade -> backs up old binary & version to .prev
            File(dir, "agy-bin.staged").writeText("binary-v1.6.7")
            File(dir, "agy-bin.staged.version").writeText("1.6.7")
            assertEquals("1.6.7", AgyBinaryResolver.promoteStagedBinaryInDir(dir, minValidBytes = 4L))
            assertEquals("binary-v1.6.7", File(dir, "agy-bin").readText())
            assertEquals("1.6.7", File(dir, "agy-bin.version").readText())
            assertEquals("binary-v1.6.6", File(dir, "agy-bin.prev").readText())
            assertEquals("1.6.6", File(dir, "agy-bin.prev.version").readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun formatKernelSelfCheckFailure_explainsX86TranslatorCrash() {
        val prevLang = AppI18n.currentLanguage
        try {
            AppI18n.apply(AppLanguage.ZH)
            val x86Msg = formatKernelSelfCheckFailure(139, "", primaryAbi = "x86_64")
            assertTrue(x86Msg.contains("x86_64"))
            assertTrue(x86Msg.contains("exit=139"))

            val emMsg = formatKernelSelfCheckFailure(1, "is for EM_AARCH64 (183)", primaryAbi = "x86_64")
            assertTrue(emMsg.contains("x86_64"))

            val armNoOut = formatKernelSelfCheckFailure(1, "   ", primaryAbi = "arm64-v8a")
            assertEquals("新内核自检失败 (exit=1)", armNoOut)

            val armWithOut = formatKernelSelfCheckFailure(2, "bad flag", primaryAbi = "arm64-v8a")
            assertEquals("新内核自检失败 (exit=2): bad flag", armWithOut)
        } finally {
            AppI18n.apply(prevLang)
        }
    }
}
