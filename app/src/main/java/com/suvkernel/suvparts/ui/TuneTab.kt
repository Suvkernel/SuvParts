package com.suvkernel.suvparts.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.KernelRepo.Profile
import com.suvkernel.suvparts.data.Knobs
import com.suvkernel.suvparts.data.Nodes
import com.suvkernel.suvparts.data.Tuning

/**
 * schedutil waits to offer, in µs. 1 ms is the driver's own delay; Suvkernel
 * climbs after 2 ms and falls after 1 ms for battery.
 */
private val RATE_CHOICES_US = listOf(500, 1000, 2000, 4000, 8000)

private fun rateLabel(us: Int) = if (us % 1000 == 0) "${us / 1000} ms" else "%.1f ms".format(us / 1000f)

/** Queue disciplines built into Suvkernel; fq is what bbr is designed around */
private val QDISC_CHOICES = listOf("pfifo_fast", "fq_codel", "fq")
private val READ_AHEAD_CHOICES_KB = listOf(128, 256, 512, 1024, 2048)
private const val SWAPPINESS_MAX = 200
private const val SWAPPINESS_STEP = 10
private val VFS_PRESSURE_RANGE = 50..200
private const val VFS_PRESSURE_STEP = 10
private val DIRTY_RATIO_RANGE = 5..50
private const val DIRTY_RATIO_STEP = 5
private val PAGE_CLUSTER_RANGE = 0..3
private const val BYTES_PER_GB = 1073741824.0

/** Governors that pin the clock (powersave at the lowest, userspace wherever it was); not offered */
private val HIDDEN_GOVERNORS = setOf("powersave", "userspace")
/** Only schedutil follows the load; picking another one asks first */
private const val SAFE_GOVERNOR = "schedutil"
/** A CPU cap below this share of the top clock asks first: apps get visibly slower */
private const val CPU_MAX_WARN_PERCENT = 60

/**
 * The warning for a tuning change that moves towards heat, drain or lag, or
 * null when it is harmless. Moving back towards the safe side never asks.
 */
private fun tuningRisk(values: Map<String, String>, t: Tuning): Int? {
    for ((path, value) in values) {
        for (c in t.cpus) {
            val khz = value.toLongOrNull()
            when (path) {
                Nodes.cpu(c.policy, "scaling_governor") ->
                    if (value != c.governor && value != SAFE_GOVERNOR) return R.string.risk_governor
                Nodes.cpu(c.policy, "scaling_min_freq") ->
                    if (khz != null && khz > c.minKhz && khz > (c.freqsKhz.firstOrNull() ?: 0)) return R.string.risk_cpu_min
                Nodes.cpu(c.policy, "scaling_max_freq") -> {
                    val top = c.freqsKhz.lastOrNull() ?: continue
                    if (khz != null && khz < c.maxKhz && khz * 100 < top * CPU_MAX_WARN_PERCENT) return R.string.risk_cpu_max
                }
            }
        }
        when (path) {
            Nodes.GPU_MIN_PWRLEVEL -> {
                val level = value.toIntOrNull()
                if (level != null && level < t.gpuMinLevel && level < t.gpuFreqsHz.lastIndex) return R.string.risk_gpu_min
            }
            Nodes.SCHED_ENERGY_AWARE -> if (value == "0") return R.string.risk_eas
            Nodes.SCHED_BORE -> if (value == "0" && t.bore == true) return R.string.risk_bore
            Nodes.THP -> if (value == "always" && t.thp != "always") return R.string.risk_thp
            Nodes.TEO_SCREEN_OFF_TICK -> if (value == "N" && t.teoScreenOffTick == true) return R.string.risk_idle
        }
        // More settings: ask only when moving into a risky value, not between two risky ones
        Knobs.of(path)?.let { k ->
            val risk = k.risk(value)
            if (risk != null && k.risk(t.extra[k.paths.first()].orEmpty()) == null) return risk
        }
    }
    return null
}

fun tuneTab(vm: MainViewModel, open: (Tool) -> Unit): LazyListScope.() -> Unit = {
    item { ScreenHeader(stringResource(R.string.tab_tuning), stringResource(R.string.tune_sub)) }
    item { TuneBody(vm, open) }
}

