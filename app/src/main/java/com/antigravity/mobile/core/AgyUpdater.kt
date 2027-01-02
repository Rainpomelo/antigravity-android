package com.antigravity.mobile.core

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.antigravity.mobile.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

const val BUNDLED_CLI_VERSION = "1.5.18"
const val CLI_MANIFEST_URL =
    "https://antigravity-cli-auto-updater-974169037036.us-central1.run.app/manifests/android_arm64.json"
const val APP_RELEASES_API_URL =
    "https://api.github.com/repos/Rainpomelo/antigravity-android/releases?per_page=8"

data class AppReleaseSection(
    val version: String,
    val title: String,
    val publishedDate: String,
    val items: List<String>,
    val htmlUrl: String,
    val apkUrl: String? = null,
    val apkSha256: String? = null,
    val apkSizeBytes: Long = 0L
)

data class AppUpdateState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val latestVersion: String? = null,
    val hasUpdate: Boolean = false,
    val latestHtmlUrl: String = "",
    val latestApkUrl: String? = null,
    val latestApkSha256: String? = null,
    val latestApkSizeBytes: Long = 0L,
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedApkPath: String? = null,
    val pendingInstallAfterIdle: Boolean = false,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val releases: List<AppReleaseSection> = emptyList(),
    val isLoadingReleases: Boolean = false
)

fun parseAppReleaseItems(body: String): List<String> {
    val items = mutableListOf<String>()
    body.lineSequence().forEach { rawLine ->
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
        val cleaned = trimmed
            .removePrefix("- ")
            .removePrefix("* ")
            .removePrefix("• ")
            .replace("**", "")
            .replace("`", "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isNotEmpty()) {
            items += cleaned
        }
    }
    return items
}

data class BinaryLaunchSpec(
    val commandPrefix: List<String>,
    val binaryPath: String,
    val version: String,
    val isHotUpdated: Boolean,
    val isAvailable: Boolean = true
)

data class CliUpdateManifest(
    val version: String,
    val url: String,
    val sha512: String
)

data class CliChangelogSection(
    val version: String,
    val items: List<String>,
    val zhItems: List<String> = emptyList()
)

fun condenseChangelogBullet(raw: String): Pair<String, String> {
    val trimmed = raw.trim()
    val (tag, rest) = when {
        trimmed.startsWith("Added ", ignoreCase = true) -> AppI18n.tr("新增", "New") to trimmed.substring(6).trim()
        trimmed.startsWith("Improved ", ignoreCase = true) -> AppI18n.tr("优化", "Improved") to trimmed.substring(9).trim()
        trimmed.startsWith("Fixed ", ignoreCase = true) -> AppI18n.tr("修复", "Fixed") to trimmed.substring(6).trim()
        trimmed.startsWith("Changed ", ignoreCase = true) -> AppI18n.tr("调整", "Changed") to trimmed.substring(8).trim()
        trimmed.startsWith("Updated ", ignoreCase = true) -> AppI18n.tr("调整", "Changed") to trimmed.substring(8).trim()
        trimmed.startsWith("Removed ", ignoreCase = true) -> AppI18n.tr("调整", "Changed") to trimmed.substring(8).trim()
        else -> AppI18n.tr("调整", "Changed") to trimmed
    }
    val cleanText = rest
        .replace("`", "")
        .replace(Regex("\\s+"), " ")
        .trim()
    return tag to cleanText
}

data class CliUpdateState(
    val currentVersion: String = BUNDLED_CLI_VERSION,
    val previousVersion: String? = null,
    val isHotUpdated: Boolean = false,
    val isKernelMissing: Boolean = false,
    val latestVersion: String? = null,
    val hasUpdate: Boolean = false,
    val isChecking: Boolean = false,
    val isUpdating: Boolean = false,
    val progress: Float = 0f,
    val pendingApplyVersion: String? = null,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val changelogSections: List<CliChangelogSection> = emptyList(),
    val isLoadingChangelog: Boolean = false,
    val changelogError: String? = null
)

private val ANSI_REGEX = Regex("\\u001B\\[[0-9;]*[A-Za-z]")
private val VERSION_HEADER_REGEX = Regex("^v?(\\d+\\.\\d+\\.\\d+[^:]*)\\s*:\\s*$")

