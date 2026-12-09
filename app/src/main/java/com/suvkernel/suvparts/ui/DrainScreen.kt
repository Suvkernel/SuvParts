package com.suvkernel.suvparts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R

private val ICON_SIZE = 34.dp
private const val ICON_PX = 96
/** The list stops here; the rest used too little to matter */
private const val MAX_ROWS = 40
private const val SEC_PER_HOUR = 3600f

private enum class DrainMode(val label: Int) { Cpu(R.string.drain_cpu), Writes(R.string.drain_writes) }

/** What each app used since the phone was last unplugged, from the kernel's per-app counters */
@Composable
fun DrainScreen(vm: MainViewModel, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { vm.loadDrain() }
    val ui by vm.drain.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(DrainMode.Cpu) }
    val r = ui.report
    val sub = r?.let { stringResource(R.string.drain_since, duration(it.nowSec - it.sinceSec)) }

    Column(Modifier.fillMaxSize().background(Ink.Bg).statusBarsPadding()) {
        ToolHeader(stringResource(R.string.drain_title), sub, onClose) {
            TextButton({ vm.resetDrain() }) { Text(stringResource(R.string.drain_reset), color = Ink.Lime) }
        }
        if (!ui.loaded) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Loader() }; return@Column }
        if (r == null) { Hint(stringResource(R.string.drain_none), modifier = Modifier.padding(16.dp)); return@Column }
        val rows = when (mode) {
            DrainMode.Cpu -> ui.apps.filter { it.use.cpuMs > 0 }.sortedByDescending { it.use.cpuMs }
            DrainMode.Writes -> ui.apps.filter { it.use.writeBytes > 0 }.sortedByDescending { it.use.writeBytes }
        }.take(MAX_ROWS)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = TOOL_GAP,
        ) {
            item { Summary(r) }
            item { Segmented(DrainMode.entries, mode, { stringResource(it.label) }, { mode = it }) }
            item {
                Hint(stringResource(if (mode == DrainMode.Cpu) R.string.drain_cpu_hint else R.string.drain_writes_hint))
            }
            itemsIndexed(rows, key = { _, a -> a.use.uid }) { i, a ->
                UseRow(a, mode, r, Modifier.clip(groupShape(i, rows.size)))
            }
            item { Spacer8() }
        }
    }
}

@Composable
private fun Spacer8() = Box(Modifier.navigationBarsPadding().padding(4.dp))

@Composable
private fun Summary(r: com.suvkernel.suvparts.data.Drain.Report) {
    Panel(accent = true) {
        Row(verticalAlignment = Alignment.Bottom) {
            BigNumber("${r.drop}", stringResource(R.string.drain_used), Ink.Lime)
        }
        Reading(stringResource(R.string.drain_battery), fmt("%d%% → %d%%", r.startPercent, r.nowPercent))
        val hours = (r.nowSec - r.sinceSec) / SEC_PER_HOUR
        if (hours > 0.1f && r.drop > 0) Reading(stringResource(R.string.drain_rate), fmt("%.1f %%/h", r.drop / hours))
        Reading(stringResource(R.string.drain_cpu_total), cpuTime(r.totalCpuMs))
        Reading(stringResource(R.string.drain_written), bytes(r.totalWrite))
    }
}

@Composable
private fun UseRow(a: MainViewModel.AppUse, mode: DrainMode, r: com.suvkernel.suvparts.data.Drain.Report, modifier: Modifier) {
    val share = when (mode) {
        DrainMode.Cpu -> if (r.totalCpuMs > 0) a.use.cpuMs.toFloat() / r.totalCpuMs else 0f
        DrainMode.Writes -> if (r.totalWrite > 0) a.use.writeBytes.toFloat() / r.totalWrite else 0f
    }
    Row(
        modifier.fillMaxWidth().background(Ink.Panel).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val icon = remember(a.use.uid) { a.icon?.toBitmap(ICON_PX, ICON_PX)?.asImageBitmap() }
        if (icon != null) Image(icon, null, Modifier.size(ICON_SIZE).clip(RoundedCornerShape(9.dp)))
        else Box(Modifier.size(ICON_SIZE).clip(RoundedCornerShape(9.dp)).background(Ink.Line))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(fmt("%.0f%%", share * 100), fontFamily = Mono, color = Ink.Lime)
            }
            Meter(share, Ink.Lime, height = 5.dp)
            Hint(when (mode) {
                DrainMode.Cpu -> stringResource(R.string.drain_row_cpu, cpuTime(a.use.cpuMs),
                    fmt("%.1f", share * r.drop))
                DrainMode.Writes -> stringResource(R.string.drain_row_writes, bytes(a.use.writeBytes),
                    bytes(a.use.bgWriteBytes))
            })
        }
    }
}

/** Processor time, to the second when short; [duration] rounds to minutes */
private fun cpuTime(ms: Long): String {
    val s = ms / 1000
    return when {
        s < 60 -> fmt("%ds", s)
        s < 3600 -> fmt("%dm %ds", s / 60, s % 60)
        else -> fmt("%dh %dm", s / 3600, s % 3600 / 60)
    }
}
