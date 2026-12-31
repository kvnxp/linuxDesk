package com.droiddeck.launcher

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import com.droiddeck.launcher.ui.NarrowPaneWidth
import com.droiddeck.launcher.ui.SettingsGroup
import com.droiddeck.launcher.ui.SettingsRow
import com.droiddeck.launcher.ui.SheetExtras
import com.droiddeck.launcher.ui.ToggleRow
import com.droiddeck.launcher.ui.rememberMenuHost
import com.droiddeck.launcher.ui.modeSheetTabs
import com.droiddeck.launcher.ui.sheetTabLabel
import com.droiddeck.launcher.wayland.HdrSupport

class DesktopOnlyActivity : ComponentActivity() {
    private var working by mutableStateOf(false)
    private var stage by mutableStateOf("")
    private var showSettings by mutableStateOf(false)

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(newBase)
        com.droiddeck.launcher.core.AppLanguage.applyTo(this, newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DroidDeckTheme {
                if (showSettings) {
                    DesktopSettingsScreen(onBack = { showSettings = false })
                } else {
                    DesktopOnlyScreen(
                        working = working,
                        stage = stage,
                        onStart = { startDesktop() },
                        onSettings = { showSettings = true },
                    )
                }
            }
        }
    }

    private fun startDesktop() {
        if (working || LinuxRuntimeInstaller.isBusy()) return
        if (LinuxRuntime.isInstalled(this) && DesktopCatalog.desktopInstalled(this)) {
            startActivity(
                Intent(this, SessionActivity::class.java)
                    .putExtra(SessionService.EXTRA_MODE, SessionService.MODE_DESKTOP)
            )
            return
        }
        working = true
        Thread({
            val problem: String? = try {
                if (!LinuxRuntime.isInstalled(this)) {
                    val release = LinuxRuntimeInstaller.fetchRelease()
                    if (release == null) {
                        LinuxRuntimeInstaller.catalogError()
                    } else {
                        val ok = LinuxRuntimeInstaller.install(this, release) { s, p ->
                            runOnUiThread { stage = s }
                        }
                        if (ok) null else LinuxRuntimeInstaller.installError()
                    }
                } else if (!DesktopCatalog.desktopInstalled(this)) {
                    DesktopCatalog.install(this, DesktopCatalog.desktopEntry(this)) { s, p ->
                        runOnUiThread { stage = s }
                    }
                } else null
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                working = false
                stage = problem ?: ""
                if (problem == null && !isFinishing && !isDestroyed) {
                    startActivity(
                        Intent(this, SessionActivity::class.java)
                            .putExtra(SessionService.EXTRA_MODE, SessionService.MODE_DESKTOP)
                    )
                }
            }
        }, "desktop-setup").start()
    }
}

@Composable
private fun DesktopOnlyScreen(working: Boolean, stage: String, onStart: () -> Unit, onSettings: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (working) {
            CircularProgressIndicator()
            if (stage.isNotEmpty()) {
                Text(stage, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 16.dp))
            }
        } else {
            Button(onClick = onStart) {
                Text(stringResource(R.string.rail_desktop))
            }
            OutlinedButton(onClick = onSettings, modifier = Modifier.padding(top = 12.dp)) {
                Text(stringResource(R.string.rail_setup))
            }
            if (stage.isNotEmpty()) {
                Text(stage, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 16.dp))
            }
        }
    }
}

private const val PERF_TAB = "desktop-performance"

@Composable
private fun DesktopSettingsScreen(onBack: () -> Unit) {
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

    val drivers = remember { DriverMenus(context as android.app.Activity, Handler(Looper.getMainLooper())) }
    var gpuDrivers by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { drivers.refreshPairs() }
        gpuDrivers = runCatching { drivers.summary() }.getOrNull()
    }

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
        }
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
            } else {
                ModeSheetRows(
                    ModeSettings(
                        mode = mode, resolution = resolution, resolutionPortrait = resolutionPortrait,
                        panelSize = panel, hdr = hdrOn, hdrReason = hdrReason, hdrDisplay = hdrDisplay,
                        zeroCopy = zeroCopyOn, upscaler = upscaler, upscaleSharpness = upscaleSharpness,
                        upscaleFrameGenOrder = upscaleFrameGenOrder, frameGen = FrameGen.mode(context),
                        gpuDrivers = gpuDrivers, touchMode = touchMode, pen = pen, suspendPolicy = suspendPolicy,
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
                        summary?.let { Text(it, modifier = Modifier.padding(start = 4.dp, top = 6.dp)) }
                    }),
                )
            }
        }
    }
      }
    }
}
