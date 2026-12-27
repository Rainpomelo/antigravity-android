package com.antigravity.mobile.core

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.antigravity.mobile.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object DiagnosticsHelper {

    const val ISSUES_URL = "https://github.com/Rainpomelo/antigravity-android/issues"
    private const val CRASH_FILE_NAME = "last_crash.txt"
    private const val MAX_CRASH_CHARS = 6000
    private const val MAX_LOG_LINES = 40

    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val BEARER_REGEX = Regex("""(?i)(Bearer\s+)[A-Za-z0-9\-._~+/]+=*""")
    private val PROXY_CREDS_REGEX = Regex("""(?i)((?:https?|socks5h?)://)([^:@/\s]+):([^@/\s]+)@""")
    private val TOKEN_REGEX = Regex(
        """\b(?:ya29\.[A-Za-z0-9\-_]+|AIza[0-9A-Za-z\-_]{10,}|1//[0-9A-Za-z\-_]{10,}|GOCSPX-[0-9A-Za-z\-_]+|sk-[0-9A-Za-z\-_]{10,}|ghp_[0-9A-Za-z]{10,}|github_pat_[0-9A-Za-z_]{10,})\b"""
    )
    private val KV_SECRET_REGEX = Regex(
        """(?i)("?(?:access_token|refresh_token|id_token|client_secret|api_key|apiKey|authorization|password)"?\s*[:=]\s*"?)([^",\s}&]+)"""
    )
    private val QUERY_SECRET_REGEX = Regex(
        """(?i)([?&](?:code|state|access_token|refresh_token|id_token|client_secret|key)=)([^&\s"'>]+)"""
    )

    fun installCrashHandler(app: Application) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val flavor = if (BuildConfig.INCLUDES_BUNDLED_CLI) "full" else "lite"
                val content = buildString {
                    appendLine("time=$ts")
                    appendLine("app=v${BuildConfig.VERSION_NAME} ($flavor, code=${BuildConfig.VERSION_CODE})")
                    appendLine("device=${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
                    appendLine("thread=${thread.name}")
                    appendLine(throwable.stackTraceToString().take(MAX_CRASH_CHARS))
                }
                File(app.filesDir, CRASH_FILE_NAME).writeText(redact(content), Charsets.UTF_8)
            }
            prev?.uncaughtException(thread, throwable)
        }
    }

    fun hasPendingCrash(context: Context): Boolean {
        val f = File(context.filesDir, CRASH_FILE_NAME)
        return f.isFile && f.length() > 0L
    }

    fun readPendingCrash(context: Context): String {
        val f = File(context.filesDir, CRASH_FILE_NAME)
        if (!f.isFile) return ""
        return runCatching { f.readText(Charsets.UTF_8).trim() }.getOrDefault("")
    }

    fun dismissPendingCrash(context: Context) {
        runCatching { File(context.filesDir, CRASH_FILE_NAME).delete() }
    }

    fun classifyErrorCode(rawMsg: String, err: Throwable? = null, mode: ExecutionMode = ExecutionMode.NORMAL): String {
        if (err is AcpRpcException) {
            return if (err.code == -32000) "E_AUTH_REQUIRED" else "E_CLI_RPC_${err.code}"
        }
        val m = rawMsg.lowercase(Locale.ROOT)
        return when {
            m.contains("not found") && m.contains("agy") -> "E_KERNEL_MISSING"
            m.contains("轻量升级包") || m.contains("lite build") -> "E_KERNEL_MISSING"
            m.contains("timed out") || m.contains("timeout") || m.contains("超时") -> "E_TIMEOUT"
            m.contains("permission denied") && mode == ExecutionMode.ROOT -> "E_ROOT_DENIED"
            m.contains("kernelsu") || m.contains("su:") -> "E_ROOT_DENIED"
            m.contains("unauth") || m.contains("not logged in") || m.contains("login") -> "E_AUTH_REQUIRED"
            m.contains("network") || m.contains("connect") || m.contains("ssl") || m.contains("handshake") || m.contains("unreachable") -> "E_NETWORK"
            else -> "E_ENGINE"
        }
    }

    fun redact(raw: String): String {
        if (raw.isEmpty()) return raw
        var out = raw
        out = PROXY_CREDS_REGEX.replace(out) { "${it.groupValues[1]}***:***@" }
        out = BEARER_REGEX.replace(out) { "${it.groupValues[1]}***" }
        out = TOKEN_REGEX.replace(out, "***TOKEN***")
        out = KV_SECRET_REGEX.replace(out) { "${it.groupValues[1]}***" }
        out = QUERY_SECRET_REGEX.replace(out) { "${it.groupValues[1]}***" }
        out = EMAIL_REGEX.replace(out, "***@***")
        return out
    }

    private fun networkSummary(context: Context): String {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return "unknown"
            val net = cm.activeNetwork ?: return "online=no, vpn=no"
            val caps = cm.getNetworkCapabilities(net) ?: return "online=no, vpn=no"
            val online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            "online=${if (online) "yes" else "no"}, vpn=${if (vpn) "yes" else "no"}"
        }.getOrDefault("unknown")
    }

    private fun proxySchemeSummary(proxyUrl: String): String {
        val trimmed = proxyUrl.trim()
        if (trimmed.isEmpty()) return "no"
        val scheme = trimmed.substringBefore("://", missingDelimiterValue = "").lowercase(Locale.ROOT)
        return if (scheme.isNotEmpty() && scheme.length <= 10) "yes ($scheme)" else "yes"
    }

    private fun readLatestAcpServerLogTail(context: Context, mode: ExecutionMode): String {
        return runCatching {
            if (mode == ExecutionMode.ROOT) {
                val cmd = "dir=/data/adb/agy-root/.gemini/antigravity-cli/log; f=\$(ls -t \"\$dir\"/acp-server-*.log 2>/dev/null | head -n 1); if [ -n \"\$f\" ]; then tail -n $MAX_LOG_LINES \"\$f\"; fi"
                val proc = ProcessBuilder("/system/bin/su", "-c", cmd)
                    .redirectErrorStream(true)
                    .start()
                val finished = proc.waitFor(2500L, TimeUnit.MILLISECONDS)
                val out = if (finished) {
                    proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    proc.destroyForcibly()
                    ""
                }
                out.trim()
            } else {
                val logDir = File(context.filesDir, "home/.gemini/antigravity-cli/log")
                val latest = logDir.listFiles { f ->
                    f.isFile && f.name.startsWith("acp-server-") && f.name.endsWith(".log")
                }?.maxByOrNull { it.lastModified() } ?: return@runCatching ""
                latest.useLines(Charsets.UTF_8) { seq ->
                    seq.toList().takeLast(MAX_LOG_LINES).joinToString("\n")
                }.trim()
            }
        }.getOrDefault("")
    }

    suspend fun buildReport(
        context: Context,
        mode: ExecutionMode,
        connectionState: ConnectionState,
        kernelVersion: String,
        proxyUrl: String,
        hasApiKey: Boolean,
        errorCode: String?,
        errorSummary: String?,
        memoryLogs: List<String>
    ): String = withContext(Dispatchers.IO) {
        val flavor = if (BuildConfig.INCLUDES_BUNDLED_CLI) "full" else "lite"
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val acpTail = readLatestAcpServerLogTail(context, mode)
        val crashText = readPendingCrash(context)

        val rawReport = buildString {
            appendLine("=== Antigravity Android Diagnostics ===")
            appendLine("Time: $ts")
            appendLine("App: v${BuildConfig.VERSION_NAME} ($flavor, code=${BuildConfig.VERSION_CODE})")
            appendLine("Kernel: ${kernelVersion.ifBlank { "missing" }}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
            appendLine("Mode: ${mode.name}")
            appendLine("State: ${connectionState.name}${if (!errorCode.isNullOrBlank()) " [$errorCode]" else ""}")
            appendLine("Network: ${networkSummary(context)}")
            appendLine("Proxy: ${proxySchemeSummary(proxyUrl)}, ApiKey: ${if (hasApiKey) "set" else "none"}")
            if (!errorSummary.isNullOrBlank()) {
                appendLine("Error: ${errorSummary.trim().take(500)}")
            }
            if (memoryLogs.isNotEmpty()) {
                appendLine()
                appendLine("--- Runtime Logs (last ${memoryLogs.size.coerceAtMost(MAX_LOG_LINES)}) ---")
                memoryLogs.takeLast(MAX_LOG_LINES).forEach { appendLine(it) }
            }
            if (acpTail.isNotBlank()) {
                appendLine()
                appendLine("--- ACP Server Log (last $MAX_LOG_LINES) ---")
                appendLine(acpTail)
            }
            if (crashText.isNotBlank()) {
                appendLine()
                appendLine("--- Last Crash ---")
                appendLine(crashText)
            }
        }.trimEnd()

        redact(rawReport)
    }
}
