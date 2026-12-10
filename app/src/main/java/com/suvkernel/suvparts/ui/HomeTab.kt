package com.suvkernel.suvparts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.Nodes
import com.suvkernel.suvparts.data.Snapshot
import com.suvkernel.suvparts.data.Thermal
import com.suvkernel.suvparts.data.Thermal.Held
import com.suvkernel.suvparts.data.Thermal.Part
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.abs

private const val KB_PER_GB = 1048576.0
private const val BYTES_PER_GB = 1073741824.0
/** Below this share of deep sleep the screen-off drain is worth a look */
private const val DEEP_SLEEP_GOOD = 0.5f
private const val HOT_BATTERY_DECI_C = 400
private const val LOW_BATTERY_PERCENT = 20
private const val MS_PER_MIN = 60_000.0

@Composable
fun snapOf(vm: MainViewModel): Snapshot {
    val s by vm.snap.collectAsStateWithLifecycle()
    return s
}

fun homeTab(vm: MainViewModel, open: (Tool) -> Unit): LazyListScope.() -> Unit = {
    item {
        val s = snapOf(vm)
        ScreenHeader(stringResource(R.string.home_title),
            "${s.kernelRelease.substringBefore('-')} · #${s.buildNumber ?: "?"} · up ${duration(s.uptimeSec)}") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsButton { open(Tool.Settings) }
                PowerButton(vm::power)
            }
        }
    }
    item { SafetyBanner(vm) }
    item { HeroPanel(snapOf(vm)) { open(Tool.BatteryInfo) } }
    item { KernelPanel(snapOf(vm)) { open(Tool.KernelInfo) } }
    item { SectionLabel(1, stringResource(R.string.sec_processor)) }
    item { ProcessorPanel(snapOf(vm)) { open(Tool.CpuInfo) } }
    item { HeatPanel(vm) { open(Tool.HeatInfo) } }
    item { SectionLabel(2, stringResource(R.string.sec_sleep)) }
    item { SleepPanel(vm) { open(Tool.SleepInfo) } }
    item { SectionLabel(3, stringResource(R.string.sec_memory)) }
    item { MemoryPanel(snapOf(vm)) { open(Tool.MemInfo) } }
}

@Composable
private fun HeroPanel(s: Snapshot, onOpen: () -> Unit) {
    val color = when {
        s.usbOnline -> Ink.Lime
        s.capacity <= LOW_BATTERY_PERCENT -> Ink.Coral
        else -> Ink.Text
    }
    Panel(accent = true, onOpen = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(s.capacity / 100f, if (s.usbOnline) Ink.Lime else Ink.Sky, 124.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${s.capacity}", fontFamily = Mono, fontSize = 34.sp, color = color)
                    Text("%", fontFamily = Mono, color = Ink.Muted, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Tag(if (s.usbOnline) stringResource(R.string.power_charging)
                    else stringResource(R.string.power_discharging), if (s.usbOnline) Ink.Lime else Ink.Sky)
                val w = if (s.usbOnline && s.usbPowerUw > 0) s.usbPowerUw else abs(s.battPowerUw)
                BigNumber(fmt("%.1f", w / 1e6), "W")
                Text(fmt("%.1f °C battery", s.battTempDeciC / 10.0), fontFamily = Mono, fontSize = 13.sp,
                    color = if (s.battTempDeciC >= HOT_BATTERY_DECI_C) Ink.Amber else Ink.Muted)
                if (s.boardTempMilliC != 0) {
                    Text(fmt("%.1f °C phone", s.boardTempMilliC / 1000.0), fontFamily = Mono, fontSize = 13.sp,
                        color = Ink.Muted)
                }
            }
        }
    }
}

@Composable
private fun ProcessorPanel(s: Snapshot, onOpen: () -> Unit) {
    Panel(stringResource(R.string.cpu_now_title), explain(R.string.ex_cpu_now), onOpen = onOpen) {
        s.cpus.forEach { c ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row {
                    Text(c.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(ghz(c.curKhz), fontFamily = Mono, fontSize = 14.sp)
                }
                val top = c.topKhz.takeIf { it > 0 } ?: 1
                Meter(c.curKhz.toFloat() / top,
                    mark = if (c.maxKhz in 1 until top) c.maxKhz.toFloat() / top else null)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                Text(s.gpuModel.ifEmpty { stringResource(R.string.gpu) }, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f))
                Text(fmt("%d MHz · %d%% busy", s.gpuClockHz / 1_000_000, s.gpuBusyPercent), fontFamily = Mono, fontSize = 14.sp)
            }
            Meter(s.gpuBusyPercent / 100f, color = Ink.Sky)
        }
        Hint(stringResource(R.string.cpu_now_hint))
    }
}

