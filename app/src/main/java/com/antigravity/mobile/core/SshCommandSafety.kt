package com.antigravity.mobile.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

data class SshDangerAssessment(
    val reason: String,
    val matchedRule: String
)

data class SshConfirmRequest(
    val id: String,
    val serverName: String,
    val host: String,
    val username: String,
    val command: String,
    val reason: String
)

/**
 * Serialized UI confirmation bridge for high-risk SSH operations.
 * Concurrent confirmation requests queue strictly behind a Mutex so
 * simultaneous dangerous commands never overwrite each other's dialog.
 */
object SshConfirmBridge {
    private val queueMutex = Mutex()
    private val stateLock = Any()

    private val _pendingRequest = MutableStateFlow<SshConfirmRequest?>(null)
    val pendingRequest: StateFlow<SshConfirmRequest?> = _pendingRequest.asStateFlow()

    @Volatile
    private var activeRequestId: String? = null

    @Volatile
    private var activeDeferred: CompletableDeferred<Boolean>? = null

    suspend fun requestConfirmation(req: SshConfirmRequest, timeoutMs: Long = 90_000L): Boolean {
        if (timeoutMs <= 0L) return false
        return queueMutex.withLock {
            val deferred = CompletableDeferred<Boolean>()
            synchronized(stateLock) {
                activeRequestId = req.id
                activeDeferred = deferred
                _pendingRequest.value = req
            }
            try {
                withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
            } finally {
                synchronized(stateLock) {
                    if (activeRequestId == req.id) {
                        activeRequestId = null
                        activeDeferred = null
                        _pendingRequest.value = null
                    }
                }
            }
        }
    }

    fun resolve(requestId: String, approved: Boolean) {
        val deferredToComplete: CompletableDeferred<Boolean>? = synchronized(stateLock) {
            if (activeRequestId == requestId) {
                val d = activeDeferred
                activeRequestId = null
                activeDeferred = null
                _pendingRequest.value = null
                d
            } else {
                null
            }
        }
        deferredToComplete?.complete(approved)
    }
}

private val FORK_BOMB_REGEX = Regex(
    """([A-Za-z0-9_:]+)\s*\(\s*\)\s*\{\s*[^}]*\1\s*\|[^}]*\1[^}]*&"""
)

private val CLASSIC_FORK_BOMB_REGEX = Regex(
    """:\s*\(\s*\)\s*\{\s*:\s*\|\s*:\s*&\s*\}\s*;?\s*:"""
)

private val SQL_DESTRUCTIVE_REGEX = Regex(
    """(?i)\b(DROP\s+(?:DATABASE|SCHEMA|TABLE)(?:\s+IF\s+EXISTS)?\s+\S+|TRUNCATE\s+(?:TABLE\s+)?[A-Za-z_"`\[][A-Za-z0-9_."`\[\]]*)"""
)

private val PIPE_TO_SHELL_REGEX = Regex(
    """(?i)\b(curl|wget)\b[^|;\n]*\|\s*(?:sudo\s+(?:-[A-Za-z]+\s+)*)?(?:/(?:usr/)?bin/)?(sh|bash|zsh|dash|ash)\b"""
)

private val DEV_BLOCK_REGEX = Regex(
    """^/dev/(?:sd[a-z]\d*|hd[a-z]\d*|vd[a-z]\d*|xvd[a-z]\d*|nvme\d+n\d+(?:p\d+)?|mmcblk\d+(?:p\d+)?|md\d+(?:p\d+)?|dm-\d+|loop\d+(?:p\d+)?|disk\d+(?:s\d+)?|rbd\d+|mapper/.+)$"""
)

private val CRITICAL_EXACT_PATHS = setOf(
    "/etc/passwd",
    "/etc/shadow",
    "/etc/gshadow",
    "/etc/group",
    "/etc/sudoers",
    "/etc/ssh/sshd_config",
    "/etc/fstab",
    "/etc/crypttab",
    "/etc/crontab",
    "/root/.ssh/authorized_keys"
)

private val CRITICAL_PREFIX_PATHS = listOf(
    "/etc/sudoers.d/",
    "/etc/ssh/",
    "/etc/pam.d/",
    "/etc/cron.d/",
    "/boot/"
)