@Composable
private fun TuneBody(vm: MainViewModel, open: (Tool) -> Unit) {
    LaunchedEffect(Unit) { vm.loadTuning() }
    val tuning by vm.tuning.collectAsStateWithLifecycle()
    val t = tuning
    if (t == null) {
        Loader(stringResource(R.string.loading_tuning))
        return
    }
    // A risky change waits here for the user to confirm it
    var pending by remember { mutableStateOf<Pair<Int, () -> Unit>?>(null) }
    val apply: (Map<String, String>) -> Unit = { v ->
        val risk = tuningRisk(v, t)
        if (risk == null) vm.apply(v) else pending = risk to { vm.apply(v) }
    }
    pending?.let { (risk, go) -> RiskDialog(stringResource(risk), onConfirm = go, onDismiss = { pending = null }) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Hint(stringResource(R.string.tuning_hint))
        ProfilesPanel(vm.activeProfile(t), vm::applyProfile)

        SectionLabel(1, stringResource(R.string.sec_processor))
        t.cpus.forEach { c ->
            Panel(c.name, if (c.policy == 0) explain(R.string.ex_cpu, R.string.ex_cpu_when, R.string.ex_cpu_default) else null) {
                Choice(stringResource(R.string.cpu_governor), c.governor,
                    c.governors.filter { it !in HIDDEN_GOVERNORS || it == c.governor }, { it }) {
                    apply(KernelRepo.cpuGovernor(c.policy, it))
                }
                PickerRow(stringResource(R.string.cpu_max), c.maxKhz, c.freqsKhz.filter { it >= c.minKhz }, ::mhz) {
                    apply(KernelRepo.cpuMax(c.policy, it))
                }
                PickerRow(stringResource(R.string.cpu_min), c.minKhz, c.freqsKhz.filter { it <= c.maxKhz }, ::mhz) {
                    apply(KernelRepo.cpuMin(c.policy, it))
                }
                if (c.governor == "schedutil" && c.upRateUs != null && c.downRateUs != null) {
                    Choice(stringResource(R.string.cpu_up_rate), c.upRateUs, (RATE_CHOICES_US + c.upRateUs).distinct().sorted(),
                        ::rateLabel) { apply(KernelRepo.upRate(c.policy, it)) }
                    Choice(stringResource(R.string.cpu_down_rate), c.downRateUs, (RATE_CHOICES_US + c.downRateUs).distinct().sorted(),
                        ::rateLabel) { apply(KernelRepo.downRate(c.policy, it)) }
                    if (c.policy == 0) Hint(stringResource(R.string.cpu_rate_hint))
                }
            }
        }
        Panel(stringResource(R.string.sched_eas), explain(R.string.ex_eas, default = R.string.ex_eas_default)) {
            val powerSaveDone = stringResource(R.string.msg_power_save_on)
            SwitchRow(stringResource(R.string.power_save), stringResource(R.string.power_save_hint), Knobs.powerSaveOn(t)) { on ->
                if (on) vm.apply(Knobs.powerSave(t), powerSaveDone) else vm.powerSaveOff()
            }
            SwitchRow(stringResource(R.string.sched_eas_switch), null, t.energyAware) {
                apply(KernelRepo.energyAware(it))
            }
            t.bore?.let { on ->
                SwitchRow(stringResource(R.string.sched_bore), stringResource(R.string.sched_bore_hint), on) {
                    apply(KernelRepo.bore(it))
                }
            }
            t.schedstats?.let { on ->
                SwitchRow(stringResource(R.string.sched_stats), stringResource(R.string.sched_stats_hint), on) {
                    apply(KernelRepo.schedstats(it))
                }
            }
        }
        IdlePanel(t, apply)

        SectionLabel(2, stringResource(R.string.sec_graphics))
        GpuPanel(t, apply)

        SectionLabel(3, stringResource(R.string.sec_memory))
        MemoryPanels(t, apply)
        WritebackPanel(vm)

        SectionLabel(4, stringResource(R.string.sec_storage_net))
        Panel(stringResource(R.string.io_scheduler), explain(R.string.ex_io, R.string.ex_io_when, R.string.ex_io_default)) {
            Chips(t.ioSchedulers, t.ioScheduler, { it }) { apply(KernelRepo.ioScheduler(it)) }
        }
        Panel(stringResource(R.string.io_read_ahead), explain(R.string.ex_ra, default = R.string.ex_ra_default)) {
            Chips((READ_AHEAD_CHOICES_KB + t.readAheadKb).distinct().sorted(), t.readAheadKb, { "$it KB" }) {
                apply(KernelRepo.readAhead(it))
            }
        }
        Panel(stringResource(R.string.net_tcp), explain(R.string.ex_tcp, R.string.ex_tcp_when, R.string.ex_tcp_default)) {
            Chips(t.tcpChoices, t.tcp, { it }) { apply(KernelRepo.tcp(it)) }
        }
        if (t.qdisc.isNotEmpty()) {
            Panel(stringResource(R.string.net_qdisc), explain(R.string.ex_qdisc, R.string.ex_qdisc_when, R.string.ex_qdisc_default)) {
                Chips((QDISC_CHOICES + t.qdisc).distinct(), t.qdisc, { it }) { apply(KernelRepo.qdisc(it)) }
            }
        }

        SectionLabel(5, stringResource(R.string.sec_more))
        Hint(stringResource(R.string.adv_hint))
        KnobPanels(t, apply)

        SectionLabel(6, stringResource(R.string.sec_tools))
        ToolRow(stringResource(R.string.apps_title), stringResource(R.string.apps_hint)) { open(Tool.Apps) }
        ToolRow(stringResource(R.string.nodes_title), stringResource(R.string.nodes_hint)) { open(Tool.Files) }
        ToolRow(stringResource(R.string.mod_title), stringResource(R.string.mod_hint)) { open(Tool.Modules) }
        ToolRow(stringResource(R.string.log_title), stringResource(R.string.log_hint)) { open(Tool.Log) }
        Panel(stringResource(R.string.saved_title), explain(R.string.ex_saved)) {
            val saved by vm.savedCount.collectAsStateWithLifecycle()
            Hint(pluralStringResource(R.plurals.saved_hint, saved, saved))
            ActionButton(stringResource(R.string.saved_clear), primary = false, onClick = vm::clearSaved)
        }
        KeepSettingsPanel(vm)
        val safety by vm.bootSafety.collectAsStateWithLifecycle()
        Panel(stringResource(R.string.safety_switch_title), explain(R.string.ex_safety, R.string.ex_safety_when, R.string.ex_safety_default)) {
            SwitchRow(stringResource(R.string.safety_switch),
                stringResource(if (safety) R.string.safety_switch_on else R.string.safety_switch_off),
                safety, onChange = { on ->
                    if (on) vm.setBootSafety(true) else pending = R.string.risk_safety to { vm.setBootSafety(false) }
                })
        }
    }
}

