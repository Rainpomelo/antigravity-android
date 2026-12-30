package com.antigravity.mobile.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class SshAuthType { PASSWORD, PRIVATE_KEY }

data class SshServerConfig(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 22,
    val username: String,
    val authType: SshAuthType = SshAuthType.PASSWORD,
    val password: String = "",
    val privateKey: String = "",
    val passphrase: String = "",
    val note: String = "",
    val enabled: Boolean = true
)

/**
 * Pure JVM AES-256-GCM helper shared by Keystore & fallback encryption paths.
 * Uses java.util.Base64 (available on Android API 26+ and JVM unit tests).
 */
internal object SshSecretCipher {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LEN_BYTES = 12
    private const val TAG_LEN_BITS = 128

    fun encrypt(plaintext: String, key: SecretKey, prefix: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        require(iv != null && iv.size == IV_LEN_BYTES) { "Invalid GCM IV generated" }
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return prefix + Base64.getEncoder().encodeToString(combined)
    }

    fun encryptWithExplicitIv(plaintext: String, key: SecretKey, prefix: String, random: SecureRandom = SecureRandom()): String {
        val iv = ByteArray(IV_LEN_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_LEN_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return prefix + Base64.getEncoder().encodeToString(combined)
    }

    fun decrypt(encodedPayload: String, key: SecretKey): String {
        val combined = Base64.getDecoder().decode(encodedPayload)
        require(combined.size > IV_LEN_BYTES) { "Corrupted ciphertext payload" }
        val iv = combined.copyOfRange(0, IV_LEN_BYTES)
        val ciphertext = combined.copyOfRange(IV_LEN_BYTES, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LEN_BITS, iv))
        val plainBytes = cipher.doFinal(ciphertext)
        return String(plainBytes, StandardCharsets.UTF_8)
    }
}

/**
 * Local encrypted store for SSH server profiles and TOFU host-key fingerprints.
 * Secrets (password, privateKey, passphrase) are encrypted with Android Keystore
 * AES-256-GCM (with an app-private 0600 fallback key if Keystore is unavailable
 * on broken ROMs) and are NEVER logged or included in sanitized JSON output.
 */
object SshServerStore {
    private const val TAG = "SshServerStore"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "agy_ssh_store_aes_v1"
    private const val PREFIX_KEYSTORE = "ks1:"
    private const val PREFIX_FALLBACK = "fb1:"
    private const val SERVERS_FILE_NAME = "ssh_servers_v1.json"
    private const val FALLBACK_KEY_FILE_NAME = ".ssh_fb_key_v1"
    private const val KNOWN_HOSTS_FILE_NAME = "ssh_known_hosts_v1.json"

    private val storeLock = Any()
    private val knownHostsLock = Any()

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var loadedFromDisk = false

    private val _serversFlow = MutableStateFlow<List<SshServerConfig>>(emptyList())
    val serversFlow: StateFlow<List<SshServerConfig>> = _serversFlow.asStateFlow()

    internal fun cachedAppContext(): Context? = appContextRef

    private fun captureContext(context: Context): Context {
        val appCtx = context.applicationContext ?: context
        appContextRef = appCtx
        return appCtx
    }

    fun newServerId(): String = UUID.randomUUID().toString()

    fun observe(context: Context): StateFlow<List<SshServerConfig>> {
        val appCtx = captureContext(context)
        if (!loadedFromDisk) {
            refresh(appCtx)
        }
        return serversFlow
    }

    fun refresh(context: Context): List<SshServerConfig> {
        val appCtx = captureContext(context)
        synchronized(storeLock) {
            val loaded = readServersLocked(appCtx)
            loadedFromDisk = true
            _serversFlow.value = loaded
            return loaded
        }
    }

    fun list(context: Context): List<SshServerConfig> {
        val appCtx = captureContext(context)
        synchronized(storeLock) {
            if (!loadedFromDisk) {
                val loaded = readServersLocked(appCtx)
                loadedFromDisk = true
                _serversFlow.value = loaded
                return loaded
            }
            return _serversFlow.value
        }
    }