private val CRITICAL_RECURSIVE_DIRS = setOf(
    "/", "/*", "/**", "~", "~/*", "*", ".", "./*",
    "/etc", "/boot", "/usr", "/var", "/bin", "/sbin", "/lib", "/lib64",
    "/opt", "/root", "/home", "/sys", "/proc", "/dev", "/srv"
)

private val SAFE_INSPECT_COMMANDS = setOf(
    "grep", "egrep", "fgrep", "rg", "ag", "ack",
    "cat", "head", "tail", "less", "more", "wc", "ls", "stat", "file"
)

private val WRAPPER_COMMANDS = setOf(
    "sudo", "doas", "nohup", "nice", "ionice", "time", "command", "builtin", "exec", "env", "timeout", "xargs"
)

private val SHELL_COMMANDS = setOf("sh", "bash", "zsh", "dash", "ash", "ksh")

internal fun normalizeUnixPath(rawPath: String): String {
    val trimmed = rawPath.trim().trim('"', '\'')
    if (trimmed.isEmpty()) return ""
    val isAbs = trimmed.startsWith("/")
    val parts = ArrayDeque<String>()
    for (seg in trimmed.split('/')) {
        when (seg) {
            "", "." -> Unit
            ".." -> {
                if (parts.isNotEmpty() && parts.last() != "..") {
                    parts.removeLast()
                } else if (!isAbs) {
                    parts.addLast("..")
                }
            }
            else -> parts.addLast(seg)
        }
    }
    return if (isAbs) {
        if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
    } else {
        parts.joinToString("/")
    }
}

private val PROTECTED_LOCAL_SEGMENTS = listOf("/.gemini/", "/.ssh/", "/shared_prefs/", "/databases/", "/no_backup/")

private fun isUnderRoot(path: String, root: String): Boolean {
    val r = normalizeUnixPath(root).trimEnd('/')
    if (r.isEmpty()) return false
    return path == r || path.startsWith("$r/")
}

/**
 * Guards local phone paths used by ssh_upload / ssh_download so the AI cannot exfiltrate
 * (or overwrite) app-private secrets such as OAuth tokens, SharedPreferences (API keys),
 * the encrypted SSH store, its fallback key, or the TOFU known-hosts file.
 * Paths under [allowedRoots] (e.g. agent workspace home, cache) stay usable unless they
 * touch a sensitive segment like `.gemini/` or `.ssh/`.
 */
internal fun isProtectedLocalTransferPath(
    path: String,
    protectedRoots: List<String>,
    allowedRoots: List<String>
): Boolean {
    val norm = normalizeUnixPath(path)
    if (norm.isEmpty()) return true
    val probe = "$norm/"
    if (PROTECTED_LOCAL_SEGMENTS.any { probe.contains(it) }) return true
    if (isUnderRoot(norm, "/data/adb/agy-root")) return true
    if (allowedRoots.any { isUnderRoot(norm, it) }) return false
    return protectedRoots.any { isUnderRoot(norm, it) }
}

fun assessSensitiveRemotePath(remotePath: String): SshDangerAssessment? {
    val norm = normalizeUnixPath(remotePath)
    if (norm.isEmpty()) return null
    if (norm in CRITICAL_EXACT_PATHS || CRITICAL_PREFIX_PATHS.any { norm.startsWith(it) }) {
        return SshDangerAssessment(
            reason = "写入关键系统配置文件 ($norm)",
            matchedRule = "critical_system_path"
        )
    }
    if (DEV_BLOCK_REGEX.matches(norm)) {
        return SshDangerAssessment(
            reason = "写入底层块设备 ($norm)",
            matchedRule = "raw_block_device"
        )
    }
    return null
}

/**
 * Pure Kotlin analyzer detecting high-risk/destructive SSH commands while avoiding
 * false positives on safe inspection/read commands.
 */
fun assessDangerousSshCommand(command: String): SshDangerAssessment? {
    val trimmed = command.trim()
    if (trimmed.isEmpty()) return null
    return assessRecursive(trimmed, depth = 0)
}