@Composable
private fun ProfilesPanel(active: Profile?, onPick: (Profile) -> Unit) {
    Panel(stringResource(R.string.profiles_title), explain(R.string.ex_profiles, R.string.ex_profiles_when), accent = true) {
        // Two by two, each row the same height whatever the text length
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileTile(Profile.Default, active, stringResource(R.string.profile_default), stringResource(R.string.profile_default_hint), onPick)
            ProfileTile(Profile.Battery, active, stringResource(R.string.profile_battery), stringResource(R.string.profile_battery_hint), onPick)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProfileTile(Profile.Balanced, active, stringResource(R.string.profile_balanced), stringResource(R.string.profile_balanced_hint), onPick)
            ProfileTile(Profile.Gaming, active, stringResource(R.string.profile_gaming), stringResource(R.string.profile_gaming_hint), onPick)
        }
        Hint(if (active != null) stringResource(R.string.profile_active, profileName(active))
            else stringResource(R.string.profile_custom), if (active != null) Ink.Lime else Ink.Muted)
    }
}

@Composable
private fun profileName(p: Profile) = stringResource(when (p) {
    Profile.Default -> R.string.profile_default
    Profile.Battery -> R.string.profile_battery
    Profile.Balanced -> R.string.profile_balanced
    Profile.Gaming -> R.string.profile_gaming
})

@Composable
private fun androidx.compose.foundation.layout.RowScope.ProfileTile(
    p: Profile, active: Profile?, name: String, hint: String, onPick: (Profile) -> Unit,
) {
    val color = when (p) { Profile.Default -> Ink.Text; Profile.Battery -> Ink.Sky; Profile.Balanced -> Ink.Lime; Profile.Gaming -> Ink.Amber }
    val on = p == active
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
            .background(if (on) color.copy(alpha = 0.16f) else Ink.Raised)
            .border(if (on) 2.dp else 1.dp, if (on) color else color.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable { onPick(p) }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.weight(1f))
            if (on) Text("✓", color = color, fontWeight = FontWeight.Bold)
        }
        Text(hint, fontSize = 11.sp, color = Ink.Muted, lineHeight = 14.sp)
    }
}