    fun getByIdOrName(context: Context, ref: String): SshServerConfig? {
        val trimmed = ref.trim()
        if (trimmed.isEmpty()) return null
        val servers = list(context)
        servers.firstOrNull { it.id == trimmed }?.let { return it }
        servers.firstOrNull { it.name == trimmed }?.let { return it }
        return servers.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
    }

    fun upsert(context: Context, config: SshServerConfig): SshServerConfig {
        val appCtx = captureContext(context)
        val normalized = normalizeConfig(config)
        synchronized(storeLock) {
            val current = if (loadedFromDisk) _serversFlow.value.toMutableList() else readServersLocked(appCtx).toMutableList()
            val existingIdx = current.indexOfFirst { it.id == normalized.id }
            if (existingIdx >= 0) {
                current[existingIdx] = normalized
            } else {
                current.add(normalized)
            }
            writeServersLocked(appCtx, current)
            loadedFromDisk = true
            _serversFlow.value = current.toList()
            return normalized
        }
    }

    fun delete(context: Context, id: String): Boolean {
        val appCtx = captureContext(context)
        val trimmedId = id.trim()
        if (trimmedId.isEmpty()) return false
        synchronized(storeLock) {
            val current = if (loadedFromDisk) _serversFlow.value.toMutableList() else readServersLocked(appCtx).toMutableList()
            val removed = current.removeAll { it.id == trimmedId }
            if (removed) {
                writeServersLocked(appCtx, current)
                loadedFromDisk = true
                _serversFlow.value = current.toList()
            }
            return removed
        }
    }

    fun setEnabled(context: Context, id: String, enabled: Boolean): Boolean {
        val appCtx = captureContext(context)
        val trimmedId = id.trim()
        if (trimmedId.isEmpty()) return false
        synchronized(storeLock) {
            val current = if (loadedFromDisk) _serversFlow.value.toMutableList() else readServersLocked(appCtx).toMutableList()
            val idx = current.indexOfFirst { it.id == trimmedId }
            if (idx < 0) return false
            val target = current[idx]
            if (target.enabled == enabled) return true
            current[idx] = target.copy(enabled = enabled)
            writeServersLocked(appCtx, current)
            loadedFromDisk = true
            _serversFlow.value = current.toList()
            return true
        }
    }

    /**
     * Produces a secret-free JSON representation safe for MCP tool outputs and logs.
     * MUST NEVER include password, privateKey, or passphrase.
     */
    fun toSanitizedJson(config: SshServerConfig): JSONObject = JSONObject().apply {
        put("id", config.id)
        put("name", config.name)
        put("host", config.host)
        put("port", config.port)
        put("username", config.username)
        put("authType", config.authType.name)
        put("note", config.note)
        put("enabled", config.enabled)
    }

    fun getKnownHostFingerprint(context: Context, host: String, port: Int): String? {
        val appCtx = captureContext(context)
        val key = formatHostPortKey(host, port)
        synchronized(knownHostsLock) {
            return readKnownHostsLocked(appCtx)[key]
        }
    }

    fun saveKnownHostFingerprint(context: Context, host: String, port: Int, fingerprint: String) {
        val appCtx = captureContext(context)
        val key = formatHostPortKey(host, port)
        val fp = fingerprint.trim()
        if (key.isEmpty() || fp.isEmpty()) return
        synchronized(knownHostsLock) {
            val map = readKnownHostsLocked(appCtx).toMutableMap()
            map[key] = fp
            writeKnownHostsLocked(appCtx, map)
        }
    }

    fun clearKnownHostFingerprint(context: Context, host: String, port: Int): Boolean {
        val appCtx = captureContext(context)
        val key = formatHostPortKey(host, port)
        synchronized(knownHostsLock) {
            val map = readKnownHostsLocked(appCtx).toMutableMap()
            val removed = map.remove(key) != null
            if (removed) {
                writeKnownHostsLocked(appCtx, map)
            }
            return removed
        }
    }