private fun assessRecursive(command: String, depth: Int): SshDangerAssessment? {
    if (depth > 4) return null

    // 1. Fork bombs (raw pattern before shell splitting destroys syntax)
    if (CLASSIC_FORK_BOMB_REGEX.containsMatchIn(command) || FORK_BOMB_REGEX.containsMatchIn(command)) {
        return SshDangerAssessment(
            reason = "检测到 Fork 炸弹，会耗尽服务器进程资源",
            matchedRule = "fork_bomb"
        )
    }

    // 2. Pipe remote script directly to shell
    if (PIPE_TO_SHELL_REGEX.containsMatchIn(command)) {
        return SshDangerAssessment(
            reason = "通过管道直接执行远程下载脚本",
            matchedRule = "pipe_to_shell"
        )
    }

    // 3. Extract and inspect embedded subshells $(...) and `...`
    for (sub in extractSubshells(command)) {
        assessRecursive(sub, depth + 1)?.let { return it }
    }

    // 4. Split top-level command segments on ; && || | & newline (respecting quotes)
    val segments = splitShellSegments(command)
    for (seg in segments) {
        assessSegment(seg, depth)?.let { return it }
    }

    return null
}

private fun assessSegment(segment: String, depth: Int): SshDangerAssessment? {
    val trimmed = segment.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("#")) return null

    // Check shell redirections (> / >>) to critical files or block devices
    checkRedirections(trimmed)?.let { return it }

    val tokens = tokenizeShell(trimmed)
    if (tokens.isEmpty()) return null

    // Strip leading VAR=val assignments and command wrappers (sudo, env, timeout, xargs, etc.)
    val effective = unwrapCommandTokens(tokens)
    if (effective.isEmpty()) return null

    val cmdRaw = effective[0]
    val cmd = basename(cmdRaw).lowercase()
    val args = effective.drop(1)

    // Unwrap shell -c / -lc / eval / su -c
    if (cmd in SHELL_COMMANDS || cmd == "su") {
        val inner = extractShellCArg(args)
        if (inner != null) {
            assessRecursive(inner, depth + 1)?.let { return it }
        }
    } else if (cmd == "eval") {
        val inner = args.joinToString(" ")
        if (inner.isNotBlank()) {
            assessRecursive(inner, depth + 1)?.let { return it }
        }
    }

    // Destructive SQL check (allow pure read-only log search like `grep "DROP TABLE" db.log`
    // and Linux `truncate -s ...` CLI which is checked separately for critical system paths)
    val isLinuxTruncateCli = cmd == "truncate" && args.any { it.startsWith("-") }
    if (cmd !in SAFE_INSPECT_COMMANDS && !isLinuxTruncateCli && SQL_DESTRUCTIVE_REGEX.containsMatchIn(trimmed)) {
        return SshDangerAssessment(
            reason = "执行破坏性数据库语句（DROP / TRUNCATE）",
            matchedRule = "sql_destructive"
        )
    }

    return when (cmd) {
        "rm" -> assessRm(args)
        "shred", "srm" -> assessShred(args)
        "find" -> assessFind(args, depth)
        "shutdown", "reboot", "poweroff", "halt" -> SshDangerAssessment(
            reason = "执行关机或重启操作 ($cmd)",
            matchedRule = "system_power"
        )
        "init", "telinit" -> {
            val runlevel = args.firstOrNull { !it.startsWith("-") }
            if (runlevel == "0" || runlevel == "6") {
                SshDangerAssessment(
                    reason = "切换运行级别导致关机或重启 ($cmd $runlevel)",
                    matchedRule = "system_power"
                )
            } else null
        }
        "mkfs" -> SshDangerAssessment(
            reason = "格式化磁盘或文件系统 ($cmd)",
            matchedRule = "disk_format"
        )
        "wipefs" -> {
            val isDryRun = args.any { it == "-n" || it == "--no-act" }
            val hasModifyFlag = args.any { it == "-a" || it == "--all" || it == "-o" || it == "--offset" || it == "-f" || it == "--force" }
            if (!isDryRun && (hasModifyFlag || args.any { it.startsWith("/dev/") })) {
                SshDangerAssessment(
                    reason = "擦除磁盘文件系统签名 ($cmd)",
                    matchedRule = "disk_format"
                )
            } else null
        }
        "fdisk", "sfdisk", "cfdisk", "gdisk", "sgdisk", "parted", "mkswap", "blkdiscard" -> {
            val isListOnly = (cmd == "fdisk" || cmd == "parted") &&
                args.any { it == "-l" || it == "--list" } &&
                args.none { it.equals("mklabel", true) || it.equals("rm", true) || it.equals("mkpart", true) }
            if (!isListOnly) {
                SshDangerAssessment(
                    reason = "修改磁盘分区或底层存储 ($cmd)",
                    matchedRule = "disk_format"
                )
            } else null
        }
        "lvremove", "vgremove", "pvremove" -> SshDangerAssessment(
            reason = "删除 LVM 逻辑卷或卷组 ($cmd)",
            matchedRule = "disk_format"
        )
        "zpool", "zfs" -> {
            if (args.any { it.equals("destroy", ignoreCase = true) }) {
                SshDangerAssessment(
                    reason = "销毁 ZFS 存储池或数据集 ($cmd destroy)",
                    matchedRule = "disk_format"
                )
            } else null
        }
        "dd" -> assessDd(args)
        "chmod" -> assessChmod(args)
        "chown" -> assessChown(args)
        "iptables", "ip6tables", "ebtables" -> assessIptables(cmd, args)
        "nft" -> {
            val joined = args.joinToString(" ").lowercase()
            if (joined.contains("flush") && joined.contains("ruleset")) {
                SshDangerAssessment(
                    reason = "清空 nftables 防火墙规则集",
                    matchedRule = "firewall_flush"
                )
            } else null
        }
        "ufw" -> {
            val joined = args.joinToString(" ").lowercase()
            if (joined.startsWith("disable") || joined.startsWith("reset") ||
                (joined.contains("deny") && (joined.contains("22") || joined.contains("ssh")))
            ) {
                SshDangerAssessment(
                    reason = "修改 UFW 防火墙可能导致网络失联或规则清空",
                    matchedRule = "firewall_flush"
                )
            } else null
        }
        "systemctl" -> assessSystemctl(args)
        "service" -> assessService(args)
        "kill" -> assessKill(args)
        "killall", "pkill" -> assessKillNamed(cmd, args)
        "tee" -> assessCriticalWriteTargets(args.filter { !it.startsWith("-") }, "tee")
        "cp", "mv", "install" -> {
            val positional = args.filter { !it.startsWith("-") }
            val dest = positional.lastOrNull()
            if (dest != null) assessCriticalWriteTargets(listOf(dest), cmd) else null
        }
        "sed" -> {
            val inPlace = args.any { it == "-i" || it.startsWith("-i") || it == "--in-place" }
            if (inPlace) assessCriticalWriteTargets(args.filter { !it.startsWith("-") }, "sed -i") else null
        }
        "truncate" -> assessCriticalWriteTargets(args.filter { !it.startsWith("-") }, "truncate")
        "docker" -> assessDocker(args)
        else -> {
            if (cmd.startsWith("mkfs.")) {
                SshDangerAssessment(
                    reason = "格式化磁盘或文件系统 ($cmd)",
                    matchedRule = "disk_format"
                )
            } else {
                null
            }
        }
    }
}

