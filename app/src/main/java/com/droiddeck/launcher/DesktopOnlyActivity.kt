package com.droiddeck.launcher

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droiddeck.launcher.core.CpuCores
import com.droiddeck.launcher.runtime.LinuxArchives
import com.droiddeck.launcher.files.AllFilesAccess
import com.droiddeck.launcher.gpu.FrameGen
import com.droiddeck.launcher.runtime.DesktopCatalog
import com.droiddeck.launcher.runtime.LinuxRuntime
import com.droiddeck.launcher.runtime.LinuxRuntimeInstaller
import com.droiddeck.launcher.session.GpuClockPin
import com.droiddeck.launcher.session.NpuScalingFilter
import com.droiddeck.launcher.session.SessionDisplay
import com.droiddeck.launcher.session.SessionHdr
import com.droiddeck.launcher.session.SessionPipController
import com.droiddeck.launcher.session.SessionPrefs
import com.droiddeck.launcher.session.SessionService
import com.droiddeck.launcher.session.SessionState
import com.droiddeck.launcher.session.VramCap
import com.droiddeck.launcher.ui.ChoiceRow
import com.droiddeck.launcher.ui.DroidDeckTheme
import com.droiddeck.launcher.ui.ModeSettings
import com.droiddeck.launcher.ui.LocalNarrowPane
import com.droiddeck.launcher.ui.ModeSettingsActions
import com.droiddeck.launcher.ui.ModeSheetRows
import com.droiddeck.launcher.ui.MultiRow
import com.droiddeck.launcher.ui.GpuDriversActions
import com.droiddeck.launcher.ui.GpuDriversBody
import com.droiddeck.launcher.ui.GpuDriversState
import com.droiddeck.launcher.ui.SheetTab
import com.droiddeck.launcher.ui.LinkRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.droiddeck.launcher.ui.NarrowPaneWidth
import com.droiddeck.launcher.ui.SettingsGroup
import com.droiddeck.launcher.ui.SettingsRow
import com.droiddeck.launcher.ui.SheetExtras
import com.droiddeck.launcher.ui.ToggleRow
import com.droiddeck.launcher.ui.rememberMenuHost
import com.droiddeck.launcher.ui.modeSheetTabs
import com.droiddeck.launcher.ui.sheetTabLabel
import com.droiddeck.launcher.wayland.HdrSupport

private enum class WzPhase { CHECKING, READY, RUNNING, DONE, ERROR, CANCELLED }

