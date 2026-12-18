package com.example.terminal

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.example.data.local.TerminalSettings
import com.example.data.repository.TermuxRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class ShellExecutionResult(
    val exitCode: Int,
    val newWorkingDir: String? = null,
    val newEnvVars: Map<String, String>? = null,
    val newAliases: Map<String, String>? = null,
    val clearRequested: Boolean = false,
    val exitSessionRequested: Boolean = false
)

class ShellEngine(
    private val context: Context,
    private val repository: TermuxRepository
) {
    val homeDir: File = File(context.filesDir, "home").apply { mkdirs() }
    val prefixDir: File = File(context.filesDir, "usr").apply { mkdirs() }

    private val activeProcesses = ConcurrentHashMap<String, Process>()
    private val prootRuntime = ProotRuntime(context)

    init {
        ensureWorkspaceBootstrapped()
    }

    private fun ensureWorkspaceBootstrapped() {
        File(homeDir, "projects").mkdirs()
        File(homeDir, "scripts").mkdirs()
        File(homeDir, ".ubuntu-mobile").mkdirs()
        File(prefixDir, "bin").mkdirs()
        File(prefixDir, "etc").mkdirs()
        val readme = File(homeDir, "README.md")
        if (!readme.exists()) {
            readme.writeText(
                """
                # Ubuntu CLI Workspace

                Selamat datang di terminal Ubuntu CLI.
                Perintah populer:
                  ubuntu-install      Pasang rootfs Ubuntu 24.04 ARM64
                  apt update          Perbarui indeks paket Ubuntu
                  apt install <nama>  Pasang paket di rootfs Ubuntu
                  help                Daftar lengkap perintah bawaan
                """.trimIndent() + "\n"
            )
        }
        val motdScript = File(homeDir, "scripts/cek-sistem.sh")
        if (!motdScript.exists()) {
            motdScript.writeText(
                """
                #!/system/bin/sh
                echo "Kernel : $(uname -sr)"
                echo "Arch   : $(uname -m)"
                echo "Tanggal: $(date)"
                echo "Folder : $(pwd)"
                """.trimIndent() + "\n"
            )
        }
    }

    fun defaultEnvVars(): Map<String, String> = mapOf(
        "HOME" to homeDir.absolutePath,
        "PREFIX" to prefixDir.absolutePath,
        "TERM" to "xterm-256color",
        "LANG" to "id_ID.UTF-8",
        "USER" to "ubuntu",
        "SHELL" to "/system/bin/sh",
        "PATH" to "${prefixDir.absolutePath}/bin:/system/bin:/system/xbin",
        "TMPDIR" to context.cacheDir.absolutePath
    )

    fun formatPromptPath(workingDir: String): String {
        val homePath = homeDir.absolutePath
        return when {
            workingDir == homePath -> "~"
            workingDir.startsWith("$homePath/") -> "~" + workingDir.removePrefix(homePath)
            else -> workingDir
        }
    }

    fun welcomeBanner(settings: TerminalSettings): List<Pair<String, TerminalLineKind>> = listOf(
        "\u001B[1;33mUbuntu CLI\u001B[0m \u001B[90m• proot rootless, kernel Android\u001B[0m" to TerminalLineKind.BANNER,
        "\u001B[90m──────────────────────────────────────────────\u001B[0m" to TerminalLineKind.BANNER,
        "Distro aktif : \u001B[36m${settings.activeDistro}\u001B[0m" to TerminalLineKind.BANNER,
        "Mode saat ini: \u001B[1;32m${if (settings.sendTerminalToUbuntu) "Ubuntu CLI (proot)" else "Shell Android lokal"}\u001B[0m" to TerminalLineKind.BANNER,
        "Ketik \u001B[1;33mubuntu-install\u001B[0m sekali, lalu gunakan perintah Linux biasa." to TerminalLineKind.BANNER
    )

    fun stopSession(sessionId: String) {
        activeProcesses.remove(sessionId)?.let { proc ->
            runCatching { proc.destroyForcibly() }
        }
        prootRuntime.stopSession(sessionId)
    }

    suspend fun execute(
        session: TerminalSession,
        rawInput: String,
        settings: TerminalSettings,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return@withContext ShellExecutionResult(exitCode = 0)

        val expanded = expandAlias(trimmed, session.aliases)
        val tokens = tokenize(expanded)
        val cmd = tokens.firstOrNull().orEmpty()
        val args = tokens.drop(1)

        if (settings.sendTerminalToUbuntu) {
            when (cmd) {
                "clear", "cls" -> return@withContext ShellExecutionResult(exitCode = 0, clearRequested = true)
                "exit" -> return@withContext ShellExecutionResult(exitCode = 0, exitSessionRequested = true)
                "help" -> {
                    emitHelp(emit)
                    return@withContext ShellExecutionResult(exitCode = 0)
                }
                "history" -> {
                    val list = repository.getRecentHistory().reversed()
                    if (list.isEmpty()) emit("Belum ada riwayat perintah.", TerminalLineKind.SYSTEM)
                    else list.forEachIndexed { idx, entry ->
                        val status = if (entry.exitCode == 0) "✓" else "✗"
                        emit("${(idx + 1).toString().padStart(3)}  $status ${entry.command}", TerminalLineKind.STDOUT)
                    }
                    return@withContext ShellExecutionResult(exitCode = 0)
                }
                "ubuntu-install" -> return@withContext installUbuntu(settings.activeDistro, emit)
                "ubuntu-status" -> {
                    emit("proot: ${if (prootRuntime.isProotAvailable()) "siap" else "tidak tersedia"}", TerminalLineKind.STDOUT)
                    emit("Ubuntu: ${if (prootRuntime.isDistroInstalled(settings.activeDistro)) "terpasang" else "belum terpasang"}", TerminalLineKind.STDOUT)
                    emit(
                        "Penyimpanan bersama: ${if (prootRuntime.hasSharedStorageAccess()) "diizinkan (/mnt/android-storage)" else "belum diizinkan — ketuk ikon folder"}",
                        TerminalLineKind.STDOUT
                    )
                    return@withContext ShellExecutionResult(exitCode = 0)
                }
                "export" -> return@withContext handleExport(session, args, emit)
                "unset" -> return@withContext handleUnset(session, args)
                "alias" -> return@withContext handleAlias(session, args, emit)
                "termux-info" -> {
                    emitTermuxInfo(settings, emit)
                    return@withContext ShellExecutionResult(exitCode = 0)
                }
            }
            return@withContext runProotCommand(session, settings, expanded, emit)
        }

        when (cmd) {
            "clear", "cls" -> ShellExecutionResult(exitCode = 0, clearRequested = true)
            "exit" -> ShellExecutionResult(exitCode = 0, exitSessionRequested = true)
            "help" -> {
                emitHelp(emit)
                ShellExecutionResult(exitCode = 0)
            }
            "pwd" -> {
                emit(session.workingDir, TerminalLineKind.STDOUT)
                ShellExecutionResult(exitCode = 0)
            }
            "cd" -> handleCd(session, args.firstOrNull(), emit)
            "export" -> handleExport(session, args, emit)
            "unset" -> handleUnset(session, args)
            "env", "printenv" -> {
                session.envVars.toSortedMap().forEach { (k, v) ->
                    emit("\u001B[36m$k\u001B[0m=$v", TerminalLineKind.STDOUT)
                }
                emit("\u001B[36mPWD\u001B[0m=${session.workingDir}", TerminalLineKind.STDOUT)
                ShellExecutionResult(exitCode = 0)
            }
            "alias" -> handleAlias(session, args, emit)
            "history" -> {
                val list = repository.getRecentHistory().reversed()
                if (list.isEmpty()) {
                    emit("Belum ada riwayat perintah.", TerminalLineKind.SYSTEM)
                } else {
                    list.forEachIndexed { idx, entry ->
                        val status = if (entry.exitCode == 0) "\u001B[32m✓\u001B[0m" else "\u001B[31m✗\u001B[0m"
                        emit("${(idx + 1).toString().padStart(3)}  $status ${entry.command}", TerminalLineKind.STDOUT)
                    }
                }
                ShellExecutionResult(exitCode = 0)
            }
            "whoami" -> {
                emit(session.envVars["USER"] ?: "ubuntu", TerminalLineKind.STDOUT)
                ShellExecutionResult(exitCode = 0)
            }
            "termux-info" -> {
                emitTermuxInfo(settings, emit)
                ShellExecutionResult(exitCode = 0)
            }
            "termux-update", "termux-check" -> handleTermuxUpdateCheck(emit)
            "termux-bridge" -> handleTermuxBridgeStatus(emit)
            "termux-run" -> handleTermuxRun(args, emit)
            "termux-upgrade" -> handleTermuxRun(listOf("pkg update && pkg upgrade -y"), emit)
            "ubuntu" -> handleTermuxRun(listOf("proot-distro login ubuntu"), emit)
            "ubuntu-install" -> handleTermuxRun(listOf("pkg update -y && pkg install -y proot-distro && proot-distro install ubuntu"), emit)
            "ubuntu-update" -> handleTermuxRun(listOf("proot-distro login ubuntu -- sh -c 'apt update && apt upgrade -y'"), emit)
            "distro" -> {
                val target = args.firstOrNull()?.takeIf { it.isNotBlank() } ?: "ubuntu"
                handleTermuxRun(listOf("proot-distro login $target"), emit)
            }
            "pkg", "apt", "apt-get" -> handlePkgCommand(args, settings, emit)
            "curl" -> handleCurlCommand(args, emit)
            else -> runSystemShell(session, expanded, emit)
        }
    }

    private suspend fun installUbuntu(
        distro: String,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        if (prootRuntime.isDistroInstalled(distro)) {
            emit("Ubuntu '$distro' sudah terpasang. Data rootfs tidak diubah.", TerminalLineKind.SYSTEM)
            return ShellExecutionResult(exitCode = 0)
        }
        if (!prootRuntime.isProotAvailable()) {
            emit("proot runtime tidak tersedia untuk ABI perangkat ini.", TerminalLineKind.STDERR)
            return ShellExecutionResult(exitCode = 127)
        }
        val rootfsUrl = runCatching { ubuntuRootfsUrl() }.getOrElse {
            emit(it.localizedMessage ?: "ABI perangkat tidak didukung.", TerminalLineKind.STDERR)
            return ShellExecutionResult(exitCode = 126)
        }
        var result = ShellExecutionResult(exitCode = 1)
        prootRuntime.installDistro(distro, rootfsUrl).collect { event ->
            when (event) {
                is ProotEvent.Progress -> emit(event.message, TerminalLineKind.SYSTEM)
                is ProotEvent.Stdout -> emit(event.line, TerminalLineKind.STDOUT)
                is ProotEvent.Stderr -> emit(event.line, TerminalLineKind.STDERR)
                is ProotEvent.Exit -> result = ShellExecutionResult(event.code)
                is ProotEvent.Failed -> {
                    emit("Gagal memasang Ubuntu: ${event.message}", TerminalLineKind.STDERR)
                    result = ShellExecutionResult(1)
                }
            }
        }
        if (result.exitCode == 0) emit("Ubuntu Base 24.04 siap. Jalankan: apt update", TerminalLineKind.SUCCESS)
        return result
    }

    private fun ubuntuRootfsUrl(): String {
        val arch = when {
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" } -> "arm64"
            Build.SUPPORTED_ABIS.any { it == "armeabi-v7a" } -> "armhf"
            else -> throw IllegalStateException(
                "ABI tidak didukung untuk Ubuntu Base: ${Build.SUPPORTED_ABIS.joinToString()}"
            )
        }
        return "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.4-base-$arch.tar.gz"
    }

    private suspend fun runProotCommand(
        session: TerminalSession,
        settings: TerminalSettings,
        command: String,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        val distro = settings.activeDistro.ifBlank { "ubuntu" }
        if (!prootRuntime.isDistroInstalled(distro)) {
            emit("Ubuntu belum terpasang. Jalankan 'ubuntu-install' terlebih dahulu.", TerminalLineKind.WARNING)
            return ShellExecutionResult(exitCode = 127)
        }
        if (!prootRuntime.isProotAvailable()) {
            emit("Biner proot tidak tersedia untuk ABI ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}.", TerminalLineKind.STDERR)
            return ShellExecutionResult(exitCode = 127)
        }

        val marker = "__UBUNTU_MOBILE_RESULT__"
        val safeCommand = command.replace("'", "'\"'\"'")
        val shellCommand = "eval '$safeCommand'; __um_rc=\$?; printf '\\n$marker:%s:%s\\n' \"\$__um_rc\" \"\$PWD\"; exit \$__um_rc"
        val requestedWorkDir = session.workingDir.takeIf {
            it.startsWith("/") && !it.startsWith(context.filesDir.absolutePath)
        } ?: "/root"
        val env = session.envVars
            .filterKeys { it !in setOf("HOME", "PREFIX", "SHELL", "PATH", "TMPDIR", "USER") }
            .toMutableMap()
        env["USER"] = "root"
        env.putIfAbsent("LANG", "C.UTF-8")

        var exitCode = 1
        var newWorkingDir: String? = null
        prootRuntime.exec(distro, shellCommand, requestedWorkDir, env, session.id).collect { event ->
            when (event) {
                is ProotEvent.Stdout -> {
                    if (event.line.startsWith("$marker:")) {
                        val parts = event.line.removePrefix("$marker:").split(":", limit = 2)
                        exitCode = parts.firstOrNull()?.toIntOrNull() ?: exitCode
                        newWorkingDir = parts.getOrNull(1)?.takeIf { it.startsWith("/") }
                    } else emit(event.line, TerminalLineKind.STDOUT)
                }
                is ProotEvent.Stderr -> emit(event.line, TerminalLineKind.STDERR)
                is ProotEvent.Progress -> emit(event.message, TerminalLineKind.SYSTEM)
                is ProotEvent.Exit -> if (newWorkingDir == null) exitCode = event.code
                is ProotEvent.Failed -> {
                    emit(event.message, TerminalLineKind.STDERR)
                    exitCode = 127
                }
            }
        }
        return ShellExecutionResult(exitCode = exitCode, newWorkingDir = newWorkingDir)
    }

    private fun expandAlias(input: String, aliases: Map<String, String>): String {
        val parts = input.split(" ", limit = 2)
        val first = parts[0]
        val mapped = aliases[first] ?: return input
        return if (parts.size > 1) "$mapped ${parts[1]}" else mapped
    }

    private fun handleCd(
        session: TerminalSession,
        targetArg: String?,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        val targetPath = when {
            targetArg.isNullOrBlank() || targetArg == "~" -> homeDir.absolutePath
            targetArg.startsWith("~/") -> File(homeDir, targetArg.removePrefix("~/")).absolutePath
            targetArg.startsWith("/") -> targetArg
            else -> File(session.workingDir, targetArg).canonicalPath
        }
        val dir = runCatching { File(targetPath).canonicalFile }.getOrNull()
        if (dir == null || !dir.exists() || !dir.isDirectory) {
            emit("cd: $targetPath: Direktori tidak ditemukan", TerminalLineKind.STDERR)
            return ShellExecutionResult(exitCode = 1)
        }
        if (!dir.canRead()) {
            emit("cd: $targetPath: Akses ditolak oleh sandbox Android", TerminalLineKind.STDERR)
            return ShellExecutionResult(exitCode = 1)
        }
        return ShellExecutionResult(exitCode = 0, newWorkingDir = dir.absolutePath)
    }

    private fun handleExport(
        session: TerminalSession,
        args: List<String>,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        if (args.isEmpty()) {
            session.envVars.toSortedMap().forEach { (k, v) ->
                emit("export $k=\"$v\"", TerminalLineKind.STDOUT)
            }
            return ShellExecutionResult(exitCode = 0)
        }
        val updated = session.envVars.toMutableMap()
        args.forEach { token ->
            val eq = token.indexOf('=')
            if (eq > 0) {
                val key = token.substring(0, eq).trim()
                val value = token.substring(eq + 1).trim().trim('"', '\'')
                updated[key] = value
            }
        }
        return ShellExecutionResult(exitCode = 0, newEnvVars = updated)
    }

    private fun handleUnset(
        session: TerminalSession,
        args: List<String>
    ): ShellExecutionResult {
        val updated = session.envVars.toMutableMap()
        args.forEach { updated.remove(it) }
        return ShellExecutionResult(exitCode = 0, newEnvVars = updated)
    }

    private fun handleAlias(
        session: TerminalSession,
        args: List<String>,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        if (args.isEmpty()) {
            if (session.aliases.isEmpty()) {
                emit("Belum ada alias aktif. Contoh: alias ll=\"ls -la\"", TerminalLineKind.SYSTEM)
            } else {
                session.aliases.forEach { (k, v) ->
                    emit("alias $k='$v'", TerminalLineKind.STDOUT)
                }
            }
            return ShellExecutionResult(exitCode = 0)
        }
        val combined = args.joinToString(" ")
        val eq = combined.indexOf('=')
        if (eq <= 0) {
            val found = session.aliases[combined]
            if (found != null) {
                emit("alias $combined='$found'", TerminalLineKind.STDOUT)
                return ShellExecutionResult(exitCode = 0)
            }
            emit("alias: $combined: tidak ditemukan", TerminalLineKind.STDERR)
            return ShellExecutionResult(exitCode = 1)
        }
        val key = combined.substring(0, eq).trim()
        val value = combined.substring(eq + 1).trim().trim('"', '\'')
        val updated = session.aliases.toMutableMap().apply { put(key, value) }
        emit("Alias tersimpan: $key → $value", TerminalLineKind.SUCCESS)
        return ShellExecutionResult(exitCode = 0, newAliases = updated)
    }

    private suspend fun handlePkgCommand(
        args: List<String>,
        settings: TerminalSettings,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        val sub = args.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
        val rest = args.drop(1)
        return when (sub) {
            "update" -> {
                emit("\u001B[1;36m[*] Memulai sinkronisasi repositori resmi Termux...\u001B[0m", TerminalLineKind.SYSTEM)
                val result = repository.syncTermuxPackageIndex(
                    preferredMirror = settings.mirrorUrl,
                    architecture = settings.architecture,
                    onProgress = { msg -> emit("  $msg", TerminalLineKind.STDOUT) }
                )
                result.fold(
                    onSuccess = { info ->
                        emit(
                            "\u001B[1;32m[✓] Selesai dalam ${info.elapsedMs} ms\u001B[0m",
                            TerminalLineKind.SUCCESS
                        )
                        emit("    Mirror     : ${info.mirrorUsed}", TerminalLineKind.STDOUT)
                        emit("    Arsitektur : ${info.architecture}", TerminalLineKind.STDOUT)
                        emit("    Total Paket: ${info.totalPackages}", TerminalLineKind.STDOUT)
                        if (info.upgradableCount > 0) {
                            emit(
                                "\u001B[33m    ${info.upgradableCount} paket terpantau memiliki versi baru. Jalankan 'pkg upgrade'.\u001B[0m",
                                TerminalLineKind.WARNING
                            )
                        } else {
                            emit("    Semua paket terpantau sudah versi terbaru.", TerminalLineKind.STDOUT)
                        }
                        ShellExecutionResult(exitCode = 0)
                    },
                    onFailure = { err ->
                        emit("E: Gagal memperbarui indeks paket: ${err.localizedMessage}", TerminalLineKind.STDERR)
                        ShellExecutionResult(exitCode = 1)
                    }
                )
            }
            "upgrade", "full-upgrade", "dist-upgrade" -> {
                val upgradable = repository.getUpgradablePackages()
                if (upgradable.isEmpty()) {
                    emit("Semua paket terpantau sudah pada versi terbaru.", TerminalLineKind.SUCCESS)
                    return ShellExecutionResult(exitCode = 0)
                }
                emit("Memperbarui metadata ${upgradable.size} paket terpantau:", TerminalLineKind.SYSTEM)
                upgradable.forEach { pkg ->
                    emit("  ↑ \u001B[1;37m${pkg.name}\u001B[0m ${pkg.trackedVersion} → \u001B[32m${pkg.version}\u001B[0m", TerminalLineKind.STDOUT)
                }
                repository.upgradeAllTrackedPackages()
                emit(
                    "\u001B[1;32m[✓] Referensi versi paket berhasil diperbarui ke rilis terbaru Termux.\u001B[0m",
                    TerminalLineKind.SUCCESS
                )
                emit(
                    "\u001B[90mCatatan: Eksekusi biner native Termux dikelola oleh aplikasi Termux resmi (sandbox Android).\u001B[0m",
                    TerminalLineKind.SYSTEM
                )
                ShellExecutionResult(exitCode = 0)
            }
            "list-upgradable", "list" -> {
                if (sub == "list" && rest.contains("--upgradable") || sub == "list-upgradable") {
                    val upgradable = repository.getUpgradablePackages()
                    if (upgradable.isEmpty()) {
                        emit("Tidak ada pembaruan paket terpantau saat ini.", TerminalLineKind.SYSTEM)
                    } else {
                        upgradable.forEach { pkg ->
                            emit(
                                "\u001B[1;32m${pkg.name}\u001B[0m/stable ${pkg.version} ${pkg.architecture} [dari: ${pkg.trackedVersion}]",
                                TerminalLineKind.STDOUT
                            )
                        }
                    }
                    ShellExecutionResult(exitCode = 0)
                } else {
                    val sample = repository.searchPackages(rest.firstOrNull().orEmpty(), limit = 40)
                    if (sample.isEmpty()) {
                        emit("Indeks kosong. Jalankan \u001B[1;32mpkg update\u001B[0m terlebih dahulu.", TerminalLineKind.WARNING)
                    } else {
                        sample.forEach { pkg ->
                            val mark = if (pkg.isTracked) "\u001B[32m[dipantau]\u001B[0m" else ""
                            emit("${pkg.name}/${pkg.section} \u001B[36m${pkg.version}\u001B[0m $mark", TerminalLineKind.STDOUT)
                        }
                    }
                    ShellExecutionResult(exitCode = 0)
                }
            }
            "search" -> {
                val query = rest.joinToString(" ").trim()
                if (query.isBlank()) {
                    emit("Penggunaan: pkg search <kata_kunci>", TerminalLineKind.WARNING)
                    return ShellExecutionResult(exitCode = 1)
                }
                val total = repository.getPackageCount()
                if (total == 0) {
                    emit("Indeks lokal belum disinkronkan. Jalankan \u001B[1;32mpkg update\u001B[0m dahulu.", TerminalLineKind.WARNING)
                    return ShellExecutionResult(exitCode = 1)
                }
                val results = repository.searchPackages(query, limit = 30)
                if (results.isEmpty()) {
                    emit("Tidak ditemukan paket yang cocok dengan '$query'.", TerminalLineKind.SYSTEM)
                } else {
                    emit("Ditemukan ${results.size} paket (maks 30 ditampilkan):", TerminalLineKind.SYSTEM)
                    results.forEach { pkg ->
                        val shortDesc = pkg.description.lineSequence().firstOrNull().orEmpty()
                        val badge = if (pkg.isTracked) " \u001B[32m[tracked]\u001B[0m" else ""
                        emit("\u001B[1;32m${pkg.name}\u001B[0m \u001B[36m${pkg.version}\u001B[0m$badge", TerminalLineKind.STDOUT)
                        emit("  $shortDesc", TerminalLineKind.STDOUT)
                    }
                }
                ShellExecutionResult(exitCode = 0)
            }
            "show", "info" -> {
                val pkgName = rest.firstOrNull().orEmpty()
                if (pkgName.isBlank()) {
                    emit("Penggunaan: pkg show <nama_paket>", TerminalLineKind.WARNING)
                    return ShellExecutionResult(exitCode = 1)
                }
                val pkg = repository.getPackage(pkgName)
                if (pkg == null) {
                    emit("E: Paket '$pkgName' tidak ditemukan. Pastikan sudah menjalankan 'pkg update'.", TerminalLineKind.STDERR)
                    return ShellExecutionResult(exitCode = 1)
                }
                emit("\u001B[1;32mPackage\u001B[0m        : ${pkg.name}", TerminalLineKind.STDOUT)
                emit("\u001B[1;36mVersion\u001B[0m        : ${pkg.version}", TerminalLineKind.STDOUT)
                emit("Architecture   : ${pkg.architecture}", TerminalLineKind.STDOUT)
                emit("Section        : ${pkg.section}", TerminalLineKind.STDOUT)
                emit("Maintainer     : ${pkg.maintainer}", TerminalLineKind.STDOUT)
                emit("Installed-Size : ${pkg.installedSizeKb} KB", TerminalLineKind.STDOUT)
                if (pkg.depends.isNotBlank()) emit("Depends        : ${pkg.depends}", TerminalLineKind.STDOUT)
                if (pkg.homepage.isNotBlank()) emit("Homepage       : ${pkg.homepage}", TerminalLineKind.STDOUT)
                emit("Status Pantau  : ${if (pkg.isTracked) "Dipantau (${pkg.trackedVersion})" else "Belum dipantau"}", TerminalLineKind.STDOUT)
                emit("Description    : ${pkg.description}", TerminalLineKind.STDOUT)
                ShellExecutionResult(exitCode = 0)
            }
            "install", "add" -> {
                val pkgName = rest.firstOrNull { !it.startsWith("-") }.orEmpty()
                if (pkgName.isBlank()) {
                    emit("Penggunaan: pkg install <nama_paket>", TerminalLineKind.WARNING)
                    return ShellExecutionResult(exitCode = 1)
                }
                val pkg = repository.getPackage(pkgName)
                if (pkg == null) {
                    emit("E: Paket '$pkgName' belum ada di indeks lokal. Jalankan 'pkg update' dulu.", TerminalLineKind.STDERR)
                    return ShellExecutionResult(exitCode = 1)
                }
                repository.setPackageTracked(pkg.name, true)
                emit(
                    "\u001B[1;32m[✓] '${pkg.name}' (${pkg.version}) ditambahkan ke daftar pantau Ubuntu Mobile.\u001B[0m",
                    TerminalLineKind.SUCCESS
                )
                emit(
                    "\u001B[90mInfo: Untuk menjalankan biner asli paket di perangkat, gunakan aplikasi Termux resmi (Android melarang eksekusi biner unduhan di dalam sandbox).\u001B[0m",
                    TerminalLineKind.SYSTEM
                )
                ShellExecutionResult(exitCode = 0)
            }
            "uninstall", "remove" -> {
                val pkgName = rest.firstOrNull { !it.startsWith("-") }.orEmpty()
                if (pkgName.isBlank()) {
                    emit("Penggunaan: pkg uninstall <nama_paket>", TerminalLineKind.WARNING)
                    return ShellExecutionResult(exitCode = 1)
                }
                repository.setPackageTracked(pkgName, false)
                emit("Paket '$pkgName' dihapus dari daftar pantau.", TerminalLineKind.SUCCESS)
                ShellExecutionResult(exitCode = 0)
            }
            "download" -> {
                val pkgName = rest.firstOrNull { !it.startsWith("-") }.orEmpty()
                if (pkgName.isBlank()) {
                    emit("Penggunaan: pkg download <nama_paket>", TerminalLineKind.WARNING)
                    return ShellExecutionResult(exitCode = 1)
                }
                val pkg = repository.getPackage(pkgName)
                if (pkg == null || pkg.filename.isBlank()) {
                    emit("E: Paket '$pkgName' belum ditemukan di indeks lokal. Jalankan 'pkg update' dulu.", TerminalLineKind.STDERR)
                    return ShellExecutionResult(exitCode = 1)
                }
                val url = "${settings.mirrorUrl.trimEnd('/')}/${pkg.filename.trimStart('/')}"
                val fileName = pkg.filename.substringAfterLast('/')
                TermuxBridge.downloadFileToDownloads(
                    context = context,
                    url = url,
                    fileName = fileName,
                    description = "Paket Termux ${pkg.name} ${pkg.version}"
                ).fold(
                    onSuccess = {
                        emit("\u001B[1;32m[✓] Mengunduh $fileName ke Downloads/UbuntuMobile/\u001B[0m", TerminalLineKind.SUCCESS)
                        emit("    Sumber: $url", TerminalLineKind.STDOUT)
                        ShellExecutionResult(exitCode = 0)
                    },
                    onFailure = { err ->
                        emit("E: Gagal mengunduh: ${err.localizedMessage}", TerminalLineKind.STDERR)
                        ShellExecutionResult(exitCode = 1)
                    }
                )
            }
            else -> {
                emit("Penggunaan perintah pkg:", TerminalLineKind.SYSTEM)
                emit("  pkg update              Sinkronkan indeks terbaru Termux", TerminalLineKind.STDOUT)
                emit("  pkg upgrade             Perbarui versi paket terpantau", TerminalLineKind.STDOUT)
                emit("  pkg search <kata>       Cari paket Termux", TerminalLineKind.STDOUT)
                emit("  pkg show <paket>        Detail lengkap paket", TerminalLineKind.STDOUT)
                emit("  pkg install <paket>     Pantau paket dari Termux", TerminalLineKind.STDOUT)
                emit("  pkg download <paket>    Unduh file .deb ke Downloads/UbuntuMobile", TerminalLineKind.STDOUT)
                emit("  pkg list-upgradable     Cek paket dengan versi baru", TerminalLineKind.STDOUT)
                ShellExecutionResult(exitCode = 0)
            }
        }
    }

    private suspend fun handleTermuxUpdateCheck(
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        emit("\u001B[1;36m[*] Memeriksa rilis terbaru termux/termux-app di GitHub...\u001B[0m", TerminalLineKind.SYSTEM)
        val result = repository.refreshTermuxReleases()
        return result.fold(
            onSuccess = { releases ->
                val latest = releases.firstOrNull()
                if (latest == null) {
                    emit("Tidak ada rilis ditemukan.", TerminalLineKind.WARNING)
                    return@fold ShellExecutionResult(exitCode = 0)
                }
                val dateFmt = formatIsoDate(latest.publishedAt)
                emit("\u001B[1;32m[✓] Rilis Terbaru Termux Ditemukan:\u001B[0m", TerminalLineKind.SUCCESS)
                emit("    Versi   : \u001B[1;33m${latest.tagName}\u001B[0m (${latest.name})", TerminalLineKind.STDOUT)
                emit("    Tanggal : $dateFmt", TerminalLineKind.STDOUT)
                emit("    Tautan  : \u001B[36m${latest.htmlUrl}\u001B[0m", TerminalLineKind.STDOUT)
                val assets = repository.parseAssets(latest.assetsJson)
                if (assets.isNotEmpty()) {
                    emit("    Aset APK:", TerminalLineKind.STDOUT)
                    assets.take(5).forEach { asset ->
                        emit("      • ${asset.name} (${formatBytes(asset.sizeBytes)})", TerminalLineKind.STDOUT)
                    }
                }
                emit("Buka tab \u001B[1;36mUpdate\u001B[0m untuk melihat changelog lengkap & membuka halaman rilis resmi.", TerminalLineKind.SYSTEM)
                ShellExecutionResult(exitCode = 0)
            },
            onFailure = { err ->
                emit("E: Gagal memeriksa rilis Termux: ${err.localizedMessage}", TerminalLineKind.STDERR)
                ShellExecutionResult(exitCode = 1)
            }
        )
    }

    private suspend fun handleCurlCommand(
        args: List<String>,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        val headersOnly = args.any { it == "-I" || it == "--head" }
        val url = args.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
        if (url == null) {
            emit("Penggunaan: curl [-I] https://...", TerminalLineKind.WARNING)
            return ShellExecutionResult(exitCode = 1)
        }
        return try {
            val (code, output) = repository.httpGetText(url, headersOnly)
            emit(output.trimEnd(), if (code in 200..399) TerminalLineKind.STDOUT else TerminalLineKind.WARNING)
            ShellExecutionResult(exitCode = if (code in 200..399) 0 else 1)
        } catch (e: Exception) {
            emit("curl: ${e.localizedMessage}", TerminalLineKind.STDERR)
            ShellExecutionResult(exitCode = 1)
        }
    }

    private suspend fun emitTermuxInfo(
        settings: TerminalSettings,
        emit: (String, TerminalLineKind) -> Unit
    ) {
        val pkgCount = repository.getPackageCount()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalMemGb = (memInfo.totalMem / (1024.0 * 1024.0 * 1024.0) * 10).roundToInt() / 10.0
        val availMemGb = (memInfo.availMem / (1024.0 * 1024.0 * 1024.0) * 10).roundToInt() / 10.0

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeStorageGb = (stat.availableBytes / (1024.0 * 1024.0 * 1024.0) * 10).roundToInt() / 10.0

        emit("\u001B[1;32mUbuntu Mobile System Info\u001B[0m", TerminalLineKind.BANNER)
        emit("Android OS      : ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})", TerminalLineKind.STDOUT)
        emit("Perangkat       : ${Build.MANUFACTURER} ${Build.MODEL}", TerminalLineKind.STDOUT)
        emit("CPU ABI         : ${Build.SUPPORTED_ABIS.joinToString(", ")}", TerminalLineKind.STDOUT)
        emit("Arsitektur Repo : ${settings.architecture}", TerminalLineKind.STDOUT)
        emit("RAM Tersedia    : $availMemGb GB / $totalMemGb GB", TerminalLineKind.STDOUT)
        emit("Penyimpanan     : $freeStorageGb GB bebas", TerminalLineKind.STDOUT)
        emit("Mirror Termux   : ${settings.mirrorUrl}", TerminalLineKind.STDOUT)
        emit("Indeks Paket    : $pkgCount paket tersimpan lokal", TerminalLineKind.STDOUT)
        emit("Rilis Termux    : ${settings.lastKnownTermuxTag.ifBlank { "Belum diperiksa" }}", TerminalLineKind.STDOUT)
        emit("HOME            : ${homeDir.absolutePath}", TerminalLineKind.STDOUT)
    }

    private fun handleTermuxBridgeStatus(emit: (String, TerminalLineKind) -> Unit): ShellExecutionResult {
        val status = TermuxBridge.getStatus(context)
        emit("\u001B[1;32mStatus Termux Bridge\u001B[0m", TerminalLineKind.BANNER)
        emit(
            "Aplikasi Termux : ${if (status.isInstalled) "\u001B[32mTerpasang\u001B[0m (${status.versionName ?: "-"})" else "\u001B[33mBelum terpasang\u001B[0m"}",
            TerminalLineKind.STDOUT
        )
        emit(
            "Izin RUN_COMMAND: ${if (status.hasRunCommandPermission) "\u001B[32mAktif\u001B[0m" else "\u001B[33mBelum aktif\u001B[0m"}",
            TerminalLineKind.STDOUT
        )
        if (status.isInstalled) {
            emit("Gunakan \u001B[36mtermux-run <perintah>\u001B[0m untuk menjalankan perintah di Termux asli.", TerminalLineKind.SYSTEM)
            emit("Contoh: \u001B[1;32mtermux-upgrade\u001B[0m → kirim 'pkg update && pkg upgrade -y'", TerminalLineKind.STDOUT)
        } else {
            emit("Buka tab \u001B[36mUpdate\u001B[0m untuk mengunduh APK resmi Termux langsung ke Downloads.", TerminalLineKind.SYSTEM)
        }
        return ShellExecutionResult(exitCode = 0)
    }

    private fun handleTermuxRun(
        args: List<String>,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        val cmd = args.joinToString(" ").trim()
        if (cmd.isBlank()) {
            emit("Penggunaan: termux-run <perintah_termux>", TerminalLineKind.WARNING)
            return ShellExecutionResult(exitCode = 1)
        }
        return when (val res = TermuxBridge.sendCommand(context, cmd)) {
            is BridgeResult.Success -> {
                emit("\u001B[1;32m[✓] ${res.message}\u001B[0m", TerminalLineKind.SUCCESS)
                ShellExecutionResult(exitCode = 0)
            }
            is BridgeResult.NeedsSetup -> {
                emit("\u001B[33m[!] ${res.message}\u001B[0m", TerminalLineKind.WARNING)
                ShellExecutionResult(exitCode = 1)
            }
            is BridgeResult.Error -> {
                emit("E: ${res.message}", TerminalLineKind.STDERR)
                ShellExecutionResult(exitCode = 1)
            }
        }
    }

    private fun emitHelp(emit: (String, TerminalLineKind) -> Unit) {
        emit("\u001B[1;33mBantuan Ubuntu CLI (rootless)\u001B[0m", TerminalLineKind.BANNER)
        val lines = listOf(
            "ubuntu-install          " to "Unduh dan pasang rootfs Ubuntu Base ke penyimpanan aplikasi",
            "ubuntu-status           " to "Periksa ketersediaan proot dan rootfs Ubuntu",
            "ls /mnt/android-storage " to "Lihat berkas bersama setelah akses file Android diizinkan",
            "apt update              " to "Perbarui indeks paket Ubuntu",
            "apt install <paket>     " to "Pasang paket Ubuntu di rootfs pribadi aplikasi",
            "cd / pwd / ls / cat     " to "Perintah Linux berjalan di Ubuntu rootfs",
            "export / unset / env    " to "Kelola variabel lingkungan sesi",
            "alias / history / clear " to "Alias, riwayat, dan bersihkan layar"
        )
        lines.forEach { (cmd, desc) ->
            emit("  \u001B[36m$cmd\u001B[0m$desc", TerminalLineKind.STDOUT)
        }
        emit("Pilih ikon folder untuk memberi izin akses file bersama secara opsional. Ubuntu memakai kernel Android; tidak ada akses root perangkat.", TerminalLineKind.SYSTEM)
    }

    private fun runSystemShell(
        session: TerminalSession,
        command: String,
        emit: (String, TerminalLineKind) -> Unit
    ): ShellExecutionResult {
        val marker = "__UBUNTU_MOBILE_PWD_MARKER__"
        val wrappedCommand = "$command\n__tk_ec=\$?\nprintf '\\n$marker:%s\\n' \"\$PWD\"\nexit \$__tk_ec"
        return try {
            val pb = ProcessBuilder("/system/bin/sh", "-c", wrappedCommand)
                .directory(File(session.workingDir).takeIf { it.exists() && it.isDirectory } ?: homeDir)
            val env = pb.environment()
            session.envVars.forEach { (k, v) -> env[k] = v }

            val process = pb.start()
            activeProcesses[session.id] = process
            var capturedPwd: String? = null

            val stderrThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.errorStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            emit(line.orEmpty(), TerminalLineKind.STDERR)
                        }
                    }
                }
            }.apply { start() }

            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line.orEmpty()
                    if (l.startsWith("$marker:")) {
                        capturedPwd = l.removePrefix("$marker:").trim().takeIf { it.isNotBlank() }
                    } else {
                        emit(l, TerminalLineKind.STDOUT)
                    }
                }
            }

            stderrThread.join(1500)
            val exitCode = process.waitFor()
            activeProcesses.remove(session.id)

            ShellExecutionResult(
                exitCode = exitCode,
                newWorkingDir = capturedPwd?.takeIf { File(it).isDirectory }
            )
        } catch (e: InterruptedException) {
            stopSession(session.id)
            emit("^C (Proses dihentikan)", TerminalLineKind.WARNING)
            ShellExecutionResult(exitCode = 130)
        } catch (e: Exception) {
            activeProcesses.remove(session.id)
            emit("sh: ${e.localizedMessage ?: "Gagal menjalankan perintah"}", TerminalLineKind.STDERR)
            ShellExecutionResult(exitCode = 127)
        }
    }

    private fun tokenize(input: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        var escape = false

        for (c in input) {
            when {
                escape -> {
                    current.append(c)
                    escape = false
                }
                c == '\\' && !inSingle -> escape = true
                c == '\'' && !inDouble -> inSingle = !inSingle
                c == '"' && !inSingle -> inDouble = !inDouble
                c.isWhitespace() && !inSingle && !inDouble -> {
                    if (current.isNotEmpty()) {
                        result.add(current.toString())
                        current.setLength(0)
                    }
                }
                else -> current.append(c)
            }
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            return String.format(Locale.US, "%.1f MB", mb)
        }

        fun formatIsoDate(iso: String): String {
            if (iso.isBlank()) return "-"
            return try {
                val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                val date = parser.parse(iso) ?: return iso.take(10)
                SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(date)
            } catch (_: Exception) {
                iso.take(10)
            }
        }

        fun formatTimestamp(ms: Long): String {
            if (ms <= 0L) return "Belum pernah"
            return SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date(ms))
        }
    }
}