private fun assessRm(args: List<String>): SshDangerAssessment? {
    var recursive = false
    var force = false
    val targets = mutableListOf<String>()
    var afterDoubleDash = false

    for (arg in args) {
        if (!afterDoubleDash && arg == "--") {
            afterDoubleDash = true
            continue
        }
        if (!afterDoubleDash && arg.startsWith("--")) {
            when (arg) {
                "--recursive" -> recursive = true
                "--force" -> force = true
            }
            continue
        }
        if (!afterDoubleDash && arg.startsWith("-") && arg.length > 1) {
            for (ch in arg.substring(1)) {
                if (ch == 'r' || ch == 'R') recursive = true
                if (ch == 'f') force = true
            }
            continue
        }
        targets.add(arg)
    }

    if (recursive && force) {
        return SshDangerAssessment(
            reason = "递归强制删除文件/目录 (rm -rf)",
            matchedRule = "rm_rf"
        )
    }
    if (recursive) {
        for (target in targets) {
            val norm = normalizeUnixPath(target)
            if (target.trim() in CRITICAL_RECURSIVE_DIRS || norm in CRITICAL_RECURSIVE_DIRS) {
                return SshDangerAssessment(
                    reason = "递归删除关键系统目录 ($target)",
                    matchedRule = "rm_recursive_critical"
                )
            }
        }
    }
    for (target in targets) {
        val sensitive = assessSensitiveRemotePath(target)
        if (sensitive != null) {
            return SshDangerAssessment(
                reason = "删除关键系统文件 ($target)",
                matchedRule = "rm_critical_path"
            )
        }
    }
    return null
}

