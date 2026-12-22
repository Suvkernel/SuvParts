package com.suvkernel.suvparts.ui

import com.suvkernel.suvparts.data.Haptics
import com.suvkernel.suvparts.monitor.MonitorText
import com.suvkernel.suvparts.monitor.DrainStats
import com.suvkernel.suvparts.monitor.Gauge
import com.suvkernel.suvparts.monitor.BatteryMonitor
import com.suvkernel.suvparts.data.InfoDetail
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.Drain
import com.suvkernel.suvparts.data.SmartCharge
import com.suvkernel.suvparts.data.SysBrowser
import com.suvkernel.suvparts.data.Modules
import android.provider.OpenableColumns
import android.net.Uri
import com.suvkernel.suvparts.data.PowerAction
import com.suvkernel.suvparts.root.RootShell
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.os.SystemClock
import android.graphics.drawable.Drawable
import android.content.Intent
import android.content.pm.PackageManager
import com.suvkernel.suvparts.apps.AppRule
import com.suvkernel.suvparts.apps.PerApp
import com.suvkernel.suvparts.data.ChargeLog
import com.suvkernel.suvparts.data.Detect
import com.suvkernel.suvparts.data.Hardware
import com.suvkernel.suvparts.data.Thermal
import com.suvkernel.suvparts.ota.KernelBackup
import com.suvkernel.suvparts.ota.ZipFlash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.suvkernel.suvparts.data.Insights
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Nodes
import com.suvkernel.suvparts.data.Prefs
import com.suvkernel.suvparts.data.Snapshot
import com.suvkernel.suvparts.data.SysFs
import com.suvkernel.suvparts.data.Tuning
import com.suvkernel.suvparts.ota.KernelOta
import com.suvkernel.suvparts.data.Knobs
import com.suvkernel.suvparts.data.KernelLog
import com.suvkernel.suvparts.data.SettingsGuard
import com.suvkernel.suvparts.ota.AppOta
import com.suvkernel.suvparts.jobs.BackgroundJobs
import com.suvkernel.suvparts.data.RefreshRate
import com.suvkernel.suvparts.data.ZramWriteback
import com.suvkernel.suvparts.data.SavedSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface Gate {
    data object Checking : Gate
    data object NoRoot : Gate
    data class NotSuvkernel(val release: String) : Gate
    data object Ready : Gate
}

sealed interface OtaState {
    data object Idle : OtaState
    data object Checking : OtaState
    data class Failed(val message: String) : OtaState
    /** [installed] is the running build, null when it could not be read */
    data class Found(val release: KernelOta.Release, val installed: Int?) : OtaState {
        val newer get() = release.crossLine || installed == null || release.build > installed
        /** The phone runs a test build past the latest release: flashing it would go back */
        val older get() = !release.crossLine && installed != null && release.build < installed
    }
    data class Downloading(val release: KernelOta.Release, val progress: Float) : OtaState
    data class Ready(val release: KernelOta.Release, val zip: File) : OtaState
    data class Flashing(val release: KernelOta.Release) : OtaState
    data class Flashed(val release: KernelOta.Release, val ok: Boolean, val log: List<String>) : OtaState
}

/** SuvParts' own update, from its GitHub releases */
sealed interface AppOtaState {
    data object Idle : AppOtaState
    data object Checking : AppOtaState
    data class Failed(val message: String) : AppOtaState
    data class Found(val release: AppOta.Release, val installed: String) : AppOtaState {
        val newer get() = AppOta.isNewer(release.version, installed)
    }
    data class Downloading(val release: AppOta.Release, val progress: Float) : AppOtaState
    /** Android restarts the app when this succeeds */
    data class Installing(val release: AppOta.Release) : AppOtaState
}

/** The kernel copy kept for a rollback, and what is happening with it */
/** A kernel zip picked by hand, from reading it to flashing it */
sealed interface ZipState {
    data object Idle : ZipState
    data object Reading : ZipState
    data class Failed(val message: String) : ZipState
    data class Ready(val info: ZipFlash.Info) : ZipState
    data class Flashing(val info: ZipFlash.Info) : ZipState
    data class Flashed(val info: ZipFlash.Info, val ok: Boolean, val log: List<String>) : ZipState
}

data class BackupState(
    val info: KernelBackup.Info? = null,
    val loaded: Boolean = false,
    val busy: Boolean = false,
    /** Set after a restore; the old kernel runs from the next boot */
    val restored: Boolean = false,
)

/** An app with a launcher icon, for the per-app list */
data class LaunchableApp(val pkg: String, val label: String, val icon: Drawable?)

/** A kernel file shown in the node editor */
data class NodeValue(val path: String, val value: String?, val saved: Boolean)

/** Android gives each user a block of this many uids; the app id is the uid within it */
private const val PER_USER_RANGE = 100_000

/** Twice: a lower max only takes once the min under it has come down, and the other way round */
private const val DEFAULT_PASSES = 2
/** Lines the live log keeps; older ones scroll out, the export still has them all */
private const val LOG_MAX_LINES = 5000
/** New log lines reach the screen at most this often */
private const val LOG_PUBLISH_MS = 200L

class MainViewModel(app: Application) : AndroidViewModel(app) {
    /** A message in the user's language */
    private fun str(id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)
    /** English text from the data and update code, in the user's language when known */
    private fun trText(text: String): String = Tr.of(getApplication(), text)

    private val prefs = Prefs(app)
    private val otaDir = File(app.cacheDir, "ota")
    private val appOtaDir = File(app.cacheDir, "app-ota")

    private val _gate = MutableStateFlow<Gate>(Gate.Checking)
    val gate: StateFlow<Gate> = _gate.asStateFlow()

    private val _snap = MutableStateFlow(Snapshot())
    val snap: StateFlow<Snapshot> = _snap.asStateFlow()

    private val _tuning = MutableStateFlow<Tuning?>(null)
    val tuning: StateFlow<Tuning?> = _tuning.asStateFlow()

    private val _ota = MutableStateFlow<OtaState>(OtaState.Idle)
    val ota: StateFlow<OtaState> = _ota.asStateFlow()