fun parseCliChangelog(raw: String, maxVersions: Int = 5): List<CliChangelogSection> {
    val clean = ANSI_REGEX.replace(raw, "")
    val sections = mutableListOf<CliChangelogSection>()
    var curVersion: String? = null
    var curItems = mutableListOf<String>()

    fun flush() {
        val ver = curVersion
        if (!ver.isNullOrBlank() && curItems.isNotEmpty()) {
            sections += CliChangelogSection(version = ver, items = curItems.toList())
        }
        curItems = mutableListOf()
    }

    for (rawLine in clean.lineSequence()) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) continue
        if (trimmed.startsWith("ERROR: logging before google.Init:") ||
            trimmed.startsWith("Initialized Android local timezone")
        ) {
            continue
        }
        val hdrMatch = VERSION_HEADER_REGEX.matchEntire(trimmed)
        if (hdrMatch != null) {
            flush()
            if (sections.size >= maxVersions) {
                curVersion = null
                break
            }
            curVersion = hdrMatch.groupValues[1].trim()
            continue
        }
        if (curVersion == null) continue
        val bulletText = when {
            trimmed.startsWith("·") -> trimmed.removePrefix("·").trim()
            trimmed.startsWith("•") -> trimmed.removePrefix("•").trim()
            trimmed.startsWith("- ") -> trimmed.removePrefix("- ").trim()
            trimmed.startsWith("* ") -> trimmed.removePrefix("* ").trim()
            else -> null
        }
        if (bulletText != null) {
            if (bulletText.isNotEmpty()) curItems += bulletText
        } else if (curItems.isNotEmpty()) {
            val lastIdx = curItems.lastIndex
            curItems[lastIdx] = "${curItems[lastIdx]} $trimmed"
        }
    }
    flush()
    return sections.take(maxVersions)
}

fun shouldDeferUpdateForActiveSessions(
    isStreaming: Boolean,
    runningSessionCount: Int,
    inFlightPromptCount: Int,
    isSideQuestionStreaming: Boolean,
    isLiveVoiceActive: Boolean
): Boolean = isStreaming ||
    runningSessionCount > 0 ||
    inFlightPromptCount > 0 ||
    isSideQuestionStreaming ||
    isLiveVoiceActive

internal fun resolvePostRestartCliStatusMessage(
    currentMessage: String,
    version: String,
    settledState: ConnectionState
): String {
    val isRestartingMsg = currentMessage.contains("正在重启本地引擎") ||
        currentMessage.contains("Restarting local engine", ignoreCase = true)
    if (!isRestartingMsg) return currentMessage
    val vLabel = version.trim().removePrefix("v")
    return when (settledState) {
        ConnectionState.READY -> if (vLabel.isNotEmpty()) {
            AppI18n.tr("已安装 v$vLabel，本地引擎已就绪", "Installed v$vLabel. Local engine is ready.")
        } else {
            AppI18n.tr("本地引擎已就绪", "Local engine is ready.")
        }
        ConnectionState.AUTH_REQUIRED -> if (vLabel.isNotEmpty()) {
            AppI18n.tr("已安装 v$vLabel，请登录账号后开始使用", "Installed v$vLabel. Sign in to get started.")
        } else {
            AppI18n.tr("请登录账号后开始使用", "Sign in to get started.")
        }
        ConnectionState.ERROR -> ""
        else -> currentMessage
    }
}

internal fun formatKernelSelfCheckFailure(
    exitCode: Int,
    output: String,
    primaryAbi: String = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
): String {
    val tail = output.trim().takeLast(120)
    if (primaryAbi.startsWith("x86", ignoreCase = true) &&
        (exitCode == 139 || exitCode == 132 || output.contains("EM_AARCH64", ignoreCase = true))
    ) {
        return AppI18n.tr(
            "当前设备为 x86_64 架构（模拟器），系统 ARM64 转译层不支持运行官方 ARM64 内核 (exit=$exitCode)，请在 ARM64 真机上使用",
            "This x86_64 device/emulator cannot run the official ARM64 kernel under native bridge translation (exit=$exitCode). Please use an ARM64 device."
        )
    }
    return if (tail.isNotBlank()) {
        AppI18n.tr("新内核自检失败 (exit=$exitCode): $tail", "New kernel self-check failed (exit=$exitCode): $tail")
    } else {
        AppI18n.tr("新内核自检失败 (exit=$exitCode)", "New kernel self-check failed (exit=$exitCode)")
    }
}

object AgyBinaryResolver {

    private const val MIN_VALID_ELF_BYTES = 10L * 1024L * 1024L

    private fun updatedBinaryFile(context: Context): File =
        File(File(context.filesDir, "bin"), "agy-bin")

    private fun updatedVersionFile(context: Context): File =
        File(File(context.filesDir, "bin"), "agy-bin.version")

    private fun previousBinaryFile(context: Context): File =
        File(File(context.filesDir, "bin"), "agy-bin.prev")