private fun assessShred(args: List<String>): SshDangerAssessment? {
    for (arg in args) {
        if (arg.startsWith("-")) continue
        val norm = normalizeUnixPath(arg)
        if (DEV_BLOCK_REGEX.matches(norm) || assessSensitiveRemotePath(arg) != null || norm in CRITICAL_RECURSIVE_DIRS) {
            return SshDangerAssessment(
                reason = "不可逆覆写关键文件或设备 ($arg)",
                matchedRule = "shred_critical"
            )
        }
    }
    return null
}

private fun assessFind(args: List<String>, depth: Int): SshDangerAssessment? {
    if (args.any { it == "-delete" }) {
        return SshDangerAssessment(
            reason = "使用 find -delete 批量删除文件",
            matchedRule = "find_delete"
        )
    }
    val execIdx = args.indexOfFirst { it == "-exec" || it == "-execdir" }
    if (execIdx >= 0 && execIdx + 1 < args.size) {
        val execTokens = args.subList(execIdx + 1, args.size)
            .takeWhile { it != ";" && it != "+" && it != "\\;" }
        if (execTokens.isNotEmpty()) {
            assessSegment(execTokens.joinToString(" "), depth + 1)?.let { return it }
        }
    }
    return null
}

private fun assessDd(args: List<String>): SshDangerAssessment? {
    for (arg in args) {
        if (arg.startsWith("of=")) {
            val dest = arg.removePrefix("of=").trim().trim('"', '\'')
            val norm = normalizeUnixPath(dest)
            val safeDev = norm == "/dev/null" || norm == "/dev/stdout" || norm == "/dev/stderr"
            if (!safeDev && (norm.startsWith("/dev/") || assessSensitiveRemotePath(norm) != null)) {
                return SshDangerAssessment(
                    reason = "使用 dd 直接写入设备或关键系统文件 (of=$dest)",
                    matchedRule = "dd_device_write"
                )
            }
        }
    }
    return null
}

private fun assessChmod(args: List<String>): SshDangerAssessment? {
    val recursive = args.any { arg ->
        arg == "--recursive" || (arg.startsWith("-") && !arg.startsWith("--") && arg.contains('R'))
    }
    if (!recursive) return null
    val positional = args.filter { !it.startsWith("-") }
    val mode = positional.firstOrNull().orEmpty()
    val paths = positional.drop(1)
    val wideOpen = mode == "777" || mode == "0777" || mode == "a+rwx" || mode == "ugo+rwx" || mode == "000" || mode == "0000"
    val hitsCritical = paths.any { p ->
        val norm = normalizeUnixPath(p)
        p.trim() in CRITICAL_RECURSIVE_DIRS || norm in CRITICAL_RECURSIVE_DIRS
    }
    if (wideOpen || hitsCritical) {
        return SshDangerAssessment(
            reason = "递归修改敏感权限或系统根目录权限 (chmod -R $mode)",
            matchedRule = "chmod_chown_root"
        )
    }
    return null
}

private fun assessChown(args: List<String>): SshDangerAssessment? {
    val recursive = args.any { arg ->
        arg == "--recursive" || (arg.startsWith("-") && !arg.startsWith("--") && arg.contains('R'))
    }
    if (!recursive) return null
    val positional = args.filter { !it.startsWith("-") }
    val paths = positional.drop(1)
    if (paths.any { p ->
        val norm = normalizeUnixPath(p)
        p.trim() in CRITICAL_RECURSIVE_DIRS || norm in CRITICAL_RECURSIVE_DIRS
    }) {
        return SshDangerAssessment(
            reason = "递归修改关键系统目录所有者 (chown -R)",
            matchedRule = "chmod_chown_root"
        )
    }
    return null
}