@Composable
private fun GpuPanel(t: Tuning, apply: (Map<String, String>) -> Unit) {
    Panel(stringResource(R.string.gpu), explain(R.string.ex_gpu, R.string.ex_gpu_when, R.string.ex_gpu_default)) {
        Reading(stringResource(R.string.cpu_governor), t.gpuGovernor.ifEmpty { "-" })
        val levels = t.gpuFreqsHz.indices.toList()
        fun label(level: Int) = t.gpuFreqsHz.getOrNull(level)?.let { fmt("%d MHz", it / 1_000_000) } ?: "-"
        Text(stringResource(R.string.cpu_max), style = MaterialTheme.typography.bodyLarge)
        Chips(levels.filter { it <= t.gpuMinLevel }, t.gpuMaxLevel, ::label) { apply(KernelRepo.gpuMaxLevel(it)) }
        Text(stringResource(R.string.cpu_min), style = MaterialTheme.typography.bodyLarge)
        Chips(levels.filter { it >= t.gpuMaxLevel }, t.gpuMinLevel, ::label) { apply(KernelRepo.gpuMinLevel(it)) }
    }
}

/** Per-run writeback budgets offered, MB */
private val WRITEBACK_BUDGETS_MB = listOf(128, 256, 512)

@Composable
private fun WritebackPanel(vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.loadWriteback() }
    val w by vm.writeback.collectAsStateWithLifecycle()
    Panel(stringResource(R.string.wb_title), explain(R.string.ex_wb, R.string.ex_wb_when, R.string.ex_wb_default), accent = w.on) {
        val stat = w.stat
        if (stat != null && stat.backing == null) {
            NotInBuild(stringResource(R.string.missing_wb))
            return@Panel
        }
        SwitchRow(stringResource(R.string.wb_switch), stringResource(R.string.wb_switch_hint), w.on, onChange = vm::setWriteback)
        Text(stringResource(R.string.wb_budget), style = MaterialTheme.typography.bodyLarge)
        Chips(WRITEBACK_BUDGETS_MB, w.budgetMb, { "$it MB" }, vm::setWritebackBudget)
        stat?.let {
            Reading(stringResource(R.string.wb_on_disk), fmt("%d MB", it.onDiskMb))
            Reading(stringResource(R.string.wb_moved), fmt("%d MB · %d MB read back", it.writesMb, it.readsMb))
        }
        if (w.lastAt > 0) {
            Reading(stringResource(R.string.wb_last),
                java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                    .format(java.util.Date(w.lastAt)) + fmt(" · %d MB", w.lastMb))
        }
        if (w.running) SweepBar()
        ActionButton(stringResource(R.string.wb_run_now), primary = false, enabled = !w.running, onClick = vm::runWritebackNow)
    }
}