    private fun previousVersionFile(context: Context): File =
        File(File(context.filesDir, "bin"), "agy-bin.prev.version")

    private fun stagedBinaryFile(binDir: File): File = File(binDir, "agy-bin.staged")

    private fun stagedVersionFile(binDir: File): File = File(binDir, "agy-bin.staged.version")

    /**
     * Picks the matching ARM64 dynamic linker. On x86_64 emulators with ndk_translation,
     * `/system/bin/linker64` is x86_64 and rejects ARM64 ELFs, while `/system/bin/arm64/linker64`
     * executes ARM64 binaries seamlessly.
     */
    fun resolveArm64LinkerPath(
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS,
        arm64LinkerExists: Boolean = File("/system/bin/arm64/linker64").isFile
    ): String {
        val primaryAbi = supportedAbis.firstOrNull().orEmpty()
        return if (primaryAbi.startsWith("x86", ignoreCase = true) && arm64LinkerExists) {
            "/system/bin/arm64/linker64"
        } else {
            "/system/bin/linker64"
        }
    }

    fun getStagedVersion(context: Context): String? {
        val binDir = File(context.filesDir, "bin")
        val stagedBin = stagedBinaryFile(binDir)
        val stagedVer = runCatching { stagedVersionFile(binDir).readText().trim() }.getOrDefault("")
        return if (stagedBin.exists() && stagedBin.length() >= MIN_VALID_ELF_BYTES && stagedVer.isNotBlank()) {
            stagedVer
        } else {
            null
        }
    }

    fun promoteStagedBinaryInDir(
        binDir: File,
        minValidBytes: Long = MIN_VALID_ELF_BYTES
    ): String? {
        val stagedBin = stagedBinaryFile(binDir)
        val stagedVerFile = stagedVersionFile(binDir)
        val newVer = runCatching { stagedVerFile.readText().trim() }.getOrDefault("")
        if (!stagedBin.isFile || stagedBin.length() < minValidBytes || newVer.isBlank()) {
            return null
        }

        val targetBin = File(binDir, "agy-bin")
        val targetVer = File(binDir, "agy-bin.version")
        val prevBin = File(binDir, "agy-bin.prev")
        val prevVer = File(binDir, "agy-bin.prev.version")

        val oldVerStr = runCatching { targetVer.readText().trim() }.getOrDefault("")
        if (targetBin.exists() &&
            targetBin.length() >= minValidBytes &&
            oldVerStr.isNotBlank() &&
            !oldVerStr.equals(newVer, ignoreCase = true)
        ) {
            runCatching { prevBin.delete() }
            val moved = targetBin.renameTo(prevBin)
            if (!moved) {
                targetBin.copyTo(prevBin, overwrite = true)
                targetBin.delete()
            }
            prevBin.setReadable(true, false)
            prevBin.setExecutable(true, false)
            prevVer.writeText(oldVerStr)
        } else if (targetBin.exists()) {
            targetBin.delete()
        }

        if (!stagedBin.renameTo(targetBin)) {
            stagedBin.copyTo(targetBin, overwrite = true)
            stagedBin.delete()
        }
        targetBin.setReadable(true, false)
        targetBin.setExecutable(true, false)
        targetVer.writeText(newVer)
        runCatching { stagedVerFile.delete() }
        return newVer
    }

    fun promoteStagedBinary(context: Context): String? =
        promoteStagedBinaryInDir(File(context.filesDir, "bin"))

    fun getPreviousVersion(context: Context): String? {
        val prevBin = previousBinaryFile(context)
        val prevVer = runCatching { previousVersionFile(context).readText().trim() }.getOrDefault("")
        return if (prevBin.exists() && prevBin.length() >= MIN_VALID_ELF_BYTES && prevVer.isNotBlank()) {
            prevVer
        } else {
            null
        }
    }

    fun hasBundledBinary(context: Context): Boolean {
        val bundledFile = File(context.applicationInfo.nativeLibraryDir, "libagy.so")
        return bundledFile.isFile && bundledFile.length() >= MIN_VALID_ELF_BYTES
    }

