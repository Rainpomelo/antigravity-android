package com.antigravity.mobile.core

import android.content.Context
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class SshTestResult(
    val success: Boolean,
    val latencyMs: Long,
    val serverInfo: String = "",
    val error: String = ""
)

data class SshExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val truncated: Boolean = false
)

enum class SshTofuStatus {
    TRUSTED_NEW,
    MATCHED,
    MISMATCH
}

data class SshTofuCheckResult(
    val status: SshTofuStatus,
    val hostKeyId: String,
    val expectedFingerprint: String? = null,
    val actualFingerprint: String
)

/**
 * Pure-JVM SSH & SFTP client engine built on com.github.mwiede:jsch.
 * Enforces connect/read timeouts, TOFU host-key verification, path traversal guards,
 * deterministic channel/session cleanup, and zero-credential error sanitization.
 */
object SshClientEngine {
    private const val DEFAULT_CONNECT_TIMEOUT_MS = 10_000
    private const val DEFAULT_SFTP_TIMEOUT_MS = 30_000
    private const val MAX_TRANSFER_BYTES = 100L * 1024L * 1024L // 100 MB safety ceiling

    @Volatile
    private var appContextRef: Context? = null

    private val memoryKnownHosts = ConcurrentHashMap<String, String>()

    fun init(context: Context) {
        appContextRef = context.applicationContext ?: context
    }

    private fun resolveContext(): Context? = appContextRef ?: SshServerStore.cachedAppContext()