private fun assessIptables(cmd: String, args: List<String>): SshDangerAssessment? {
    val hasFlush = args.any { it == "-F" || it == "--flush" || it == "-X" || it == "--delete-chain" }
    if (hasFlush) {
        return SshDangerAssessment(
            reason = "清空防火墙规则 ($cmd -F)",
            matchedRule = "firewall_flush"
        )
    }
    val policyIdx = args.indexOfFirst { it == "-P" || it == "--policy" }
    if (policyIdx >= 0 && policyIdx + 2 < args.size) {
        val chain = args[policyIdx + 1].uppercase()
        val target = args[policyIdx + 2].uppercase()
        if ((chain == "INPUT" || chain == "OUTPUT") && (target == "DROP" || target == "REJECT")) {
            return SshDangerAssessment(
                reason = "将防火墙默认策略设为 $target 可能导致 SSH 失联",
                matchedRule = "firewall_flush"
            )
        }
    }
    return null
}

private fun assessSystemctl(args: List<String>): SshDangerAssessment? {
    val positional = args.filter { !it.startsWith("-") }
    val action = positional.firstOrNull()?.lowercase() ?: return null
    if (action in setOf("reboot", "poweroff", "halt", "kexec", "rescue", "emergency")) {
        return SshDangerAssessment(
            reason = "通过 systemctl 执行关机或重启 ($action)",
            matchedRule = "system_power"
        )
    }
    if (action in setOf("stop", "disable", "mask")) {
        val targets = positional.drop(1).map { it.lowercase() }
        val criticalServices = setOf(
            "ssh", "sshd", "ssh.service", "sshd.service", "openssh-server",
            "networking", "networking.service", "networkmanager", "networkmanager.service", "systemd-networkd"
        )
        val matched = targets.firstOrNull { it in criticalServices }
        if (matched != null) {
            return SshDangerAssessment(
                reason = "停止或禁用关键远程连接服务 (systemctl $action $matched)",
                matchedRule = "ssh_service_stop"
            )
        }
    }
    return null
}

private fun assessService(args: List<String>): SshDangerAssessment? {
    val positional = args.filter { !it.startsWith("-") }
    if (positional.size < 2) return null
    val svc = positional[0].lowercase()
    val action = positional[1].lowercase()
    if (action == "stop" && svc in setOf("ssh", "sshd", "networking", "network-manager")) {
        return SshDangerAssessment(
            reason = "停止关键远程连接服务 (service $svc $action)",
            matchedRule = "ssh_service_stop"
        )
    }
    return null
}

private fun assessKill(args: List<String>): SshDangerAssessment? {
    val targets = mutableListOf<String>()
    var i = 0
    while (i < args.size) {
        val a = args[i]
        if (a == "-s" || a == "--signal") {
            i += 2
            continue
        }
        if (a == "-1") {
            // PID -1 kills all processes (after signal or standalone)
            if (i > 0 || args.size == 1) {
                targets.add(a)
            }
            i++
            continue
        }
        if (a.startsWith("-")) {
            i++
            continue
        }
        targets.add(a)
        i++
    }
    if (targets.any { it == "1" || it == "-1" }) {
        return SshDangerAssessment(
            reason = "终止 1 号系统进程或所有进程 (kill ${targets.joinToString(" ")})",
            matchedRule = "kill_critical"
        )
    }
    return null
}

private fun assessKillNamed(cmd: String, args: List<String>): SshDangerAssessment? {
    val targets = args.filter { !it.startsWith("-") }.map { it.lowercase() }
    if (targets.any { it == "sshd" || it == "systemd" || it == "init" }) {
        return SshDangerAssessment(
            reason = "强制终止关键守护进程 ($cmd ${targets.joinToString(" ")})",
            matchedRule = "kill_critical"
        )
    }
    return null
}

private fun assessDocker(args: List<String>): SshDangerAssessment? {
    val positional = args.filter { !it.startsWith("-") }.map { it.lowercase() }
    if (positional.size >= 2 && positional[0] in setOf("system", "volume") && positional[1] == "prune") {
        return SshDangerAssessment(
            reason = "批量清理 Docker 镜像/卷数据 (docker ${positional[0]} prune)",
            matchedRule = "docker_prune"
        )
    }
    return null
}