    fun resolve(context: Context): BinaryLaunchSpec {
        val bundledFile = File(context.applicationInfo.nativeLibraryDir, "libagy.so")
        val bundledExists = bundledFile.isFile && bundledFile.length() >= MIN_VALID_ELF_BYTES
        val bundledPath = bundledFile.absolutePath
        val hotFile = updatedBinaryFile(context)
        val verFile = updatedVersionFile(context)
        val hotVer = runCatching { verFile.readText().trim() }.getOrDefault("")
        val linker = resolveArm64LinkerPath()
        if (hotFile.exists() &&
            hotFile.length() >= MIN_VALID_ELF_BYTES &&
            hotVer.isNotBlank() &&
            (!bundledExists || compareSemVer(hotVer, BUNDLED_CLI_VERSION) >= 0)
        ) {
            return BinaryLaunchSpec(
                commandPrefix = listOf(linker, hotFile.absolutePath),
                binaryPath = hotFile.absolutePath,
                version = hotVer,
                isHotUpdated = true,
                isAvailable = true
            )
        }
        if (bundledExists) {
            return BinaryLaunchSpec(
                commandPrefix = listOf(bundledPath),
                binaryPath = bundledPath,
                version = BUNDLED_CLI_VERSION,
                isHotUpdated = false,
                isAvailable = true
            )
        }
        return BinaryLaunchSpec(
            commandPrefix = listOf(linker, hotFile.absolutePath),
            binaryPath = hotFile.absolutePath,
            version = "",
            isHotUpdated = false,
            isAvailable = false
        )
    }

    fun resetToBundled(context: Context) {
        if (!hasBundledBinary(context)) return
        runCatching { updatedBinaryFile(context).delete() }
        runCatching { updatedVersionFile(context).delete() }
        runCatching { previousBinaryFile(context).delete() }
        runCatching { previousVersionFile(context).delete() }
    }

    /**
     * Rolls back to the backed-up previous hot-updated binary when present; otherwise falls back to APK built-in CLI.
     */
    fun rollbackToPrevious(context: Context): BinaryLaunchSpec {
        val prevBin = previousBinaryFile(context)
        val prevVerFile = previousVersionFile(context)
        val prevVer = runCatching { prevVerFile.readText().trim() }.getOrDefault("")
        val curBin = updatedBinaryFile(context)
        val curVerFile = updatedVersionFile(context)

        if (prevBin.exists() && prevBin.length() >= MIN_VALID_ELF_BYTES && prevVer.isNotBlank()) {
            runCatching { curBin.delete() }
            if (!prevBin.renameTo(curBin)) {
                prevBin.copyTo(curBin, overwrite = true)
                runCatching { prevBin.delete() }
            }
            curBin.setReadable(true, false)
            curBin.setExecutable(true, false)
            curVerFile.writeText(prevVer)
            runCatching { prevVerFile.delete() }
        } else {
            resetToBundled(context)
        }
        return resolve(context)
    }

    fun compareSemVer(a: String, b: String): Int {
        fun parts(v: String): List<Int> = v.trim()
            .removePrefix("v")
            .substringBefore('-')
            .substringBefore('+')
            .split('.')
            .map { it.toIntOrNull() ?: 0 }

        val pa = parts(a)
        val pb = parts(b)
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}

class AgyUpdater(private val context: Context) {

    private fun parseProxy(proxyUrl: String): Proxy {
        val trimmed = proxyUrl.trim()
        if (trimmed.isEmpty()) return Proxy.NO_PROXY
        return runCatching {
            val normalized = if ("://" in trimmed) trimmed else "http://$trimmed"
            val uri = URI(normalized)
            val host = uri.host ?: return Proxy.NO_PROXY
            val defaultPort = if (uri.scheme?.startsWith("socks", ignoreCase = true) == true) 1080 else 7890
            val port = if (uri.port > 0) uri.port else defaultPort
            val type = if (uri.scheme?.startsWith("socks", ignoreCase = true) == true) {
                Proxy.Type.SOCKS
            } else {
                Proxy.Type.HTTP
            }
            Proxy(type, InetSocketAddress(host, port))
        }.getOrDefault(Proxy.NO_PROXY)
    }

    private fun openConnection(urlStr: String, proxyUrl: String): HttpURLConnection {
        val proxy = parseProxy(proxyUrl)
        val url = URL(urlStr)
        val conn = (if (proxy == Proxy.NO_PROXY) url.openConnection() else url.openConnection(proxy)) as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("User-Agent", "AntigravityMobile/${BUNDLED_CLI_VERSION}")
        return conn
    }

    private fun hasCjk(text: String): Boolean =
        text.any { it in '\u4E00'..'\u9FFF' }

    private fun cleanZhBullet(tag: String, translated: String): String {
        var s = translated.trim()
            .removePrefix("·")
            .removePrefix("•")
            .replace(Regex("\\s+([，。；：！？、）])"), "$1")
            .trimEnd('。', ' ')
        for (prefix in listOf("已添加", "添加了", "新增了", "增加了", "已修复", "修复了", "改进了", "优化了", "已优化", "已调整", "调整了")) {
            if (s.startsWith(prefix)) {
                s = s.removePrefix(prefix).trimStart('：', ':', ' ')
                break
            }
        }
        return "$tag：$s"
    }