class DesktopOnlyActivity : ComponentActivity() {
    private var showSettings by mutableStateOf(false)
    private var showWizard by mutableStateOf(false)
    private var runtimeInstalled by mutableStateOf(false)
    private var desktopInstalled by mutableStateOf(false)
    private var desktopInterrupted by mutableStateOf(false)
    private var wzPhase by mutableStateOf(WzPhase.CHECKING)
    private var wzStage by mutableStateOf("")
    private var wzPercent by mutableIntStateOf(-1)
    private var wzStep by mutableStateOf("")
    private var wzError by mutableStateOf<String?>(null)
    private var wzRuntimeSize by mutableStateOf(0L)
    private var wzDesktopSize by mutableStateOf(0L)
    private var wzFreeBytes by mutableStateOf(0L)
    private var wzOnline by mutableStateOf(false)
    private var wzCancelling by mutableStateOf(false)
    private var wzRuntimeDone by mutableStateOf(false)
    private var wzDesktopDone by mutableStateOf(false)
    private var wzDownloaded by mutableStateOf(0L)
    private var wzSpeed by mutableStateOf(0L)
    private var wzTotal by mutableStateOf(0L)
    private var wzDownloading by mutableStateOf(false)
    @Volatile private var sampleTime = 0L
    @Volatile private var sampleBytes = 0L
    @Volatile private var speedEma = 0.0
    @Volatile private var installRunning = false
    @Volatile private var cancelToken: com.droiddeck.launcher.core.Downloader.Cancellation? = null
    private var showStorage by mutableStateOf(false)
    private val driversMenu by lazy { DriverMenus(this, Handler(android.os.Looper.getMainLooper())) }
    private val pickLinuxDriver = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) com.droiddeck.launcher.files.InAppFilePicker.pickedUri(r.data)?.let { driversMenu.importDriver(it, linux = true) }
    }
    private val pickAndroidDriver = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) com.droiddeck.launcher.files.InAppFilePicker.pickedUri(r.data)?.let { driversMenu.importDriver(it, linux = false) }
    }
    private val pickAnyDriver = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) com.droiddeck.launcher.files.InAppFilePicker.pickedUri(r.data)?.let { driversMenu.importDriver(it, linux = null) }
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        com.droiddeck.launcher.core.AppLanguage.applyTo(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = SessionPrefs.orientation(this)
        refreshStatus()
        setContent {
            DroidDeckTheme {
                if (showSettings) {
                    DesktopSettingsScreen(onBack = { showSettings = false }, drivers = driversMenu, pickLinuxDriver = pickLinuxDriver, pickAndroidDriver = pickAndroidDriver, pickAnyDriver = pickAnyDriver)
                } else if (showWizard) {
                    DesktopWizardScreen(
                        phase = wzPhase, stage = wzStage, percent = wzPercent, step = wzStep, error = wzError,
                        runtimeSize = wzRuntimeSize, desktopSize = wzDesktopSize, freeBytes = wzFreeBytes,
                        online = wzOnline, runtimeDone = wzRuntimeDone, desktopDone = wzDesktopDone,
                        cancelling = wzCancelling,
                        downloading = wzDownloading, downloadedBytes = wzDownloaded,
                        totalBytes = wzTotal, speedBytes = wzSpeed,
                        onInstall = { runWizardInstall() },
                        onCancelInstall = { cancelWizardInstall() },
                        onRetry = { startWizardCheck() },
                        onOpenDesktop = { openDesktop() },
                        onClose = { showWizard = false; refreshStatus() },
                    )
                } else {
                    DesktopOnlyScreen(
                        runtimeInstalled = runtimeInstalled, desktopInstalled = desktopInstalled,
                        desktopInterrupted = desktopInterrupted,
                        onPrimary = { if (runtimeInstalled && desktopInstalled) openDesktop() else openWizard() },
                        onSettings = { showSettings = true },
                        onStorage = { showStorage = true },
                        onFiles = { openFiles() },
                    )
                }
                if (showStorage) StorageDialog { showStorage = false }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        runtimeInstalled = LinuxRuntime.isInstalled(this)
        desktopInstalled = DesktopCatalog.desktopInstalled(this)
        desktopInterrupted = !desktopInstalled &&
            DesktopCatalog.interrupted(this).any { it.id == DesktopCatalog.DESKTOP_ID }
    }

    private fun openFiles() {
        val attempts = listOf(
            packageManager.getLaunchIntentForPackage("com.google.android.documentsui"),
            Intent(Intent.ACTION_VIEW).apply { data = Uri.parse("content://com.android.externalstorage.documents/root/primary") },
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER),
        )
        for (intent in attempts) {
            if (intent != null && runCatching { startActivity(intent) }.isSuccess) return
        }
    }

    private fun openDesktop() {
        startActivity(
            Intent(this, SessionActivity::class.java)
                .putExtra(SessionService.EXTRA_MODE, SessionService.MODE_DESKTOP)
        )
    }

    private fun openWizard() {
        showWizard = true
        startWizardCheck()
    }

    private fun startWizardCheck() {
        wzPhase = WzPhase.CHECKING
        wzError = null
        wzStage = ""
        wzPercent = -1
        wzCancelling = false
        wzRuntimeDone = runtimeInstalled
        wzDesktopDone = desktopInstalled
        Thread({
            val release = runCatching { LinuxRuntimeInstaller.fetchRelease() }.getOrNull()
            val entrySize = DesktopCatalog.desktopEntry(this).size
            val online = isOnline()
            val free = runCatching { android.os.StatFs(filesDir.path).availableBytes }.getOrDefault(0L)
            runOnUiThread {
                wzRuntimeSize = release?.size ?: 0L
                wzDesktopSize = entrySize
                wzOnline = online
                wzFreeBytes = free
                wzPhase = WzPhase.READY
                if (release == null) {
                    wzError = LinuxRuntimeInstaller.catalogError() ?: getString(R.string.user_apps_download_failed)
                }
            }
        }, "wizard-check").start()
    }

    private fun listenerFor(): LinuxRuntimeInstaller.ProgressListener =
        object : LinuxRuntimeInstaller.ProgressListener {
            override fun onProgress(stage: String, percent: Int) =
                onProgress(LinuxRuntimeInstaller.Step.OTHER, stage, percent)

            override fun onProgress(step: LinuxRuntimeInstaller.Step, stage: String, percent: Int) {
                runOnUiThread {
                    wzStage = stage
                    wzPercent = percent
                    wzDownloading = step == LinuxRuntimeInstaller.Step.DOWNLOADING
                    if (wzDownloading) {
                        val total = if (wzStep == "runtime") wzRuntimeSize else wzDesktopSize
                        wzTotal = total
                        if (total > 0 && percent >= 0) {
                            val done = total * percent / 100
                            wzDownloaded = done
                            val now = System.currentTimeMillis()
                            val dt = now - sampleTime
                            if (sampleTime > 0 && dt >= 250 && done >= sampleBytes) {
                                val instant = (done - sampleBytes) * 1000.0 / dt
                                speedEma = if (speedEma == 0.0) instant else speedEma * 0.7 + instant * 0.3
                                wzSpeed = speedEma.toLong()
                                sampleTime = now
                                sampleBytes = done
                            } else if (sampleTime == 0L) {
                                sampleTime = now
                                sampleBytes = done
                            }
                        }
                    }
                }
            }
        }

    private fun runWizardInstall() {
        if (installRunning || LinuxRuntimeInstaller.isBusy()) return
        installRunning = true
        wzPhase = WzPhase.RUNNING
        wzError = null
        wzStage = ""
        wzPercent = -1
        wzCancelling = false
        wzDownloaded = 0L
        wzSpeed = 0L
        wzTotal = 0L
        wzDownloading = false
        sampleTime = 0L
        sampleBytes = 0L
        speedEma = 0.0
        val token = com.droiddeck.launcher.core.Downloader.Cancellation()
        cancelToken = token
        Thread({
            var problem: String? = null
            var cancelled = false
            try {
                if (!LinuxRuntime.isInstalled(this)) {
                    runOnUiThread { wzStep = "runtime" }
                    val release = LinuxRuntimeInstaller.fetchRelease()
                    problem = if (release == null) {
                        LinuxRuntimeInstaller.catalogError()
                    } else {
                        val ok = LinuxRuntimeInstaller.install(this, release, listenerFor())
                        if (ok) null else LinuxRuntimeInstaller.installError()
                    }
                    if (problem == null) runOnUiThread { wzRuntimeDone = true }
                }
                if (problem == null && !DesktopCatalog.desktopInstalled(this)) {
                    runOnUiThread {
                        wzStep = "desktop"; wzPercent = -1; wzDownloaded = 0L; wzSpeed = 0L
                        sampleTime = 0L; sampleBytes = 0L; speedEma = 0.0
                    }
                    problem = DesktopCatalog.install(this, DesktopCatalog.desktopEntry(this), token, listenerFor())
                    cancelled = token.getAsBoolean()
                    if (problem == null) runOnUiThread { wzDesktopDone = true }
                }
            } catch (e: Exception) {
                problem = e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                installRunning = false
                cancelToken = null
                refreshStatus()
                wzRuntimeDone = runtimeInstalled
                wzDesktopDone = desktopInstalled
                when {
                    cancelled -> wzPhase = WzPhase.CANCELLED
                    problem != null -> {
                        wzPhase = WzPhase.ERROR
                        wzError = problem
                    }
                    else -> wzPhase = WzPhase.DONE
                }
            }
        }, "wizard-install").start()
    }

    private fun cancelWizardInstall() {
        wzCancelling = true
        cancelToken?.cancel()
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

@Composable
private fun StatusRow(label: String, state: String, ok: Boolean) {
    Row(
        modifier = Modifier.padding(top = 12.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onBackground)
        Text(
            state,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DesktopOnlyScreen(
    runtimeInstalled: Boolean, desktopInstalled: Boolean, desktopInterrupted: Boolean,
    onPrimary: () -> Unit, onSettings: () -> Unit, onStorage: () -> Unit, onFiles: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("LinuxDesk", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
            StatusRow(
                stringResource(R.string.home_linux_row),
                stringResource(if (runtimeInstalled) R.string.status_installed else R.string.status_not_installed),
                runtimeInstalled,
            )
            StatusRow(
                stringResource(R.string.home_desktop_row),
                stringResource(
                    when {
                        desktopInstalled -> R.string.status_installed
                        desktopInterrupted -> R.string.status_interrupted
                        else -> R.string.status_not_installed
                    }
                ),
                desktopInstalled,
            )
        }
        val primary = when {
            runtimeInstalled && desktopInstalled -> stringResource(R.string.home_open_desktop)
            desktopInterrupted -> stringResource(R.string.home_continue_install)
            !runtimeInstalled -> stringResource(R.string.home_install_all)
            else -> stringResource(R.string.home_install_desktop)
        }
        Button(onClick = onPrimary, modifier = Modifier.padding(top = 24.dp)) {
            Text(primary)
        }
        OutlinedButton(onClick = onSettings, modifier = Modifier.padding(top = 12.dp)) {
            Text(stringResource(R.string.rail_setup))
        }
        var showMore by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { showMore = !showMore }, modifier = Modifier.padding(top = 12.dp)) {
            Text(stringResource(R.string.home_more_options))
        }
        if (showMore) {
            OutlinedButton(onClick = onStorage, modifier = Modifier.padding(top = 12.dp)) {
                Text(stringResource(R.string.home_storage))
            }
            OutlinedButton(onClick = onFiles, modifier = Modifier.padding(top = 12.dp)) {
                Text(stringResource(R.string.home_files))
            }
        }
    }
}

private fun folderSizeBytes(dir: java.io.File): Long =
    dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

@Composable
private fun StorageDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val runtimeLabel = stringResource(R.string.storage_runtime)
    val archivesLabel = stringResource(R.string.storage_archives)
    val cacheLabel = stringResource(R.string.storage_cache)
    val totalLabel = stringResource(R.string.storage_total)
    var rows by remember { mutableStateOf<List<Pair<String, Long>>?>(null) }
    LaunchedEffect(Unit) {
        rows = withContext(Dispatchers.IO) {
            val runtime = runCatching { folderSizeBytes(com.droiddeck.launcher.runtime.LinuxRuntime.rootDir(context)) }.getOrDefault(0L)
            val archives = runCatching { folderSizeBytes(com.droiddeck.launcher.runtime.LinuxArchives.storageRoot(context)) }.getOrDefault(0L)
            val cache = runCatching { folderSizeBytes(context.cacheDir) }.getOrDefault(0L)
            listOf(runtimeLabel to runtime, archivesLabel to archives, cacheLabel to cache, totalLabel to runtime + archives + cache)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.storage_title)) },
        text = {
            Column {
                val current = rows
                if (current == null) Text(stringResource(R.string.storage_computing))
                else current.forEach { (label, bytes) ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label)
                        Text(formatBytes(bytes))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        },
    )
}

private fun formatGb(bytes: Long): String =
    String.format(java.util.Locale.US, "%.1f GB", bytes / 1_073_741_824.0)

private fun formatBytes(bytes: Long): String = when {
    bytes < 1_024L -> "$bytes B"
    bytes < 1_048_576L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1_073_741_824L -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1_048_576.0)
    else -> String.format(java.util.Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
}

@Composable
private fun DesktopWizardScreen(
    phase: WzPhase, stage: String, percent: Int, step: String, error: String?,
    runtimeSize: Long, desktopSize: Long, freeBytes: Long, online: Boolean,
    runtimeDone: Boolean, desktopDone: Boolean, cancelling: Boolean,
    downloading: Boolean, downloadedBytes: Long, totalBytes: Long, speedBytes: Long,
    onInstall: () -> Unit, onCancelInstall: () -> Unit, onRetry: () -> Unit,
    onOpenDesktop: () -> Unit, onClose: () -> Unit,
) {
    androidx.activity.compose.BackHandler(enabled = phase != WzPhase.RUNNING) { onClose() }
    val neededBytes = runtimeSize + desktopSize + 4L * 1_073_741_824L
    val spaceOk = neededBytes > 0 && freeBytes >= neededBytes
    val canInstall = phase == WzPhase.READY && online && spaceOk && error == null
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.wizard_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 12.dp),
        )
        Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            StatusRow(
                stringResource(R.string.home_linux_row),
                stringResource(
                    when {
                        runtimeDone -> R.string.status_installed
                        phase == WzPhase.RUNNING && step == "runtime" -> R.string.status_installing
                        else -> R.string.status_not_installed
                    }
                ),
                runtimeDone,
            )
            StatusRow(
                stringResource(R.string.home_desktop_row),
                stringResource(
                    when {
                        desktopDone -> R.string.status_installed
                        phase == WzPhase.RUNNING && step == "desktop" -> R.string.status_installing
                        else -> R.string.status_not_installed
                    }
                ),
                desktopDone,
            )
        }
        when (phase) {
            WzPhase.CHECKING -> {
                CircularProgressIndicator(modifier = Modifier.padding(top = 32.dp))
                Text(
                    stringResource(R.string.wizard_checking),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            WzPhase.READY -> {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
                    Text(
                        (if (online) "✓ " else "✕ ") + stringResource(R.string.wizard_requirement_network),
                        color = if (online) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.error,
                    )
                    Text(
                        (if (spaceOk) "✓ " else "✕ ") + stringResource(R.string.wizard_requirement_space) +
                            ": " + formatGb(freeBytes),
                        color = if (spaceOk) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (neededBytes > 0) {
                        Text(
                            stringResource(R.string.wizard_space_needed, neededBytes / 1_073_741_824.0),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (error != null) {
                        Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                Button(onClick = onInstall, enabled = canInstall, modifier = Modifier.padding(top = 24.dp)) {
                    Text(stringResource(R.string.wizard_install_button))
                }
                TextButton(onClick = onClose, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.wizard_close))
                }
            }
            WzPhase.RUNNING -> {
                Text(
                    stringResource(if (step == "runtime") R.string.wizard_installing_runtime else R.string.wizard_installing_desktop),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 24.dp),
                )
                if (stage.isNotEmpty()) {
                    Text(stage, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
                if (percent >= 0) {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    )
                    Text("$percent%", color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 8.dp))
                    if (downloading && totalBytes > 0) {
                        Text(
                            stringResource(R.string.wizard_download_status, formatBytes(downloadedBytes), formatBytes(totalBytes), formatBytes(speedBytes)),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                } else {
                    androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
                }
                Text(
                    stringResource(R.string.wizard_resume_note),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (step == "desktop") {
                    OutlinedButton(onClick = onCancelInstall, enabled = !cancelling, modifier = Modifier.padding(top = 16.dp)) {
                        Text(stringResource(if (cancelling) R.string.wizard_cancelling else R.string.wizard_cancel))
                    }
                }
            }
            WzPhase.DONE -> {
                Text(
                    stringResource(R.string.wizard_done),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 24.dp),
                )
                Button(onClick = onOpenDesktop, modifier = Modifier.padding(top = 16.dp)) {
                    Text(stringResource(R.string.wizard_open_desktop))
                }
                TextButton(onClick = onClose, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.wizard_close))
                }
            }
            WzPhase.ERROR -> {
                Text(error ?: "", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 24.dp))
                Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) {
                    Text(stringResource(R.string.wizard_retry))
                }
                TextButton(onClick = onClose, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.wizard_close))
                }
            }
            WzPhase.CANCELLED -> {
                Text(
                    stringResource(R.string.wizard_cancelled_note),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 24.dp),
                )
                Button(onClick = onInstall, modifier = Modifier.padding(top = 16.dp)) {
                    Text(stringResource(R.string.wizard_install_button))
                }
                TextButton(onClick = onClose, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.wizard_close))
                }
            }
        }
    }
}


