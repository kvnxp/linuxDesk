package com.droiddeck.launcher

import android.content.Intent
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import com.droiddeck.launcher.ui.DriverPage
import com.droiddeck.launcher.ui.SLOT_RUNTIME
import com.droiddeck.launcher.ui.SLOT_DISPLAY
import kotlinx.coroutines.delay
import com.droiddeck.launcher.ui.ActionRow
import com.droiddeck.launcher.ui.SecondaryButton
import com.droiddeck.launcher.ui.DevPreview
import com.droiddeck.launcher.ui.DeveloperTools
import com.droiddeck.launcher.ui.AgentPet
import com.droiddeck.launcher.ui.DeviceReservation
import com.droiddeck.launcher.ui.ResetSettingsDialog
import com.droiddeck.launcher.ui.FrontEndState
import com.droiddeck.launcher.ui.FrontEndActions
import com.droiddeck.launcher.ui.StorageTabPage
import com.droiddeck.launcher.ui.railLabelIcon
import com.droiddeck.launcher.files.FilesPage
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
    private var wzPage by mutableIntStateOf(0)
    private var wzEntries by mutableStateOf<List<com.droiddeck.launcher.runtime.DistroEntry>>(emptyList())
    private var wzEntryReleases by mutableStateOf<Map<String, LinuxRuntimeInstaller.Release>>(emptyMap())
    private var wzEntry by mutableStateOf<com.droiddeck.launcher.runtime.DistroEntry?>(null)
    private var wzDesktopId by mutableStateOf("none")
    private var wzDesktopOnly by mutableStateOf(false)
    private var wzReplace by mutableStateOf(false)
    private var wzDataMode by mutableStateOf<String?>(null)
    private var wzBackupDone by mutableStateOf(false)
    private var wzBackupBusy by mutableStateOf(false)
    private var wzBackupSkipped by mutableStateOf(false)
    private var wzBackupError by mutableStateOf<String?>(null)
    @Volatile private var sampleTime = 0L
    @Volatile private var sampleBytes = 0L
    @Volatile private var speedEma = 0.0
    @Volatile private var installRunning = false
    internal var linuxBusy by mutableStateOf(false)
    internal var linuxStage by mutableStateOf("")
    internal var linuxPercent by mutableIntStateOf(-1)
    internal var linuxError by mutableStateOf<String?>(null)
    @Volatile private var cancelToken: com.droiddeck.launcher.core.Downloader.Cancellation? = null
    private var homePage by mutableStateOf<String?>(null)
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
                    DesktopSettingsScreen(onBack = { showSettings = false }, drivers = driversMenu, pickLinuxDriver = pickLinuxDriver, pickAndroidDriver = pickAndroidDriver, pickAnyDriver = pickAnyDriver,
                        onShareLogs = { shareLatestLogs() },
                        onShareSessionLog = { folder -> shareSessionLog(folder) },
                        onSaveSessionLog = { folder -> saveSessionLog(folder) },
                        onDeleteSessionLog = { folder, done -> deleteSessionLog(folder, done) },
                        onClearLogs = { done -> clearLogs(done) },
                        onResetSettings = { gameProfiles -> resetDesktopSettings(this, gameProfiles) })
                } else if (showWizard) {
                    DesktopWizardScreen(
                        phase = wzPhase, stage = wzStage, percent = wzPercent, step = wzStep, error = wzError,
                        runtimeSize = wzRuntimeSize, desktopSize = wzDesktopSize, freeBytes = wzFreeBytes,
                        online = wzOnline, runtimeDone = wzRuntimeDone, desktopDone = wzDesktopDone,
                        cancelling = wzCancelling,
                        downloading = wzDownloading, downloadedBytes = wzDownloaded,
                        totalBytes = wzTotal, speedBytes = wzSpeed,
                        page = wzPage, entries = wzEntries, releases = wzEntryReleases, entry = wzEntry,
                        installedDistro = LinuxRuntimeInstaller.installedDistro(this),
                        installedVersion = LinuxRuntimeInstaller.installedVersion(this),
                        desktopId = wzDesktopId, hasExisting = runtimeInstalled && wzReplace,
                        backupDone = wzBackupDone, backupBusy = wzBackupBusy, backupError = wzBackupError,
                        backupSkipped = wzBackupSkipped, dataMode = wzDataMode,
                        onSelectDistro = { entry -> selectWizardEntry(entry) },
                        onSelectDesktop = { wzDesktopId = it },
                        onCreateBackup = { createWizardBackup() },
                        onSkipBackup = { wzBackupSkipped = true },
                        onDataMode = { wzDataMode = it },
                        onNextPage = { advanceWizardPage() },
                        onPrevPage = { prevWizardPage() },
                        onInstall = { runWizardInstall() },
                        onCancelInstall = { cancelWizardInstall() },
                        onRetry = { startWizardCheck() },
                        onOpenDesktop = { openDesktop() },
                        onClose = { showWizard = false; refreshStatus() },
                    )
                } else if (homePage == "more") {
                    MoreGridPage(onOpen = { key -> if (key == "terminal") openShellTerminal() else homePage = key }, onBack = { homePage = null })
                } else if (homePage == "storage") {
                    Column(Modifier.fillMaxSize()) {
                        TextButton(onClick = { homePage = "more" }) { Text(stringResource(R.string.common_back)) }
                        StorageTabPage(remember { storageStubState(this@DesktopOnlyActivity) }, remember { storageStubActions() }, Modifier.weight(1f))
                    }
                } else if (homePage == "files") {
                    Column(Modifier.fillMaxSize()) {
                        TextButton(onClick = { homePage = "more" }) { Text(stringResource(R.string.common_back)) }
                        FilesPage(onAddGame = {}, modifier = Modifier.weight(1f))
                    }
                } else if (homePage == "linux") {
                    Column(Modifier.fillMaxSize()) {
                        TextButton(onClick = { homePage = "more" }) { Text(stringResource(R.string.common_back)) }
                        com.droiddeck.launcher.ui.LinuxSystemsPage(
                            remember(runtimeInstalled, homePage, linuxBusy, linuxStage, linuxPercent) { linuxStubState(this@DesktopOnlyActivity) },
                            remember { linuxStubActions(this@DesktopOnlyActivity) },
                            Modifier.weight(1f),
                            opError = linuxError,
                        )
                    }
                } else {
                    DesktopOnlyScreen(
                        runtimeInstalled = runtimeInstalled, desktopInstalled = desktopInstalled,
                        desktopInterrupted = desktopInterrupted,
                        onPrimary = {
                            if (runtimeInstalled && desktopInstalled) openDesktop()
                            else if (runtimeInstalled && !desktopInstalled && !desktopInterrupted) openShellTerminal()
                            else openWizard()
                        },
                        onSettings = { showSettings = true },
                        onMore = { homePage = "more" },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        driversMenu.checkOnOpen()
    }

    private fun refreshStatus() {
        runtimeInstalled = LinuxRuntime.isAnySystemInstalled(this)
        desktopInstalled = DesktopCatalog.desktopInstalled(this) ||
            java.io.File(LinuxRuntime.rootDir(this), LinuxRuntimeInstaller.BASE_DESKTOP_FILE).isFile
        desktopInterrupted = !desktopInstalled &&
            DesktopCatalog.interrupted(this).any { it.id == DesktopCatalog.DESKTOP_ID }
    }

    private var pendingSessionLogExport: java.io.File? = null
    private val pickSessionLogExport = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val folder = pendingSessionLogExport.also { pendingSessionLogExport = null } ?: return@registerForActivityResult
        if (uri != null) {
            com.droiddeck.launcher.session.SessionLogShare.prepare(this, { folder }) { zip ->
                if (zip == null) {
                    android.widget.Toast.makeText(this, R.string.setup_log_export_failed, android.widget.Toast.LENGTH_LONG).show()
                } else Thread({
                    val saved = runCatching {
                        contentResolver.openOutputStream(uri)?.use { output -> zip.inputStream().buffered().use { it.copyTo(output) } }
                            ?: error("Could not open destination")
                    }.isSuccess
                    Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(this,
                            if (saved) R.string.setup_log_export_saved else R.string.setup_log_export_failed,
                            android.widget.Toast.LENGTH_LONG).show()
                    }
                }, "save-session-logs").start()
            }
        }
    }

    private fun shareLatestLogs() {
        val share = com.droiddeck.launcher.session.SessionLogShare
        val folder = share.latest(this)
        if (folder == null) {
            android.widget.Toast.makeText(this, R.string.main_no_logs_yet, android.widget.Toast.LENGTH_LONG).show()
        } else if (com.droiddeck.launcher.session.EnhancedDiagnostics.isActive(this, folder)) {
            share.prepareEnhanced(this, { folder }) { zips ->
                if (zips.isEmpty()) android.widget.Toast.makeText(this, R.string.main_no_logs_yet, android.widget.Toast.LENGTH_LONG).show()
                else shareEnhancedArchives(zips)
            }
        } else {
            share.prepare(this, { folder }) { zip ->
                if (zip == null) android.widget.Toast.makeText(this, R.string.main_no_logs_yet, android.widget.Toast.LENGTH_LONG).show()
                else startActivity(share.shareIntent(this, zip))
            }
        }
    }

    private fun shareEnhancedArchives(zips: List<java.io.File>) {
        if (isFinishing || isDestroyed) return
        val share = com.droiddeck.launcher.session.SessionLogShare
        val choices = zips.map { zip ->
            val label = when {
                zip.name.endsWith("-session.zip") -> getString(R.string.diagnostics_share_session)
                zip.name.endsWith("-graphics.zip") -> getString(R.string.diagnostics_share_graphics)
                else -> getString(R.string.diagnostics_share_games)
            }
            label to listOf(zip)
        } + (getString(R.string.diagnostics_share_all) to zips)
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.diagnostics_share_title)
            .setItems(choices.map { it.first }.toTypedArray()) { _, which ->
                val selected = choices[which].second
                runCatching {
                    startActivity(if (selected.size == 1) share.shareIntent(this, selected.single())
                        else share.shareEnhancedIntent(this, selected))
                }.onFailure {
                    android.widget.Toast.makeText(this, R.string.main_no_logs_yet, android.widget.Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun shareSessionLog(folder: java.io.File) {
        val share = com.droiddeck.launcher.session.SessionLogShare
        share.prepare(this, { folder }) { zip ->
            if (zip == null) android.widget.Toast.makeText(this, R.string.main_no_logs_yet, android.widget.Toast.LENGTH_LONG).show()
            else startActivity(share.shareIntent(this, zip))
        }
    }

    private fun saveSessionLog(folder: java.io.File) {
        pendingSessionLogExport = folder
        pickSessionLogExport.launch("DroidDeck-${folder.name}.zip")
    }

    private fun deleteSessionLog(folder: java.io.File, done: () -> Unit) {
        Thread({
            val deleted = runCatching { com.droiddeck.launcher.session.SessionLogShare.deleteSession(this, folder) }.getOrDefault(false)
            Handler(android.os.Looper.getMainLooper()).post {
                if (!deleted) android.widget.Toast.makeText(this, R.string.setup_log_delete_failed, android.widget.Toast.LENGTH_SHORT).show()
                done()
            }
        }, "delete-session-logs").start()
    }

    private fun clearLogs(done: () -> Unit) {
        Thread({
            val cleared = runCatching { com.droiddeck.launcher.session.SessionArtifacts.clearAll(this) }.getOrDefault(0)
            Handler(android.os.Looper.getMainLooper()).post {
                android.widget.Toast.makeText(this,
                    if (cleared == 0) getString(R.string.main_no_logs_to_clear) else resources.getQuantityString(R.plurals.main_logs_cleared, cleared, cleared),
                    android.widget.Toast.LENGTH_SHORT).show()
                done()
            }
        }, "clear-logs").start()
    }


    private fun openDesktop() {
        startActivity(
            Intent(this, SessionActivity::class.java)
                .putExtra(SessionService.EXTRA_MODE, SessionService.MODE_DESKTOP)
        )
    }

    private fun openShellTerminal() {
        if (!LinuxRuntime.isAnySystemInstalled(this)) {
            openWizard()
            return
        }
        startActivity(
            Intent(this, SessionActivity::class.java)
                .putExtra(SessionService.EXTRA_MODE, SessionService.MODE_SHELL)
        )
    }

    private fun openWizard(replace: Boolean = false) {
        wzReplace = replace
        wzDesktopOnly = false
        wzPage = 0
        wzDataMode = null
        wzBackupDone = false
        wzBackupBusy = false
        wzBackupSkipped = false
        wzBackupError = null
        wzEntry = null
        wzDesktopId = "none"
        showWizard = true
        startWizardCheck()
    }

    internal fun openDesktopWizard() {
        if (installRunning || LinuxRuntimeInstaller.isBusy()) return
        wzReplace = false
        wzDesktopOnly = true
        wzPage = 1
        showWizard = true
        startWizardCheck()
    }

    internal fun openInstallWizard() = openWizard(replace = true)

    private fun selectWizardEntry(entry: com.droiddeck.launcher.runtime.DistroEntry) {
        wzEntry = entry
        wzDesktopId = entry.defaultDesktop
        wzRuntimeSize = wzEntryReleases[entry.id]?.size ?: entry.pinnedSize
    }

    private fun wizardShowsData() = wzReplace && runtimeInstalled

    private fun advanceWizardPage() {
        wzPage = when (wzPage) {
            0 -> 1
            1 -> if (!wzDesktopOnly && wizardShowsData()) 2 else 3
            else -> (wzPage + 1).coerceAtMost(3)
        }
    }

    private fun prevWizardPage() {
        wzPage = when (wzPage) {
            3 -> if (wzDesktopOnly || !wizardShowsData()) 1 else 2
            2 -> 1
            else -> (wzPage - 1).coerceAtLeast(0)
        }
    }

    private fun createWizardBackup() {
        if (wzBackupBusy) return
        wzBackupBusy = true
        wzBackupError = null
        Thread({
            val problem = runCatching {
                com.droiddeck.launcher.runtime.LinuxArchives.createBackup(
                    this, com.droiddeck.launcher.runtime.LinuxArchives.Format.TAR_ZST,
                ) { _, _ -> }
            }.getOrElse { it.message ?: it.javaClass.simpleName }
            runOnUiThread {
                wzBackupBusy = false
                if (problem == null) wzBackupDone = true else wzBackupError = problem
            }
        }, "wizard-backup").start()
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
            val entries = runCatching { com.droiddeck.launcher.runtime.DistroCatalog.load(this) }.getOrDefault(emptyList())
            val releases = mutableMapOf<String, LinuxRuntimeInstaller.Release>()
            var catalogProblem: String? = null
            for (entry in entries) {
                when (entry.kind) {
                    LinuxRuntimeInstaller.KIND_DOCKER -> {
                        val image = entry.dockerImage
                        val resolved = if (image == null) null else runCatching {
                            com.droiddeck.launcher.runtime.DockerRegistry.resolve(image)
                        }.getOrNull()
                        if (resolved != null) {
                            releases[entry.id] = LinuxRuntimeInstaller.Release(
                                entry.version, "", "", com.droiddeck.launcher.runtime.DockerRegistry.totalSize(resolved),
                                entry.id, entry.kind, "zst", image,
                            )
                        }
                    }
                    LinuxRuntimeInstaller.KIND_IMAGE -> {
                        val fetched = runCatching { LinuxRuntimeInstaller.fetchDistroRelease(entry.id) }.getOrNull()
                        if (fetched != null) releases[entry.id] = fetched
                        else {
                            catalogProblem = LinuxRuntimeInstaller.catalogError()
                            if (entry.pinnedUrl != null) releases[entry.id] = entry.pinnedRelease()
                        }
                    }
                    else -> releases[entry.id] = entry.pinnedRelease()
                }
            }
            val entrySize = DesktopCatalog.desktopEntry(this).size
            val online = isOnline()
            val free = runCatching { android.os.StatFs(filesDir.path).availableBytes }.getOrDefault(0L)
            runOnUiThread {
                wzEntries = entries
                wzEntryReleases = releases
                val preferred = entries.firstOrNull { it.recommended } ?: entries.firstOrNull()
                if (wzDesktopOnly) {
                    val installedId = LinuxRuntimeInstaller.installedDistro(this@DesktopOnlyActivity)
                    wzEntry = entries.firstOrNull { it.id == installedId } ?: preferred
                    wzDesktopId = wzEntry?.desktops?.firstOrNull()?.id ?: "none"
                } else if (wzEntry == null || entries.none { it.id == wzEntry?.id }) {
                    wzEntry = preferred
                    wzDesktopId = preferred?.defaultDesktop ?: "none"
                }
                wzRuntimeSize = wzEntry?.let { releases[it.id]?.size ?: it.pinnedSize } ?: 0L
                wzDesktopSize = entrySize
                wzOnline = online
                wzFreeBytes = free
                wzPhase = WzPhase.READY
                if (releases.isEmpty()) {
                    wzError = catalogProblem ?: getString(R.string.user_apps_download_failed)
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

    private fun linuxProgress(): LinuxRuntimeInstaller.ProgressListener =
        object : LinuxRuntimeInstaller.ProgressListener {
            override fun onProgress(stage: String, percent: Int) {
                runOnUiThread { linuxStage = stage; linuxPercent = percent }
            }
        }

    internal fun linuxRuntimeAction(clean: Boolean) {
        if (installRunning || LinuxRuntimeInstaller.isBusy()) { linuxError = getString(R.string.linux_close_session_first); return }
        if (com.droiddeck.launcher.session.SessionState.running) { linuxError = getString(R.string.linux_close_session_first); return }
        installRunning = true; linuxBusy = true; linuxError = null; linuxStage = ""; linuxPercent = -1
        Thread({
            var problem: String? = null
            try {
                val release = LinuxRuntimeInstaller.fetchRelease()
                problem = if (release == null) LinuxRuntimeInstaller.catalogError()
                    else if (LinuxRuntimeInstaller.install(this, release, clean, linuxProgress())) null
                    else LinuxRuntimeInstaller.installError()
            } catch (e: Exception) { problem = e.message }
            runOnUiThread { installRunning = false; linuxBusy = false; linuxError = problem; refreshStatus(); homePage = "linux" }
        }, "linux-runtime").start()
    }

    internal fun linuxRemoveRuntime() {
        if (installRunning || LinuxRuntimeInstaller.isBusy()) { linuxError = getString(R.string.linux_close_session_first); return }
        if (com.droiddeck.launcher.session.SessionState.running) { linuxError = getString(R.string.linux_close_session_first); return }
        val removal = LinuxRuntimeInstaller.beginUninstall(this)
        if (removal == null) { linuxError = getString(R.string.linux_close_session_first); return }
        com.droiddeck.launcher.runtime.RuntimeAutoUpdate.seed(this)
        installRunning = true; linuxBusy = true; linuxError = null; linuxStage = ""; linuxPercent = -1
        Thread({
            var problem: String? = null
            try { if (!removal.run(linuxProgress())) problem = LinuxRuntimeInstaller.removalError() } catch (e: Exception) { problem = e.message }
            runOnUiThread { installRunning = false; linuxBusy = false; linuxError = problem; refreshStatus(); homePage = "linux" }
        }, "linux-remove").start()
    }

    private fun runWizardInstall() {
        if (installRunning || LinuxRuntimeInstaller.isBusy()) return
        if (com.droiddeck.launcher.session.SessionState.running) {
            wzPhase = WzPhase.ERROR
            wzError = getString(R.string.linux_close_session_first)
            return
        }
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
                val entry = wzEntry
                val release = entry?.let { wzEntryReleases[it.id] } ?: entry?.pinnedRelease()
                    ?: LinuxRuntimeInstaller.fetchRelease()
                val desktop = entry?.desktops?.firstOrNull { it.id == wzDesktopId }
                val skipRuntime = !wzReplace && LinuxRuntime.isAnySystemInstalled(this)
                if (!skipRuntime) {
                    runOnUiThread { wzStep = "runtime" }
                    problem = if (release == null) {
                        LinuxRuntimeInstaller.catalogError()
                    } else {
                        val ok = LinuxRuntimeInstaller.install(this, release, wzDataMode == "clean", listenerFor())
                        if (ok) null else LinuxRuntimeInstaller.installError()
                    }
                    if (problem == null) runOnUiThread { wzRuntimeDone = true }
                }
                if (problem == null && entry != null && entry.isBase()) {
                    problem = runBasePackages(entry, desktop)
                }
                if (problem == null && desktop?.kind == "pack" && !DesktopCatalog.desktopInstalled(this)) {
                    runOnUiThread {
                        wzStep = "desktop"; wzPercent = -1; wzDownloaded = 0L; wzSpeed = 0L
                        sampleTime = 0L; sampleBytes = 0L; speedEma = 0.0
                    }
                    val token2 = token
                    problem = DesktopCatalog.install(this, DesktopCatalog.desktopEntry(this), token2, listenerFor())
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

    /** Essentials (+ chosen desktop) via apt inside the freshly installed base. Returns an error or null. */
    private fun runBasePackages(
        entry: com.droiddeck.launcher.runtime.DistroEntry,
        desktop: com.droiddeck.launcher.runtime.DesktopChoice?,
    ): String? {
        val packages = (entry.essentials + listOfNotNull(desktop?.apt)).distinct()
        if (packages.isEmpty()) return null
        runOnUiThread { wzStep = "desktop"; wzPercent = -1 }
        val script = "mkdir -p /etc/apt/apt.conf.d && printf 'APT::Sandbox::User \"root\";\\n' > /etc/apt/apt.conf.d/50droiddeckbase" +
            " && apt-get -o Acquire::Check-Valid-Until=false update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends " +
            packages.joinToString(" ")
        var lastLine = ""
        val rc = com.droiddeck.launcher.runtime.GuestCommand.run(this, listOf("/bin/bash", "-c", script), true) { line ->
            val clipped = line.trim().take(140)
            if (clipped.isNotEmpty()) {
                lastLine = clipped
                runOnUiThread { wzStage = clipped }
            }
        }
        if (rc != 0) return if (lastLine.isEmpty()) "apt exited $rc" else "apt: $lastLine"
        if (desktop != null && desktop.launch != null) {
            val root = LinuxRuntime.rootDir(this)
            val launcher = java.io.File(root, "usr/local/bin/droiddeck-base-desktop")
            launcher.parentFile?.mkdirs()
            val needsX = desktop.launch != null &&
                !desktop.launch!!.contains("startplasma") && !desktop.launch!!.contains("gnome-session")
            val software = "export LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe MESA_LOADER_DRIVER_OVERRIDE=llvmpipe\n" +
                "export KWIN_COMPOSE=Q QT_QUICK_BACKEND=software\n"
            val body = if (needsX) {
                "#!/bin/bash\n" + software + "export DISPLAY=\${DISPLAY:-:0}\n" +
                    "[ -e /tmp/.X11-unix/X0 ] || { command -v Xwayland >/dev/null && Xwayland \$DISPLAY & sleep 1; }\n" +
                    "exec " + desktop.launch + "\n"
            } else {
                "#!/bin/bash\n" + software + "exec " + desktop.launch + "\n"
            }
            val written = runCatching {
                java.io.FileOutputStream(launcher).use { it.write(body.toByteArray()) }
                launcher.setExecutable(true, false)
                java.io.File(root, LinuxRuntimeInstaller.BASE_DESKTOP_FILE).writeText(desktop.id)
            }.isSuccess
            if (!written) return "cannot write the desktop launcher"
        }
        return null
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
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Text(
            state,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DesktopOnlyScreen(
    runtimeInstalled: Boolean, desktopInstalled: Boolean, desktopInterrupted: Boolean,
    onPrimary: () -> Unit, onSettings: () -> Unit, onMore: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tall = maxHeight > 500.dp
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (tall) Spacer(Modifier.height(48.dp))
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        val cardShape = RoundedCornerShape(16.dp)
        Column(
            Modifier.fillMaxWidth().clip(cardShape).background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, cardShape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusRow(
                stringResource(R.string.home_linux_row),
                stringResource(if (runtimeInstalled) R.string.status_installed else R.string.status_not_installed),
                runtimeInstalled,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
            else -> stringResource(R.string.home_open_terminal)
        }
        Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(primary)
        }
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(stringResource(R.string.rail_setup))
        }
        OutlinedButton(onClick = onMore, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(stringResource(R.string.rail_more))
        }
            }
        }
    }
}

private fun resetDesktopSettings(context: android.content.Context, gameProfiles: Boolean) {
    if (com.droiddeck.launcher.session.SessionState.running) return
    Thread({
        val ok = runCatching { com.droiddeck.launcher.session.SettingsReset.resetAll(context, gameProfiles, emptyList()) }.getOrDefault(false)
        Handler(android.os.Looper.getMainLooper()).post {
            com.droiddeck.launcher.ui.DrawerPages.load(context)
            com.droiddeck.launcher.ui.DeveloperTools.load(context)
            com.droiddeck.launcher.ui.NavTabs.load(context)
            if (!ok) android.widget.Toast.makeText(context, R.string.setup_reset_settings_partial, android.widget.Toast.LENGTH_LONG).show()
            (context as? android.app.Activity)?.recreate()
        }
    }, "reset-settings").start()
}

@Composable
private fun MoreGridPage(onOpen: (String) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
        Text(stringResource(R.string.rail_more), style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 12.dp
            val columns = ((maxWidth + gap) / (160.dp + gap)).toInt().coerceIn(2, 5)
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                listOf("storage", "files", "terminal", "linux").chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { key ->
                            val (label, icon) = railLabelIcon(key)
                            val shape = RoundedCornerShape(18.dp)
                            Box(
                                Modifier.weight(1f).height(112.dp).clip(shape).background(MaterialTheme.colorScheme.surface)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                                    .clickable { onOpen(key) }.padding(horizontal = 12.dp, vertical = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(icon, contentDescription = null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurface)
                                    Text(stringResource(label), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                }
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Text(stringResource(R.string.shell_note), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
    }
}

private fun linuxStubState(activity: DesktopOnlyActivity): FrontEndState = FrontEndState(
    installed = com.droiddeck.launcher.runtime.LinuxRuntimeInstaller.installedVersion(activity),
    ready = com.droiddeck.launcher.runtime.LinuxRuntime.isAnySystemInstalled(activity),
    available = null, busy = activity.linuxBusy, stage = activity.linuxStage, percent = activity.linuxPercent,
    desktopInstalled = DesktopCatalog.desktopInstalled(activity),
    offlineAccount = null, frameGenLabel = "", romsDir = null,
    logsEnabled = SessionPrefs.logsEnabled(activity),
    steamGames = emptyList(), emulators = emptyList(), running = null,
    sessionRunning = com.droiddeck.launcher.session.SessionState.running,
    removalPending = LinuxRuntimeInstaller.hasRemovalPending(activity),
)

private fun linuxStubActions(activity: DesktopOnlyActivity): FrontEndActions = FrontEndActions(
    onPlay = {}, onPlayDesktopUi = {}, onSteamGame = { _ -> }, onDesktop = {}, onEmulator = { _ -> },
    onRom = { _ -> }, onResume = {}, onSteamSettings = {}, onDesktopSettings = {},
    onInstallPackage = { _ -> }, onRemovePackage = { _ -> },
    onRuntime = { activity.openInstallWizard() },
    onInstallDesktopEnv = { activity.openDesktopWizard() },
    onRuntimeClean = { activity.linuxRuntimeAction(clean = true) },
    onRemoveRuntime = { activity.linuxRemoveRuntime() },
    onFrameGenPick = { _ -> }, onProtons = {}, onComponents = { _ -> }, onPerformance = {},
    onRoms = {}, onFiles = {}, onLogs = {}, onSetPhantomProcessLimit = { _, _ -> },
)

private fun storageStubState(context: android.content.Context): FrontEndState = FrontEndState(
    installed = null, ready = false, available = null, busy = false, stage = "", percent = -1,
    desktopInstalled = DesktopCatalog.desktopInstalled(context),
    offlineAccount = null, frameGenLabel = "", romsDir = null,
    logsEnabled = SessionPrefs.logsEnabled(context),
    steamGames = emptyList(), emulators = emptyList(), running = null,
)

private fun storageStubActions(): FrontEndActions = FrontEndActions(
    onPlay = {}, onPlayDesktopUi = {}, onSteamGame = { _ -> }, onDesktop = {}, onEmulator = { _ -> },
    onRom = { _ -> }, onResume = {}, onSteamSettings = {}, onDesktopSettings = {},
    onInstallPackage = { _ -> }, onRemovePackage = { _ -> }, onRuntime = {},
    onFrameGenPick = { _ -> }, onProtons = {}, onComponents = { _ -> }, onPerformance = {},
    onRoms = {}, onFiles = {}, onLogs = {}, onSetPhantomProcessLimit = { _, _ -> },
)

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
    page: Int = 3, entries: List<com.droiddeck.launcher.runtime.DistroEntry> = emptyList(),
    releases: Map<String, LinuxRuntimeInstaller.Release> = emptyMap(),
    entry: com.droiddeck.launcher.runtime.DistroEntry? = null, installedDistro: String? = null,
    installedVersion: String? = null, desktopId: String = "none", hasExisting: Boolean = false,
    backupDone: Boolean = false, backupBusy: Boolean = false, backupError: String? = null,
    backupSkipped: Boolean = false, dataMode: String? = null,
    onSelectDistro: (com.droiddeck.launcher.runtime.DistroEntry) -> Unit = {},
    onSelectDesktop: (String) -> Unit = {}, onCreateBackup: () -> Unit = {},
    onSkipBackup: () -> Unit = {}, onDataMode: (String) -> Unit = {},
    onNextPage: () -> Unit = {}, onPrevPage: () -> Unit = {},
    onInstall: () -> Unit, onCancelInstall: () -> Unit, onRetry: () -> Unit,
    onOpenDesktop: () -> Unit, onClose: () -> Unit,
) {
    androidx.activity.compose.BackHandler(enabled = phase != WzPhase.RUNNING) { onClose() }
    val desktopChoice = entry?.desktops?.firstOrNull { it.id == desktopId }
    val wantDesktop = desktopChoice != null
    val desktopBytes = when (desktopChoice?.kind) {
        "pack" -> desktopSize
        "apt" -> 2L * 1_073_741_824L
        else -> 0L
    }
    val neededBytes = runtimeSize + desktopBytes + 4L * 1_073_741_824L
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
                if (page == 0) {
                    com.droiddeck.launcher.ui.LinuxDistroStep(
                        entries = entries, releases = releases, selectedId = entry?.id,
                        installedDistro = installedDistro, installedVersion = installedVersion,
                        error = error, onSelect = onSelectDistro, onContinue = onNextPage, onClose = onClose,
                    )
                    if (entries.isEmpty() && error != null) {
                        TextButton(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) {
                            Text(stringResource(R.string.wizard_retry))
                        }
                    }
                } else if (page == 1) {
                    com.droiddeck.launcher.ui.LinuxDesktopStep(
                        desktops = entry?.desktops.orEmpty(), selectedId = desktopId,
                        onSelect = onSelectDesktop,
                        onContinue = onNextPage, onBack = onPrevPage,
                    )
                } else if (page == 2 && hasExisting) {
                    com.droiddeck.launcher.ui.LinuxDataStep(
                        backupDone = backupDone, backupBusy = backupBusy, backupError = backupError,
                        backupSkipped = backupSkipped, dataMode = dataMode,
                        onCreateBackup = onCreateBackup, onSkipBackup = onSkipBackup,
                        onMode = onDataMode, onContinue = onNextPage, onBack = onPrevPage,
                    )
                } else {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
                    if (entry != null) {
                        Text(stringResource(R.string.wizard_confirm_system) + ": " + entry.name +
                            (releases[entry.id]?.version?.let { " · $it" } ?: ""),
                            color = MaterialTheme.colorScheme.onBackground)
                        Text(stringResource(R.string.wizard_confirm_desktop) + ": " +
                            (desktopChoice?.name ?: stringResource(R.string.wizard_desktop_none)),
                            color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 8.dp))
                        if (hasExisting) {
                            Text(stringResource(R.string.wizard_confirm_data) + ": " + stringResource(
                                if (dataMode == "clean") R.string.wizard_data_clean else R.string.wizard_data_conserve),
                                color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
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
                if (page == 3) {
                    TextButton(onClick = onPrevPage, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.common_back))
                    }
                }
                TextButton(onClick = onClose, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.wizard_close))
                }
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
                    stringResource(when { desktopChoice?.kind == "pack" -> R.string.wizard_done; wantDesktop -> R.string.wizard_done_base_desktop; else -> R.string.wizard_done_runtime }),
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
private fun LinuxSettingsSection() = com.droiddeck.launcher.ui.LinuxArchivesSection()

private const val PERF_TAB = "desktop-performance"
private const val LINUX_TAB = "desktop-linux"

@Composable
private fun DesktopSettingsScreen(
    onBack: () -> Unit, drivers: DriverMenus,
    pickLinuxDriver: androidx.activity.result.ActivityResultLauncher<Intent>,
    pickAndroidDriver: androidx.activity.result.ActivityResultLauncher<Intent>,
    pickAnyDriver: androidx.activity.result.ActivityResultLauncher<Intent>,
    onShareLogs: () -> Unit, onShareSessionLog: (java.io.File) -> Unit, onSaveSessionLog: (java.io.File) -> Unit,
    onDeleteSessionLog: (java.io.File, () -> Unit) -> Unit, onClearLogs: (() -> Unit) -> Unit,
    onResetSettings: (Boolean) -> Unit,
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
    var agentCommands by remember { mutableStateOf(com.droiddeck.launcher.agent.AgentAccess.commandsEnabled(context)) }
    var logsEnabled by remember { mutableStateOf(SessionPrefs.logsEnabled(context)) }
    var enhancedDiagnosticsArmed by remember { mutableStateOf(com.droiddeck.launcher.session.EnhancedDiagnostics.isArmed(context)) }
    var gameDebugLogsEnabled by remember { mutableStateOf(SessionPrefs.gameDebugLogsEnabled(context)) }
    var gameDebugLogsNeedsRestart by remember { mutableStateOf(SessionPrefs.logsEnabled(context) && SessionPrefs.gameDebugLogsEnabled(context) && !com.droiddeck.launcher.session.SessionPaths.currentSessionLogsRetained(context)) }
    var vacDiagnostics by remember { mutableStateOf(SessionPrefs.vacDiagnostics(context)) }
    var graphicsLogs by remember { mutableStateOf(SessionPrefs.detailedGraphicsLogs(context)) }
    var logsRefresh by remember { mutableStateOf(0) }
    var showResetSettings by remember { mutableStateOf(false) }
    var deleteSessionLogs by remember { mutableStateOf<java.io.File?>(null) }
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
    val gpuSlotFocus = remember { listOf(SLOT_DISPLAY, SLOT_RUNTIME).associateWith { androidx.compose.ui.focus.FocusRequester() } }
    var showDrivers by rememberSaveable { mutableStateOf(false) }
    var driverSlot by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(tab, gpuRefresh, showDrivers, driverSlot) {
        if (tab == SheetTab.DISPLAY || showDrivers) {
            withContext(Dispatchers.IO) { runCatching { drivers.checkOnOpen() } }
            gpuState = withContext(Dispatchers.IO) { runCatching { drivers.state() }.getOrNull() }
            gpuDrivers = runCatching { drivers.summary() }.getOrNull()
            var guard = 0
            while (guard++ < 40) {
                val current = gpuState
                val rows = current?.linuxDownloads.orEmpty() + current?.androidDownloads.orEmpty()
                if (current?.checking != true && rows.none { it.progress != null }) break
                delay(1500)
                gpuState = withContext(Dispatchers.IO) { runCatching { drivers.state() }.getOrNull() }
            }
        }
    }
    val gpuActions = GpuDriversActions(
        onAuto = { on -> drivers.setMode(on); gpuRefresh++ },
        onPair = { key -> drivers.selectPair(key); gpuRefresh++ },
        onPairUpdate = { key -> drivers.updatePair(key); gpuRefresh++ },
        onRefresh = { if (drivers.mode == SessionPrefs.GPU_DRIVERS_AUTO) drivers.ensureAuto(force = true) else drivers.checkLatestTurnip(); gpuRefresh++ },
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
    val devHost = rememberMenuHost()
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
        if (!showDrivers) {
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
        }
        if (showDrivers) {
            val gpu = gpuState
            val slot = driverSlot
            if (slot != null && gpu != null) {
                if (slot == SLOT_RUNTIME) DriverPage(
                    title = stringResource(R.string.comp_runtime_driver), hint = stringResource(R.string.comp_runtime_driver_hint),
                    rows = gpu.linuxRows, selected = gpu.linuxSelected, downloads = gpu.linuxDownloads,
                    status = gpu.releaseStatus, checking = gpu.checking, checkedAt = gpu.checkedAt, importLabel = stringResource(R.string.comp_import_turnip), canRestore = false,
                    onSelect = gpuActions.onSelectLinux, onDelete = gpuActions.onRemoveLinux, onRefresh = gpuActions.onRefresh,
                    onDownload = gpuActions.onDownloadDriver, onImport = gpuActions.onImportLinux, onRestore = {}, onBack = { driverSlot = null },
                )
                else DriverPage(
                    title = stringResource(R.string.comp_display_driver), hint = stringResource(R.string.comp_display_driver_hint),
                    rows = gpu.androidRows, selected = gpu.androidSelected, downloads = gpu.androidDownloads,
                    status = gpu.releaseStatus, checking = gpu.checking, checkedAt = gpu.checkedAt, importLabel = stringResource(R.string.comp_import_adrenotools),
                    canRestore = gpu.canRestoreBundled,
                    onSelect = gpuActions.onSelectAndroid, onDelete = gpuActions.onRemoveAndroid, onRefresh = gpuActions.onRefresh,
                    onDownload = gpuActions.onDownloadDriver, onImport = gpuActions.onImportAndroid, onRestore = gpuActions.onRestoreBundled,
                    onBack = { driverSlot = null },
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    TextButton(onClick = { showDrivers = false }, modifier = Modifier.padding(start = 8.dp)) { Text(stringResource(R.string.common_back)) }
                    if (gpu == null) Text(stringResource(R.string.storage_computing), modifier = Modifier.padding(16.dp))
                    else GpuDriversBody(gpu, gpuActions, true, gpuFocus, gpuSlotFocus, onOpenSlot = { key, _ -> driverSlot = key })
                }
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
                var manageLogs by rememberSaveable { mutableStateOf(false) }
                SettingsGroup(stringResource(R.string.dev_tools_title)) {
                    ToggleRow(devHost, "developer-tools", stringResource(R.string.dev_tools_show), stringResource(R.string.dev_tools_hint), DeveloperTools.on, sideBySide = true) {
                        DeveloperTools.set(context, it)
                    }
                    if (DeveloperTools.on) ToggleRow(devHost, "agent-commands", stringResource(R.string.setup_agent_commands), stringResource(R.string.setup_agent_commands_hint), agentCommands, sideBySide = true) {
                        com.droiddeck.launcher.agent.AgentAccess.setCommandsEnabled(context, !com.droiddeck.launcher.agent.AgentAccess.commandsEnabled(context))
                        agentCommands = com.droiddeck.launcher.agent.AgentAccess.commandsEnabled(context)
                    }
                    if (DeveloperTools.on && context.packageName == DeviceReservation.STANDARD) ActionRow(
                        stringResource(R.string.reservations_title), stringResource(R.string.reservations_hint),
                        stringResource(R.string.reservations_manage),
                        onClick = { context.startActivity(Intent(context, com.droiddeck.launcher.ui.ReservationActivity::class.java)) },
                        sideBySide = true,
                    )
                    if (DeveloperTools.on && com.droiddeck.launcher.agent.AgentHost.available) {
                        ToggleRow(devHost, "agent-pet", stringResource(R.string.rail_agent), stringResource(R.string.dev_harness_overlay_hint), AgentPet.enabled, sideBySide = true) {
                            AgentPet.set(context, it)
                        }
                        if (AgentPet.enabled && !AgentPet.allowed && AgentPet.usesOverlayWindows(com.droiddeck.launcher.session.QuestExperimental.isSupported())) ActionRow(
                            stringResource(R.string.setup_agent_pet_float), stringResource(R.string.setup_agent_pet_float_hint),
                            stringResource(R.string.setup_agent_pet_allow), onClick = { AgentPet.requestFloating(context) }, sideBySide = true,
                        )
                    }
                }
                if (DeveloperTools.on) SettingsGroup(stringResource(R.string.dev_group_previews)) {
                    ActionRow(
                        stringResource(R.string.dev_ui_zoo), stringResource(R.string.dev_ui_zoo_hint), stringResource(R.string.dev_ui_zoo_open),
                        onClick = { DevPreview.zoo = true }, modifier = Modifier.testTag("dev-ui-zoo"), sideBySide = true,
                    )
                    ToggleRow(
                        devHost, "preview-shortcuts", stringResource(R.string.dev_preview_shortcuts), stringResource(R.string.dev_preview_shortcuts_hint),
                        DevPreview.shortcuts, sideBySide = true,
                    ) { DevPreview.setShortcuts(context, it) }
                }
                SettingsGroup(stringResource(R.string.dev_group_diagnostics)) {
                    ToggleRow(devHost, "logs", stringResource(R.string.setup_logs), stringResource(R.string.setup_logs_hint), logsEnabled, sideBySide = true) {
                        val changed = SessionPrefs.setLogsEnabled(context, !SessionPrefs.logsEnabled(context))
                        if (!changed) android.widget.Toast.makeText(context, R.string.setup_logging_update_failed, android.widget.Toast.LENGTH_LONG).show()
                        logsEnabled = SessionPrefs.logsEnabled(context)
                        gameDebugLogsEnabled = SessionPrefs.gameDebugLogsEnabled(context)
                        gameDebugLogsNeedsRestart = SessionPrefs.logsEnabled(context) && SessionPrefs.gameDebugLogsEnabled(context) && !com.droiddeck.launcher.session.SessionPaths.currentSessionLogsRetained(context)
                    }
                    if (DeveloperTools.on) ToggleRow(
                        devHost, "enhanced-diagnostics", stringResource(R.string.setup_enhanced_diagnostics),
                        stringResource(R.string.setup_enhanced_diagnostics_hint), enhancedDiagnosticsArmed, sideBySide = true,
                    ) {
                        val requested = !com.droiddeck.launcher.session.EnhancedDiagnostics.isArmed(context)
                        if (!com.droiddeck.launcher.session.EnhancedDiagnostics.setArmed(context, requested)) {
                            android.widget.Toast.makeText(context, R.string.setup_logging_update_failed, android.widget.Toast.LENGTH_LONG).show()
                        }
                        enhancedDiagnosticsArmed = com.droiddeck.launcher.session.EnhancedDiagnostics.isArmed(context)
                    }
                    ToggleRow(
                        devHost, "game-debug-logs", stringResource(R.string.setup_game_debug_logs),
                        stringResource(if (gameDebugLogsNeedsRestart) R.string.setup_game_debug_logs_restart else R.string.setup_game_debug_logs_hint),
                        gameDebugLogsEnabled,
                        enabled = logsEnabled, sideBySide = true,
                    ) {
                        val changed = SessionPrefs.setGameDebugLogsEnabled(context, !SessionPrefs.gameDebugLogsEnabled(context))
                        if (!changed) android.widget.Toast.makeText(context, R.string.setup_logging_update_failed, android.widget.Toast.LENGTH_LONG).show()
                        gameDebugLogsEnabled = SessionPrefs.gameDebugLogsEnabled(context)
                        gameDebugLogsNeedsRestart = SessionPrefs.logsEnabled(context) && SessionPrefs.gameDebugLogsEnabled(context) && !com.droiddeck.launcher.session.SessionPaths.currentSessionLogsRetained(context)
                    }
                    if (DeveloperTools.on) ToggleRow(devHost, "vacdiag", stringResource(R.string.setup_vac_diag), stringResource(R.string.setup_vac_diag_hint), vacDiagnostics, sideBySide = true) {
                        SessionPrefs.setVacDiagnostics(context, !SessionPrefs.vacDiagnostics(context))
                        vacDiagnostics = SessionPrefs.vacDiagnostics(context)
                    }
                    if (DeveloperTools.on) ToggleRow(devHost, "graphics-logs", stringResource(R.string.setup_graphics_logs), stringResource(R.string.setup_graphics_logs_hint), graphicsLogs, sideBySide = true) {
                        SessionPrefs.setDetailedGraphicsLogs(context, !SessionPrefs.detailedGraphicsLogs(context))
                        graphicsLogs = SessionPrefs.detailedGraphicsLogs(context)
                    }
                }
                SettingsGroup(stringResource(R.string.dev_group_log_files)) {
                    ActionRow(stringResource(R.string.setup_latest_logs), stringResource(R.string.drawer_logs_hint), stringResource(R.string.drawer_share_logs), onShareLogs,
                        progress = com.droiddeck.launcher.session.SessionLogShare.progress, sideBySide = true)
                    ActionRow(
                        stringResource(R.string.setup_saved_logs), stringResource(R.string.dev_log_manage_hint),
                        stringResource(if (manageLogs) R.string.common_close else R.string.setup_manage),
                        onClick = { manageLogs = !manageLogs }, sideBySide = true,
                    )
                    if (manageLogs) {
                        Text(stringResource(R.string.setup_log_sessions), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                        Text(stringResource(R.string.setup_log_export_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp))
                        val sessionLogs = remember(context, logsRefresh) { com.droiddeck.launcher.session.SessionLogShare.sessions(context).asReversed() }
                        if (sessionLogs.isEmpty()) {
                            Text(stringResource(R.string.setup_log_empty), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                        }
                        sessionLogs.forEach { folder ->
                            val active = folder == com.droiddeck.launcher.session.SessionPaths.current()
                            var details by remember(folder) { mutableStateOf<com.droiddeck.launcher.session.SessionLogShare.Details?>(null) }
                            LaunchedEffect(folder, logsRefresh) {
                                details = withContext(Dispatchers.IO) {
                                    com.droiddeck.launcher.session.SessionLogShare.details(folder)
                                }
                            }
                            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
                                Text(folder.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                details?.let { detail ->
                                    Text(
                                        stringResource(R.string.setup_log_size_date,
                                            android.text.format.Formatter.formatShortFileSize(context, detail.sizeBytes),
                                            "${android.text.format.DateFormat.getDateFormat(context).format(java.util.Date(detail.modifiedAt))} ${android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(detail.modifiedAt))}"),
                                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (active) Text(stringResource(R.string.setup_log_current), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SecondaryButton(stringResource(R.string.setup_log_share), enabled = com.droiddeck.launcher.session.SessionLogShare.progress == null, compact = true, modifier = Modifier.weight(1f)) { onShareSessionLog(folder) }
                                    SecondaryButton(stringResource(R.string.setup_log_save), enabled = com.droiddeck.launcher.session.SessionLogShare.progress == null, compact = true, modifier = Modifier.weight(1f)) { onSaveSessionLog(folder) }
                                    SecondaryButton(stringResource(R.string.setup_log_delete), compact = true, enabled = !active, modifier = Modifier.weight(1f)) { deleteSessionLogs = folder }
                                }
                            }
                            androidx.compose.material3.HorizontalDivider()
                        }
                        ActionRow(stringResource(R.string.setup_saved_logs_hint, com.droiddeck.launcher.session.SessionPaths.KEEP_SESSIONS),
                            null, stringResource(R.string.setup_clear_logs),
                            onClick = { onClearLogs { logsRefresh++ } }, sideBySide = true)
                    }
                }
                SettingsGroup(stringResource(R.string.dev_group_reset)) {
                    ActionRow(stringResource(R.string.setup_reset_settings), stringResource(R.string.setup_reset_settings_hint),
                        stringResource(R.string.setup_reset_settings_button), onClick = {
                            if (SessionState.running) android.widget.Toast.makeText(context, R.string.setup_reset_settings_session_running, android.widget.Toast.LENGTH_LONG).show()
                            else showResetSettings = true
                        }, sideBySide = true)
                }
                if (showResetSettings) ResetSettingsDialog(
                    onConfirm = { gameProfiles -> showResetSettings = false; onResetSettings(gameProfiles) },
                    onDismiss = { showResetSettings = false },
                )
                deleteSessionLogs?.let { folder ->
                    AlertDialog(
                        onDismissRequest = { deleteSessionLogs = null },
                        title = { Text(stringResource(R.string.setup_log_delete_title)) },
                        text = { Text(stringResource(R.string.setup_log_delete_message, folder.name)) },
                        confirmButton = {
                            TextButton(onClick = {
                                deleteSessionLogs = null
                                onDeleteSessionLog(folder) { logsRefresh++ }
                            }) { Text(stringResource(R.string.setup_log_delete)) }
                        },
                        dismissButton = { TextButton(onClick = { deleteSessionLogs = null }) { Text(stringResource(R.string.common_cancel)) } },
                    )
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