    private val _appOta = MutableStateFlow<AppOtaState>(AppOtaState.Idle)
    val appOta: StateFlow<AppOtaState> = _appOta.asStateFlow()
    private var appOtaJob: Job? = null

    private val _updateAlerts = MutableStateFlow(prefs.updateAlerts)
    val updateAlerts: StateFlow<Boolean> = _updateAlerts.asStateFlow()

    private val _refresh = MutableStateFlow<RefreshRate.State?>(null)
    val refresh: StateFlow<RefreshRate.State?> = _refresh.asStateFlow()

    data class WritebackUi(
        val on: Boolean,
        val budgetMb: Int,
        val stat: ZramWriteback.Stat? = null,
        val lastAt: Long = 0,
        val lastMb: Int = 0,
        val running: Boolean = false,
    )
    private val _writeback = MutableStateFlow(WritebackUi(prefs.zramWriteback, prefs.writebackBudgetMb))
    val writeback: StateFlow<WritebackUi> = _writeback.asStateFlow()

    private val _nodes = MutableStateFlow<List<NodeValue>>(emptyList())
    val nodes: StateFlow<List<NodeValue>> = _nodes.asStateFlow()

    /** One line about the last change, for a snackbar */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _wakeups = MutableStateFlow<List<Insights.Wakeup>>(emptyList())
    val wakeups: StateFlow<List<Insights.Wakeup>> = _wakeups.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private val _safetyTripped = MutableStateFlow(prefs.safetyTripped)
    val safetyTripped: StateFlow<Boolean> = _safetyTripped.asStateFlow()

    private val _backup = MutableStateFlow(BackupState())
    val backup: StateFlow<BackupState> = _backup.asStateFlow()

    private val _history = MutableStateFlow<List<KernelOta.Entry>?>(null)
    val history: StateFlow<List<KernelOta.Entry>?> = _history.asStateFlow()
    private val _historyFailed = MutableStateFlow(false)
    val historyFailed: StateFlow<Boolean> = _historyFailed.asStateFlow()

    private val _charge = MutableStateFlow<List<ChargeLog.Sample>>(emptyList())
    val charge: StateFlow<List<ChargeLog.Sample>> = _charge.asStateFlow()

    private val _thermal = MutableStateFlow<Thermal.State?>(null)
    val thermal: StateFlow<Thermal.State?> = _thermal.asStateFlow()

    private val _feel = MutableStateFlow<Hardware.Feel?>(null)
    val feel: StateFlow<Hardware.Feel?> = _feel.asStateFlow()

    private val _rules = MutableStateFlow(PerApp.rules(prefs))
    val rules: StateFlow<Map<String, AppRule>> = _rules.asStateFlow()

    private val _watcherOn = MutableStateFlow(PerApp.watcherOn(app))
    val watcherOn: StateFlow<Boolean> = _watcherOn.asStateFlow()

    private val _apps = MutableStateFlow<List<LaunchableApp>?>(null)
    val apps: StateFlow<List<LaunchableApp>?> = _apps.asStateFlow()

    /** Share of the time since boot spent in deep sleep (0..1) */
    val deepSleepShare: Float
        get() {
            val total = SystemClock.elapsedRealtime()
            val awake = SystemClock.uptimeMillis()
            return if (total > 0) (total - awake).toFloat() / total else 0f
        }

    val lastChargeLimit get() = prefs.lastChargeLimit
    private val _savedCount = MutableStateFlow(prefs.savedNodes.size)
    /** How many kernel files are written again at boot */
    val savedCount: StateFlow<Int> = _savedCount.asStateFlow()
    private fun savedChanged() { _savedCount.value = prefs.savedNodes.size }
    val savedPaths: Set<String> get() = prefs.savedNodes.keys

    private var otaJob: Job? = null

    private companion object {
        /** Min frequencies above the old max only take on a second pass */
        const val APPLY_PASSES = 2
        /** A kernel file that blocks longer than this on read is given up */
        const val FILE_READ_TIMEOUT_S = 2
    }

    init {
        recheck()
    }

    fun recheck() {
        viewModelScope.launch {
            _gate.value = Gate.Checking
            _gate.value = when (val r = Detect.check()) {
                Detect.Result.NoRoot -> Gate.NoRoot
                is Detect.Result.NotSuvkernel -> Gate.NotSuvkernel(r.release)
                Detect.Result.Ok -> Gate.Ready
            }
            if (_gate.value == Gate.Ready) {
                ChargeLog.ensureRunning()
                if (prefs.romChargingOff) SmartCharge.setRomCharging(true)
                SmartCharge.apply(smartConfig())
                BackgroundJobs.sync(getApplication())
                if (prefs.keepSettings) guardNow(quiet = true)
            }
            if (prefs.batteryMonitor) BatteryMonitor.start(getApplication())
        }
    }

    suspend fun refreshLive() {
        KernelRepo.snapshot()?.let {
            _snap.value = it
            // The monitor has no root to read this itself
            if (it.chargeFullUah > 0 && it.chargeFullUah != prefs.chargeFullUah) prefs.chargeFullUah = it.chargeFullUah
        }
        refreshMonitor()
    }

    fun loadTuning() {
        viewModelScope.launch { _tuning.value = KernelRepo.tuning() }
    }

    fun messageShown() {
        _message.value = null
    }

    // ---- Display and battery ----

    fun setDcDimming(on: Boolean) = launchThen(live = true) {
        SavedSettings.rememberOwnFiles(prefs)
        if (KernelRepo.setDcDimming(on)) prefs.dcDimming = on
    }

    fun setDcThreshold(level: Int) = launchThen(live = true) {
        SavedSettings.rememberOwnFiles(prefs)
        if (KernelRepo.setDcThreshold(level)) prefs.dcThreshold = level
    }

    fun setChargeLimitOn(on: Boolean) =
        setChargeLimit(if (on) prefs.lastChargeLimit else KernelRepo.CHARGE_LIMIT_OFF)