@Composable
private fun SleepPanel(vm: MainViewModel, onOpen: () -> Unit) {
    LaunchedEffect(Unit) { vm.loadWakeups() }
    val wakeups by vm.wakeups.collectAsStateWithLifecycle()
    snapOf(vm) // refresh the share once a second along with everything else
    val share = vm.deepSleepShare
    Panel(stringResource(R.string.sleep_title), explain(R.string.ex_sleep, R.string.ex_sleep_when), onOpen = onOpen) {
        BigNumber(fmt("%.0f", share * 100), stringResource(R.string.sleep_unit),
            if (share >= DEEP_SLEEP_GOOD) Ink.Lime else Ink.Amber)
        Meter(share, if (share >= DEEP_SLEEP_GOOD) Ink.Lime else Ink.Amber)
        if (wakeups.isNotEmpty()) {
            Text(stringResource(R.string.sleep_wakeups), style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted, modifier = Modifier.padding(top = 6.dp))
            wakeups.forEach { w ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(w.plain ?: w.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (w.plain != null) Text(w.name, fontFamily = Mono, fontSize = 11.sp, color = Ink.Faint,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(fmt("%.1f min · %d×", w.totalMs / MS_PER_MIN, w.count), fontFamily = Mono,
                        fontSize = 13.sp, color = Ink.Muted)
                }
            }
        }
    }
}

@Composable
private fun MemoryPanel(s: Snapshot, onOpen: () -> Unit) {
    Panel(stringResource(R.string.memory_title), explain(R.string.ex_memory), onOpen = onOpen) {
        val used = (s.memTotalKb - s.memAvailableKb).coerceAtLeast(0)
        Row(verticalAlignment = Alignment.Bottom) {
            BigNumber(fmt("%.1f", used / KB_PER_GB), fmt("/ %.1f GB in use", s.memTotalKb / KB_PER_GB))
        }
        Meter(if (s.memTotalKb > 0) used.toFloat() / s.memTotalKb else 0f, Ink.Sky)
        val algo = if (s.zramRecompAlgo.isNotEmpty()) "${s.zramAlgo} → ${s.zramRecompAlgo}" else s.zramAlgo
        Reading(stringResource(R.string.memory_zram_algo), algo.ifEmpty { "-" })
        if (s.zramComprBytes > 0) {
            Reading(stringResource(R.string.memory_zram_used),
                fmt("%.2f → %.2f GB", s.zramOrigBytes / BYTES_PER_GB, s.zramComprBytes / BYTES_PER_GB))
            Reading(stringResource(R.string.memory_zram_saved),
                fmt("%.1fx smaller", s.zramOrigBytes.toDouble() / s.zramComprBytes), Ink.Lime)
        }
    }
}

/** "clang version 22.0.2" → "Clang 22.0.2" */
private val COMPILER = Regex("(clang|gcc) version ([0-9.]+)")
private val BUILT = Regex("[A-Z][a-z]{2} ([A-Z][a-z]{2}) +(\\d+) [0-9:]+ [A-Z]+ (\\d{4})")

@Composable
private fun KernelPanel(s: Snapshot, onOpen: () -> Unit) {
    Panel(stringResource(R.string.kernel_title), onOpen = onOpen) {
        Row(verticalAlignment = Alignment.Bottom) {
            BigNumber(s.kernelRelease.substringBefore('-'), s.kernelRelease.substringAfter('-', ""), Ink.Lime)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            s.buildNumber?.let { Tag("#$it") }
            if ("PREEMPT" in s.kernelVersion) Tag("PREEMPT", Ink.Sky)
            if ("SMP" in s.kernelVersion) Tag("SMP", Ink.Sky)
        }
        COMPILER.find(s.kernelVersion)?.let {
            Reading(stringResource(R.string.kernel_compiler), "${it.groupValues[1].replaceFirstChar(Char::uppercase)} ${it.groupValues[2]}")
        }
        BUILT.find(s.kernelVersion)?.let {
            Reading(stringResource(R.string.kernel_built), "${it.groupValues[2]} ${it.groupValues[1]} ${it.groupValues[3]}")
        }
        Reading(stringResource(R.string.kernel_uptime), duration(s.uptimeSec))
    }
}

/** Shown when boot safety held the saved settings back */
@Composable
private fun SafetyBanner(vm: MainViewModel) {
    val tripped by vm.safetyTripped.collectAsStateWithLifecycle()
    if (!tripped) return
    Panel(stringResource(R.string.safety_title), accent = true) {
        Tag(stringResource(R.string.safety_tag), Ink.Amber)
        Hint(stringResource(R.string.safety_body), Ink.Text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(stringResource(R.string.safety_clear), onClick = vm::safetyClear)
            ActionButton(stringResource(R.string.safety_apply), primary = false, onClick = vm::safetyApplyAgain)
        }
    }
}

/** Heat is checked less often than clocks; zones change slowly */
private const val HEAT_REFRESH_MS = 3000L
/** Over this a part counts as warm, over the next as hot */
private const val WARM_C = 42f
private const val HOT_C = 50f
private const val HEAT_SPOTS_SHOWN = 6

@Composable
private fun HeatPanel(vm: MainViewModel, onOpen: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Only while the app is on screen
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) {
            vm.loadThermal()
            delay(HEAT_REFRESH_MS)
        } }
    }
    val state by vm.thermal.collectAsStateWithLifecycle()
    val st = state ?: return
    val limits = st.limits.groupBy { it.what }
    // A cap the user did not set comes from the ROM's own thermal or performance service
    val saved = vm.savedPaths
    val romCaps = snapOf(vm).cpus.filter { c ->
        c.maxKhz in 1 until c.topKhz && Nodes.cpu(c.policy, "scaling_max_freq") !in saved
    }
    Panel(stringResource(R.string.heat_title), explain(R.string.ex_heat, R.string.ex_heat_when),
        accent = limits.isNotEmpty() || romCaps.isNotEmpty(), onOpen = onOpen) {
        romCaps.forEach { c ->
            Reading(stringResource(R.string.heat_rom_cap, c.name), fmt("%s / %s", ghz(c.maxKhz), ghz(c.topKhz)), Ink.Amber)
        }
        if (romCaps.isNotEmpty()) Hint(stringResource(R.string.heat_rom_cap_hint))
        if (limits.isEmpty()) {
            Tag(stringResource(R.string.heat_none_tag), Ink.Lime)
            Hint(stringResource(R.string.heat_none))
        } else {
            Tag(stringResource(R.string.heat_held_tag), Ink.Amber)
            limits.forEach { (what, l) ->
                val worst = l.maxBy { it.level.toFloat() / it.max }
                Reading(heldText(what, l), fmt("%d / %d", worst.level, worst.max), Ink.Amber)
            }
        }
        st.spots.take(HEAT_SPOTS_SHOWN).forEach { s ->
            Reading(partText(s.part), fmt("%.1f °C", s.tempC), when {
                s.tempC >= HOT_C -> Ink.Coral
                s.tempC >= WARM_C -> Ink.Amber
                else -> Ink.Text
            })
        }
    }
}

@Composable
private fun partText(p: Part) = stringResource(when (p) {
    Part.Cpu -> R.string.part_cpu
    Part.Gpu -> R.string.part_gpu
    Part.Battery -> R.string.part_battery
    Part.Charger -> R.string.part_charger
    Part.Skin -> R.string.part_skin
    Part.Memory -> R.string.part_memory
    Part.Modem -> R.string.part_modem
    Part.Camera -> R.string.part_camera
    Part.WiFi -> R.string.part_wifi
})

@Composable
private fun heldText(h: Held, l: List<Thermal.Limit>) = when (h) {
    Held.LittleCores -> stringResource(R.string.held_little)
    Held.BigCores -> stringResource(R.string.held_big)
    Held.PrimeCore -> stringResource(R.string.held_prime)
    Held.CoresOff -> stringResource(R.string.held_cores_off, l.joinToString(", ") { it.detail })
    Held.Gpu -> stringResource(R.string.held_gpu)
    Held.Charging -> stringResource(R.string.held_charging)
    Held.Modem -> stringResource(R.string.held_modem)
    Held.Storage -> stringResource(R.string.held_storage)
    Held.AiEngine -> stringResource(R.string.held_ai)
}