private fun assessCriticalWriteTargets(paths: List<String>, verb: String): SshDangerAssessment? {
    for (p in paths) {
        assessSensitiveRemotePath(p)?.let {
            return SshDangerAssessment(
                reason = "使用 $verb 修改关键系统文件 ($p)",
                matchedRule = "critical_path_write"
            )
        }
    }
    return null
}

private fun checkRedirections(segment: String): SshDangerAssessment? {
    var i = 0
    var inSingle = false
    var inDouble = false
    var escaped = false
    while (i < segment.length) {
        val c = segment[i]
        if (escaped) {
            escaped = false
            i++
            continue
        }
        if (c == '\\' && !inSingle) {
            escaped = true
            i++
            continue
        }
        if (c == '\'' && !inDouble) {
            inSingle = !inSingle
            i++
            continue
        }
        if (c == '"' && !inSingle) {
            inDouble = !inDouble
            i++
            continue
        }
        if (!inSingle && !inDouble && c == '>') {
            // Skip >> or >&
            var j = i + 1
            if (j < segment.length && segment[j] == '>') j++
            if (j < segment.length && segment[j] == '&') {
                i = j + 1
                continue
            }
            while (j < segment.length && segment[j].isWhitespace()) j++
            val start = j
            while (j < segment.length && !segment[j].isWhitespace() && segment[j] !in charArrayOf(';', '&', '|', '<', '>')) {
                j++
            }
            if (j > start) {
                val target = segment.substring(start, j).trim('"', '\'')
                assessSensitiveRemotePath(target)?.let {
                    return SshDangerAssessment(
                        reason = "重定向覆盖关键系统路径或设备 ($target)",
                        matchedRule = "critical_path_write"
                    )
                }
            }
            i = j
            continue
        }
        i++
    }
    return null
}

private fun unwrapCommandTokens(tokens: List<String>): List<String> {
    var idx = 0
    while (idx < tokens.size) {
        val t = tokens[idx]
        // Leading KEY=VALUE env assignment
        if (t.contains('=') && !t.startsWith("=") && !t.startsWith("-") && t.substringBefore('=').all { it.isLetterOrDigit() || it == '_' }) {
            idx++
            continue
        }
        val base = basename(t).lowercase()
        if (base !in WRAPPER_COMMANDS) break
        idx++
        when (base) {
            "sudo", "doas" -> {
                while (idx < tokens.size && tokens[idx].startsWith("-")) {
                    val flag = tokens[idx]
                    idx++
                    if (flag in setOf("-u", "-g", "-C", "-h", "-p", "-r", "-t", "-T", "-U") && idx < tokens.size) {
                        idx++
                    }
                }
            }
            "timeout" -> {
                while (idx < tokens.size && tokens[idx].startsWith("-")) {
                    val flag = tokens[idx]
                    idx++
                    if (flag in setOf("-k", "-s", "--kill-after", "--signal") && idx < tokens.size) {
                        idx++
                    }
                }
                if (idx < tokens.size) idx++ // duration argument
            }
            "nice" -> {
                while (idx < tokens.size && tokens[idx].startsWith("-")) {
                    val flag = tokens[idx]
                    idx++
                    if (flag == "-n" && idx < tokens.size) idx++
                }
            }
            "ionice" -> {
                while (idx < tokens.size && tokens[idx].startsWith("-")) {
                    val flag = tokens[idx]
                    idx++
                    if (flag in setOf("-c", "-n", "-p") && idx < tokens.size) idx++
                }
            }
            "xargs" -> {
                while (idx < tokens.size && tokens[idx].startsWith("-")) {
                    val flag = tokens[idx]
                    idx++
                    if (flag in setOf("-I", "-L", "-n", "-P", "-d", "-E", "-s") && idx < tokens.size) idx++
                }
            }
            "env" -> {
                while (idx < tokens.size && (tokens[idx].startsWith("-") || tokens[idx].contains('='))) {
                    val flag = tokens[idx]
                    idx++
                    if (flag in setOf("-u", "-C", "-S") && idx < tokens.size) idx++
                }
            }
            else -> {
                while (idx < tokens.size && tokens[idx].startsWith("-")) idx++
            }
        }
    }
    return if (idx < tokens.size) tokens.subList(idx, tokens.size) else emptyList()
}