    fun setChargeLimit(percent: Int) = launchThen(live = true) {
        SavedSettings.rememberOwnFiles(prefs)
        if (KernelRepo.setChargeLimit(percent)) {
            prefs.chargeLimit = percent
            if (percent < KernelRepo.CHARGE_LIMIT_OFF) prefs.lastChargeLimit = percent
            // The overnight hold and the daytime level follow the charge limit
            SmartCharge.apply(smartConfig())
        }
    }

    // ---- Smart charging ----

    data class SmartUi(val heatC: Int?, val fullByMin: Int?, val romOff: Boolean, val forceFast: Boolean,
                       val state: SmartCharge.State = SmartCharge.State.Idle)

    private val _smart = MutableStateFlow(SmartUi(prefs.heatPauseC, prefs.fullByMin, prefs.romChargingOff, prefs.forceFast))
    val smart: StateFlow<SmartUi> = _smart.asStateFlow()

    private fun smartConfig() = SmartCharge.Config(
        heatC = prefs.heatPauseC, fullByMin = prefs.fullByMin,
        holdPercent = prefs.lastChargeLimit, dayPercent = prefs.chargeLimit ?: KernelRepo.CHARGE_LIMIT_OFF,
        romOff = prefs.romChargingOff, forceFast = prefs.forceFast,
    )

    private suspend fun pushSmart() {
        SmartCharge.apply(smartConfig())
        _smart.value = SmartUi(prefs.heatPauseC, prefs.fullByMin, prefs.romChargingOff, prefs.forceFast, SmartCharge.state())
    }

    fun setForceFast(on: Boolean) = launchThen(live = true) {
        prefs.forceFast = on
        pushSmart()
    }

    fun setRomChargingOff(off: Boolean) = launchThen(live = true) {
        if (SmartCharge.setRomCharging(off)) prefs.romChargingOff = off
        pushSmart()
    }

    fun setHeatPause(tempC: Int?) = launchThen(live = true) {
        prefs.heatPauseC = tempC
        pushSmart()
    }

    fun setFullBy(min: Int?) = launchThen(live = true) {
        prefs.fullByMin = min
        pushSmart()
    }

    fun loadSmartState() {
        viewModelScope.launch { _smart.update { it.copy(state = SmartCharge.state()) } }
    }

    // ---- Card details ----

    private val _detail = MutableStateFlow<List<InfoDetail.Section>?>(null)
    val detail: StateFlow<List<InfoDetail.Section>?> = _detail.asStateFlow()

    fun clearDetail() { _detail.value = null }

    suspend fun loadDetail(kind: InfoDetail.Kind) {
        val rows = InfoDetail.read(kind).toMutableList()
        if (kind == InfoDetail.Kind.Sleep) {
            // Time asleep comes from the clocks, not a file
            val total = SystemClock.elapsedRealtime(); val awake = SystemClock.uptimeMillis()
            rows.add(0, InfoDetail.Section("Since boot", listOf(
                InfoDetail.Row("Deep sleep", String.format(java.util.Locale.US, "%.0f%%", (total - awake) * 100f / total)),
                InfoDetail.Row("Asleep", duration((total - awake) / 1000)),
                InfoDetail.Row("Awake", duration(awake / 1000)),
            )))
        }
        // Labels come from the kernel scripts in English; show them in the user's language
        _detail.value = rows.map { s ->
            s.copy(title = trText(s.title), rows = s.rows.map { it.copy(label = trText(it.label), value = trText(it.value)) })
        }
    }

    // ---- Battery use by app ----

    data class AppUse(val use: Drain.Use, val label: String, val icon: Drawable?)
    data class DrainUi(val report: Drain.Report?, val apps: List<AppUse>, val loaded: Boolean = false)

    private val _drain = MutableStateFlow(DrainUi(null, emptyList()))
    val drain: StateFlow<DrainUi> = _drain.asStateFlow()

    fun loadDrain() {
        viewModelScope.launch {
            val r = Drain.read()
            val apps = withContext(Dispatchers.IO) { r?.uses.orEmpty().map { label(it) } }
            _drain.value = DrainUi(r, apps, loaded = true)
        }
    }

    fun resetDrain() {
        viewModelScope.launch {
            if (Drain.reset()) _message.value = str(R.string.msg_drain_reset)
            loadDrain()
        }
    }

    private val uidNames = mapOf(
        0 to R.string.uid_root, 1000 to R.string.uid_system, 1001 to R.string.uid_radio,
        1002 to R.string.uid_bluetooth, 1010 to R.string.uid_wifi, 1013 to R.string.uid_media,
        1041 to R.string.uid_audio, 1047 to R.string.uid_camera, 2000 to R.string.uid_shell,
    )

    /** An app's name and icon for a kernel uid; system ids get a plain name */
    private fun label(u: Drain.Use): AppUse {
        val app = getApplication<Application>()
        val appId = u.uid % PER_USER_RANGE
        uidNames[appId]?.let { return AppUse(u, app.getString(it), null) }
        val pm = app.packageManager
        val pkgs = pm.getPackagesForUid(u.uid).orEmpty()
        val info = pkgs.firstNotNullOfOrNull {
            runCatching { pm.getApplicationInfo(it, PackageManager.ApplicationInfoFlags.of(0)) }.getOrNull()
        } ?: return AppUse(u, pm.getNameForUid(u.uid) ?: "uid ${u.uid}", null)
        val name = pm.getApplicationLabel(info).toString() + if (pkgs.size > 1) " +${pkgs.size - 1}" else ""
        return AppUse(u, name, pm.getApplicationIcon(info))
    }

    // ---- Battery monitor ----

    private val _monitor = MutableStateFlow(prefs.batteryMonitor)
    val monitor: StateFlow<Boolean> = _monitor.asStateFlow()

    private val _monitorLines = MutableStateFlow<MonitorText.Lines?>(null)
    val monitorLines: StateFlow<MonitorText.Lines?> = _monitorLines.asStateFlow()

