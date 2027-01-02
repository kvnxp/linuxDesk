package com.droiddeck.launcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import com.droiddeck.launcher.R
import com.droiddeck.launcher.runtime.LinuxRuntime
import com.droiddeck.launcher.runtime.LinuxRuntimeInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun LinuxSystemsPage(s: FrontEndState, a: FrontEndActions, modifier: Modifier, opError: String? = null) {
    val context = LocalContext.current
    var confirmClean by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val rootSize by produceState(0L, s.installed, s.busy) {
        value = withContext(Dispatchers.IO) {
            val root = LinuxRuntime.rootDir(context)
            if (root.isDirectory) root.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
        }
    }
    Column(modifier.verticalScroll(rememberScrollState())) {
        PageHeader(stringResource(R.string.rail_linux))
        SettingsGroup(stringResource(R.string.linux_current_title)) {
            val detail = when {
                s.busy -> null
                s.removalPending -> stringResource(R.string.runtime_removal_incomplete)
                !s.ready -> stringResource(R.string.linux_current_none)
                LinuxRuntimeInstaller.isUpdateAvailable(context, s.available) -> stringResource(R.string.linux_current_update, s.installed ?: "")
                else -> stringResource(R.string.linux_current_ok, s.installed ?: "")
            }
            CheckRow(
                when { s.busy -> CheckState.BUSY; !s.ready -> CheckState.WARN; else -> CheckState.OK },
                stringResource(R.string.rail_linux),
                listOfNotNull(detail, if (rootSize > 0) formatGb(rootSize) else null).joinToString(" · "),
                divider = false,
            ) {
                SecondaryButton(
                    stringResource(R.string.linux_install_system),
                    enabled = !s.busy && !s.runtimeActionsBlocked && !s.sessionRunning,
                    compact = true,
                    onClick = a.onRuntime,
                )
            }
            if ((!s.busy || s.removalPending) && !s.sessionRunning) {
                LinuxActionRow("linux-install-other", stringResource(R.string.linux_install_other), stringResource(R.string.linux_install_other_hint),
                    stringResource(R.string.linux_install_other), enabled = !s.runtimeActionsBlocked) { a.onRuntime() }
            }
            val baseDesktop = java.io.File(LinuxRuntime.rootDir(context), LinuxRuntimeInstaller.BASE_DESKTOP_FILE).isFile
            if (s.ready && !s.busy && !s.desktopInstalled && !baseDesktop) {
                LinuxActionRow("linux-install-desktop-env", stringResource(R.string.linux_install_desktop_env), stringResource(R.string.linux_install_desktop_env_hint),
                    stringResource(R.string.linux_install_desktop_env), enabled = !s.runtimeActionsBlocked && !s.sessionRunning) { a.onInstallDesktopEnv() }
            }
            if (s.ready && !s.busy) {
                LinuxActionRow("linux-clean", stringResource(R.string.linux_clean_install), stringResource(R.string.linux_clean_hint),
                    stringResource(R.string.linux_clean_install), enabled = !s.runtimeActionsBlocked) { confirmClean = true }
                LinuxActionRow("linux-remove", stringResource(R.string.linux_remove_current), stringResource(R.string.linux_remove_hint),
                    stringResource(R.string.linux_remove_current), enabled = !s.runtimeActionsBlocked) { confirmRemove = true }
            }
            if (s.busy) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (s.stage.isNotEmpty()) Text(s.stage, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 5.dp))
                    if (s.percent >= 0) androidx.compose.material3.LinearProgressIndicator(
                        progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth().height(4.dp))
                    else androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(4.dp))
                }
            }
            if (opError != null) {
                Text(opError, fontSize = 13.sp, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
        LinuxArchivesSection()
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) { Note(stringResource(R.string.linux_backup_hint)) }
    }
    if (confirmRemove) {
        GlideAlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.linux_remove_title)) },
            text = { Text(stringResource(R.string.main_remove_runtime_text)) },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; a.onRemoveRuntime() }) {
                    Text(stringResource(R.string.store_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.wizard_cancel)) }
            },
        )
    }
    if (confirmClean) {
        GlideAlertDialog(
            onDismissRequest = { confirmClean = false },
            title = { Text(stringResource(R.string.linux_clean_title)) },
            text = { Text(stringResource(R.string.linux_clean_warning)) },
            confirmButton = {
                TextButton(onClick = { confirmClean = false; a.onRuntimeClean() }) {
                    Text(stringResource(R.string.linux_clean_install))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClean = false }) { Text(stringResource(R.string.wizard_cancel)) }
            },
        )
    }
}

@Composable
private fun LinuxActionRow(tag: String, title: String, hint: String, button: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().testTag(tag).clickable(role = Role.Button, enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Text(hint, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
        TextButton(onClick = onClick, enabled = enabled) { Text(button) }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalPalette.current.line))
}
