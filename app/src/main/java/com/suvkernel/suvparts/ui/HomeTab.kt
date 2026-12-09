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
import com.suvkernel.suvparts.data.Snapshot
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

fun homeTab(vm: MainViewModel): LazyListScope.() -> Unit = {
    item {
        val s = snapOf(vm)
        ScreenHeader(stringResource(R.string.home_title),
            "${s.kernelRelease.substringBefore('-')} · #${s.buildNumber ?: "?"} · up ${duration(s.uptimeSec)}")
    }
    item { HeroPanel(snapOf(vm)) }
    item { SectionLabel(1, stringResource(R.string.sec_processor)) }
    item { ProcessorPanel(snapOf(vm)) }
    item { SectionLabel(2, stringResource(R.string.sec_sleep)) }
    item { SleepPanel(vm) }
    item { SectionLabel(3, stringResource(R.string.sec_memory)) }
    item { MemoryPanel(snapOf(vm)) }
}

@Composable
private fun HeroPanel(s: Snapshot) {
    val color = when {
        s.usbOnline -> Ink.Lime
        s.capacity <= LOW_BATTERY_PERCENT -> Ink.Coral
        else -> Ink.Text
    }
    Panel(accent = true) {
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
private fun ProcessorPanel(s: Snapshot) {
    Panel(stringResource(R.string.cpu_now_title), explain(R.string.ex_cpu_now)) {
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
private fun SleepPanel(vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.loadWakeups() }
    val wakeups by vm.wakeups.collectAsStateWithLifecycle()
    snapOf(vm) // refresh the share once a second along with everything else
    val share = vm.deepSleepShare
    Panel(stringResource(R.string.sleep_title), explain(R.string.ex_sleep, R.string.ex_sleep_when)) {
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
private fun MemoryPanel(s: Snapshot) {
    Panel(stringResource(R.string.memory_title), explain(R.string.ex_memory)) {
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