    /** The same figures the notification shows, for the Power tab */
    private suspend fun refreshMonitor() {
        if (!prefs.batteryMonitor) { _monitorLines.value = null; return }
        val app = getApplication<Application>()
        val g = Gauge.read(app)
        val plugged = _snap.value.usbOnline
        _monitorLines.value = MonitorText.lines(app, g, DrainStats(app).totals(g.remainingUah),
            prefs.chargeFullUah, plugged, 0, BatteryMonitor.shown(app))
    }

    private val _monitorShown = MutableStateFlow(BatteryMonitor.shown(getApplication()))
    val monitorShown: StateFlow<Set<MonitorText.Item>> = _monitorShown.asStateFlow()

    fun toggleMonitorItem(item: MonitorText.Item) {
        val hidden = prefs.monitorHidden.toMutableSet()
        if (!hidden.add(item.name)) hidden.remove(item.name)
        prefs.monitorHidden = hidden
        _monitorShown.value = BatteryMonitor.shown(getApplication())
        viewModelScope.launch { refreshMonitor() }
    }

    fun setMonitor(on: Boolean) {
        prefs.batteryMonitor = on
        _monitor.value = on
        if (on) BatteryMonitor.start(getApplication()) else BatteryMonitor.stop(getApplication())
    }

    fun setInputSuspend(on: Boolean) = launchThen(live = true) { KernelRepo.setInputSuspend(on) }

    fun loadWakeups() {
        viewModelScope.launch { _wakeups.value = Insights.topWakeups() }
    }

    fun power(action: PowerAction) {
        viewModelScope.launch { RootShell.run(action.command) }
    }

    // ---- Live kernel log ----

    private val _klog = MutableStateFlow<List<KernelLog.Line>>(emptyList())
    val klog: StateFlow<List<KernelLog.Line>> = _klog.asStateFlow()
    private var klogJob: Job? = null

