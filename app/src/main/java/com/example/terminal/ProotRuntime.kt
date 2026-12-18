package com.example.terminal

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Runs an Ubuntu rootfs directly inside this app's own process tree using a statically
 * linked `proot` binary, with no dependency on the separate Termux app.
 *
 * Expected layout on disk:
 *  - Native `proot` binary at [context.applicationInfo.nativeLibraryDir]/libproot.so,
 *    plus its runtime dependency libtalloc.so in the same directory (built/fetched as
 *    described in docs/BUILDING_PROOT.md and placed under jniLibs/<abi>/).
 *  - Ubuntu rootfs extracted under [context.filesDir]/ubuntu-rootfs/<distro>.
 *
 * This class intentionally does NOT use Intent/RUN_COMMAND, Termux, or `am start`
 * callbacks: every command runs as a direct child process of this app via ProcessBuilder,
 * and output is streamed back as it is produced.
 */
sealed class ProotEvent {
    data class Stdout(val line: String) : ProotEvent()
    data class Stderr(val line: String) : ProotEvent()
    data class Progress(val message: String) : ProotEvent()
    data class Exit(val code: Int) : ProotEvent()
    data class Failed(val message: String) : ProotEvent()
}

class ProotRuntime(private val context: Context) {

    private val rootfsBaseDir: File
        get() = File(context.filesDir, "ubuntu-rootfs")

    private val nativeLibDir: File
        get() = File(context.applicationInfo.nativeLibraryDir)

    private val prootBinary: File
        get() = File(nativeLibDir, "libproot.so")

    private val activeProcesses = java.util.concurrent.ConcurrentHashMap<String, Process>()