    private fun translateViaGoogle(
        condensed: List<Pair<String, String>>,
        proxyUrl: String
    ): List<String>? = runCatching {
        val payload = condensed.joinToString("\n") { it.second }
        val endpoint = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=zh-CN&dt=t"
        val conn = openConnection(endpoint, proxyUrl).apply {
            connectTimeout = 3_500
            readTimeout = 5_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        try {
            val formBody = "q=" + URLEncoder.encode(payload, "UTF-8")
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(formBody) }
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            val rawResp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val segs = JSONArray(rawResp).getJSONArray(0)
            val sb = StringBuilder()
            for (i in 0 until segs.length()) {
                val seg = segs.optJSONArray(i) ?: continue
                sb.append(seg.optString(0, ""))
            }
            val lines = sb.toString().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            val mapped = condensed.mapIndexed { idx, (tag, orig) ->
                val rawZh = lines.getOrNull(idx)?.takeIf { hasCjk(it) }
                if (rawZh != null) cleanZhBullet(tag, rawZh) else "$tag: $orig"
            }
            mapped.takeIf { list -> list.any { hasCjk(it.substringAfter("：", "")) } }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun splitForMyMemory(text: String, maxChars: Int = 420): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val chunks = mutableListOf<String>()
        var remaining = text.trim()
        while (remaining.length > maxChars) {
            val dotIdx = remaining.lastIndexOf(". ", maxChars)
            val cutAt = when {
                dotIdx >= 80 -> dotIdx + 1
                else -> remaining.lastIndexOf(' ', maxChars).takeIf { it >= 80 } ?: maxChars
            }
            chunks += remaining.substring(0, cutAt).trim()
            remaining = remaining.substring(cutAt).trim()
        }
        if (remaining.isNotEmpty()) chunks += remaining
        return chunks
    }

    private fun translateChunkViaMyMemory(chunk: String, proxyUrl: String): String? = runCatching {
        val endpoint = "https://api.mymemory.translated.net/get?q=" +
            URLEncoder.encode(chunk, "UTF-8") +
            "&langpair=en%7Czh-CN"
        val conn = openConnection(endpoint, proxyUrl).apply {
            connectTimeout = 6_000
            readTimeout = 8_000
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val text = JSONObject(body)
                .optJSONObject("responseData")
                ?.optString("translatedText", "")
                ?.trim()
                .orEmpty()
            text.takeIf { it.isNotBlank() && hasCjk(it) }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private suspend fun translateViaMyMemory(
        condensed: List<Pair<String, String>>,
        proxyUrl: String
    ): List<String>? = coroutineScope {
        val results = condensed.map { (tag, orig) ->
            async(Dispatchers.IO) {
                val chunks = splitForMyMemory(orig)
                val translatedChunks = chunks.mapNotNull { translateChunkViaMyMemory(it, proxyUrl) }
                val zh = if (translatedChunks.size == chunks.size) {
                    translatedChunks.joinToString(" ")
                } else {
                    null
                }
                if (zh != null) cleanZhBullet(tag, zh) else "$tag: $orig"
            }
        }.awaitAll()
        results.takeIf { list -> list.any { hasCjk(it.substringAfter("：", "")) } }
    }

    suspend fun translateChangelogItemsToZh(
        items: List<String>,
        proxyUrl: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            if (AppI18n.isEnglish) return@runCatching emptyList()
            val condensed = items.map { condenseChangelogBullet(it) }
            if (condensed.isEmpty()) return@runCatching emptyList()
            translateViaGoogle(condensed, proxyUrl)
                ?: translateViaMyMemory(condensed, proxyUrl)
                ?: error(AppI18n.tr("翻译服务暂不可达", "Translation service unavailable"))
        }
    }

    suspend fun fetchAppReleases(proxyUrl: String): Result<List<AppReleaseSection>> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openConnection(APP_RELEASES_API_URL, proxyUrl).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "AntigravityMobile/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error(AppI18n.tr("检查应用更新失败 (HTTP $code)", "Failed to check app updates (HTTP $code)"))
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONArray(body)
                val list = mutableListOf<AppReleaseSection>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) continue
                    val tag = obj.optString("tag_name", "").trim().removePrefix("v").trim()
                    if (tag.isEmpty()) continue
                    val title = obj.optString("name", "").trim().ifEmpty { "v$tag" }
                    val publishedDate = obj.optString("published_at", "").trim().take(10)
                    val htmlUrl = obj.optString("html_url", "").trim()
                    val notes = obj.optString("body", "")
                    val assets = obj.optJSONArray("assets")
                    var apkUrl: String? = null
                    var apkSha256: String? = null
                    var apkSizeBytes = 0L
                    var selectedPriority = -1
                    if (assets != null) {
                        for (j in 0 until assets.length()) {
                            val asset = assets.optJSONObject(j) ?: continue
                            val name = asset.optString("name", "").lowercase()
                            val dl = asset.optString("browser_download_url", "").trim()
                            if (name.endsWith(".apk") && dl.isNotEmpty()) {
                                val priority = when {
                                    name.contains("-lite") -> 2
                                    name.contains("-full") -> 1
                                    else -> 0
                                }
                                if (priority > selectedPriority) {
                                    selectedPriority = priority
                                    apkUrl = dl
                                    apkSizeBytes = asset.optLong("size", 0L).coerceAtLeast(0L)
                                    val rawDigest = asset.optString("digest", "").trim()
                                    apkSha256 = rawDigest
                                        .removePrefix("sha256:")
                                        .trim()
                                        .takeIf { it.matches(Regex("^[0-9a-fA-F]{64}$")) }
                                }
                            }
                        }
                    }
                    list += AppReleaseSection(
                        version = tag,
                        title = title,
                        publishedDate = publishedDate,
                        items = parseAppReleaseItems(notes),
                        htmlUrl = htmlUrl,
                        apkUrl = apkUrl,
                        apkSha256 = apkSha256,
                        apkSizeBytes = apkSizeBytes
                    )
                }
                list.sortedWith { a, b -> AgyBinaryResolver.compareSemVer(b.version, a.version) }
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadAppApk(
        url: String,
        version: String,
        expectedSha256: String?,
        proxyUrl: String,
        onProgress: (fraction: Float, stageText: String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean stale APKs from previous update checks
        updateDir.listFiles()?.forEach { f ->
            if (f.name.endsWith(".apk") || f.name.endsWith(".part")) {
                runCatching { f.delete() }
            }
        }
        val safeVer = version.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val partFile = File(updateDir, "antigravity-v$safeVer.apk.part")
        val finalFile = File(updateDir, "antigravity-v$safeVer.apk")

        try {
            onProgress(0.02f, AppI18n.tr("正在连接下载源...", "Connecting to download server..."))
            val conn = openConnection(url, proxyUrl).apply {
                connectTimeout = 20_000
                readTimeout = 120_000
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "AntigravityMobile/${BuildConfig.VERSION_NAME}")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error(AppI18n.tr("下载失败 (HTTP $code)", "Download failed (HTTP $code)"))
                }
                val totalBytes = conn.contentLengthLong
                var downloaded = 0L
                var lastReportMs = 0L
                val buf = ByteArray(64 * 1024)
                BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                    FileOutputStream(partFile).use { out ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 200L) {
                                lastReportMs = now
                                val mbDone = String.format(Locale.US, "%.1f", downloaded / (1024.0 * 1024.0))
                                if (totalBytes > 0L) {
                                    val mbTotal = String.format(Locale.US, "%.1f", totalBytes / (1024.0 * 1024.0))
                                    val frac = (downloaded.toFloat() / totalBytes.toFloat() * 0.94f).coerceIn(0.02f, 0.94f)
                                    onProgress(frac, AppI18n.tr("正在下载 v$version ($mbDone / $mbTotal MB)", "Downloading v$version ($mbDone / $mbTotal MB)"))
                                } else {
                                    onProgress(0.45f, AppI18n.tr("正在下载 v$version ($mbDone MB)", "Downloading v$version ($mbDone MB)"))
                                }
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            if (!partFile.exists() || partFile.length() < 1024L * 1024L) {
                error(AppI18n.tr("安装包不完整或体积异常", "Installer package is incomplete or invalid size"))
            }
            val magic = ByteArray(4)
            FileInputStream(partFile).use { if (it.read(magic) != 4) error(AppI18n.tr("安装包读取失败", "Failed to read installer package")) }
            val isZip = magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte() &&
                magic[2] == 0x03.toByte() && magic[3] == 0x04.toByte()
            if (!isZip) {
                error(AppI18n.tr("下载内容不是有效的 APK 文件", "Downloaded file is not a valid APK"))
            }

            if (!expectedSha256.isNullOrBlank()) {
                onProgress(0.96f, AppI18n.tr("正在校验 SHA-256...", "Verifying SHA-256..."))
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHex.equals(expectedSha256.trim(), ignoreCase = true)) {
                    error(AppI18n.tr("SHA-256 校验失败，已删除损坏文件", "SHA-256 verification failed; corrupted file deleted"))
                }
            }

            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            finalFile.setReadable(true, false)
            onProgress(1.0f, AppI18n.tr("下载完成", "Download complete"))
            Result.success(finalFile)
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            Result.failure(e)
        }
    }