private fun copyUriToCache(context: android.content.Context, uri: android.net.Uri, action: String): java.io.File? {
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
    val target = java.io.File(context.cacheDir, "picked-$action-${System.currentTimeMillis()}.$ext")
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { out -> input.copyTo(out) }
        } ?: return null
        target
    }.getOrNull()
}

@Composable
private fun LinuxSettingsSection() {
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
            }
        }
        for (file in desktopFiles) {
            SettingsRow(file.name, formatGb(file.length())) {
                TextButton(onClick = { runOp { p -> LinuxArchives.installDesktopFile(context, file, p) } }, enabled = !busy) {
                    Text(stringResource(R.string.wizard_install_button))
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

private const val PERF_TAB = "desktop-performance"
private const val LINUX_TAB = "desktop-linux"

@Composable
private fun DesktopSettingsScreen(
    onBack: () -> Unit, drivers: DriverMenus,
    pickLinuxDriver: androidx.activity.result.ActivityResultLauncher<Intent>,
    pickAndroidDriver: androidx.activity.result.ActivityResultLauncher<Intent>,
    pickAnyDriver: androidx.activity.result.ActivityResultLauncher<Intent>,
) {
    val context = LocalContext.current
    val mode = SessionService.MODE_DESKTOP
    var tab by rememberSaveable { mutableStateOf(modeSheetTabs(steam = false).first()) }
    val panel = remember { SessionDisplay.panelSize(context) }

    var resolution by remember { mutableStateOf(SessionPrefs.resolutionStored(context, mode, panel, false)) }
    var resolutionPortrait by remember { mutableStateOf(SessionPrefs.resolutionStored(context, mode, panel, true)) }
    var hdrOn by remember { mutableStateOf(SessionPrefs.hdr(context, mode)) }
    val hdrReason = remember { HdrSupport.blocked(context) }
    val hdrDisplay = remember { HdrSupport.probe(context).reason == null }
    var zeroCopyOn by remember { mutableStateOf(SessionPrefs.zeroCopy(context, mode)) }
    var upscaler by remember { mutableIntStateOf(SessionPrefs.upscaler(context)) }
    var upscaleSharpness by remember { mutableIntStateOf(SessionPrefs.upscaleSharpness(context)) }
    var upscaleFrameGenOrder by remember { mutableIntStateOf(SessionPrefs.upscaleFrameGenOrder(context)) }
    var touchMode by remember { mutableStateOf(SessionPrefs.touchMode(context)) }
    var orientation by remember { mutableStateOf(SessionPrefs.orientation(context)) }
    var pen by remember { mutableStateOf(SessionPrefs.pen(context).takeIf { SessionPrefs.penSeen(context) }) }
    var suspendPolicy by remember { mutableStateOf(SessionPrefs.suspendPolicy(context, mode)) }
    var adaptiveDelay by remember { mutableIntStateOf(SessionPrefs.adaptiveSuspendDelaySeconds(context)) }
    var adaptiveLowMemory by remember { mutableStateOf(SessionPrefs.adaptiveSuspendOnLowMemory(context)) }
    val snapshotsOn = remember { SessionPrefs.sessionSnapshots(context) }
    var diskSpill by remember { mutableStateOf(SessionPrefs.diskSpill(context)) }
    var pipAutoEnter by remember { mutableStateOf(SessionPrefs.pipAutoEnter(context)) }
    var backHold by remember { mutableStateOf(SessionPrefs.backHold(context)) }
    var backActionsInverted by remember { mutableStateOf(SessionPrefs.backActionsInverted(context)) }
    var unfoldedControlsWithController by remember { mutableStateOf(SessionPrefs.unfoldedControlsWithController(context)) }
    var pictureLandscape by remember { mutableStateOf(SessionPrefs.picturePosition(context, portrait = false)) }
    var picturePortrait by remember { mutableStateOf(SessionPrefs.picturePosition(context, portrait = true)) }
    var forceSoftware by remember { mutableStateOf(com.droiddeck.launcher.runtime.DesktopCompositor.forceSoftware(context)) }
    val forceSoftwareConflicted = remember { com.droiddeck.launcher.runtime.DesktopCompositor.conflicted(context) }
    val desktopInstalled = remember { DesktopCatalog.desktopInstalled(context) }
    var forceSsbs by remember { mutableStateOf(SessionPrefs.forceSsbs(context)) }

    var gpuDrivers by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { drivers.refreshPairs() }
        gpuDrivers = runCatching { drivers.summary() }.getOrNull()
    }
    var gpuState by remember { mutableStateOf<GpuDriversState?>(null) }
    var gpuRefresh by remember { mutableStateOf(0) }
    val gpuFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var showDrivers by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(tab, gpuRefresh, showDrivers) {
        if (tab == SheetTab.DISPLAY || showDrivers) {
            gpuState = withContext(Dispatchers.IO) { runCatching { drivers.state() }.getOrNull() }
            gpuDrivers = runCatching { drivers.summary() }.getOrNull()
        }
    }
    val gpuActions = GpuDriversActions(
        onAuto = { on -> drivers.setMode(on); gpuRefresh++ },
        onPair = { key -> drivers.selectPair(key); gpuRefresh++ },
        onPairUpdate = { key -> drivers.updatePair(key); gpuRefresh++ },
        onRefresh = { gpuRefresh++ },
        onSelectLinux = { id -> drivers.selectDriver(id, linux = true); gpuRefresh++ },
        onSelectAndroid = { id -> drivers.selectDriver(id, linux = false); gpuRefresh++ },
        onRemoveLinux = { id -> drivers.deleteDriver(id, linux = true); gpuRefresh++ },
        onRemoveAndroid = { id -> drivers.deleteDriver(id, linux = false); gpuRefresh++ },
        onDownloadDriver = { name -> drivers.downloadReleaseDriver(name); gpuRefresh++ },
        onImportLinux = { pickLinuxDriver.launch(com.droiddeck.launcher.files.InAppFilePicker.buildIntent(context, listOf("zip"), context.getString(R.string.drivers_pick_linux))) },
        onImportAndroid = { pickAndroidDriver.launch(com.droiddeck.launcher.files.InAppFilePicker.buildIntent(context, listOf("zip"), context.getString(R.string.drivers_pick_android))) },
        onImportZip = { pickAnyDriver.launch(com.droiddeck.launcher.files.InAppFilePicker.buildIntent(context, listOf("zip"), context.getString(R.string.drivers_pick_any))) },
        onRestoreBundled = { com.droiddeck.launcher.gpu.TurnipDriver(context).restoreBundled(); drivers.refreshDrivers(); gpuRefresh++ },
        onMode = { m -> drivers.chooseMode(m); gpuRefresh++ },
        onRestart = { drivers.restartApp() },
    )

    val perfHost = rememberMenuHost()
    var gameCores by remember { mutableStateOf(CpuCores.parse(SessionPrefs.gameCpus(context)).ifEmpty { CpuCores.all.toSet() }) }
    var paceCores by remember { mutableStateOf(SessionPrefs.paceCores(context)) }
    var tuSysmem by remember { mutableStateOf(SessionPrefs.tuSysmem(context)) }
    var zinkLazy by remember { mutableStateOf(SessionPrefs.zinkLazy(context)) }
    var glThread by remember { mutableStateOf(SessionPrefs.glThread(context)) }
    var noGlError by remember { mutableStateOf(SessionPrefs.noGlError(context)) }
    var noXalia by remember { mutableStateOf(SessionPrefs.noXalia(context)) }
    var fastSync by remember { mutableStateOf(SessionPrefs.fastSync(context)) }
    var syncFallback by remember { mutableStateOf(SessionPrefs.syncFallback(context)) }
    var fsyncFirst by remember { mutableStateOf(SessionPrefs.fsyncFirst(context)) }
    var gamescopeRealtime by remember { mutableStateOf(SessionPrefs.gamescopeRealtime(context)) }
    var gpuClockPin by remember { mutableStateOf(SessionPrefs.gpuClockPin(context)) }
    var desktopAsUser by remember { mutableStateOf(SessionPrefs.desktopAsUser(context)) }
    var cursorComposite by remember { mutableStateOf(SessionPrefs.cursorComposite(context)) }
    var guestHostname by remember { mutableStateOf(SessionPrefs.guestHostname(context)) }
    var hostnameDraft by remember { mutableStateOf(guestHostname) }
    var graphicsMemoryLimit by remember { mutableIntStateOf(SessionPrefs.graphicsMemoryLimitMb(context)) }
    val totalRamMb = remember {
        val info = android.app.ActivityManager.MemoryInfo()
        context.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(info)
        info.totalMem shr 20
    }
    val nativeDesktopAvailable = remember { com.droiddeck.launcher.runtime.NativeGuest.nextSession(context) }
    val coreItems = remember { CpuCores.all.map { c -> c to "cpu$c" + (CpuCores.maxGhz(c)?.let { String.format(java.util.Locale.US, " · %.1f GHz", it) } ?: "") } }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      CompositionLocalProvider(LocalNarrowPane provides (maxWidth < NarrowPaneWidth)) {
    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.common_back))
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (t in modeSheetTabs(steam = false)) {
                FilterChip(
                    selected = tab == t,
                    onClick = { tab = t },
                    label = { Text(sheetTabLabel(t)) },
                )
            }
            FilterChip(
                selected = tab == PERF_TAB,
                onClick = { tab = PERF_TAB },
                label = { Text(stringResource(R.string.setup_performance_advanced)) },
            )
            FilterChip(
                selected = tab == LINUX_TAB,
                onClick = { tab = LINUX_TAB },
                label = { Text(stringResource(R.string.linux_tab)) },
            )
            FilterChip(
                selected = tab == SheetTab.DEVELOPER,
                onClick = { tab = SheetTab.DEVELOPER },
                label = { Text(stringResource(R.string.settings_developer)) },
            )
        }
        if (showDrivers) {
            Column(modifier = Modifier.fillMaxSize()) {
                TextButton(onClick = { showDrivers = false }) { Text(stringResource(R.string.common_back)) }
                val gpu = gpuState
                if (gpu == null) Text(stringResource(R.string.storage_computing), modifier = Modifier.padding(16.dp))
                else GpuDriversBody(gpu, gpuActions, true, gpuFocus, emptyMap(), onOpenSlot = { _, _ -> })
            }
        } else {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (tab == PERF_TAB) {
                SettingsGroup(stringResource(R.string.setup_performance_cpu)) {
                    MultiRow(
                        perfHost, "gameCores", stringResource(R.string.perf_game_cores),
                        stringResource(R.string.perf_game_cores_hint), coreItems, gameCores,
                    ) { core, on ->
                        gameCores = if (on) gameCores + core else gameCores - core
                        SessionPrefs.setGameCpus(context, CpuCores.format(gameCores))
                    }
                }
                SettingsGroup(stringResource(R.string.setup_performance_graphics), key = "performance-gpu") {
                    ToggleRow(
                        perfHost, "paceCores", stringResource(R.string.perf_pace_cores),
                        stringResource(R.string.perf_pace_cores_hint), paceCores,
                    ) { on -> SessionPrefs.setPaceCores(context, on); paceCores = on }
                    if (GpuClockPin.supported) ToggleRow(
                        perfHost, "gpuclock", stringResource(R.string.perf_gpuclock), null, gpuClockPin,
                    ) { on -> SessionPrefs.setGpuClockPin(context, on); gpuClockPin = on }
                    val memChoices = VramCap.choices(totalRamMb).let { if (graphicsMemoryLimit in it) it else it + graphicsMemoryLimit }
                    ChoiceRow(
                        perfHost, "graphics-memory-limit", stringResource(R.string.perf_graphics_memory_limit),
                        stringResource(R.string.perf_graphics_memory_limit_hint),
                        memChoices.map { mb ->
                            mb to if (mb == VramCap.OFF) stringResource(R.string.game_env_off) else stringResource(R.string.perf_graphics_memory_gb, mb / 1024)
                        },
                        graphicsMemoryLimit,
                    ) { mb -> SessionPrefs.setGraphicsMemoryLimitMb(context, mb); graphicsMemoryLimit = mb }
                }
                SettingsGroup(stringResource(R.string.perf_client_ui)) {
                    ToggleRow(
                        perfHost, "glthread", stringResource(R.string.perf_glthread),
                        stringResource(R.string.perf_glthread_hint), glThread,
                    ) { on -> SessionPrefs.setGlThread(context, on); glThread = on }
                    ToggleRow(
                        perfHost, "zink", stringResource(R.string.perf_zink),
                        stringResource(R.string.perf_zink_hint), zinkLazy,
                    ) { on -> SessionPrefs.setZinkLazy(context, on); zinkLazy = on }
                    ToggleRow(
                        perfHost, "noglerror", stringResource(R.string.perf_noglerror),
                        stringResource(R.string.perf_noglerror_hint), noGlError,
                    ) { on -> SessionPrefs.setNoGlError(context, on); noGlError = on }
                    ToggleRow(
                        perfHost, "gsrealtime", stringResource(R.string.perf_gsrealtime),
                        stringResource(R.string.perf_gsrealtime_hint), gamescopeRealtime,
                    ) { on -> SessionPrefs.setGamescopeRealtime(context, on); gamescopeRealtime = on }
                }
                SettingsGroup(stringResource(R.string.perf_fixes)) {
                    ToggleRow(
                        perfHost, "sysmem", stringResource(R.string.perf_sysmem),
                        stringResource(R.string.perf_sysmem_hint), tuSysmem,
                    ) { on -> SessionPrefs.setTuSysmem(context, on); tuSysmem = on }
                    ToggleRow(
                        perfHost, "xalia", stringResource(R.string.perf_xalia),
                        stringResource(R.string.perf_xalia_hint), noXalia,
                    ) { on -> SessionPrefs.setNoXalia(context, on); noXalia = on }
                    ToggleRow(
                        perfHost, "syncfallback", stringResource(R.string.perf_esync),
                        stringResource(R.string.perf_esync_hint), syncFallback,
                    ) { on -> SessionPrefs.setSyncFallback(context, on); syncFallback = on }
                    ToggleRow(
                        perfHost, "fsyncfirst", stringResource(R.string.perf_fsync),
                        stringResource(R.string.perf_fsync_hint), fsyncFirst,
                    ) { on -> SessionPrefs.setFsyncFirst(context, on); fsyncFirst = on }
                    ToggleRow(
                        perfHost, "fastsync", stringResource(R.string.perf_fastsync),
                        stringResource(R.string.perf_fastsync_hint), fastSync,
                    ) { on -> SessionPrefs.setFastSync(context, on); fastSync = on }
                    ToggleRow(
                        perfHost, "cursorcomposite", stringResource(R.string.perf_cursor_composite),
                        stringResource(R.string.perf_cursor_composite_hint), cursorComposite,
                    ) { on -> SessionPrefs.setCursorComposite(context, on); cursorComposite = on }
                }
                SettingsGroup(stringResource(R.string.perf_identity)) {
                    val hostnameValid = SessionPrefs.validGuestHostname(hostnameDraft) != null
                    SettingsRow(
                        stringResource(R.string.perf_hostname),
                        if (hostnameValid || hostnameDraft.isBlank()) stringResource(R.string.perf_hostname_hint, SessionPrefs.DEFAULT_GUEST_HOSTNAME)
                        else stringResource(R.string.perf_hostname_invalid),
                    ) {
                        OutlinedTextField(
                            hostnameDraft, { v ->
                                hostnameDraft = v.take(63)
                                if (hostnameDraft.isBlank() || SessionPrefs.validGuestHostname(hostnameDraft) != null) {
                                    SessionPrefs.setGuestHostname(context, hostnameDraft)
                                    guestHostname = hostnameDraft
                                }
                            },
                            singleLine = true, isError = !hostnameValid && hostnameDraft.isNotBlank(),
                            placeholder = { Text(SessionPrefs.DEFAULT_GUEST_HOSTNAME) },
                            modifier = Modifier.width(220.dp),
                        )
                    }
                    ToggleRow(
                        perfHost, "desktopasuser", stringResource(R.string.perf_desktop_as_user),
                        stringResource(R.string.perf_desktop_as_user_hint),
                        desktopAsUser && nativeDesktopAvailable, enabled = nativeDesktopAvailable,
                    ) { on -> SessionPrefs.setDesktopAsUser(context, on); desktopAsUser = on }
                }
            } else if (tab == LINUX_TAB) {
                LinuxSettingsSection()
            } else if (tab == SheetTab.DEVELOPER) {
                SettingsGroup(stringResource(R.string.settings_developer)) {
                    SettingsRow(stringResource(R.string.dev_system_options), stringResource(R.string.dev_system_options_hint)) {
                        Button(onClick = {
                            val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                            if (runCatching { context.startActivity(intent) }.isFailure)
                                context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                        }) { Text(stringResource(R.string.store_open)) }
                    }
                    SettingsRow(stringResource(R.string.dev_restart_app), null) {
                        Button(onClick = { (context as? android.app.Activity)?.recreate() }) { Text(stringResource(R.string.store_open)) }
                    }
                }
            } else {
                ModeSheetRows(
                    ModeSettings(
                        mode = mode, resolution = resolution, resolutionPortrait = resolutionPortrait,
                        panelSize = panel, hdr = hdrOn, hdrReason = hdrReason, hdrDisplay = hdrDisplay,
                        zeroCopy = zeroCopyOn, upscaler = upscaler, upscaleSharpness = upscaleSharpness,
                        upscaleFrameGenOrder = upscaleFrameGenOrder, frameGen = FrameGen.mode(context),
                        gpuDrivers = gpuDrivers, orientation = orientation, touchMode = touchMode, pen = pen, suspendPolicy = suspendPolicy,
                        snapshotsOn = snapshotsOn, adaptiveDelay = adaptiveDelay, adaptiveLowMemory = adaptiveLowMemory,
                        diskSpill = diskSpill, pipSupported = SessionPipController.supported(context),
                        pipAutoEnter = pipAutoEnter, oscMode = null, backHold = backHold,
                        backActionsInverted = backActionsInverted, directAudio = null, mic = null,
                        picturePositionLandscape = pictureLandscape, picturePositionPortrait = picturePortrait,
                        forceSoftwareRendering = if (desktopInstalled) forceSoftware else null,
                        forceSoftwareRenderingConflicted = forceSoftwareConflicted,
                        forceSsbs = forceSsbs,
                        unfoldedControlsWithController = unfoldedControlsWithController,
                        startupSession = SessionPrefs.STARTUP_DESKTOP,
                    ),
                    ModeSettingsActions(
                        onResolution = { value -> SessionPrefs.setResolutionChoice(context, mode, value); resolution = SessionPrefs.resolutionStored(context, mode, panel, false) },
                        onResolutionPortrait = { value -> SessionPrefs.setResolutionChoice(context, mode, value, portrait = true); resolutionPortrait = SessionPrefs.resolutionStored(context, mode, panel, true) },
                        onHdr = { on -> SessionHdr.set(context, mode, on); hdrOn = on },
                        onZeroCopy = { on ->
                            SessionPrefs.setZeroCopy(context, mode, on); zeroCopyOn = on
                            if (com.droiddeck.launcher.wayland.CompositorHost.isStarted && !SessionState.hdr &&
                                SessionPrefs.prefMode(SessionState.mode) == SessionPrefs.prefMode(mode))
                                com.droiddeck.launcher.wayland.WaylandCompositor.nativeSetZeroCopy(on)
                        },
                        onUpscaler = { m -> SessionPrefs.setUpscaler(context, m); upscaler = m; NpuScalingFilter.fetch(context, m) },
                        onUpscaleSharpness = { pct -> SessionPrefs.setUpscaleSharpness(context, pct); upscaleSharpness = pct },
                        onUpscaleFrameGenOrder = { order ->
                            SessionPrefs.setUpscaleFrameGenOrder(context, order)
                            upscaleFrameGenOrder = SessionPrefs.upscaleFrameGenOrder(context)
                            if (com.droiddeck.launcher.wayland.CompositorHost.isStarted)
                                com.droiddeck.launcher.wayland.WaylandCompositor.nativeSetUpscaleFrameGenOrder(upscaleFrameGenOrder)
                        },
                        onTouch = { t -> SessionPrefs.setTouchMode(context, t); touchMode = t },
                        onOrientation = { v -> SessionPrefs.setOrientation(context, v); orientation = v; (context as android.app.Activity).requestedOrientation = v },
                        onPen = { key, value -> SessionPrefs.setPenSetting(context, key, value); pen = SessionPrefs.pen(context) },
                        onPenPalm = { on -> SessionPrefs.setPenPalm(context, on); pen = SessionPrefs.pen(context) },
                        onAdaptiveDelay = { seconds -> SessionPrefs.setAdaptiveSuspendDelaySeconds(context, seconds); adaptiveDelay = seconds },
                        onAdaptiveLowMemory = { enabled -> SessionPrefs.setAdaptiveSuspendOnLowMemory(context, enabled); adaptiveLowMemory = enabled },
                        onSuspendPolicy = { policy ->
                            SessionPrefs.setSuspendPolicy(context, mode, policy)
                            suspendPolicy = policy
                            if (SessionPrefs.prefMode(SessionState.mode) == SessionPrefs.prefMode(mode)) SessionService.suspendPolicyChanged(context)
                        },
                        onDiskSpill = { on -> SessionPrefs.setDiskSpill(context, on); diskSpill = on },
                        onPipAutoEnter = { on -> SessionPrefs.setPipAutoEnter(context, on); pipAutoEnter = on },
                        onOsc = {},
                        onInputSettings = {},
                        onBackHold = { on -> SessionPrefs.setBackHold(context, on); backHold = on },
                        onBackActionsInverted = { inverted -> SessionPrefs.setBackActionsInverted(context, inverted); backActionsInverted = inverted },
                        onDirectAudio = { on -> SessionPrefs.setDirectAudio(context, on) },
                        onMic = { on -> SessionPrefs.setMicEnabled(context, on) },
                        onPicturePosition = { portrait, value ->
                            SessionPrefs.setPicturePosition(context, portrait, value)
                            if (portrait) picturePortrait = value else pictureLandscape = value
                        },
                        onForceSoftwareRendering = { on ->
                            val compositor = com.droiddeck.launcher.runtime.DesktopCompositor
                            if (!compositor.setForceSoftware(context, on))
                                android.widget.Toast.makeText(context, R.string.display_software_rendering_failed, android.widget.Toast.LENGTH_LONG).show()
                            forceSoftware = compositor.forceSoftware(context)
                        },
                        onForceSsbs = { on -> SessionPrefs.setForceSsbs(context, on); forceSsbs = on },
                        onUnfoldedControlsWithController = { on -> SessionPrefs.setUnfoldedControlsWithController(context, on); unfoldedControlsWithController = on },
                        onDismiss = onBack,
                    ),
                    tab,
                    SheetExtras(drivers = { summary ->
                        SettingsGroup(stringResource(R.string.mode_drivers)) {
                            LinkRow(stringResource(R.string.sheet_graphics_drivers), summary ?: stringResource(R.string.common_auto),
                                stringResource(R.string.store_open), "gpu-drivers") { showDrivers = true }
                        }
                    }),
                )
            }
        }
        }
    }
      }
    }
}
