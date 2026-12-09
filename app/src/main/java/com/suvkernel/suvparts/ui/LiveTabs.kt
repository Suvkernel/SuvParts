package com.suvkernel.suvparts.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.ElectricBolt
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Snapshot
import kotlin.math.abs

private const val CHARGE_LIMIT_STEP = 5
private const val DC_THRESHOLD_STEP = 10
private const val BYTES_PER_GB = 1073741824.0
private const val KB_PER_GB = 1048576.0

@Composable
private fun snapOf(vm: MainViewModel): Snapshot {
    val s by vm.snap.collectAsStateWithLifecycle()
    return s
}

fun homeTab(vm: MainViewModel): LazyListScope.() -> Unit = {
    item { KernelCard(snapOf(vm)) }
    item { CpuGpuLiveCard(snapOf(vm)) }
    item { TempCard(snapOf(vm)) }
    item { MemoryCard(snapOf(vm)) }
}

fun powerTab(vm: MainViewModel): LazyListScope.() -> Unit = {
    item { PowerCard(snapOf(vm)) }
    item {
        ChargeLimitCard(snapOf(vm), vm.lastChargeLimit, vm::setChargeLimitOn, vm::setChargeLimit)
    }
    item { BatteryHealthCard(snapOf(vm)) }
}

fun displayTab(vm: MainViewModel): LazyListScope.() -> Unit = {
    item { DcDimmingCard(snapOf(vm), vm::setDcDimming, vm::setDcThreshold) }
}

@Composable
private fun KernelCard(s: Snapshot) {
    SectionCard(Icons.Outlined.Shield, stringResource(R.string.kernel_title)) {
        InfoRow(stringResource(R.string.kernel_release), s.kernelRelease.ifEmpty { "-" })
        InfoRow(stringResource(R.string.kernel_build), s.buildNumber?.let { "#$it" } ?: "-")
        InfoRow(stringResource(R.string.kernel_uptime), duration(s.uptimeSec))
    }
}

@Composable
private fun CpuGpuLiveCard(s: Snapshot) {
    SectionCard(Icons.Outlined.DeveloperBoard, stringResource(R.string.cpu_gpu_title)) {
        s.cpus.forEach { InfoRow(it.name, mhz(it.curKhz)) }
        InfoRow(s.gpuModel.ifEmpty { stringResource(R.string.gpu) },
            fmt("%d MHz · %d%%", s.gpuClockHz / 1_000_000, s.gpuBusyPercent))
    }
}

@Composable
private fun TempCard(s: Snapshot) {
    SectionCard(Icons.Outlined.Thermostat, stringResource(R.string.temps_title)) {
        InfoRow(stringResource(R.string.power_battery), fmt("%.1f °C", s.battTempDeciC / 10.0))
        if (s.boardTempMilliC != 0) {
            InfoRow(stringResource(R.string.temps_board), fmt("%.1f °C", s.boardTempMilliC / 1000.0))
        }
    }
}

@Composable
private fun MemoryCard(s: Snapshot) {
    SectionCard(Icons.Outlined.Memory, stringResource(R.string.memory_title)) {
        InfoRow(stringResource(R.string.memory_ram),
            fmt("%.1f / %.1f GB free", s.memAvailableKb / KB_PER_GB, s.memTotalKb / KB_PER_GB))
        val algo = if (s.zramRecompAlgo.isNotEmpty()) "${s.zramAlgo} → ${s.zramRecompAlgo}" else s.zramAlgo
        InfoRow(stringResource(R.string.memory_zram_algo), algo.ifEmpty { "-" })
        if (s.zramComprBytes > 0) {
            InfoRow(stringResource(R.string.memory_zram_used),
                fmt("%.2f GB in %.2f GB (%.1fx)", s.zramOrigBytes / BYTES_PER_GB,
                    s.zramComprBytes / BYTES_PER_GB, s.zramOrigBytes.toDouble() / s.zramComprBytes))
        }
    }
}