@Composable
private fun MemoryPanels(t: Tuning, apply: (Map<String, String>) -> Unit) {
    Panel(stringResource(R.string.vm_swappiness_title), explain(R.string.ex_swappiness, R.string.ex_swappiness_when, R.string.ex_swappiness_default)) {
        Reading(stringResource(R.string.memory_zram_size), fmt("%.1f GB · %s", t.zramSizeBytes / BYTES_PER_GB, t.zramAlgo))
        StepSlider(stringResource(R.string.vm_swappiness_title), t.swappiness, 0..SWAPPINESS_MAX, SWAPPINESS_STEP,
            { "$it" }) { apply(KernelRepo.swappiness(it)) }
    }
    Panel(stringResource(R.string.vm_page_cluster), explain(R.string.ex_page_cluster, default = R.string.ex_page_cluster_default)) {
        Chips(PAGE_CLUSTER_RANGE.toList(), t.pageCluster, { (1 shl it).let { n -> if (n == 1) "1 page" else "$n pages" } }) { apply(KernelRepo.pageCluster(it)) }
    }
    Panel(stringResource(R.string.vm_mglru), explain(R.string.ex_mglru, default = R.string.ex_mglru_default)) {
        if (t.mglruSupported) {
            SwitchRow(stringResource(R.string.vm_mglru_switch), null, t.mglruOn) { apply(KernelRepo.mglru(it)) }
        } else {
            NotInBuild(stringResource(R.string.missing_mglru))
        }
    }
    Panel(stringResource(R.string.vm_thp), explain(R.string.ex_thp, default = R.string.ex_thp_default)) {
        if (t.thpChoices.isNotEmpty()) {
            Chips(t.thpChoices, t.thp, { it }) { apply(KernelRepo.thp(it)) }
        } else {
            NotInBuild(stringResource(R.string.missing_thp))
        }
    }
    Panel(stringResource(R.string.vm_cache_title), explain(R.string.ex_vfs, default = R.string.ex_vfs_default)) {
        StepSlider(stringResource(R.string.vm_vfs), t.vfsCachePressure, VFS_PRESSURE_RANGE, VFS_PRESSURE_STEP,
            { "$it" }) { apply(KernelRepo.vfsCachePressure(it)) }
        StepSlider(stringResource(R.string.vm_dirty), t.dirtyRatio, DIRTY_RATIO_RANGE, DIRTY_RATIO_STEP,
            { "$it%" }) { apply(KernelRepo.dirtyRatio(it)) }
    }
}

@Composable
internal fun ToolRow(title: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink.Panel)
            .border(1.dp, Ink.Line, RoundedCornerShape(22.dp)).clickable(onClick = onClick).padding(18.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Hint(hint)
        }
        Text("→", fontFamily = Mono, color = Ink.Lime, fontSize = 20.sp)
    }
}

/** Puts saved settings back when FKM or another kernel app changes them */
@Composable
private fun KeepSettingsPanel(vm: MainViewModel) {
    val on by vm.keepSettings.collectAsStateWithLifecycle()
    val last by vm.guardLast.collectAsStateWithLifecycle()
    Panel(stringResource(R.string.guard_title), explain(R.string.ex_guard, R.string.ex_guard_when, R.string.ex_guard_default),
        accent = on && vm.otherManagers.isNotEmpty()) {
        SwitchRow(stringResource(R.string.guard_switch), stringResource(R.string.guard_switch_hint), on, onChange = vm::setKeepSettings)
        if (vm.otherManagers.isNotEmpty()) {
            Hint(stringResource(R.string.guard_found, vm.otherManagers.joinToString()), Ink.Amber)
        }
        val (at, count) = last
        if (at > 0) {
            Reading(stringResource(R.string.guard_last),
                java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                    .format(java.util.Date(at)) + " · $count")
        }
        if (on) ActionButton(stringResource(R.string.guard_check), primary = false) { vm.guardNow() }
    }
}

/** The More settings this kernel has, a panel per group */
@Composable
private fun KnobPanels(t: Tuning, apply: (Map<String, String>) -> Unit) {
    Knobs.Group.entries.forEach { g ->
        val knobs = Knobs.ALL.filter { it.group == g && t.extra[it.paths.first()] != null }
        if (knobs.isEmpty()) return@forEach
        Panel(stringResource(g.title)) {
            knobs.forEach { k ->
                val now = t.extra[k.paths.first()].orEmpty()
                val current = k.options.firstOrNull { Knobs.same(it.value, now) } ?: Knobs.Option(now)
                val choices = (k.options + current).distinct()
                val labels = choices.associateWith { if (it.res != 0) stringResource(it.res) else it.text }
                Text(stringResource(k.title), style = MaterialTheme.typography.bodyLarge)
                Hint(stringResource(k.hint))
                Chips(choices, current, { labels[it] ?: it.text }) { o -> apply(k.paths.associateWith { o.value }) }
            }
        }
    }
}

/** Shown only on kernels with the Suvkernel teo screen-off knob */
@Composable
private fun IdlePanel(t: Tuning, apply: (Map<String, String>) -> Unit) {
    val on = t.teoScreenOffTick ?: return
    Panel(stringResource(R.string.idle_title), explain(R.string.ex_idle, R.string.ex_idle_when, R.string.ex_idle_default)) {
        SwitchRow(stringResource(R.string.idle_screen_off_tick), stringResource(R.string.idle_screen_off_tick_hint), on) {
            apply(KernelRepo.teoScreenOffTick(it))
        }
    }
}
