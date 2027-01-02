package com.droiddeck.launcher.ui

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droiddeck.launcher.R
import com.droiddeck.launcher.files.AllFilesAccess
import com.droiddeck.launcher.runtime.LinuxArchives
import com.droiddeck.launcher.runtime.LinuxRuntime
import com.droiddeck.launcher.session.SessionPrefs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale


internal fun copyUriToCache(context: Context, uri: Uri, action: String): File? {
    var name = ""
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) name = cursor.getString(index) ?: ""
        }
    }
    val ext = when {
        name.endsWith(".tar.zst") -> "tar.zst"
        name.endsWith(".tar.gz") -> "tar.gz"
        name.endsWith(".tgz") -> "tgz"
        name.endsWith(".tar") -> "tar"
        else -> "tar.zst"
    }
    val target = File(context.cacheDir, "picked-$action-${System.currentTimeMillis()}.$ext")
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { out -> input.copyTo(out) } } ?: return null
        target
    }.getOrNull()
}

internal fun formatGb(bytes: Long): String = String.format(Locale.US, "%.1f GB", bytes / 1_073_741_824.0)

@Composable
internal fun LinuxArchivesSection(deleteEnabled: Boolean = true) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val host = rememberMenuHost()
    var keep by remember { mutableStateOf(SessionPrefs.keepInstallArchives(context)) }
    var format by remember { mutableStateOf(LinuxArchives.Format.TAR_ZST) }
    var busy by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("") }
    var percent by mutableIntStateOf(-1)
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by mutableIntStateOf(0)
    var pendingAction by remember { mutableStateOf("") }
    var pendingRestore by remember { mutableStateOf<java.io.File?>(null) }
    var pendingDelete by remember { mutableStateOf<java.io.File?>(null) }

    fun runOp(op: ((String, Int) -> Unit) -> String?) {
        if (busy) return
        busy = true
        error = null
        stage = ""
        percent = -1
        val progress: (String, Int) -> Unit = { s, p -> activity.runOnUiThread { stage = s; percent = p } }
        Thread({
            val problem = try { op(progress) } catch (e: Exception) { e.message ?: e.javaClass.simpleName }
            activity.runOnUiThread {
                busy = false
                error = problem
                refresh++
            }
        }, "linux-archives").start()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val action = pendingAction
        pendingAction = ""
        if (uri == null || action.isEmpty()) return@rememberLauncherForActivityResult
        runOp { progress ->
            val tmp = copyUriToCache(context, uri, action)
                ?: return@runOp context.getString(R.string.user_apps_download_failed)
            when (action) {
                "runtime" -> LinuxArchives.installRuntimeFile(context, tmp, progress)
                "desktop" -> LinuxArchives.installDesktopFile(context, tmp, progress)
                "backup" -> LinuxArchives.restoreBackup(context, tmp, progress)
                else -> null
            }
        }
    }
    fun pick(action: String) {
        pendingAction = action
        picker.launch(arrayOf("*/*"))
    }

    val root = remember(refresh) { LinuxArchives.storageRoot(context) }
    val runtimeFiles = remember(refresh) { LinuxArchives.storedFiles(LinuxArchives.runtimeDir(context)) }
    val desktopFiles = remember(refresh) { LinuxArchives.storedFiles(LinuxArchives.desktopDir(context)) }
    val backups = remember(refresh) { LinuxArchives.listBackups(context) }
    val installed = remember(refresh) { LinuxRuntime.isInstalled(context) }
    val dateFormat = remember { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()) }

    pendingRestore?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(stringResource(R.string.linux_restore_title)) },
            text = { Text(stringResource(R.string.linux_restore_warning) + "\n" + file.name) },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    runOp { progress -> LinuxArchives.restoreBackup(context, file, progress) }
                }) { Text(stringResource(R.string.linux_restore_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) { Text(stringResource(R.string.wizard_cancel)) }
            },
        )
    }

    pendingDelete?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.linux_delete_title)) },
            text = { Text(stringResource(R.string.linux_delete_warning) + "\n" + file.name) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    runOp { _ -> if (LinuxArchives.deleteFile(file)) null else "delete failed" }
                }) { Text(stringResource(R.string.linux_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.wizard_cancel)) }
            },
        )
    }

    SettingsGroup(stringResource(R.string.linux_files_title)) {
        SettingsRow(stringResource(R.string.linux_storage_folder), root.absolutePath) {
            if (AllFilesAccess.missing()) {
                TextButton(onClick = { AllFilesAccess.open(context) }) {
                    Text(stringResource(R.string.linux_grant_access))
                }
            }
        }
        if (AllFilesAccess.missing()) {
            Text(
                stringResource(R.string.linux_all_files_needed),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        ToggleRow(
            host, "keepInstallArchives", stringResource(R.string.linux_keep_archives),
            stringResource(R.string.linux_keep_archives_hint), keep,
        ) { on -> SessionPrefs.setKeepInstallArchives(context, on); keep = on }
        SettingsRow(stringResource(R.string.linux_install_runtime_file), null) {
            TextButton(onClick = { pick("runtime") }, enabled = !busy) {
                Text(stringResource(R.string.wizard_install_button))
            }
        }
        SettingsRow(stringResource(R.string.linux_install_desktop_file), null) {
            TextButton(onClick = { pick("desktop") }, enabled = !busy) {
                Text(stringResource(R.string.wizard_install_button))
            }
        }
        if (runtimeFiles.isEmpty() && desktopFiles.isEmpty()) {
            Text(
                stringResource(R.string.linux_no_files),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        for (file in runtimeFiles) {
            SettingsRow(file.name, formatGb(file.length())) {
                TextButton(onClick = { runOp { p -> LinuxArchives.installRuntimeFile(context, file, p) } }, enabled = !busy) {
                    Text(stringResource(R.string.wizard_install_button))
                }
                if (deleteEnabled) TextButton(onClick = { pendingDelete = file }, enabled = !busy) {
                    Text(stringResource(R.string.linux_delete))
                }
            }
        }
        for (file in desktopFiles) {
            SettingsRow(file.name, formatGb(file.length())) {
                TextButton(onClick = { runOp { p -> LinuxArchives.installDesktopFile(context, file, p) } }, enabled = !busy) {
                    Text(stringResource(R.string.wizard_install_button))
                }
                if (deleteEnabled) TextButton(onClick = { pendingDelete = file }, enabled = !busy) {
                    Text(stringResource(R.string.linux_delete))
                }
            }
        }
    }
    SettingsGroup(stringResource(R.string.linux_backups_title), key = "linux-backups") {
        Text(
            stringResource(R.string.linux_backup_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (f in LinuxArchives.Format.values()) {
                FilterChip(
                    selected = format == f,
                    onClick = { format = f },
                    label = { Text(f.ext) },
                )
            }
        }
        SettingsRow(stringResource(R.string.linux_create_backup), null) {
            TextButton(
                onClick = { runOp { p -> LinuxArchives.createBackup(context, format, p) } },
                enabled = !busy && installed,
            ) { Text(stringResource(R.string.linux_create_backup)) }
        }
        if (!installed) {
            Text(
                stringResource(R.string.linux_nothing_installed),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        SettingsRow(stringResource(R.string.linux_choose_backup), null) {
            TextButton(onClick = { pick("backup") }, enabled = !busy) {
                Text(stringResource(R.string.linux_choose_backup))
            }
        }
        for (file in backups) {
            SettingsRow(file.name, formatGb(file.length()) + " · " + dateFormat.format(java.util.Date(file.lastModified()))) {
                TextButton(onClick = { pendingRestore = file }, enabled = !busy) {
                    Text(stringResource(R.string.linux_restore))
                }
                if (deleteEnabled) TextButton(onClick = { pendingDelete = file }, enabled = !busy) {
                    Text(stringResource(R.string.linux_delete))
                }
            }
        }
    }
    if (busy) {
        if (percent >= 0) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (stage.isNotEmpty()) {
            Text(
                stage + if (percent >= 0) " ($percent%)" else "",
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
    if (error != null) {
        Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
}