    fun listKnownHostFingerprints(context: Context): Map<String, String> {
        val appCtx = captureContext(context)
        synchronized(knownHostsLock) {
            return readKnownHostsLocked(appCtx).toMap()
        }
    }

    internal fun formatHostPortKey(host: String, port: Int): String {
        val cleanHost = host.trim().lowercase()
        val cleanPort = port.coerceIn(1, 65535)
        return if (cleanHost.isEmpty()) "" else "$cleanHost:$cleanPort"
    }

    private fun normalizeConfig(config: SshServerConfig): SshServerConfig {
        val cleanId = config.id.trim().ifEmpty { newServerId() }
        val cleanHost = config.host.trim()
        val cleanName = config.name.trim().ifEmpty { cleanHost }
        val cleanPort = config.port.takeIf { it in 1..65535 } ?: 22
        val cleanUser = config.username.trim()
        return config.copy(
            id = cleanId,
            name = cleanName,
            host = cleanHost,
            port = cleanPort,
            username = cleanUser,
            note = config.note.trim()
        )
    }

    private fun serversFile(appCtx: Context): File = File(appCtx.filesDir, SERVERS_FILE_NAME)

    private fun fallbackKeyFile(appCtx: Context): File = File(appCtx.filesDir, FALLBACK_KEY_FILE_NAME)

    private fun knownHostsFile(appCtx: Context): File = File(appCtx.filesDir, KNOWN_HOSTS_FILE_NAME)