@Composable
private fun PowerCard(s: Snapshot) {
    val charging = s.usbOnline
    SectionCard(
        if (charging) Icons.Outlined.BatteryChargingFull else Icons.Outlined.ElectricBolt,
        stringResource(if (charging) R.string.power_charging else R.string.power_discharging),
    ) {
        val watts = if (charging && s.usbPowerUw > 0) s.usbPowerUw else abs(s.battPowerUw)
        BigValue(fmt("%.1f W", watts / 1e6))
        if (charging) {
            // Xiaomi's firmware reports no input current on the charge-pump (PPS) path
            InfoRow(stringResource(R.string.power_input),
                if (s.usbCurrentUa > 0) fmt("%.2f V · %.2f A", s.usbVoltageUv / 1e6, s.usbCurrentUa / 1e6)
                else fmt("%.2f V", s.usbVoltageUv / 1e6))
            if (s.usbType.isNotEmpty()) InfoRow(stringResource(R.string.power_charger), s.usbType)
            InfoRow(stringResource(R.string.power_into_battery), fmt("%.1f W", abs(s.battPowerUw) / 1e6))
        }
        InfoRow(stringResource(R.string.power_battery),
            fmt("%d%% · %.2f V · %d mA", s.capacity, s.battVoltageUv / 1e6, abs(s.battCurrentUa) / 1000))
        InfoRow(stringResource(R.string.power_temp), fmt("%.1f °C", s.battTempDeciC / 10.0))
        InfoRow(stringResource(R.string.power_status), s.status.ifEmpty { "-" })
    }
}

@Composable
private fun ChargeLimitCard(s: Snapshot, lastLimit: Int, onToggle: (Boolean) -> Unit,
                            onLimit: (Int) -> Unit) {
    SectionCard(Icons.Outlined.BatteryStd, stringResource(R.string.charge_limit_title)) {
        SwitchRow(
            stringResource(R.string.charge_limit_switch),
            stringResource(if (s.chargeLimitSupported) R.string.charge_limit_summary
                else R.string.charge_limit_unsupported),
            checked = s.chargeLimitOn,
            enabled = s.chargeLimitSupported,
            onChange = onToggle,
        )
        if (s.chargeLimitOn) {
            StepSlider(
                value = s.chargeEnd,
                range = KernelRepo.CHARGE_LIMIT_MIN..(KernelRepo.CHARGE_LIMIT_OFF - CHARGE_LIMIT_STEP),
                step = CHARGE_LIMIT_STEP,
                label = { stringResource(R.string.charge_limit_value, it, s.chargeStart.coerceAtMost(it)) },
                onDone = onLimit,
            )
        } else if (s.chargeLimitSupported) {
            Hint(stringResource(R.string.charge_limit_off_hint, lastLimit))
        }
    }
}

@Composable
private fun DcDimmingCard(s: Snapshot, onToggle: (Boolean) -> Unit, onThreshold: (Int) -> Unit) {
    SectionCard(Icons.Outlined.BrightnessMedium, stringResource(R.string.dc_title)) {
        SwitchRow(
            stringResource(R.string.dc_switch),
            stringResource(if (s.dcSupported) R.string.dc_summary else R.string.dc_unsupported),
            checked = s.dcEnabled,
            enabled = s.dcSupported,
            onChange = onToggle,
        )
        if (s.dcSupported && s.dcEnabled) {
            StepSlider(
                value = s.dcThreshold,
                range = KernelRepo.DC_THRESHOLD_MIN..KernelRepo.DC_THRESHOLD_MAX,
                step = DC_THRESHOLD_STEP,
                label = { stringResource(R.string.dc_threshold_value, it) },
                onDone = onThreshold,
            )
            Hint(stringResource(R.string.dc_threshold_hint))
        }
        Hint(stringResource(R.string.dc_tile_hint))
    }
}

@Composable
private fun BatteryHealthCard(s: Snapshot) {
    SectionCard(Icons.Outlined.BatteryStd, stringResource(R.string.health_title)) {
        if (s.healthPercent > 0) BigValue("${s.healthPercent}%")
        InfoRow(stringResource(R.string.health_capacity),
            fmt("%d / %d mAh", s.chargeFullUah / 1000, s.chargeFullDesignUah / 1000))
        InfoRow(stringResource(R.string.health_cycles), s.cycles.toString())
        InfoRow(stringResource(R.string.health_state), s.health.ifEmpty { "-" })
    }
}
