package com.suvkernel.suvparts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Tuning

private val READ_AHEAD_CHOICES_KB = listOf(128, 256, 512, 1024, 2048)
private const val SWAPPINESS_MAX = 200
private const val SWAPPINESS_STEP = 10
private val VFS_PRESSURE_RANGE = 50..200
private const val VFS_PRESSURE_STEP = 10
private val DIRTY_RATIO_RANGE = 5..50
private const val DIRTY_RATIO_STEP = 5
private const val BYTES_PER_GB = 1073741824.0

fun tuningTab(vm: MainViewModel, openEditor: () -> Unit): LazyListScope.() -> Unit = {
    item { TuningBody(vm, openEditor) }
}

@Composable
private fun TuningBody(vm: MainViewModel, openEditor: () -> Unit) {
    LaunchedEffect(Unit) { vm.loadTuning() }
    val tuning by vm.tuning.collectAsStateWithLifecycle()
    val t = tuning
    if (t == null) {
        CircularProgressIndicator()
        return
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Hint(stringResource(R.string.tuning_hint))
        CpuCard(t, vm::apply)
        GpuCard(t, vm::apply)
        MemoryTuningCard(t, vm::apply)
        IoNetCard(t, vm::apply)
        SectionCard(Icons.Outlined.Code, stringResource(R.string.nodes_title)) {
            Hint(stringResource(R.string.nodes_hint))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = openEditor) { Text(stringResource(R.string.nodes_open)) }
            }
        }
        SectionCard(Icons.Outlined.RestartAlt, stringResource(R.string.saved_title)) {
            Hint(stringResource(R.string.saved_hint, vm.savedCount))
            OutlinedButton(onClick = vm::clearSaved) { Text(stringResource(R.string.saved_clear)) }
        }
    }
}

@Composable
private fun CpuCard(t: Tuning, apply: (Map<String, String>) -> Unit) {
    SectionCard(Icons.Outlined.DeveloperBoard, stringResource(R.string.cpu_title)) {
        t.cpus.forEachIndexed { i, c ->
            if (i > 0) HorizontalDivider()
            Text(c.name, style = MaterialTheme.typography.titleSmall)
            ChoiceRow(stringResource(R.string.cpu_governor), c.governor, c.governors, { it }) {
                apply(KernelRepo.cpuGovernor(c.policy, it))
            }
            ChoiceRow(stringResource(R.string.cpu_max), c.maxKhz, c.freqsKhz.filter { it >= c.minKhz }, ::mhz) {
                apply(KernelRepo.cpuMax(c.policy, it))
            }
            ChoiceRow(stringResource(R.string.cpu_min), c.minKhz, c.freqsKhz.filter { it <= c.maxKhz }, ::mhz) {
                apply(KernelRepo.cpuMin(c.policy, it))
            }
        }
        Hint(stringResource(R.string.cpu_hint))
        SwitchRow(stringResource(R.string.sched_eas), stringResource(R.string.sched_eas_hint),
            t.energyAware) { apply(KernelRepo.energyAware(it)) }
    }
}

@Composable
private fun GpuCard(t: Tuning, apply: (Map<String, String>) -> Unit) {
    SectionCard(Icons.Outlined.Videocam, stringResource(R.string.gpu)) {
        InfoRow(stringResource(R.string.cpu_governor), t.gpuGovernor.ifEmpty { "-" })
        val levels = t.gpuFreqsHz.indices.toList()
        fun label(level: Int) = t.gpuFreqsHz.getOrNull(level)?.let { fmt("%d MHz", it / 1_000_000) } ?: "-"
        ChoiceRow(stringResource(R.string.cpu_max), t.gpuMaxLevel, levels.filter { it <= t.gpuMinLevel }, ::label) {
            apply(KernelRepo.gpuMaxLevel(it))
        }
        ChoiceRow(stringResource(R.string.cpu_min), t.gpuMinLevel, levels.filter { it >= t.gpuMaxLevel }, ::label) {
            apply(KernelRepo.gpuMinLevel(it))
        }
    }
}

@Composable
private fun MemoryTuningCard(t: Tuning, apply: (Map<String, String>) -> Unit) {
    SectionCard(Icons.Outlined.Memory, stringResource(R.string.memory_title)) {
        InfoRow(stringResource(R.string.memory_zram_algo), t.zramAlgo.ifEmpty { "-" })
        InfoRow(stringResource(R.string.memory_zram_size), fmt("%.1f GB", t.zramSizeBytes / BYTES_PER_GB))
        StepSlider(t.swappiness, 0..SWAPPINESS_MAX, SWAPPINESS_STEP,
            { stringResource(R.string.vm_swappiness, it) }) { apply(KernelRepo.swappiness(it)) }
        Hint(stringResource(R.string.vm_swappiness_hint))
        StepSlider(t.vfsCachePressure, VFS_PRESSURE_RANGE, VFS_PRESSURE_STEP,
            { stringResource(R.string.vm_vfs, it) }) { apply(KernelRepo.vfsCachePressure(it)) }
        StepSlider(t.dirtyRatio, DIRTY_RATIO_RANGE, DIRTY_RATIO_STEP,
            { stringResource(R.string.vm_dirty, it) }) { apply(KernelRepo.dirtyRatio(it)) }
        if (t.mglruSupported) {
            SwitchRow(stringResource(R.string.vm_mglru), stringResource(R.string.vm_mglru_hint),
                t.mglruOn) { apply(KernelRepo.mglru(it)) }
        }
    }
}

@Composable
private fun IoNetCard(t: Tuning, apply: (Map<String, String>) -> Unit) {
    SectionCard(Icons.Outlined.Storage, stringResource(R.string.io_title)) {
        ChoiceRow(stringResource(R.string.io_scheduler), t.ioScheduler, t.ioSchedulers, { it }) {
            apply(KernelRepo.ioScheduler(it))
        }
        ChoiceRow(stringResource(R.string.io_read_ahead), t.readAheadKb,
            (READ_AHEAD_CHOICES_KB + t.readAheadKb).distinct().sorted(), { "$it KB" }) {
            apply(KernelRepo.readAhead(it))
        }
    }
    SectionCard(Icons.Outlined.NetworkCheck, stringResource(R.string.net_title)) {
        ChoiceRow(stringResource(R.string.net_tcp), t.tcp, t.tcpChoices, { it }) {
            apply(KernelRepo.tcp(it))
        }
        Hint(stringResource(R.string.net_tcp_hint))
    }
}