    fun hasSharedStorageAccess(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    @Suppress("DEPRECATION")
    private fun sharedStorageDirectory(): File? =
        if (hasSharedStorageAccess()) Environment.getExternalStorageDirectory().takeIf { it.exists() } else null

    private fun validateDistroName(distro: String) {
        require(distro.matches(Regex("[A-Za-z0-9._-]{1,40}"))) {
            "Nama distro tidak valid."
        }
    }

    fun isProotAvailable(): Boolean = prootBinary.exists() && prootBinary.canExecute()

    fun distroDir(distro: String): File = File(rootfsBaseDir, distro)

    fun isDistroInstalled(distro: String): Boolean {
        validateDistroName(distro)
        val dir = distroDir(distro)
        return File(dir, "bin").exists() || File(dir, "usr/bin").exists()
    }

    /**
     * Downloads and extracts an Ubuntu rootfs tarball (tar.gz or tar.xz) into
     * filesDir/ubuntu-rootfs/<distro>. Emits [ProotEvent.Progress] as it goes,
     * and [ProotEvent.Exit] with code 0 on success or [ProotEvent.Failed] on error.
     */
    fun installDistro(distro: String, rootfsUrl: String): Flow<ProotEvent> = callbackFlow {
        validateDistroName(distro)
        val targetDir = distroDir(distro)
        try {
            trySend(ProotEvent.Progress("Menyiapkan folder untuk $distro..."))
            if (targetDir.exists()) {
                targetDir.deleteRecursively()
            }
            targetDir.mkdirs()

            trySend(ProotEvent.Progress("Mengunduh rootfs dari $rootfsUrl ..."))
            val tempFile = File(context.cacheDir, "$distro-rootfs.tmp")
            downloadFile(rootfsUrl, tempFile) { downloadedBytes, totalBytes ->
                if (totalBytes > 0) {
                    val pct = (downloadedBytes * 100 / totalBytes)
                    trySend(ProotEvent.Progress("Mengunduh... $pct%"))
                }
            }

            trySend(ProotEvent.Progress("Mengekstrak rootfs..."))
            extractTarball(tempFile, targetDir)
            tempFile.delete()

            trySend(ProotEvent.Progress("Selesai memasang $distro."))
            trySend(ProotEvent.Exit(0))
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            trySend(ProotEvent.Failed(e.localizedMessage ?: "Gagal memasang rootfs $distro"))
        }
        close()
    }.flowOn(Dispatchers.IO)

    private fun downloadFile(urlStr: String, dest: File, onProgress: (Long, Long) -> Unit) {
        val url = URL(urlStr)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        conn.connect()
        require(conn.responseCode in 200..299) {
            "Server mengembalikan kode ${conn.responseCode} saat mengunduh rootfs"
        }
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            FileOutputStream(dest).use { output ->
                val buffer = ByteArray(1 shl 16)
                var downloaded = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    downloaded += read
                    onProgress(downloaded, total)
                }
            }
        }
    }

    private fun extractTarball(tarball: File, destDir: File) {
        val rawStream = BufferedInputStream(tarball.inputStream())
        val decompressed = when {
            tarball.name.endsWith(".xz") -> XZCompressorInputStream(rawStream)
            else -> GzipCompressorInputStream(rawStream)
        }
        TarArchiveInputStream(decompressed).use { tarIn ->
            var entry = tarIn.nextTarEntry
            while (entry != null) {
                val outFile = File(destDir, entry.name)
                if (!outFile.canonicalPath.startsWith(destDir.canonicalPath)) {
                    // Guard against path traversal ("zip slip") in a malicious/corrupt tarball.
                    entry = tarIn.nextTarEntry
                    continue
                }
                when {
                    entry.isDirectory -> outFile.mkdirs()
                    entry.isSymbolicLink -> {
                        outFile.parentFile?.mkdirs()
                        runCatching {
                            java.nio.file.Files.createSymbolicLink(
                                outFile.toPath(),
                                File(entry.linkName).toPath()
                            )
                        }
                    }
                    else -> {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { out -> tarIn.copyTo(out) }
                        if ((entry.mode and 0b001_000_000) != 0) {
                            outFile.setExecutable(true, false)
                        }
                    }
                }
                entry = tarIn.nextTarEntry
            }
        }
    }

    private fun refreshResolver(rootDir: File) {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val network = connectivity.activeNetwork ?: return
        val servers = connectivity.getLinkProperties(network)?.dnsServers
            .orEmpty()
            .mapNotNull { address -> address.hostAddress?.takeIf { '%' !in it } }
            .distinct()
        if (servers.isEmpty()) return

        val resolver = File(rootDir, "etc/resolv.conf")
        runCatching {
            resolver.parentFile?.mkdirs()
            resolver.delete() // Ubuntu may link to a systemd stub, which is absent in PRoot.
            resolver.writeText(servers.joinToString(separator = "\n", postfix = "\n") { "nameserver $it" })
        }
    }

    /**
     * Runs a shell command inside the installed rootfs via proot, without Termux.
     * Equivalent to what `proot-distro login <distro> -- sh -c '<command>'` does via
     * Termux today, but executed as a direct child process of this app.
     */
    fun exec(
        distro: String,
        command: String,
        workDir: String = "/root",
        env: Map<String, String> = emptyMap(),
        processKey: String? = null
    ): Flow<ProotEvent> = callbackFlow {
        try {
            validateDistroName(distro)
        } catch (e: IllegalArgumentException) {
            trySend(ProotEvent.Failed(e.message ?: "Nama distro tidak valid."))
            close()
            return@callbackFlow
        }
        if (!isProotAvailable()) {
            trySend(ProotEvent.Failed("Biner proot belum tersedia di nativeLibraryDir. Lihat docs/BUILDING_PROOT.md"))
            close()
            return@callbackFlow
        }
        val rootDir = distroDir(distro)
        if (!isDistroInstalled(distro)) {
            trySend(ProotEvent.Failed("Distro '$distro' belum terpasang."))
            close()
            return@callbackFlow
        }
        refreshResolver(rootDir)

        val args = mutableListOf(
            prootBinary.absolutePath,
            "-0", // fake root inside the rootfs (no actual device root needed)
            "-r", rootDir.absolutePath,
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys"
        )
        val sharedStorage = sharedStorageDirectory()
        if (sharedStorage != null) {
            File(rootDir, "mnt/android-storage").mkdirs()
            args.addAll(listOf("-b", "${sharedStorage.absolutePath}:/mnt/android-storage"))
        }
        args.addAll(listOf(
            "-w", workDir,
            "/usr/bin/env", "-i",
            "HOME=/root",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "TERM=xterm-256color"
        ))
        if (sharedStorage != null) args.add("ANDROID_SHARED_STORAGE=/mnt/android-storage")
        env.forEach { (k, v) -> args.add("$k=$v") }
        args.addAll(listOf("/bin/sh", "-c", command))

        val pb = ProcessBuilder(args)
            .directory(rootDir)
            .redirectErrorStream(false)
        // proot is dynamically linked against libtalloc.so, which lives next to it in
        // nativeLibraryDir. Because we launch it via ProcessBuilder (not
        // System.loadLibrary), Android's linker won't find it automatically — the
        // dynamic linker has to be told where to look via LD_LIBRARY_PATH.
        pb.environment()["LD_LIBRARY_PATH"] = nativeLibDir.absolutePath
        pb.environment()["PROOT_TMP_DIR"] = context.cacheDir.absolutePath
        pb.environment()["PROOT_LOADER"] = ""
        pb.environment()["PROOT_LOADER_32"] = ""

        val sessionKey = processKey ?: "$distro:${System.nanoTime()}"
        try {
            val process = pb.start()
            activeProcesses[sessionKey] = process

            val stdoutThread = Thread {
                process.inputStream.bufferedReader().forEachLine { line ->
                    trySend(ProotEvent.Stdout(line))
                }
            }
            val stderrThread = Thread {
                process.errorStream.bufferedReader().forEachLine { line ->
                    trySend(ProotEvent.Stderr(line))
                }
            }
            stdoutThread.start()
            stderrThread.start()

            val exitCode = process.waitFor()
            stdoutThread.join()
            stderrThread.join()
            activeProcesses.remove(sessionKey)
            trySend(ProotEvent.Exit(exitCode))
        } catch (e: Exception) {
            activeProcesses.remove(sessionKey)
            trySend(ProotEvent.Failed(e.localizedMessage ?: "Gagal menjalankan proot"))
        }
        close()
    }.flowOn(Dispatchers.IO)

    fun stopSession(processKey: String) {
        activeProcesses.remove(processKey)?.let { process ->
            runCatching { process.destroyForcibly() }
        }
    }

    /** Kills every proot child process this runtime currently has in flight. */
    fun killAll() {
        activeProcesses.values.forEach { it.destroyForcibly() }
        activeProcesses.clear()
    }
}