    fun installDownloadedApk(apkFile: File): Result<Unit> = runCatching {
        require(apkFile.isFile && apkFile.length() >= 1024L * 1024L) {
            AppI18n.tr("安装包不存在或已失效，请重新下载", "Installer package is missing or expired. Please download again.")
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    suspend fun fetchManifest(proxyUrl: String): Result<CliUpdateManifest> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openConnection(CLI_MANIFEST_URL, proxyUrl)
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error(AppI18n.tr("检查更新失败 (HTTP $code)", "Update check failed (HTTP $code)"))
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(body)
                val version = json.getString("version").trim()
                val url = json.getString("url").trim()
                val sha512 = json.optString("sha512", "").trim()
                if (version.isEmpty() || url.isEmpty()) {
                    error(AppI18n.tr("更新清单字段缺失", "Update manifest is missing required fields"))
                }
                CliUpdateManifest(version = version, url = url, sha512 = sha512)
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadAndInstall(
        manifest: CliUpdateManifest,
        proxyUrl: String,
        stageOnly: Boolean = false,
        onProgress: (fraction: Float, stageText: String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        val binDir = File(context.filesDir, "bin").apply { mkdirs() }
        val tmpArchive = File(context.cacheDir, "agy_update_${System.currentTimeMillis()}.tar.gz")
        val tmpBin = File(binDir, "agy-bin.new")
        val stagedBin = File(binDir, "agy-bin.staged")
        val stagedVer = File(binDir, "agy-bin.staged.version")

        try {
            onProgress(0.02f, AppI18n.tr("正在连接下载服务器...", "Connecting to download server..."))
            val conn = openConnection(manifest.url, proxyUrl)
            val digest = MessageDigest.getInstance("SHA-512")
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error(AppI18n.tr("下载失败 (HTTP $code)", "Download failed (HTTP $code)"))
                }
                val totalBytes = conn.contentLengthLong
                var downloaded = 0L
                var lastReportMs = 0L
                val buf = ByteArray(64 * 1024)
                BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                    FileOutputStream(tmpArchive).use { out ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 200L) {
                                lastReportMs = now
                                val mbDone = String.format(Locale.US, "%.1f", downloaded / (1024.0 * 1024.0))
                                if (totalBytes > 0L) {
                                    val mbTotal = String.format(Locale.US, "%.1f", totalBytes / (1024.0 * 1024.0))
                                    val frac = (downloaded.toFloat() / totalBytes.toFloat() * 0.85f).coerceIn(0.02f, 0.85f)
                                    onProgress(frac, AppI18n.tr("正在下载 v${manifest.version} ($mbDone / $mbTotal MB)", "Downloading v${manifest.version} ($mbDone / $mbTotal MB)"))
                                } else {
                                    onProgress(0.45f, AppI18n.tr("正在下载 v${manifest.version} ($mbDone MB)", "Downloading v${manifest.version} ($mbDone MB)"))
                                }
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            onProgress(0.88f, AppI18n.tr("正在校验 SHA-512 完整性...", "Verifying SHA-512 integrity..."))
            if (manifest.sha512.isNotBlank()) {
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHex.equals(manifest.sha512.trim(), ignoreCase = true)) {
                    error(AppI18n.tr("SHA-512 校验不匹配，已中止安装", "SHA-512 checksum mismatch; installation aborted"))
                }
            }

            onProgress(0.92f, AppI18n.tr("正在解压 CLI 内核...", "Extracting CLI kernel..."))
            extractLargestElfFromTarGz(tmpArchive, tmpBin)
            tmpBin.setReadable(true, false)
            tmpBin.setExecutable(true, false)

            onProgress(0.97f, AppI18n.tr("正在校验新内核...", "Verifying new kernel..."))
            val linker = AgyBinaryResolver.resolveArm64LinkerPath()
            val checkProc = ProcessBuilder(linker, tmpBin.absolutePath, "--version")
                .redirectErrorStream(true)
                .start()
            val checkOut = checkProc.inputStream.bufferedReader().readText().trim()
            val finished = checkProc.waitFor(20, TimeUnit.SECONDS)
            if (!finished) {
                checkProc.destroyForcibly()
                error(AppI18n.tr("新内核启动自检超时", "New kernel self-check timed out"))
            }
            if (checkProc.exitValue() != 0) {
                error(formatKernelSelfCheckFailure(checkProc.exitValue(), checkOut))
            }

            runCatching { stagedBin.delete() }
            if (!tmpBin.renameTo(stagedBin)) {
                tmpBin.copyTo(stagedBin, overwrite = true)
                tmpBin.delete()
            }
            stagedBin.setReadable(true, false)
            stagedBin.setExecutable(true, false)
            stagedVer.writeText(manifest.version)

            if (stageOnly) {
                onProgress(1.0f, AppI18n.tr("下载校验完成，等待会话结束", "Verified; waiting for sessions to finish"))
            } else {
                AgyBinaryResolver.promoteStagedBinaryInDir(binDir)
                onProgress(1.0f, AppI18n.tr("更新完成", "Update complete"))
            }
            Result.success(manifest.version)
        } catch (e: Exception) {
            runCatching { tmpBin.delete() }
            Result.failure(e)
        } finally {
            runCatching { tmpArchive.delete() }
        }
    }

    private fun extractLargestElfFromTarGz(archiveFile: File, destFile: File) {
        var bestSize = 0L
        val hdr = ByteArray(512)
        val buf = ByteArray(64 * 1024)
        GZIPInputStream(BufferedInputStream(FileInputStream(archiveFile), 64 * 1024), 64 * 1024).use { gis ->
            while (readExact(gis, hdr, 512)) {
                if (hdr.all { it == 0.toByte() }) break
                val typeFlag = hdr[156].toInt().toChar()
                val size = parseTarSize(hdr, 124, 12)
                val pad = ((512L - (size % 512L)) % 512L)
                val isRegular = typeFlag == '0' || typeFlag == '\u0000'

                if (isRegular && size >= 4L && size > bestSize) {
                    val magic = ByteArray(4)
                    if (!readExact(gis, magic, 4)) error(AppI18n.tr("压缩包损坏：提前结束", "Corrupted archive: unexpected end of file"))
                    val isElf = magic[0] == 0x7F.toByte() &&
                        magic[1] == 'E'.code.toByte() &&
                        magic[2] == 'L'.code.toByte() &&
                        magic[3] == 'F'.code.toByte()

                    if (isElf) {
                        FileOutputStream(destFile).use { out ->
                            out.write(magic)
                            var remaining = size - 4L
                            while (remaining > 0L) {
                                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                val n = gis.read(buf, 0, toRead)
                                if (n <= 0) error(AppI18n.tr("压缩包损坏：ELF 数据截断", "Corrupted archive: truncated ELF data"))
                                out.write(buf, 0, n)
                                remaining -= n
                            }
                        }
                        bestSize = size
                    } else {
                        skipExact(gis, size - 4L)
                    }
                    if (pad > 0L) skipExact(gis, pad)
                } else {
                    if (size > 0L) skipExact(gis, size)
                    if (pad > 0L) skipExact(gis, pad)
                }
            }
        }
        if (bestSize < 10L * 1024L * 1024L || !destFile.exists()) {
            error(AppI18n.tr("未在安装包中找到有效的 ARM64 ELF 可执行文件", "No valid ARM64 ELF binary found in archive"))
        }
    }

    private fun parseTarSize(hdr: ByteArray, offset: Int, length: Int): Long {
        val first = hdr[offset].toInt() and 0xFF
        if ((first and 0x80) != 0) {
            // GNU base-256 size encoding
            var value = 0L
            for (i in 1 until length) {
                value = (value shl 8) or (hdr[offset + i].toLong() and 0xFFL)
            }
            return value
        }
        val sb = StringBuilder()
        for (i in 0 until length) {
            val b = hdr[offset + i].toInt() and 0xFF
            if (b == 0 || b == ' '.code) {
                if (sb.isNotEmpty()) break
                continue
            }
            sb.append(b.toChar())
        }
        return sb.toString().toLongOrNull(8) ?: 0L
    }

    private fun readExact(input: InputStream, buffer: ByteArray, count: Int): Boolean {
        var offset = 0
        while (offset < count) {
            val n = input.read(buffer, offset, count - offset)
            if (n < 0) return false
            offset += n
        }
        return true
    }

    private fun skipExact(input: InputStream, count: Long) {
        var remaining = count
        val scratch = ByteArray(16 * 1024)
        while (remaining > 0L) {
            val toRead = minOf(scratch.size.toLong(), remaining).toInt()
            val n = input.read(scratch, 0, toRead)
            if (n < 0) break
            remaining -= n
        }
    }
}
