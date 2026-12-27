package com.antigravity.mobile.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class CleanupCategory {
    CACHE,
    SESSIONS_AND_LOGS,
    ACCOUNTS_AND_PREFS,
    ROOT_ENV,
    CLI_KERNEL
}

data class StorageBreakdown(
    val bytes: Map<CleanupCategory, Long> = emptyMap(),
    val uniqueTotalBytes: Long = 0L,
    val hasRootEnv: Boolean = false,
    val hasHotKernel: Boolean = false
) {
    val totalBytes: Long
        get() = if (uniqueTotalBytes > 0L) uniqueTotalBytes else bytes.values.sum()
}

data class CleanupResult(
    val freedBytes: Long,
    val requiresRestart: Boolean
)

/**
 * Measures and wipes app-owned internal storage (and optional /data/adb/agy-root).
 * Never touches /sdcard or any user workspace outside app/root private directories.
 */
object StorageCleanupHelper {

    private const val ROOT_HOME = "/data/adb/agy-root"

    private fun dirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length().coerceAtLeast(0L)
        var sum = 0L
        file.listFiles()?.forEach { child ->
            sum += dirSize(child)
        }
        return sum
    }

    private fun rootDuBytes(path: String): Long {
        return runCatching {
            val p = ProcessBuilder("/system/bin/su", "-c", "du -sk '$path' 2>/dev/null | cut -f1")
                .redirectErrorStream(true)
                .start()
            val done = p.waitFor(2500L, TimeUnit.MILLISECONDS)
            if (!done) {
                p.destroyForcibly()
                return@runCatching 0L
            }
            val kb = p.inputStream.bufferedReader().readText().trim().lineSequence().firstOrNull()?.toLongOrNull() ?: 0L
            (kb * 1024L).coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    private fun rootDirExists(path: String): Boolean {
        return runCatching {
            val p = ProcessBuilder("/system/bin/su", "-c", "test -d '$path' && echo YES || echo NO")
                .redirectErrorStream(true)
                .start()
            val done = p.waitFor(2000L, TimeUnit.MILLISECONDS)
            if (!done) {
                p.destroyForcibly()
                return@runCatching false
            }
            p.inputStream.bufferedReader().readText().contains("YES")
        }.getOrDefault(false)
    }

    private fun normalSessionDirs(context: Context): List<File> {
        val cli = File(context.filesDir, "home/.gemini/antigravity-cli")
        return listOf(
            File(cli, "conversations"),
            File(cli, "brain"),
            File(cli, "log"),
            File(cli, "crashes"),
            File(cli, "conversation_summaries.db"),
            File(cli, "conversation_summaries.db-shm"),
            File(cli, "conversation_summaries.db-wal"),
            File(cli, "agyhub_summaries_proto.pb"),
            File(cli, "jetbox_summaries_proto.pb")
        )
    }

    suspend fun measure(context: Context, checkRoot: Boolean): StorageBreakdown =
        withContext(Dispatchers.IO) {
            val map = linkedMapOf<CleanupCategory, Long>()

            val hasRoot = checkRoot && rootDirExists(ROOT_HOME)
            val normalCacheBytes = dirSize(context.cacheDir)
            val rootTmp = if (hasRoot) rootDuBytes("$ROOT_HOME/tmp") else 0L
            map[CleanupCategory.CACHE] = normalCacheBytes + rootTmp

            val normalSessionBytes = normalSessionDirs(context).sumOf { dirSize(it) }
            var sessionBytes = normalSessionBytes
            if (hasRoot) {
                val rCli = "$ROOT_HOME/.gemini/antigravity-cli"
                sessionBytes += listOf(
                    "$rCli/conversations",
                    "$rCli/brain",
                    "$rCli/log",
                    "$rCli/crashes",
                    "$rCli/conversation_summaries.db",
                    "$rCli/conversation_summaries.db-shm",
                    "$rCli/conversation_summaries.db-wal"
                ).sumOf { rootDuBytes(it) }
            }
            map[CleanupCategory.SESSIONS_AND_LOGS] = sessionBytes

            val prefsFile = File(context.applicationInfo.dataDir, "shared_prefs/agy_mobile_prefs.xml")
            val acctBytes = dirSize(File(context.filesDir, "saved_accounts")) +
                dirSize(File(context.filesDir, "home/.gemini/antigravity-cli/antigravity-oauth-token")) +
                dirSize(File(context.filesDir, "home/.gemini/antigravity-cli/settings.json")) +
                dirSize(File(context.filesDir, "home/.gemini/config/config.json")) +
                dirSize(File(context.filesDir, "last_crash.txt")) +
                dirSize(prefsFile)
            map[CleanupCategory.ACCOUNTS_AND_PREFS] = acctBytes

            val rootTotalBytes = if (hasRoot) rootDuBytes(ROOT_HOME) else 0L
            if (hasRoot) {
                map[CleanupCategory.ROOT_ENV] = rootTotalBytes
            }

            val binDir = File(context.filesDir, "bin")
            val hasKernel = binDir.isDirectory && (binDir.listFiles()?.isNotEmpty() == true)
            val kernelBytes = if (hasKernel) dirSize(binDir) else 0L
            if (hasKernel) {
                map[CleanupCategory.CLI_KERNEL] = kernelBytes
            }

            // Sum unique roots once so Root tmp/sessions aren't double-counted against /data/adb/agy-root
            val uniqueTotal = normalCacheBytes + normalSessionBytes + acctBytes + rootTotalBytes + kernelBytes

            StorageBreakdown(
                bytes = map,
                uniqueTotalBytes = uniqueTotal,
                hasRootEnv = hasRoot,
                hasHotKernel = hasKernel
            )
        }

    suspend fun execute(
        context: Context,
        selected: Set<CleanupCategory>,
        checkRoot: Boolean
    ): CleanupResult = withContext(Dispatchers.IO) {
        val before = measure(context, checkRoot = checkRoot || CleanupCategory.ROOT_ENV in selected)
        var freed = 0L

        if (CleanupCategory.CACHE in selected) {
            freed += before.bytes[CleanupCategory.CACHE] ?: 0L
            runCatching {
                context.cacheDir.listFiles()?.forEach { child ->
                    if (child.name != "phone_ctl_endpoint.json") {
                        child.deleteRecursively()
                    }
                }
            }
            if (before.hasRootEnv && CleanupCategory.ROOT_ENV !in selected) {
                runSuQuiet("rm -rf '$ROOT_HOME/tmp/'*")
            }
        }

        if (CleanupCategory.SESSIONS_AND_LOGS in selected) {
            freed += before.bytes[CleanupCategory.SESSIONS_AND_LOGS] ?: 0L
            normalSessionDirs(context).forEach { runCatching { it.deleteRecursively() } }
            if (before.hasRootEnv && CleanupCategory.ROOT_ENV !in selected) {
                val rCli = "$ROOT_HOME/.gemini/antigravity-cli"
                runSuQuiet(
                    "rm -rf '$rCli/conversations' '$rCli/brain' '$rCli/log' '$rCli/crashes' " +
                        "'$rCli/conversation_summaries.db' '$rCli/conversation_summaries.db-shm' " +
                        "'$rCli/conversation_summaries.db-wal' '$rCli/agyhub_summaries_proto.pb' " +
                        "'$rCli/jetbox_summaries_proto.pb'"
                )
            }
        }

        if (CleanupCategory.ACCOUNTS_AND_PREFS in selected) {
            freed += before.bytes[CleanupCategory.ACCOUNTS_AND_PREFS] ?: 0L
            runCatching { File(context.filesDir, "saved_accounts").deleteRecursively() }
            runCatching { File(context.filesDir, "home/.gemini/antigravity-cli/antigravity-oauth-token").delete() }
            runCatching { File(context.filesDir, "home/.gemini/antigravity-cli/settings.json").delete() }
            runCatching { File(context.filesDir, "home/.gemini/config/config.json").delete() }
            runCatching { File(context.filesDir, "last_crash.txt").delete() }
            if (before.hasRootEnv && CleanupCategory.ROOT_ENV !in selected) {
                runSuQuiet("rm -f '$ROOT_HOME/.gemini/antigravity-cli/antigravity-oauth-token'")
            }
            runCatching {
                context.getSharedPreferences("agy_mobile_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .commit()
            }
        }

        if (CleanupCategory.ROOT_ENV in selected) {
            freed += before.bytes[CleanupCategory.ROOT_ENV] ?: 0L
            runSuQuiet("rm -rf '$ROOT_HOME'")
        }

        if (CleanupCategory.CLI_KERNEL in selected) {
            freed += before.bytes[CleanupCategory.CLI_KERNEL] ?: 0L
            runCatching { File(context.filesDir, "bin").deleteRecursively() }
            runCatching { File(context.filesDir, "phone-ctl.sh").delete() }
            runCatching { File(context.filesDir, "xdg-open").delete() }
        }

        val requiresRestart = selected.any {
            it == CleanupCategory.ACCOUNTS_AND_PREFS ||
                it == CleanupCategory.ROOT_ENV ||
                it == CleanupCategory.CLI_KERNEL
        }
        val after = measure(context, checkRoot = checkRoot && CleanupCategory.ROOT_ENV !in selected)
        val actualFreed = (before.totalBytes - after.totalBytes).coerceAtLeast(0L)
        CleanupResult(freedBytes = actualFreed, requiresRestart = requiresRestart)
    }

    private fun runSuQuiet(cmd: String) {
        runCatching {
            val p = ProcessBuilder("/system/bin/su", "-c", cmd).redirectErrorStream(true).start()
            if (!p.waitFor(4000L, TimeUnit.MILLISECONDS)) p.destroyForcibly()
        }
    }

    fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
            b >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
            b >= 1024L -> String.format(Locale.US, "%.0f KB", b / 1024.0)
            else -> "$b B"
        }
    }
}
