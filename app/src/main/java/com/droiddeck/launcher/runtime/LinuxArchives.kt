package com.droiddeck.launcher.runtime

import android.content.Context
import android.os.Environment
import android.util.Log
import com.droiddeck.launcher.R
import com.droiddeck.launcher.core.Hashes
import com.droiddeck.launcher.files.AllFilesAccess
import com.droiddeck.launcher.session.SessionPhase
import com.droiddeck.launcher.session.SessionState
import com.github.luben.zstd.ZstdOutputStream
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LinuxArchives {
    private const val TAG = "LinuxArchives"
    const val BACKUP_MARKER = ".droiddeck-backup-distro"

    enum class Format(val ext: String) {
        TAR("tar"), TAR_GZ("tar.gz"), TAR_ZST("tar.zst")
    }

    /** /sdcard/linuxdesk when all-files access is granted, otherwise the app's own external files folder. */
    @JvmStatic
    fun storageRoot(context: Context): File {
        val shared = File(Environment.getExternalStorageDirectory(), "linuxdesk")
        return if (!AllFilesAccess.missing()) shared
        else context.getExternalFilesDir(null)?.let { File(it, "linuxdesk") } ?: File(context.filesDir, "linuxdesk")
    }

    @JvmStatic fun runtimeDir(context: Context): File = File(storageRoot(context), "runtime").apply { mkdirs() }
    @JvmStatic fun desktopDir(context: Context): File = File(storageRoot(context), "desktop").apply { mkdirs() }
    @JvmStatic fun backupsDir(context: Context): File = File(storageRoot(context), "backups").apply { mkdirs() }

    @JvmStatic
    fun storedFiles(dir: File): List<File> =
        dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()

    @JvmStatic
    fun listBackups(context: Context): List<File> =
        storedFiles(backupsDir(context)).sortedByDescending { it.lastModified() }

    @JvmStatic
    fun deleteFile(file: File): Boolean = file.delete()

    private fun copyFile(source: File, target: File, onProgress: (String, Int) -> Unit, stage: String): Boolean {
        target.parentFile?.mkdirs()
        val total = source.length()
        var done = 0L
        var shown = -1
        return runCatching {
            source.inputStream().buffered(1 shl 16).use { input ->
                FileOutputStream(target).use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        out.write(buf, 0, read)
                        done += read
                        if (total > 0) {
                            val pct = minOf(100, (done * 100 / total).toInt())
                            if (pct != shown) { shown = pct; onProgress(stage, pct) }
                        }
                    }
                    out.fd.sync()
                }
            }
            true
        }.getOrElse { Log.e(TAG, "copy failed", it); false }
    }

    @JvmStatic
    fun keepRuntimeCopy(context: Context, archive: File) {
        val target = File(runtimeDir(context), archive.name)
        if (target.absolutePath == archive.absolutePath) return
        copyFile(archive, target, { _, _ -> }, "") .let { if (!it) Log.w(TAG, "could not keep runtime archive") }
    }

    @JvmStatic
    fun keepDesktopCopy(context: Context, archive: File, version: String) {
        val target = File(desktopDir(context), "desktop-kde-$version.tar")
        if (target.absolutePath == archive.absolutePath) return
        copyFile(archive, target, { _, _ -> }, "").let { if (!it) Log.w(TAG, "could not keep desktop archive") }
    }

    private fun listener(onProgress: (String, Int) -> Unit) = object : LinuxRuntimeInstaller.ProgressListener {
        override fun onProgress(stage: String, percent: Int) = onProgress(stage, percent)
    }

    private fun sessionBusy(context: Context): String? =
        if (SessionState.phase != SessionPhase.IDLE) context.getString(R.string.linux_close_session_first) else null

    fun installRuntimeFile(context: Context, source: File, onProgress: (String, Int) -> Unit): String? {
        sessionBusy(context)?.let { return it }
        val release = LinuxRuntimeInstaller.fetchRelease()
            ?: return LinuxRuntimeInstaller.catalogError() ?: context.getString(R.string.user_apps_download_failed)
        val verifying = context.getString(R.string.rtinst_verifying)
        val total = source.length()
        val actual = Hashes.sha256(source) { done ->
            if (total > 0) onProgress(verifying, minOf(100, (done * 100 / total).toInt()))
        }
        if (!release.sha256.equals(actual, ignoreCase = true)) return context.getString(R.string.linux_file_mismatch)
        val dest = File(context.cacheDir, LinuxRuntimeInstaller.archiveName(release))
        File(dest.path + ".resume.properties").delete()
        if (!copyFile(source, dest, onProgress, context.getString(R.string.linux_copying))) {
            return context.getString(R.string.linux_file_mismatch)
        }
        File(dest.path + ".resume.properties").delete()
        onProgress(context.getString(R.string.linux_installing_file), -1)
        return if (LinuxRuntimeInstaller.install(context, release, listener(onProgress))) null
        else LinuxRuntimeInstaller.installError()
    }

    fun installDesktopFile(context: Context, source: File, onProgress: (String, Int) -> Unit): String? {
        sessionBusy(context)?.let { return it }
        val entry = DesktopCatalog.desktopEntry(context)
        if (entry.sha256.length == 64) {
            val verifying = context.getString(R.string.rtinst_verifying)
            val total = source.length()
            val actual = Hashes.sha256(source) { done ->
                if (total > 0) onProgress(verifying, minOf(100, (done * 100 / total).toInt()))
            }
            if (!entry.sha256.equals(actual, ignoreCase = true)) return context.getString(R.string.linux_file_mismatch)
        }
        val dest = File(context.cacheDir, "pkg-${entry.id}-${entry.sha256.take(12)}.download")
        if (!copyFile(source, dest, onProgress, context.getString(R.string.linux_copying))) {
            return context.getString(R.string.linux_file_mismatch)
        }
        File(dest.path + ".resume.properties").delete()
        onProgress(context.getString(R.string.linux_installing_file), -1)
        return DesktopCatalog.install(context, entry, listener(onProgress))
    }

    fun createBackup(context: Context, format: Format, onProgress: (String, Int) -> Unit): String? {
        if (!LinuxRuntime.isInstalled(context)) return context.getString(R.string.linux_nothing_installed)
        val root = LinuxRuntime.rootDir(context)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val dir = backupsDir(context)
        var target = File(dir, "linuxdesk-$stamp.${format.ext}")
        var n = 1
        while (target.exists()) target = File(dir, "linuxdesk-$stamp-${++n}.${format.ext}")
        val part = File(dir, target.name + ".part")
        val stage = context.getString(R.string.linux_creating_backup)
        return runCatching {
            val files = root.walkTopDown().filter { it != root }.toList()
            val total = files.filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
                .sumOf { it.length() }
            val raw: OutputStream = BufferedOutputStream(FileOutputStream(part), 1 shl 16)
            val packed: OutputStream = when (format) {
                Format.TAR -> raw
                Format.TAR_GZ -> GzipCompressorOutputStream(raw)
                Format.TAR_ZST -> ZstdOutputStream(raw, 3)
            }
            var done = 0L
            var shown = -1
            packed.use { out ->
                TarArchiveOutputStream(out, "UTF-8").use { tar ->
                    tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                    tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                    val marker = TarArchiveEntry(BACKUP_MARKER).apply {
                        size = LinuxRuntimeInstaller.installedDistro(context).orEmpty()
                            .toByteArray(Charsets.UTF_8).size.toLong()
                    }
                    tar.putArchiveEntry(marker)
                    tar.write(LinuxRuntimeInstaller.installedDistro(context).orEmpty().toByteArray(Charsets.UTF_8))
                    tar.closeArchiveEntry()
                    val buf = ByteArray(1 shl 16)
                    for (file in files) {
                        val rel = file.relativeTo(root).path
                        val path = file.toPath()
                        val symlink = Files.isSymbolicLink(path)
                        if (!symlink && !file.isDirectory && !file.isFile) continue
                        val entry = TarArchiveEntry(rel).apply {
                            setModTime(file.lastModified())
                            mode = modeOf(file, symlink)
                            if (symlink) {
                                linkName = Files.readSymbolicLink(path).toString()
                                size = 0
                            } else if (file.isFile) {
                                size = file.length()
                            }
                        }
                        tar.putArchiveEntry(entry)
                        if (!symlink && file.isFile) {
                            FileInputStream(file).use { input ->
                                var left = file.length()
                                while (left > 0) {
                                    val read = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                                    if (read < 0) break
                                    tar.write(buf, 0, read)
                                    left -= read
                                    done += read
                                    if (total > 0) {
                                        val pct = (done * 100 / total).toInt()
                                        if (pct != shown) { shown = pct; onProgress(stage, pct) }
                                    }
                                }
                            }
                        }
                        tar.closeArchiveEntry()
                    }
                }
            }
            if (!part.renameTo(target)) error("rename failed")
            null
        }.getOrElse {
            Log.e(TAG, "createBackup failed", it)
            part.delete()
            it.message ?: it.javaClass.simpleName
        }
    }

    private fun modeOf(file: File, symlink: Boolean): Int {
        val kind = when {
            symlink -> 0xA000
            file.isDirectory -> 0x4000
            else -> 0x8000
        }
        val perms = runCatching {
            Files.getPosixFilePermissions(file.toPath()).fold(0) { acc, p ->
                acc or when (p) {
                    java.nio.file.attribute.PosixFilePermission.OWNER_READ -> 0x100
                    java.nio.file.attribute.PosixFilePermission.OWNER_WRITE -> 0x080
                    java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE -> 0x040
                    java.nio.file.attribute.PosixFilePermission.GROUP_READ -> 0x020
                    java.nio.file.attribute.PosixFilePermission.GROUP_WRITE -> 0x010
                    java.nio.file.attribute.PosixFilePermission.GROUP_EXECUTE -> 0x008
                    java.nio.file.attribute.PosixFilePermission.OTHERS_READ -> 0x004
                    java.nio.file.attribute.PosixFilePermission.OTHERS_WRITE -> 0x002
                    java.nio.file.attribute.PosixFilePermission.OTHERS_EXECUTE -> 0x001
                }
            }
        }.getOrDefault(0x1A4)
        return kind or perms
    }

    fun restoreBackup(context: Context, archive: File, onProgress: (String, Int) -> Unit): String? {
        sessionBusy(context)?.let { return it }
        if (LinuxRuntimeInstaller.isBusy()) return context.getString(R.string.linux_close_session_first)
        val root = LinuxRuntime.rootDir(context)
        val staging = File(root.parentFile, LinuxRuntime.DIR + ".restore")
        val old = File(root.parentFile, LinuxRuntime.DIR + ".oldrestore")
        return runCatching {
            if (!LinuxRuntimeInstaller.discard(staging, null)) error("Cannot prepare restore area")
            staging.mkdirs()
            val stage = context.getString(R.string.linux_restoring_backup)
            onProgress(stage, 0)
            val listener = object : LinuxRuntimeInstaller.ProgressListener {
                override fun onProgress(step: LinuxRuntimeInstaller.Step, s: String, percent: Int) =
                    onProgress(s, percent)
                override fun onProgress(s: String, percent: Int) = onProgress(s, percent)
            }
            if (!LinuxRuntimeInstaller.extract(context, archive, staging, staging, listener)) {
                RuntimeFileTree.delete(staging, null)
                return@runCatching context.getString(R.string.linux_backup_invalid)
            }
            if (!File(staging, ".version").isFile || !LinuxRuntime.hasRootfsIn(staging)) {
                RuntimeFileTree.delete(staging, null)
                return@runCatching context.getString(R.string.linux_backup_invalid)
            }
            val marker = File(staging, BACKUP_MARKER)
            if (marker.isFile) {
                val distro = marker.readText().trim()
                if (distro.isNotEmpty()) File(staging, ".distro").writeText(distro)
                marker.delete()
            }
            if (!LinuxRuntimeInstaller.discard(old, null)) error("Cannot prepare restore area")
            if (root.isDirectory() && !root.renameTo(old)) {
                RuntimeFileTree.delete(staging, null)
                error("Cannot set aside the current system")
            }
            if (!staging.renameTo(root)) {
                if (old.isDirectory()) old.renameTo(root)
                error("Cannot install the restored system")
            }
            try { RuntimeFileTree.dropStaleState(root) } catch (e: Exception) { Log.w(TAG, "dropStaleState", e) }
            try { com.droiddeck.launcher.session.SessionFiles.stage(context, root, false) }
            catch (e: Exception) { Log.w(TAG, "stage session files", e) }
            LinuxRuntimeInstaller.discard(old, null)
            null
        }.getOrElse {
            Log.e(TAG, "restoreBackup failed", it)
            it.message ?: it.javaClass.simpleName
        }
    }
}
