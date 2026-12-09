package com.suvkernel.suvparts.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.os.SystemClock
import com.suvkernel.suvparts.data.Detect
import com.suvkernel.suvparts.data.Insights
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Nodes
import com.suvkernel.suvparts.data.Prefs
import com.suvkernel.suvparts.data.Snapshot
import com.suvkernel.suvparts.data.SysFs
import com.suvkernel.suvparts.data.Tuning
import com.suvkernel.suvparts.ota.KernelOta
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
        val newer get() = installed == null || release.build > installed
        /** The phone runs a test build past the latest release: flashing it would go back */
        val older get() = installed != null && release.build < installed
    }
    data class Downloading(val release: KernelOta.Release, val progress: Float) : OtaState
    data class Ready(val release: KernelOta.Release, val zip: File) : OtaState
    data class Flashing(val release: KernelOta.Release) : OtaState
    data class Flashed(val release: KernelOta.Release, val ok: Boolean, val log: List<String>) : OtaState
}

/** A kernel file shown in the node editor */
data class NodeValue(val path: String, val value: String?, val saved: Boolean)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val otaDir = File(app.cacheDir, "ota")

    private val _gate = MutableStateFlow<Gate>(Gate.Checking)
    val gate: StateFlow<Gate> = _gate.asStateFlow()

    private val _snap = MutableStateFlow(Snapshot())
    val snap: StateFlow<Snapshot> = _snap.asStateFlow()

    private val _tuning = MutableStateFlow<Tuning?>(null)
    val tuning: StateFlow<Tuning?> = _tuning.asStateFlow()

    private val _ota = MutableStateFlow<OtaState>(OtaState.Idle)
    val ota: StateFlow<OtaState> = _ota.asStateFlow()

    private val _nodes = MutableStateFlow<List<NodeValue>>(emptyList())
    val nodes: StateFlow<List<NodeValue>> = _nodes.asStateFlow()

    /** One line about the last change, for a snackbar */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _wakeups = MutableStateFlow<List<Insights.Wakeup>>(emptyList())
    val wakeups: StateFlow<List<Insights.Wakeup>> = _wakeups.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    /** Share of the time since boot spent in deep sleep (0..1) */
    val deepSleepShare: Float
        get() {
            val total = SystemClock.elapsedRealtime()
            val awake = SystemClock.uptimeMillis()
            return if (total > 0) (total - awake).toFloat() / total else 0f
        }

    val lastChargeLimit get() = prefs.lastChargeLimit
    val savedCount get() = prefs.savedNodes.size

    private var otaJob: Job? = null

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
        }
    }

    suspend fun refreshLive() {
        KernelRepo.snapshot()?.let { _snap.value = it }
    }

    fun loadTuning() {
        viewModelScope.launch { _tuning.value = KernelRepo.tuning() }
    }

    fun messageShown() {
        _message.value = null
    }

    // ---- Display and battery ----

    fun setDcDimming(on: Boolean) = launchThen(live = true) {
        if (KernelRepo.setDcDimming(on)) prefs.dcDimming = on
    }

    fun setDcThreshold(level: Int) = launchThen(live = true) {
        if (KernelRepo.setDcThreshold(level)) prefs.dcThreshold = level
    }

    fun setChargeLimitOn(on: Boolean) =
        setChargeLimit(if (on) prefs.lastChargeLimit else KernelRepo.CHARGE_LIMIT_OFF)

    fun setChargeLimit(percent: Int) = launchThen(live = true) {
        if (KernelRepo.setChargeLimit(percent)) {
            prefs.chargeLimit = percent
            if (percent < KernelRepo.CHARGE_LIMIT_OFF) prefs.lastChargeLimit = percent
        }
    }

    fun setInputSuspend(on: Boolean) = launchThen(live = true) { KernelRepo.setInputSuspend(on) }

    fun loadWakeups() {
        viewModelScope.launch { _wakeups.value = Insights.topWakeups() }
    }

    fun loadLog() {
        viewModelScope.launch { _log.value = Insights.kernelLog() }
    }

    // ---- Tuning ----

    fun applyProfile(p: KernelRepo.Profile) {
        val t = _tuning.value ?: return
        apply(KernelRepo.profile(p, t), "${p.name} profile applied")
    }

    /**
     * Writes the files, keeps the ones that took for boot, and re-reads the tab.
     * Some files may be missing (not every phone has all six UFS LUNs), so only
     * a change that took nowhere counts as refused.
     */
    fun apply(values: Map<String, String>, done: String? = null) = launchThen(tuning = true) {
        val ok = KernelRepo.writeAll(values)
        prefs.saveNodes(ok)
        _message.value = if (ok.isEmpty()) "The kernel refused that value" else done
    }

    fun clearSaved() {
        prefs.clearAll()
        _message.value = "Saved settings cleared. Kernel defaults come back after a reboot."
        loadNodes()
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
        add(Nodes.TCP_CONGESTION); add(Nodes.SCHED_ENERGY_AWARE)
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
            _message.value = "Only files under /sys and /proc/sys can be changed"
            return
        }
        viewModelScope.launch {
            val ok = SysFs.write(path, value)
            if (ok && keep) prefs.saveNodes(mapOf(path to value))
            if (ok && !keep) prefs.forgetNode(path)
            _message.value = if (ok) null else "The kernel refused \"$value\" for $path"
            loadNodes(path)
        }
    }

    fun forgetNode(path: String) {
        prefs.forgetNode(path)
        loadNodes()
    }

    // ---- OTA ----

    fun checkOta() {
        otaJob?.cancel()
        otaJob = viewModelScope.launch {
            _ota.value = OtaState.Checking
            _ota.value = runCatching { KernelOta.latest() }.fold(
                onSuccess = { r -> OtaState.Found(r, _snap.value.buildNumber) },
                onFailure = { OtaState.Failed(it.message ?: "Could not reach GitHub") },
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
                onFailure = { OtaState.Failed(it.message ?: "Download failed") },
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
            val res = KernelOta.flash(zip)
            zip.delete()
            _ota.value = OtaState.Flashed(r, res.ok, res.log)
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