    internal fun computeHostKeySha256Fingerprint(rawKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawKey)
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
    }

    internal fun verifyTofuFingerprint(
        host: String,
        port: Int,
        rawKey: ByteArray,
        getKnown: (String) -> String?,
        saveKnown: (String, String) -> Unit
    ): SshTofuCheckResult {
        val keyId = SshServerStore.formatHostPortKey(host, port)
        val actual = computeHostKeySha256Fingerprint(rawKey)
        val existing = getKnown(keyId)?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            existing == null -> {
                saveKnown(keyId, actual)
                SshTofuCheckResult(
                    status = SshTofuStatus.TRUSTED_NEW,
                    hostKeyId = keyId,
                    expectedFingerprint = null,
                    actualFingerprint = actual
                )
            }
            existing == actual -> {
                SshTofuCheckResult(
                    status = SshTofuStatus.MATCHED,
                    hostKeyId = keyId,
                    expectedFingerprint = existing,
                    actualFingerprint = actual
                )
            }
            else -> {
                SshTofuCheckResult(
                    status = SshTofuStatus.MISMATCH,
                    hostKeyId = keyId,
                    expectedFingerprint = existing,
                    actualFingerprint = actual
                )
            }
        }
    }

    internal fun validateSafePath(path: String, label: String): Result<String> {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("$label cannot be empty"))
        }
        if (trimmed.any { it == '\u0000' || it == '\r' || it == '\n' }) {
            return Result.failure(IllegalArgumentException("$label contains illegal control characters"))
        }
        val segments = trimmed.split('/', '\\')
        if (segments.any { it == ".." }) {
            return Result.failure(IllegalArgumentException("$label contains disallowed path traversal ('..')"))
        }
        return Result.success(trimmed)
    }

    internal fun sanitizeSshError(rawMessage: String?, config: SshServerConfig): String {
        var msg = rawMessage?.trim().orEmpty()
        if (msg.isEmpty()) msg = "SSH operation failed"

        // Strip any accidental secret echoes
        val secrets = listOf(config.password, config.passphrase, config.privateKey)
            .filter { it.length >= 2 }
        for (secret in secrets) {
            if (msg.contains(secret)) {
                msg = msg.replace(secret, "[REDACTED]")
            }
        }
        if (msg.contains("PRIVATE KEY-----")) {
            msg = "Private key authentication error"
        }

        val lower = msg.lowercase()
        return when {
            lower.contains("host key changed") -> msg
            lower.contains("auth fail") || lower.contains("auth cancel") ->
                "认证失败，请检查用户名与${if (config.authType == SshAuthType.PRIVATE_KEY) "私钥/口令" else "密码"} (${config.username}@${config.host}:${config.port})"
            lower.contains("invalid privatekey") || lower.contains("userauth fail") ->
                "私钥格式无效或密钥口令不正确 (${config.host}:${config.port})"
            lower.contains("unknownhostexception") ->
                "无法解析主机名: ${config.host}"
            lower.contains("connect timed out") || lower.contains("sockettimeoutexception") ->
                "连接或读取超时 (${config.host}:${config.port})"
            lower.contains("connection refused") ->
                "连接被拒绝，请检查主机与 SSH 端口 (${config.host}:${config.port})"
            lower.contains("network is unreachable") || lower.contains("no route to host") ->
                "网络不可达 (${config.host}:${config.port})"
            else -> msg.take(300)
        }
    }

    suspend fun testConnection(
        config: SshServerConfig,
        timeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS
    ): SshTestResult = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
        val effectiveTimeout = timeoutMs.coerceIn(1_000, 60_000)
        val validationErr = validateConfig(config)
        if (validationErr != null) {
            return@withContext SshTestResult(
                success = false,
                latencyMs = elapsedMs(startNs),
                error = validationErr
            )
        }

        var session: Session? = null
        var channel: ChannelExec? = null
        val keyBuffers = mutableListOf<ByteArray>()
        var tofuMismatch: SshTofuCheckResult? = null
        try {
            val (openedSession, mismatchHolder) = openSession(config, effectiveTimeout, keyBuffers)
            session = openedSession
            tofuMismatch = mismatchHolder.get()

            channel = openedSession.openChannel("exec") as ChannelExec
            channel.setCommand("uname -sr")
            channel.setInputStream(null)
            val stdoutStream = channel.inputStream
            val stderrStream = channel.errStream
            channel.connect(effectiveTimeout)

            val deadlineMs = System.currentTimeMillis() + effectiveTimeout
            val outResult = readExecOutput(
                channel = channel,
                stdoutStream = stdoutStream,
                stderrStream = stderrStream,
                deadlineMs = deadlineMs,
                maxOutputBytes = 4_096
            )
            val info = outResult.stdout.trim().ifBlank {
                outResult.stderr.trim().ifBlank { "Connected" }
            }.lineSequence().firstOrNull().orEmpty().take(120)

            SshTestResult(
                success = true,
                latencyMs = elapsedMs(startNs),
                serverInfo = info
            )
        } catch (t: Throwable) {
            val mismatch = tofuMismatch ?: extractMismatchFromThrowable(t)
            val errMsg = if (mismatch != null) {
                formatHostKeyChangedError(config, mismatch)
            } else {
                sanitizeSshError(t.message ?: t.javaClass.simpleName, config)
            }
            SshTestResult(
                success = false,
                latencyMs = elapsedMs(startNs),
                error = errMsg
            )
        } finally {
            runCatching { channel?.disconnect() }
            runCatching { session?.disconnect() }
            zeroBuffers(keyBuffers)
        }
    }

    suspend fun exec(
        config: SshServerConfig,
        command: String,
        timeoutSec: Int = 30,
        maxOutputBytes: Int = 32_768
    ): Result<SshExecResult> = withContext(Dispatchers.IO) {
        val cleanCmd = command.trim()
        if (cleanCmd.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("SSH command cannot be empty"))
        }
        val validationErr = validateConfig(config)
        if (validationErr != null) {
            return@withContext Result.failure(IllegalArgumentException(validationErr))
        }

        val clampedTimeoutSec = timeoutSec.coerceIn(1, 300)
        val clampedMaxBytes = maxOutputBytes.coerceIn(1_024, 1_048_576)
        val connectTimeoutMs = minOf(DEFAULT_CONNECT_TIMEOUT_MS, clampedTimeoutSec * 1_000)
        val startNs = System.nanoTime()

        var session: Session? = null
        var channel: ChannelExec? = null
        val keyBuffers = mutableListOf<ByteArray>()
        try {
            val (openedSession, mismatchHolder) = openSession(config, connectTimeoutMs, keyBuffers)
            session = openedSession
            mismatchHolder.get()?.let { mismatch ->
                return@withContext Result.failure(SecurityException(formatHostKeyChangedError(config, mismatch)))
            }

            openedSession.timeout = (clampedTimeoutSec * 1_000).coerceAtLeast(5_000)
            channel = openedSession.openChannel("exec") as ChannelExec
            channel.setCommand(cleanCmd)
            channel.setInputStream(null)
            val stdoutStream = channel.inputStream
            val stderrStream = channel.errStream
            channel.connect(connectTimeoutMs)

            val deadlineMs = System.currentTimeMillis() + clampedTimeoutSec * 1_000L
            val collected = readExecOutput(
                channel = channel,
                stdoutStream = stdoutStream,
                stderrStream = stderrStream,
                deadlineMs = deadlineMs,
                maxOutputBytes = clampedMaxBytes
            )

            if (collected.timedOut) {
                runCatching { channel.disconnect() }
                return@withContext Result.failure(
                    TimeoutException("SSH command timed out after ${clampedTimeoutSec}s")
                )
            }

            Result.success(
                SshExecResult(
                    exitCode = channel.exitStatus,
                    stdout = collected.stdout,
                    stderr = collected.stderr,
                    durationMs = elapsedMs(startNs),
                    truncated = collected.truncated
                )
            )
        } catch (t: Throwable) {
            val mismatch = extractMismatchFromThrowable(t)
            val errMsg = if (mismatch != null) {
                formatHostKeyChangedError(config, mismatch)
            } else {
                sanitizeSshError(t.message ?: t.javaClass.simpleName, config)
            }
            Result.failure(RuntimeException(errMsg))
        } finally {
            runCatching { channel?.disconnect() }
            runCatching { session?.disconnect() }
            zeroBuffers(keyBuffers)
        }
    }

    suspend fun readFile(
        config: SshServerConfig,
        remotePath: String,
        maxBytes: Int = 65_536
    ): Result<String> = withContext(Dispatchers.IO) {
        val safePath = validateSafePath(remotePath, "remotePath").getOrElse { return@withContext Result.failure(it) }
        val validationErr = validateConfig(config)
        if (validationErr != null) {
            return@withContext Result.failure(IllegalArgumentException(validationErr))
        }
        val clampedMax = maxBytes.coerceIn(1, 2_097_152)

        var session: Session? = null
        var sftp: ChannelSftp? = null
        val keyBuffers = mutableListOf<ByteArray>()
        try {
            val (openedSession, _) = openSession(config, DEFAULT_CONNECT_TIMEOUT_MS, keyBuffers)
            session = openedSession
            openedSession.timeout = DEFAULT_SFTP_TIMEOUT_MS

            sftp = openedSession.openChannel("sftp") as ChannelSftp
            sftp.connect(DEFAULT_CONNECT_TIMEOUT_MS)

            val output = ByteArrayOutputStream()
            var truncated = false
            sftp.get(safePath).use { input ->
                val buf = ByteArray(8_192)
                var remaining = clampedMax + 1
                while (remaining > 0) {
                    val toRead = minOf(buf.size, remaining)
                    val n = input.read(buf, 0, toRead)
                    if (n < 0) break
                    if (output.size() + n > clampedMax) {
                        val take = clampedMax - output.size()
                        if (take > 0) output.write(buf, 0, take)
                        truncated = true
                        break
                    }
                    output.write(buf, 0, n)
                    remaining -= n
                }
            }
            val text = output.toString(StandardCharsets.UTF_8.name())
            Result.success(if (truncated) "$text\n...[truncated at $clampedMax bytes]" else text)
        } catch (t: Throwable) {
            val mismatch = extractMismatchFromThrowable(t)
            val errMsg = if (mismatch != null) {
                formatHostKeyChangedError(config, mismatch)
            } else {
                sanitizeSshError(t.message ?: t.javaClass.simpleName, config)
            }
            Result.failure(RuntimeException(errMsg))
        } finally {
            runCatching { sftp?.disconnect() }
            runCatching { session?.disconnect() }
            zeroBuffers(keyBuffers)
        }
    }

    suspend fun writeFile(
        config: SshServerConfig,
        remotePath: String,
        content: String,
        append: Boolean = false
    ): Result<Int> = withContext(Dispatchers.IO) {
        val safePath = validateSafePath(remotePath, "remotePath").getOrElse { return@withContext Result.failure(it) }
        val validationErr = validateConfig(config)
        if (validationErr != null) {
            return@withContext Result.failure(IllegalArgumentException(validationErr))
        }

        val payloadBytes = content.toByteArray(StandardCharsets.UTF_8)
        var session: Session? = null
        var sftp: ChannelSftp? = null
        val keyBuffers = mutableListOf<ByteArray>()
        try {
            val (openedSession, _) = openSession(config, DEFAULT_CONNECT_TIMEOUT_MS, keyBuffers)
            session = openedSession
            openedSession.timeout = DEFAULT_SFTP_TIMEOUT_MS

            sftp = openedSession.openChannel("sftp") as ChannelSftp
            sftp.connect(DEFAULT_CONNECT_TIMEOUT_MS)

            val mode = if (append) ChannelSftp.APPEND else ChannelSftp.OVERWRITE
            ByteArrayInputStream(payloadBytes).use { input ->
                sftp.put(input, safePath, mode)
            }
            Result.success(payloadBytes.size)
        } catch (t: Throwable) {
            val mismatch = extractMismatchFromThrowable(t)
            val errMsg = if (mismatch != null) {
                formatHostKeyChangedError(config, mismatch)
            } else {
                sanitizeSshError(t.message ?: t.javaClass.simpleName, config)
            }
            Result.failure(RuntimeException(errMsg))
        } finally {
            runCatching { sftp?.disconnect() }
            runCatching { session?.disconnect() }
            zeroBuffers(keyBuffers)
        }
    }

    suspend fun uploadFile(
        config: SshServerConfig,
        localPath: String,
        remotePath: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        val safeLocal = validateSafePath(localPath, "localPath").getOrElse { return@withContext Result.failure(it) }
        val safeRemote = validateSafePath(remotePath, "remotePath").getOrElse { return@withContext Result.failure(it) }
        val validationErr = validateConfig(config)
        if (validationErr != null) {
            return@withContext Result.failure(IllegalArgumentException(validationErr))
        }

        val localFile = File(safeLocal)
        if (!localFile.exists() || !localFile.isFile || !localFile.canRead()) {
            return@withContext Result.failure(IllegalArgumentException("Local file does not exist or is unreadable: $safeLocal"))
        }
        val size = localFile.length()
        if (size > MAX_TRANSFER_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("Local file exceeds 100MB transfer limit ($size bytes)"))
        }

        var session: Session? = null
        var sftp: ChannelSftp? = null
        val keyBuffers = mutableListOf<ByteArray>()
        try {
            val (openedSession, _) = openSession(config, DEFAULT_CONNECT_TIMEOUT_MS, keyBuffers)
            session = openedSession
            openedSession.timeout = 60_000

            sftp = openedSession.openChannel("sftp") as ChannelSftp
            sftp.connect(DEFAULT_CONNECT_TIMEOUT_MS)

            FileInputStream(localFile).buffered().use { input ->
                sftp.put(input, safeRemote, ChannelSftp.OVERWRITE)
            }
            Result.success(size)
        } catch (t: Throwable) {
            val mismatch = extractMismatchFromThrowable(t)
            val errMsg = if (mismatch != null) {
                formatHostKeyChangedError(config, mismatch)
            } else {
                sanitizeSshError(t.message ?: t.javaClass.simpleName, config)
            }
            Result.failure(RuntimeException(errMsg))
        } finally {
            runCatching { sftp?.disconnect() }
            runCatching { session?.disconnect() }
            zeroBuffers(keyBuffers)
        }
    }

    suspend fun downloadFile(
        config: SshServerConfig,
        remotePath: String,
        localPath: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        val safeRemote = validateSafePath(remotePath, "remotePath").getOrElse { return@withContext Result.failure(it) }
        val safeLocal = validateSafePath(localPath, "localPath").getOrElse { return@withContext Result.failure(it) }
        val validationErr = validateConfig(config)
        if (validationErr != null) {
            return@withContext Result.failure(IllegalArgumentException(validationErr))
        }

        val targetFile = File(safeLocal)
        if (targetFile.isDirectory) {
            return@withContext Result.failure(IllegalArgumentException("localPath is a directory: $safeLocal"))
        }
        val partFile = File(targetFile.absolutePath + ".agy-part")
        targetFile.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs()) {
                return@withContext Result.failure(IllegalStateException("Cannot create parent directory: ${parent.absolutePath}"))
            }
        }

        var session: Session? = null
        var sftp: ChannelSftp? = null
        val keyBuffers = mutableListOf<ByteArray>()
        try {
            val (openedSession, _) = openSession(config, DEFAULT_CONNECT_TIMEOUT_MS, keyBuffers)
            session = openedSession
            openedSession.timeout = 60_000

            sftp = openedSession.openChannel("sftp") as ChannelSftp
            sftp.connect(DEFAULT_CONNECT_TIMEOUT_MS)

            var totalBytes = 0L
            sftp.get(safeRemote).use { input ->
                FileOutputStream(partFile).buffered().use { output ->
                    val buf = ByteArray(16_384)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        totalBytes += n
                        if (totalBytes > MAX_TRANSFER_BYTES) {
                            throw IllegalStateException("Remote file exceeds 100MB download limit")
                        }
                        output.write(buf, 0, n)
                    }
                    output.flush()
                }
            }
            // Atomic-ish replace: never leave a half-written target or clobber an existing file on failure
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            Result.success(totalBytes)
        } catch (t: Throwable) {
            runCatching { if (partFile.exists()) partFile.delete() }
            val mismatch = extractMismatchFromThrowable(t)
            val errMsg = if (mismatch != null) {
                formatHostKeyChangedError(config, mismatch)
            } else {
                sanitizeSshError(t.message ?: t.javaClass.simpleName, config)
            }
            Result.failure(RuntimeException(errMsg))
        } finally {
            runCatching { sftp?.disconnect() }
            runCatching { session?.disconnect() }
            zeroBuffers(keyBuffers)
        }
    }

    private fun validateConfig(config: SshServerConfig): String? {
        if (config.host.trim().isEmpty()) return "主机地址不能为空"
        if (config.port !in 1..65535) return "SSH 端口必须在 1..65535 之间"
        if (config.username.trim().isEmpty()) return "用户名不能为空"
        if (config.authType == SshAuthType.PRIVATE_KEY && config.privateKey.trim().isEmpty()) {
            return "私钥不能为空"
        }
        return null
    }

    private class HostKeyMismatchException(val mismatch: SshTofuCheckResult) :
        SecurityException("SSH host key changed for ${mismatch.hostKeyId}")

    private class MismatchHolder {
        @Volatile
        private var value: SshTofuCheckResult? = null
        fun set(v: SshTofuCheckResult) { value = v }
        fun get(): SshTofuCheckResult? = value
    }

    private fun openSession(
        config: SshServerConfig,
        connectTimeoutMs: Int,
        keyBuffers: MutableList<ByteArray>
    ): Pair<Session, MismatchHolder> {
        val jsch = JSch()
        val mismatchHolder = MismatchHolder()
        val ctx = resolveContext()

        val repo = object : HostKeyRepository {
            override fun check(host: String, key: ByteArray): Int {
                val res = verifyTofuFingerprint(
                    host = config.host,
                    port = config.port,
                    rawKey = key,
                    getKnown = { keyId ->
                        if (ctx != null) {
                            SshServerStore.getKnownHostFingerprint(ctx, config.host, config.port)
                        } else {
                            memoryKnownHosts[keyId]
                        }
                    },
                    saveKnown = { keyId, fp ->
                        if (ctx != null) {
                            SshServerStore.saveKnownHostFingerprint(ctx, config.host, config.port, fp)
                        } else {
                            memoryKnownHosts[keyId] = fp
                        }
                    }
                )
                return when (res.status) {
                    SshTofuStatus.TRUSTED_NEW, SshTofuStatus.MATCHED -> HostKeyRepository.OK
                    SshTofuStatus.MISMATCH -> {
                        mismatchHolder.set(res)
                        HostKeyRepository.CHANGED
                    }
                }
            }

            override fun add(hostkey: HostKey?, ui: UserInfo?) = Unit
            override fun remove(host: String?, type: String?) = Unit
            override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
            override fun getKnownHostsRepositoryID(): String = "agy-tofu-known-hosts"
            override fun getHostKey(): Array<HostKey> = emptyArray()
            override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
        }
        jsch.hostKeyRepository = repo

        if (config.authType == SshAuthType.PRIVATE_KEY) {
            val normalizedPem = config.privateKey
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .let { if (it.endsWith("\n")) it else "$it\n" }
            val prvBytes = normalizedPem.toByteArray(StandardCharsets.UTF_8)
            keyBuffers.add(prvBytes)
            val passBytes = if (config.passphrase.isNotEmpty()) {
                config.passphrase.toByteArray(StandardCharsets.UTF_8).also { keyBuffers.add(it) }
            } else {
                null
            }
            jsch.addIdentity("agy-key-${config.id.ifBlank { "draft" }}", prvBytes, null, passBytes)
        }

        val session = jsch.getSession(config.username.trim(), config.host.trim(), config.port)
        session.setConfig("StrictHostKeyChecking", "yes")
        session.setConfig("MaxAuthTries", "2")

        if (config.authType == SshAuthType.PASSWORD) {
            session.setPassword(config.password)
            session.setConfig("PreferredAuthentications", "password,keyboard-interactive")
            session.userInfo = PasswordOnlyUserInfo(config.password)
        } else {
            session.setConfig("PreferredAuthentications", "publickey")
            session.userInfo = NonInteractiveUserInfo()
        }

        try {
            session.connect(connectTimeoutMs)
        } catch (t: Throwable) {
            val mismatch = mismatchHolder.get()
            if (mismatch != null) {
                throw HostKeyMismatchException(mismatch)
            }
            throw t
        }
        return session to mismatchHolder
    }

    private class NonInteractiveUserInfo : UserInfo {
        override fun getPassphrase(): String? = null
        override fun getPassword(): String? = null
        override fun promptPassword(message: String?): Boolean = false
        override fun promptPassphrase(message: String?): Boolean = false
        override fun promptYesNo(message: String?): Boolean = false
        override fun showMessage(message: String?) = Unit
    }

    private class PasswordOnlyUserInfo(private val pwd: String) : UserInfo, UIKeyboardInteractive {
        private var keyboardAttempts = 0

        override fun getPassphrase(): String? = null
        override fun getPassword(): String = pwd
        override fun promptPassword(message: String?): Boolean = true
        override fun promptPassphrase(message: String?): Boolean = false
        override fun promptYesNo(message: String?): Boolean = false
        override fun showMessage(message: String?) = Unit

        override fun promptKeyboardInteractive(
            destination: String?,
            name: String?,
            instruction: String?,
            prompt: Array<out String>?,
            echo: BooleanArray?
        ): Array<String>? {
            if (prompt == null || prompt.isEmpty() || keyboardAttempts >= 2) return null
            // Only respond to non-echoed password prompts (standard PAM keyboard-interactive password auth)
            val allHidden = echo != null && echo.size == prompt.size && echo.all { !it }
            if (!allHidden) return null
            keyboardAttempts++
            return Array(prompt.size) { pwd }
        }
    }

    private data class CollectedExecOutput(
        val stdout: String,
        val stderr: String,
        val truncated: Boolean,
        val timedOut: Boolean
    )

    private suspend fun readExecOutput(
        channel: ChannelExec,
        stdoutStream: InputStream,
        stderrStream: InputStream,
        deadlineMs: Long,
        maxOutputBytes: Int
    ): CollectedExecOutput = coroutineScope {
        val totalStored = AtomicInteger(0)
        val truncatedFlag = AtomicBoolean(false)

        val stdoutDeferred = async(Dispatchers.IO) {
            drainCapped(stdoutStream, maxOutputBytes, totalStored, truncatedFlag)
        }
        val stderrDeferred = async(Dispatchers.IO) {
            drainCapped(stderrStream, maxOutputBytes, totalStored, truncatedFlag)
        }

        var timedOut = false
        while (!channel.isClosed) {
            if (System.currentTimeMillis() >= deadlineMs) {
                timedOut = true
                runCatching { channel.disconnect() }
                break
            }
            kotlinx.coroutines.delay(25L)
        }

        val stdoutText = runCatching { stdoutDeferred.await() }.getOrDefault("")
        val stderrText = runCatching { stderrDeferred.await() }.getOrDefault("")
        CollectedExecOutput(
            stdout = stdoutText,
            stderr = stderrText,
            truncated = truncatedFlag.get(),
            timedOut = timedOut
        )
    }

    private fun drainCapped(
        stream: InputStream,
        maxTotalBytes: Int,
        totalStored: AtomicInteger,
        truncatedFlag: AtomicBoolean
    ): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4_096)
        try {
            while (true) {
                val n = stream.read(buf)
                if (n < 0) break
                if (n == 0) continue
                val current = totalStored.get()
                if (current < maxTotalBytes) {
                    val room = maxTotalBytes - current
                    val toWrite = minOf(n, room)
                    if (toWrite > 0) {
                        out.write(buf, 0, toWrite)
                        totalStored.addAndGet(toWrite)
                    }
                    if (toWrite < n) {
                        truncatedFlag.set(true)
                    }
                } else {
                    truncatedFlag.set(true)
                }
            }
        } catch (_: Throwable) {
            // Stream closed on channel disconnect or timeout
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    private fun extractMismatchFromThrowable(t: Throwable): SshTofuCheckResult? {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is HostKeyMismatchException) return cur.mismatch
            cur = cur.cause
        }
        return null
    }

    private fun formatHostKeyChangedError(config: SshServerConfig, mismatch: SshTofuCheckResult): String {
        return "SSH 主机密钥已变更 (${config.host}:${config.port})，已拒绝连接以防中间人攻击！" +
            "预期指纹: ${mismatch.expectedFingerprint}，当前指纹: ${mismatch.actualFingerprint}。" +
            "若确认服务器重装过系统，请核对指纹后再重新信任。"
    }

    private fun elapsedMs(startNs: Long): Long =
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)

    private fun zeroBuffers(buffers: List<ByteArray>) {
        for (buf in buffers) {
            buf.fill(0)
        }
    }
}