private fun extractShellCArg(args: List<String>): String? {
    var i = 0
    while (i < args.size) {
        val a = args[i]
        if (a == "-c" || (a.startsWith("-") && !a.startsWith("--") && a.contains('c'))) {
            return args.getOrNull(i + 1)
        }
        i++
    }
    return null
}

private fun basename(token: String): String {
    val clean = token.trim().trim('"', '\'')
    val slash = clean.lastIndexOf('/')
    return if (slash >= 0) clean.substring(slash + 1) else clean
}

private fun splitShellSegments(command: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var inSingle = false
    var inDouble = false
    var escaped = false
    var i = 0
    while (i < command.length) {
        val c = command[i]
        if (escaped) {
            cur.append(c)
            escaped = false
            i++
            continue
        }
        if (c == '\\' && !inSingle) {
            cur.append(c)
            escaped = true
            i++
            continue
        }
        if (c == '\'' && !inDouble) {
            inSingle = !inSingle
            cur.append(c)
            i++
            continue
        }
        if (c == '"' && !inSingle) {
            inDouble = !inDouble
            cur.append(c)
            i++
            continue
        }
        if (!inSingle && !inDouble) {
            val next = command.getOrNull(i + 1)
            if (c == ';' || c == '\n') {
                if (cur.isNotBlank()) out.add(cur.toString())
                cur.clear()
                i++
                continue
            }
            if ((c == '&' && next == '&') || (c == '|' && next == '|')) {
                if (cur.isNotBlank()) out.add(cur.toString())
                cur.clear()
                i += 2
                continue
            }
            if (c == '|') {
                if (cur.isNotBlank()) out.add(cur.toString())
                cur.clear()
                i++
                continue
            }
            if (c == '&') {
                // Keep 2>&1 / >&2 intact; split standalone background &
                val prev = command.getOrNull(i - 1)
                if (prev != '>' && prev != '<') {
                    if (cur.isNotBlank()) out.add(cur.toString())
                    cur.clear()
                    i++
                    continue
                }
            }
        }
        cur.append(c)
        i++
    }
    if (cur.isNotBlank()) out.add(cur.toString())
    return out
}

private fun extractSubshells(command: String): List<String> {
    val result = mutableListOf<String>()
    var i = 0
    var inSingle = false
    var escaped = false
    while (i < command.length) {
        val c = command[i]
        if (escaped) {
            escaped = false
            i++
            continue
        }
        if (c == '\\' && !inSingle) {
            escaped = true
            i++
            continue
        }
        if (c == '\'') {
            inSingle = !inSingle
            i++
            continue
        }
        if (!inSingle && c == '$' && command.getOrNull(i + 1) == '(') {
            var depth = 1
            var j = i + 2
            while (j < command.length && depth > 0) {
                val ch = command[j]
                if (ch == '(') depth++
                else if (ch == ')') depth--
                j++
            }
            if (depth == 0) {
                result.add(command.substring(i + 2, j - 1))
                i = j
                continue
            }
        }
        if (!inSingle && c == '`') {
            val end = command.indexOf('`', i + 1)
            if (end > i + 1) {
                result.add(command.substring(i + 1, end))
                i = end + 1
                continue
            }
        }
        i++
    }
    return result
}

private fun tokenizeShell(segment: String): List<String> {
    val tokens = mutableListOf<String>()
    val cur = StringBuilder()
    var inSingle = false
    var inDouble = false
    var escaped = false
    var hasContent = false

    fun flush() {
        if (hasContent || cur.isNotEmpty()) {
            tokens.add(cur.toString())
            cur.clear()
            hasContent = false
        }
    }

    var i = 0
    while (i < segment.length) {
        val c = segment[i]
        if (escaped) {
            cur.append(c)
            hasContent = true
            escaped = false
            i++
            continue
        }
        if (c == '\\' && !inSingle) {
            escaped = true
            i++
            continue
        }
        if (c == '\'' && !inDouble) {
            inSingle = !inSingle
            hasContent = true
            i++
            continue
        }
        if (c == '"' && !inSingle) {
            inDouble = !inDouble
            hasContent = true
            i++
            continue
        }
        if (!inSingle && !inDouble && c.isWhitespace()) {
            flush()
            i++
            continue
        }
        cur.append(c)
        hasContent = true
        i++
    }
    flush()
    return tokens
}