    private fun readServersLocked(appCtx: Context): List<SshServerConfig> {
        val file = serversFile(appCtx)
        if (!file.exists()) return emptyList()
        return runCatching {
            val raw = file.readText(StandardCharsets.UTF_8)
            val root = JSONObject(raw)
            val arr = root.optJSONArray("servers") ?: JSONArray()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val host = obj.optString("host").trim()
                    if (id.isEmpty() || host.isEmpty()) continue
                    val authType = runCatching {
                        SshAuthType.valueOf(obj.optString("authType", SshAuthType.PASSWORD.name))
                    }.getOrDefault(SshAuthType.PASSWORD)
                    val secretsEnc = obj.optString("secrets_enc", "")
                    val (password, privateKey, passphrase) = decryptSecrets(appCtx, secretsEnc)
                    add(
                        SshServerConfig(
                            id = id,
                            name = obj.optString("name", host).ifBlank { host },
                            host = host,
                            port = obj.optInt("port", 22).takeIf { it in 1..65535 } ?: 22,
                            username = obj.optString("username", ""),
                            authType = authType,
                            password = password,
                            privateKey = privateKey,
                            passphrase = passphrase,
                            note = obj.optString("note", ""),
                            enabled = obj.optBoolean("enabled", true)
                        )
                    )
                }
            }
        }.onFailure { e ->
            safeLogW("Failed to load SSH server store: ${e.javaClass.simpleName}")
        }.getOrDefault(emptyList())
    }

    private fun writeServersLocked(appCtx: Context, servers: List<SshServerConfig>) {
        val arr = JSONArray()
        for (server in servers) {
            val obj = toSanitizedJson(server)
            val enc = encryptSecrets(appCtx, server.password, server.privateKey, server.passphrase)
            obj.put("secrets_enc", enc)
            arr.put(obj)
        }
        val root = JSONObject().apply {
            put("version", 1)
            put("servers", arr)
        }
        atomicWritePrivate(serversFile(appCtx), root.toString())
    }

    private fun readKnownHostsLocked(appCtx: Context): Map<String, String> {
        val file = knownHostsFile(appCtx)
        if (!file.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(file.readText(StandardCharsets.UTF_8))
            buildMap {
                root.keys().forEach { k ->
                    val v = root.optString(k, "").trim()
                    if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                }
            }
        }.onFailure { e ->
            safeLogW("Failed to load SSH known hosts: ${e.javaClass.simpleName}")
        }.getOrDefault(emptyMap())
    }

    private fun writeKnownHostsLocked(appCtx: Context, map: Map<String, String>) {
        val root = JSONObject()
        map.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                root.put(k, v)
            }
        }
        atomicWritePrivate(knownHostsFile(appCtx), root.toString())
    }

    private fun encryptSecrets(
        appCtx: Context,
        password: String,
        privateKey: String,
        passphrase: String
    ): String {
        if (password.isEmpty() && privateKey.isEmpty() && passphrase.isEmpty()) {
            return ""
        }
        val secretsJson = JSONObject().apply {
            put("password", password)
            put("privateKey", privateKey)
            put("passphrase", passphrase)
        }.toString()

        val ksKey = runCatching { getOrCreateKeystoreKey() }.getOrNull()
        if (ksKey != null) {
            val ksEnc = runCatching {
                SshSecretCipher.encrypt(secretsJson, ksKey, PREFIX_KEYSTORE)
            }.getOrNull()
            if (ksEnc != null) return ksEnc
        }

        val fbKey = getOrCreateFallbackKey(appCtx)
        return SshSecretCipher.encryptWithExplicitIv(secretsJson, fbKey, PREFIX_FALLBACK)
    }

    private fun decryptSecrets(appCtx: Context, encoded: String): Triple<String, String, String> {
        if (encoded.isBlank()) return Triple("", "", "")
        val decryptedJson = when {
            encoded.startsWith(PREFIX_KEYSTORE) -> {
                val payload = encoded.removePrefix(PREFIX_KEYSTORE)
                runCatching {
                    val key = getOrCreateKeystoreKey()
                    SshSecretCipher.decrypt(payload, key)
                }.onFailure { e ->
                    safeLogW("Keystore decrypt failed: ${e.javaClass.simpleName}")
                }.getOrNull()
            }
            encoded.startsWith(PREFIX_FALLBACK) -> {
                val payload = encoded.removePrefix(PREFIX_FALLBACK)
                runCatching {
                    val key = getOrCreateFallbackKey(appCtx)
                    SshSecretCipher.decrypt(payload, key)
                }.onFailure { e ->
                    safeLogW("Fallback decrypt failed: ${e.javaClass.simpleName}")
                }.getOrNull()
            }
            else -> null
        } ?: return Triple("", "", "")

        return runCatching {
            val obj = JSONObject(decryptedJson)
            Triple(
                obj.optString("password", ""),
                obj.optString("privateKey", ""),
                obj.optString("passphrase", "")
            )
        }.getOrDefault(Triple("", "", ""))
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
        ks.load(null)
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun getOrCreateFallbackKey(appCtx: Context): SecretKey {
        val file = fallbackKeyFile(appCtx)
        if (file.exists()) {
            val existingBytes = runCatching {
                Base64.getDecoder().decode(file.readText(StandardCharsets.UTF_8).trim())
            }.getOrNull()
            if (existingBytes != null && existingBytes.size == 32) {
                return SecretKeySpec(existingBytes, "AES")
            }
        }
        val keyBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val encoded = Base64.getEncoder().encodeToString(keyBytes)
        atomicWritePrivate(file, encoded)
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun atomicWritePrivate(target: File, content: String) {
        val parent = target.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmp = File(parent ?: target.absoluteFile.parentFile, "${target.name}.tmp.${UUID.randomUUID().toString().take(8)}")
        try {
            tmp.writeText(content, StandardCharsets.UTF_8)
            restrictOwnerOnly(tmp)
            if (!tmp.renameTo(target)) {
                // Fallback for filesystems where renameTo over existing file can fail
                target.writeText(content, StandardCharsets.UTF_8)
                restrictOwnerOnly(target)
                tmp.delete()
            } else {
                restrictOwnerOnly(target)
            }
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
    }

    private fun restrictOwnerOnly(file: File) {
        runCatching {
            file.setReadable(false, false)
            file.setWritable(false, false)
            file.setExecutable(false, false)
            file.setReadable(true, true)
            file.setWritable(true, true)
        }
    }

    private fun safeLogW(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }
}