    /**
     * Follows the kernel log while the log screen is open: lines are parsed
     * as they arrive and handed to the screen in batches, so a burst of
     * thousands (the whole buffer at the start) costs one redraw, not one each.
     */
    fun startLog() {
        if (klogJob?.isActive == true) return
        klogJob = viewModelScope.launch(Dispatchers.Default) {
            val buf = ArrayDeque<KernelLog.Line>()
            val raw = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.UNLIMITED)
            val reader = launch { KernelLog.stream().collect { raw.send(it) } }
            var id = 0L
            try {
                while (kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive == true) {
                    var got = false
                    while (true) {
                        val line = raw.tryReceive().getOrNull() ?: break
                        buf.addLast(KernelLog.parse(id++, line))
                        if (buf.size > LOG_MAX_LINES) buf.removeFirst()
                        got = true
                    }
                    if (got) _klog.value = buf.toList()
                    kotlinx.coroutines.delay(LOG_PUBLISH_MS)
                }
            } finally {
                reader.cancel()
            }
        }
    }

    /** Stops following; the su process reading the log ends with it */
    fun stopLog() {
        klogJob?.cancel()
        klogJob = null
    }

    /** Saves the whole kernel log as a text file, with the kernel and time on top */
    fun exportLog(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val ok = runCatching {
                val lines = KernelLog.all()
                val text = buildString {
                    appendLine("Kernel log, SuvParts ${AppOta.installedVersion(app)}")
                    appendLine(_snap.value.kernelVersion.ifEmpty { "-" })
                    appendLine(java.text.DateFormat.getDateTimeInstance().format(java.util.Date()))
                    appendLine()
                    lines.forEach { appendLine(it.plain) }
                }
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: error("No file")
                }
            }.isSuccess
            _message.value = str(if (ok) R.string.log_saved else R.string.log_save_failed)
        }
    }

    /** One read of the kernel log; the live view calls this in a loop */
    suspend fun refreshLog() {
        _log.value = Insights.kernelLog()
    }

    fun loadLog() {
        viewModelScope.launch { _log.value = Insights.kernelLog() }
    }

    fun loadCharge() {
        viewModelScope.launch { _charge.value = ChargeLog.read() }
        loadSmartState()
    }

    fun loadThermal() {
        viewModelScope.launch { _thermal.value = Thermal.read() }
    }

    // ---- Boot safety ----

    /** The user trusts the saved settings again: apply them now and from the next boot */
    fun safetyApplyAgain() {
        prefs.safetyTripped = false
        prefs.unstableBoots = 0
        _safetyTripped.value = false
        viewModelScope.launch {
            repeat(APPLY_PASSES) { KernelRepo.writeAll(prefs.savedNodes) }
            _message.value = str(R.string.msg_saved_applied)
        }
    }

    // ---- Keep settings over other kernel apps ----

    private val _keepSettings = MutableStateFlow(prefs.keepSettings)
    val keepSettings: StateFlow<Boolean> = _keepSettings.asStateFlow()
    /** Other kernel apps installed, by name */
    val otherManagers: List<String> by lazy { SettingsGuard.otherManagers(getApplication()) }
    private val _guardLast = MutableStateFlow(prefs.guardLastAt to prefs.guardLastCount)
    val guardLast: StateFlow<Pair<Long, Int>> = _guardLast.asStateFlow()

    fun setKeepSettings(on: Boolean) {
        prefs.keepSettings = on
        _keepSettings.value = on
        BackgroundJobs.sync(getApplication())
        if (on) guardNow(quiet = false)
    }

    /** Puts back saved settings another app changed; [quiet] says nothing when all were in place */
    fun guardNow(quiet: Boolean = false) = launchThen(tuning = true) {
        val back = SettingsGuard.run(prefs)
        _guardLast.value = prefs.guardLastAt to prefs.guardLastCount
        if (back.isNotEmpty()) {
            _message.value = getApplication<Application>().resources
                .getQuantityString(R.plurals.guard_put_back, back.size, back.size)
        } else if (!quiet) {
            _message.value = str(R.string.guard_all_in_place)
        }
    }

    private val _bootSafety = MutableStateFlow(prefs.bootSafety)
    val bootSafety: StateFlow<Boolean> = _bootSafety.asStateFlow()

    fun setBootSafety(on: Boolean) {
        prefs.bootSafety = on
        // Start counting from this boot, not from earlier restarts
        prefs.unstableBoots = 0
        if (!on) {
            prefs.safetyTripped = false
            _safetyTripped.value = false
        }
        _bootSafety.value = on
    }

    fun safetyClear() {
        prefs.safetyTripped = false
        prefs.unstableBoots = 0
        _safetyTripped.value = false
        clearSaved()
    }

    // ---- Touch and vibration ----

    /** Flashlight current in mA (0 = the ROM's own); null until read or on an older kernel */
    private val _flashlight = MutableStateFlow<Int?>(null)
    val flashlight: StateFlow<Int?> = _flashlight.asStateFlow()
    private val _flashlightRead = MutableStateFlow(false)
    val flashlightRead: StateFlow<Boolean> = _flashlightRead.asStateFlow()

    fun loadFlashlight() {
        viewModelScope.launch {
            _flashlight.value = KernelRepo.flashlightMa()
            _flashlightRead.value = true
        }
    }

    /** Kept for boot like every other setting, and undone by Restore defaults */
    fun setFlashlight(ma: Int) {
        viewModelScope.launch {
            val values = KernelRepo.flashlight(ma)
            SavedSettings.rememberBefore(prefs, values.keys)
            val ok = KernelRepo.writeAll(values)
            prefs.saveNodes(ok)
            savedChanged()
            if (ok.isEmpty()) _message.value = str(R.string.msg_kernel_refused)
            _flashlight.value = KernelRepo.flashlightMa()
        }
    }

    fun loadFeel() {
        viewModelScope.launch { _feel.value = Hardware.feel() }
    }

    private fun writeFeel(values: Map<String, String>) {
        viewModelScope.launch {
            SavedSettings.rememberBefore(prefs, values.keys)
            val ok = KernelRepo.writeAll(values)
            prefs.saveNodes(ok)
            savedChanged()
            if (ok.isEmpty() && values.isNotEmpty()) _message.value = str(R.string.msg_driver_refused)
            _feel.value = Hardware.feel()
        }
    }

    fun setFastTouch(on: Boolean) {
        val f = _feel.value ?: return
        writeFeel(Hardware.touchValues(f.paths, on, f.gameMode).filterKeys { it == f.paths.touchRate })
    }

    fun setGameMode(on: Boolean) {
        val f = _feel.value ?: return
        writeFeel(Hardware.touchValues(f.paths, f.fastTouch, on).filterKeys { it == f.paths.touchGame })
    }

    private val _haptics = MutableStateFlow(Haptics.Kind.entries.associateWith { Haptics.level(getApplication(), it) })
    val haptics: StateFlow<Map<Haptics.Kind, Haptics.Level>> = _haptics.asStateFlow()

    fun setHaptic(kind: Haptics.Kind, level: Haptics.Level) {
        viewModelScope.launch {
            if (Haptics.set(kind, level)) _haptics.update { it + (kind to level) }
            else _message.value = str(R.string.msg_vibration_refused)
        }
    }

    // ---- Per-app ----

    fun refreshWatcher() {
        _watcherOn.value = PerApp.watcherOn(getApplication())
    }

    fun setWatcher(on: Boolean) {
        viewModelScope.launch {
            if (!PerApp.setWatcher(getApplication(), on)) _message.value = str(R.string.msg_watcher_failed)
            refreshWatcher()
        }
    }

    fun setRule(rule: AppRule) {
        prefs.setAppRule(rule.pkg, if (rule.isEmpty) null else rule.encode())
        _rules.value = PerApp.rules(prefs)
    }

    fun loadApps() {
        if (_apps.value != null) return
        viewModelScope.launch {
            val pm = getApplication<Application>().packageManager
            _apps.value = withContext(Dispatchers.IO) {
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
                    .map { it.activityInfo.applicationInfo }
                    .distinctBy { it.packageName }
                    .filter { it.packageName != getApplication<Application>().packageName }
                    .map { LaunchableApp(it.packageName, pm.getApplicationLabel(it).toString(), pm.getApplicationIcon(it)) }
                    .sortedBy { it.label.lowercase() }
            }
        }
    }

    // ---- Kernel backup ----

    fun loadBackup() {
        viewModelScope.launch { _backup.update { it.copy(info = KernelBackup.info(), loaded = true) } }
    }

    private fun installedLabel() = _snap.value.buildNumber?.let { "#$it" } ?: _snap.value.kernelRelease

    fun backupNow() {
        viewModelScope.launch {
            _backup.update { it.copy(busy = true) }
            val ok = KernelBackup.save(installedLabel())
            _backup.value = BackupState(KernelBackup.info(), loaded = true)
            _message.value = if (ok) str(R.string.msg_backup_done, installedLabel()) else str(R.string.msg_backup_failed)
        }
    }

    fun restoreBackup() {
        viewModelScope.launch {
            _backup.update { it.copy(busy = true) }
            val ok = KernelBackup.restore()
            _backup.update { it.copy(busy = false, restored = ok) }
            if (!ok) _message.value = str(R.string.msg_restore_failed)
        }
    }

    // ---- Tuning ----

    /** The profile the kernel's values match now; null when they are the user's own mix */
    fun activeProfile(t: Tuning): KernelRepo.Profile? {
        val matches = KernelRepo.matchingProfiles(t, prefs.savedNodes, prefs.bootDefaults)
        return matches.firstOrNull { it.name == prefs.lastProfile } ?: matches.firstOrNull()
    }

    fun applyProfile(p: KernelRepo.Profile) {
        val t = _tuning.value ?: return
        prefs.lastProfile = p.name
        if (p != KernelRepo.Profile.Default) {
            apply(KernelRepo.profile(p, t), "${p.name} profile applied")
            return
        }
        // Puts the boot values back and stops setting these files at boot
        val values = KernelRepo.profile(p, t, prefs.bootDefaults)
        launchThen(tuning = true) {
            repeat(DEFAULT_PASSES) { KernelRepo.writeAll(values) }
            values.keys.forEach { prefs.forgetNode(it) }
            savedChanged()
            _message.value = if (prefs.bootDefaults.isEmpty())
                str(R.string.msg_defaults_full_range)
            else str(R.string.msg_defaults_back)
        }
    }

    /**
     * Writes the files, keeps the ones that took for boot, and re-reads the tab.
     * Some files may be missing (not every phone has all six UFS LUNs), so only
     * a change that took nowhere counts as refused.
     */
    fun apply(values: Map<String, String>, done: String? = null) = launchThen(tuning = true) {
        SavedSettings.rememberBefore(prefs, values.keys)
        val ok = KernelRepo.writeAll(values)
        prefs.saveNodes(ok)
        savedChanged()
        _message.value = if (ok.isEmpty()) str(R.string.msg_kernel_refused) else done
    }

    /** Puts back the values power save replaced, and stops setting them at boot */
    fun powerSaveOff() {
        val t = _tuning.value ?: return
        val paths = Knobs.powerSave(t).keys
        val defaults = prefs.bootDefaults
        val values = paths.mapNotNull { p -> defaults[p]?.let { p to it } }.toMap()
        launchThen(tuning = true) {
            repeat(DEFAULT_PASSES) { KernelRepo.writeAll(values) }
            paths.forEach { prefs.forgetNode(it) }
            savedChanged()
            _message.value = str(R.string.msg_power_save_off)
        }
    }

    /** Puts the kernel's own values back now, then forgets the saved settings */
    fun restoreKernelDefaults() = launchThen(live = true, tuning = true) {
        val r = SavedSettings.restoreDefaults(prefs)
        savedChanged()
        _haptics.value = Haptics.Kind.entries.associateWith { Haptics.level(getApplication(), it) }
        _feel.value = Hardware.feel()
        _message.value = getApplication<Application>().let { a ->
            if (r.later == 0) a.getString(R.string.defaults_done, r.restored)
            else a.getString(R.string.defaults_done_later, r.restored, r.later)
        }
    }

    // ---- Settings backup ----

    /** A backup file read and waiting for the user to confirm it */
    private val _pendingBackup = MutableStateFlow<Pair<Uri, SavedSettings.Backup>?>(null)
    val pendingBackup: StateFlow<Pair<Uri, SavedSettings.Backup>?> = _pendingBackup.asStateFlow()

    fun exportSettings(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val json = SavedSettings.toJson(prefs, AppOta.installedVersion(app), _snap.value.buildNumber?.let { "#$it" }.orEmpty())
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) } ?: error("no stream")
                }
            }.isSuccess
            _message.value = app.getString(if (ok) R.string.backup_saved else R.string.backup_save_failed)
        }
    }

    /** Reads [uri] and asks for confirmation; nothing changes yet */
    fun readBackup(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            runCatching {
                withContext(Dispatchers.IO) {
                    val text = app.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: error("no stream")
                    SavedSettings.fromJson(text)
                }
            }.onSuccess { _pendingBackup.value = uri to it }
                .onFailure { _message.value = app.getString(R.string.backup_read_failed, it.message ?: "") }
        }
    }

    fun cancelImport() { _pendingBackup.value = null }

    /** Replaces the settings with the backup's and applies them right away */
    fun importSettings() {
        val (_, b) = _pendingBackup.value ?: return
        _pendingBackup.value = null
        launchThen(live = true, tuning = true) {
            val app = getApplication<Application>()
            prefs.importAll(b.values)
            val took = SavedSettings.apply(prefs)
            Look.load(prefs)
            BackgroundJobs.sync(app)
            savedChanged()
            _rules.value = PerApp.rules(prefs)
            _updateAlerts.value = prefs.updateAlerts
            _writeback.value = WritebackUi(prefs.zramWriteback, prefs.writebackBudgetMb)
            _feel.value = Hardware.feel()
            _message.value = app.getString(R.string.backup_restored_msg, took)
        }
    }

    fun clearSaved() {
        prefs.clearAll()
        savedChanged()
        _message.value = str(R.string.msg_saved_cleared)
        loadNodes()
    }

    // ---- Folder browser (Kernel files) ----

    /** One folder of /sys or /proc/sys; entries null while reading, failed when it could not be listed */
    data class Folder(val path: String, val entries: List<SysBrowser.Entry>?, val failed: Boolean = false)

    private val _folder = MutableStateFlow(Folder(SysBrowser.ROOTS.first(), null))
    val folder: StateFlow<Folder> = _folder.asStateFlow()

    fun openFolder(path: String) {
        _folder.value = Folder(path, null)
        viewModelScope.launch {
            val list = SysBrowser.list(path)
            // Only if the user is still on this folder
            if (_folder.value.path == path) _folder.value = Folder(path, list.orEmpty(), failed = list == null)
        }
    }

    private fun refreshFolder(changed: String) {
        val dir = changed.substringBeforeLast('/')
        if (_folder.value.path == dir) openFolder(dir)
    }

    // ---- Kernel modules ----

    private val _modules = MutableStateFlow<List<Modules.Loaded>?>(null)
    val modules: StateFlow<List<Modules.Loaded>?> = _modules.asStateFlow()
    private val _library = MutableStateFlow<List<Modules.LibraryEntry>?>(null)
    val library: StateFlow<List<Modules.LibraryEntry>?> = _library.asStateFlow()
    private val _moduleDetails = MutableStateFlow<Modules.Details?>(null)
    val moduleDetails: StateFlow<Modules.Details?> = _moduleDetails.asStateFlow()
    private val _bootModules = MutableStateFlow(prefs.bootModules)
    val bootModules: StateFlow<Map<String, String>> = _bootModules.asStateFlow()
    private val _moduleBusy = MutableStateFlow(false)
    val moduleBusy: StateFlow<Boolean> = _moduleBusy.asStateFlow()

    fun loadModules() {
        viewModelScope.launch {
            _modules.value = Modules.loaded()
            _library.value = Modules.library()
        }
    }

    fun openModule(name: String) {
        _moduleDetails.value = null
        viewModelScope.launch { _moduleDetails.value = Modules.details(name) }
    }

    fun closeModule() { _moduleDetails.value = null }

    private fun moduleJob(block: suspend () -> String) {
        viewModelScope.launch {
            _moduleBusy.value = true
            _message.value = trText(block())
            _moduleBusy.value = false
            loadModules()
        }
    }

    fun unloadModule(name: String) = moduleJob {
        closeModule()
        Modules.unload(name)?.let { "$name was not unloaded: $it" } ?: "$name unloaded"
    }

    fun loadLibraryModule(entry: Modules.LibraryEntry, params: String) = moduleJob {
        Modules.load(entry.path, params)?.let { "${entry.name} was not loaded: $it" } ?: "${entry.name} loaded"
    }

    fun setModuleParam(module: String, param: String, value: String) {
        viewModelScope.launch {
            val ok = Modules.setParam(module, param, value)
            _message.value = if (ok) str(R.string.msg_param_set, param, value) else str(R.string.msg_value_refused, value, param)
            _moduleDetails.value = Modules.details(module)
        }
    }

    /** Copies a .ko picked from storage into the module library */
    fun importModule(uri: Uri) = moduleJob {
        val app = getApplication<Application>()
        val name = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "module.ko"
        val tmp = File(app.cacheDir, "import.ko")
        val copied = withContext(Dispatchers.IO) {
            runCatching {
                app.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } } != null
            }.getOrDefault(false)
        }
        if (!copied) return@moduleJob str(R.string.msg_read_failed, name)
        val err = Modules.addToLibrary(tmp.absolutePath, name)
        tmp.delete()
        err?.let { "$name was not added: $it" } ?: "$name added to the library"
    }

    fun removeLibraryModule(entry: Modules.LibraryEntry) = moduleJob {
        setBootModule(entry.path, null)
        if (Modules.removeFromLibrary(entry.path)) "${entry.file} removed" else "${entry.file} could not be removed"
    }

    /** params null takes the module off the boot list */
    fun setBootModule(path: String, params: String?) {
        val now = prefs.bootModules.toMutableMap()
        if (params == null) now.remove(path) else now[path] = params.trim()
        prefs.bootModules = now
        _bootModules.value = now
    }

    // ---- Node editor ----

    /** Files the editor lists: everything SuvParts knows, plus anything saved by hand */
    private fun knownNodes(): List<String> = buildList {
        add(Nodes.DC_DIMMING); add(Nodes.DC_THRESHOLD)
        add(Nodes.CHARGE_END); add(Nodes.CHARGE_START)
        Nodes.CPU_POLICIES.forEach { (p, _) ->
            listOf("scaling_governor", "scaling_min_freq", "scaling_max_freq", "scaling_cur_freq")
                .forEach { add(Nodes.cpu(p, it)) }
        }
        add(Nodes.GPU_GOVERNOR); add(Nodes.GPU_MAX_PWRLEVEL); add(Nodes.GPU_MIN_PWRLEVEL)
        add(Nodes.GPU_CLOCK); add(Nodes.GPU_BUSY)
        add(Nodes.SWAPPINESS); add(Nodes.VFS_CACHE_PRESSURE); add(Nodes.DIRTY_RATIO); add(Nodes.MGLRU)
        add(Nodes.ZRAM_ALGO); add(Nodes.ZRAM_RECOMP); add(Nodes.ZRAM_SIZE)
        add(Nodes.ioScheduler(Nodes.BLOCK_DEVICES.first())); add(Nodes.readAhead(Nodes.BLOCK_DEVICES.first()))
        add(Nodes.TCP_CONGESTION); add(Nodes.SCHED_ENERGY_AWARE); add(Nodes.SCHED_BORE)
        add(Nodes.BATT_POWER); add(Nodes.USB_POWER); add(Nodes.BOARD_TEMP)
        addAll(prefs.savedNodes.keys)
    }.distinct()

    fun loadNodes(extra: String? = null) {
        viewModelScope.launch {
            val paths = knownNodes() + listOfNotNull(extra)
            val values = SysFs.readMany(paths.distinct())
            val saved = prefs.savedNodes.keys
            _nodes.value = paths.distinct().map { NodeValue(it, values[it], it in saved) }
        }
    }

    fun isEditable(path: String) =
        Nodes.EDITABLE_ROOTS.any { path.startsWith(it) } && !path.contains("..")

    fun writeNode(path: String, value: String, keep: Boolean) {
        if (!isEditable(path)) {
            _message.value = str(R.string.msg_nodes_only_sys)
            return
        }
        viewModelScope.launch {
            if (keep) SavedSettings.rememberBefore(prefs, listOf(path))
            val ok = SysFs.write(path, value)
            if (ok && keep) prefs.saveNodes(mapOf(path to value))
            savedChanged()
            if (ok && !keep) prefs.forgetNode(path)
            _message.value = if (ok) null else str(R.string.msg_value_refused, value, path)
            loadNodes(path)
            refreshFolder(path)
        }
    }

    /** Full value of one file; a file that blocks on read is given up after [FILE_READ_TIMEOUT_S] */
    suspend fun readFile(path: String): String? {
        if (!SysBrowser.allowed(path) && !isEditable(path)) return null
        val r = RootShell.run("timeout $FILE_READ_TIMEOUT_S cat ${SysFs.quote(path)} 2>/dev/null")
        return if (r.ok) SysBrowser.printable(r.text.replace('\n', '\u2028')).replace('\u2028', '\n') else null
    }

    fun forgetNode(path: String) {
        prefs.forgetNode(path)
        savedChanged()
        loadNodes()
    }

    // ---- OTA ----

    fun checkOta() {
        otaJob?.cancel()
        otaJob = viewModelScope.launch {
            _ota.value = OtaState.Checking
            _ota.value = runCatching { KernelOta.latest() }.fold(
                onSuccess = { r -> OtaState.Found(r, _snap.value.buildNumber) },
                onFailure = { OtaState.Failed(trText(it.message ?: "Could not reach GitHub")) },
            )
        }
    }

    fun downloadOta(r: KernelOta.Release) {
        otaJob?.cancel()
        otaJob = viewModelScope.launch {
            _ota.value = OtaState.Downloading(r, 0f)
            _ota.value = runCatching {
                KernelOta.download(r, otaDir) { p -> _ota.value = OtaState.Downloading(r, p) }
            }.fold(
                onSuccess = { OtaState.Ready(r, it) },
                onFailure = { OtaState.Failed(trText(it.message ?: "Download failed")) },
            )
        }
    }

    fun cancelOta() {
        otaJob?.cancel()
        otaDir.listFiles()?.forEach { it.delete() }
        _ota.value = OtaState.Idle
    }

    fun flashOta(r: KernelOta.Release, zip: File) {
        otaJob = viewModelScope.launch {
            _ota.value = OtaState.Flashing(r)
            val res = KernelOta.flash(zip, installedLabel())
            zip.delete()
            _ota.value = OtaState.Flashed(r, res.ok, res.log)
            loadBackup()
        }
    }

    // ---- Flash a kernel zip by hand ----

    private val _zip = MutableStateFlow<ZipState>(ZipState.Idle)
    val zip: StateFlow<ZipState> = _zip.asStateFlow()
    private val zipDir get() = File(getApplication<Application>().cacheDir, "zipflash")

    fun pickZip(uri: Uri) {
        viewModelScope.launch {
            _zip.value = ZipState.Reading
            _zip.value = runCatching { ZipFlash.read(getApplication(), uri, zipDir) }
                .fold({ ZipState.Ready(it) }, { ZipState.Failed(trText(it.message ?: "Could not read the zip")) })
        }
    }

    fun flashZip() {
        val info = (_zip.value as? ZipState.Ready)?.info ?: return
        viewModelScope.launch {
            _zip.value = ZipState.Flashing(info)
            val res = KernelOta.flash(info.file, installedLabel())
            info.file.delete()
            _zip.value = ZipState.Flashed(info, res.ok, res.log)
            loadBackup()
        }
    }

    fun clearZip() {
        zipDir.listFiles()?.forEach { it.delete() }
        _zip.value = ZipState.Idle
    }

    fun setUpdateAlerts(on: Boolean) {
        prefs.updateAlerts = on
        _updateAlerts.value = on
        BackgroundJobs.sync(getApplication())
    }

    fun loadRefresh() {
        _refresh.value = RefreshRate.read(getApplication())
    }

    fun setRefresh(mode: RefreshRate.Mode) {
        val s = _refresh.value ?: return
        viewModelScope.launch {
            RefreshRate.set(s, mode)
            loadRefresh()
        }
    }

    fun loadWriteback() {
        viewModelScope.launch {
            _writeback.update {
                it.copy(stat = ZramWriteback.stat(), lastAt = prefs.lastWritebackAt, lastMb = prefs.lastWritebackMb)
            }
        }
    }

    fun setWriteback(on: Boolean) {
        prefs.zramWriteback = on
        _writeback.update { it.copy(on = on) }
        BackgroundJobs.sync(getApplication())
    }

    fun setWritebackBudget(mb: Int) {
        prefs.writebackBudgetMb = mb
        _writeback.update { it.copy(budgetMb = mb) }
    }

    /** One writeback right away, for trying it out; the daily one waits for charging and idle */
    fun runWritebackNow() {
        if (_writeback.value.running) return
        viewModelScope.launch {
            _writeback.update { it.copy(running = true) }
            ZramWriteback.run(prefs.writebackBudgetMb)?.let { mb ->
                prefs.lastWritebackAt = System.currentTimeMillis()
                prefs.lastWritebackMb = mb
            }
            _writeback.update { it.copy(running = false) }
            loadWriteback()
        }
    }

    fun checkAppOta() {
        appOtaJob?.cancel()
        appOtaJob = viewModelScope.launch {
            _appOta.value = AppOtaState.Checking
            _appOta.value = runCatching { AppOta.latest() }.fold(
                onSuccess = { AppOtaState.Found(it, AppOta.installedVersion(getApplication())) },
                onFailure = { AppOtaState.Failed(trText(it.message ?: "Could not reach GitHub")) },
            )
        }
    }

    /** Downloads, checks and installs in one go; on success Android restarts the app */
    fun updateApp(r: AppOta.Release) {
        appOtaJob?.cancel()
        appOtaJob = viewModelScope.launch {
            val app = getApplication<Application>()
            _appOta.value = AppOtaState.Downloading(r, 0f)
            val apk = runCatching {
                AppOta.download(r, appOtaDir) { p -> _appOta.value = AppOtaState.Downloading(r, p) }
            }.getOrElse {
                _appOta.value = AppOtaState.Failed(trText(it.message ?: "Download failed"))
                return@launch
            }
            if (!AppOta.sameSigner(app, apk)) {
                apk.delete()
                _appOta.value = AppOtaState.Failed(app.getString(R.string.app_ota_bad_signer))
                return@launch
            }
            _appOta.value = AppOtaState.Installing(r)
            val res = AppOta.install(app, apk)
            apk.delete()
            // Still running means the install failed
            _appOta.value = AppOtaState.Failed(res.out.lastOrNull { it.isNotBlank() } ?: app.getString(R.string.app_ota_install_failed))
        }
    }

    fun cancelAppOta() {
        appOtaJob?.cancel()
        appOtaDir.listFiles()?.forEach { it.delete() }
        _appOta.value = AppOtaState.Idle
    }

    fun loadHistory() {
        viewModelScope.launch {
            _historyFailed.value = false
            runCatching { KernelOta.history() }
                .onSuccess { _history.value = it }
                .onFailure { _historyFailed.value = true }
        }
    }

    fun reboot() {
        viewModelScope.launch { KernelOta.reboot() }
    }

    private fun launchThen(live: Boolean = false, tuning: Boolean = false, block: suspend () -> Unit) {
        viewModelScope.launch {
            block()
            if (live) refreshLive()
            if (tuning) _tuning.update { KernelRepo.tuning() ?: it }
        }
    }
}
