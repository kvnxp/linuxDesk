package com.droiddeck.launcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droiddeck.launcher.R
import com.droiddeck.launcher.runtime.LinuxRuntimeInstaller

internal fun distroDisplayName(distro: String): String = when (distro) {
    LinuxRuntimeInstaller.DISTRO_UBUNTU -> "DroidDeck"
    LinuxRuntimeInstaller.DISTRO_DEBIAN -> "Debian"
    else -> distro
}

@Composable
internal fun LinuxDistroStep(
    entries: List<com.droiddeck.launcher.runtime.DistroEntry>,
    releases: Map<String, LinuxRuntimeInstaller.Release>,
    selectedId: String?,
    installedDistro: String?,
    installedVersion: String?,
    error: String?,
    onSelect: (com.droiddeck.launcher.runtime.DistroEntry) -> Unit,
    onContinue: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(stringResource(R.string.wizard_choose_system), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground)
        entries.forEach { entry ->
            val release = releases[entry.id]
            val chosen = selectedId == entry.id
            val installed = installedDistro == entry.id && installedVersion == release?.version
            val description = stringResource(
                when (entry.id) {
                    LinuxRuntimeInstaller.DISTRO_UBUNTU -> R.string.wizard_distro_droiddeck_desc
                    LinuxRuntimeInstaller.DISTRO_DEBIAN -> R.string.wizard_distro_debian_desc
                    else -> R.string.wizard_distro_base_desc
                }
            )
            Row(
                Modifier.fillMaxWidth().testTag("wizard-distro-" + entry.id)
                    .clickable(role = Role.RadioButton, onClick = { onSelect(entry) })
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = chosen, onClick = { onSelect(entry) })
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(
                        listOfNotNull(
                            entry.name,
                            if (entry.recommended) stringResource(R.string.wizard_recommended) else null,
                        ).joinToString(" · "),
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        listOfNotNull(
                            description,
                            release?.version?.ifEmpty { null } ?: entry.version.ifEmpty { null },
                            if (release == null) stringResource(R.string.wizard_unavailable) else null,
                            if (installed) stringResource(R.string.wizard_installed_badge) else null,
                            if ((release?.size ?: 0L) > 0) formatGb(release!!.size) else null,
                        ).joinToString(" · "),
                        fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (entries.isEmpty() && error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
        }
        Button(onClick = onContinue, enabled = selectedId != null, modifier = Modifier.padding(top = 16.dp)) {
            Text(stringResource(R.string.wizard_continue))
        }
        TextButton(onClick = onClose, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.wizard_close))
        }
    }
}

@Composable
internal fun LinuxDesktopStep(
    desktops: List<com.droiddeck.launcher.runtime.DesktopChoice>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(stringResource(R.string.wizard_choose_desktop_title), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground)
        WizardChoice(
            tag = "wizard-desktop-none", selected = selectedId == "none",
            title = stringResource(R.string.wizard_desktop_none),
            hint = stringResource(R.string.wizard_desktop_none_hint),
        ) { onSelect("none") }
        desktops.forEach { desktop ->
            WizardChoice(
                tag = "wizard-desktop-" + desktop.id, selected = selectedId == desktop.id,
                title = desktop.name,
                hint = if (desktop.kind == "pack") stringResource(R.string.wizard_mode_with_desktop_hint)
                    else stringResource(R.string.wizard_desktop_apt_hint),
            ) { onSelect(desktop.id) }
        }
        Button(onClick = onContinue, enabled = selectedId != null, modifier = Modifier.padding(top = 16.dp)) {
            Text(stringResource(R.string.wizard_continue))
        }
        TextButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.common_back))
        }
    }
}

@Composable
internal fun LinuxDataStep(
    backupDone: Boolean,
    backupBusy: Boolean,
    backupError: String?,
    backupSkipped: Boolean,
    dataMode: String?,
    onCreateBackup: () -> Unit,
    onSkipBackup: () -> Unit,
    onMode: (String) -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(stringResource(R.string.wizard_data_title), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground)
        if (!backupDone && !backupSkipped) {
            Text(stringResource(R.string.wizard_backup_suggest), fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            if (backupError != null) {
                Text(backupError, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
            }
            Row(Modifier.padding(top = 8.dp)) {
                Button(onClick = onCreateBackup, enabled = !backupBusy, modifier = Modifier.testTag("wizard-backup-create")) {
                    Text(stringResource(R.string.wizard_backup_create))
                }
                TextButton(onClick = onSkipBackup, enabled = !backupBusy, modifier = Modifier.testTag("wizard-backup-skip")) {
                    Text(stringResource(R.string.wizard_backup_skip))
                }
            }
        } else if (backupDone) {
            Text(stringResource(R.string.wizard_backup_done), fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        WizardChoice(
            tag = "wizard-data-conserve", selected = dataMode == "conserve",
            title = stringResource(R.string.wizard_data_conserve),
            hint = stringResource(R.string.wizard_data_conserve_hint),
        ) { onMode("conserve") }
        WizardChoice(
            tag = "wizard-data-clean", selected = dataMode == "clean",
            title = stringResource(R.string.wizard_data_clean),
            hint = stringResource(R.string.wizard_data_clean_hint),
        ) { onMode("clean") }
        Button(onClick = onContinue, enabled = dataMode != null, modifier = Modifier.padding(top = 16.dp)) {
            Text(stringResource(R.string.wizard_continue))
        }
        TextButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.common_back))
        }
    }
}

@Composable
private fun WizardChoice(tag: String, selected: Boolean, title: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().testTag(tag).clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Text(hint, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
