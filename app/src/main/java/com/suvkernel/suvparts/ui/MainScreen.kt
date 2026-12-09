package com.suvkernel.suvparts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.ElectricBolt
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Snapshot
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** How often the live values refresh while the screen is visible */
private const val REFRESH_INTERVAL_MS = 1000L
private const val CHARGE_LIMIT_STEP = 5
private const val DC_THRESHOLD_STEP = 10
private const val MAX_SLIDER_TICKS = 10

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vm.refresh()
                delay(REFRESH_INTERVAL_MS)
            }
        }
    }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        when {
            state.loading -> Box(padding) { CircularProgressIndicator() }
            state.rootDenied -> Box(padding) { RootNeeded() }
            else -> LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val s = state.snap
                item { KernelCard(s) }
                item { PowerCard(s) }
                item { ChargeLimitCard(s, vm.lastChargeLimit, vm::setChargeLimitOn, vm::setChargeLimit) }
                item { DcDimmingCard(s, vm::setDcDimming, vm::setDcThreshold) }
                item { BatteryHealthCard(s) }
                item { MemoryCard(s) }
            }
        }
    }
}

@Composable
private fun Box(padding: PaddingValues, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(padding).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) { content() }
}

@Composable
private fun RootNeeded() {
    Icon(Icons.Outlined.Shield, null, Modifier.size(48.dp))
    Spacer(Modifier.size(16.dp))
    Text(stringResource(R.string.root_needed_title), style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.size(8.dp))
    Text(stringResource(R.string.root_needed_body), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun SectionCard(icon: ImageVector, title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SwitchRow(title: String, summary: String, checked: Boolean, enabled: Boolean,
                      onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** Slider that only reports when the finger is lifted, so each drag is one kernel write */
@Composable
private fun StepSlider(value: Int, range: IntRange, step: Int, enabled: Boolean,
                       label: @Composable (Int) -> String, onDone: (Int) -> Unit) {
    var pos by remember(value) { mutableFloatStateOf(value.toFloat()) }
    val snapped = (pos / step).roundToInt() * step
    Text(label(snapped), style = MaterialTheme.typography.labelLarge)
    Slider(
        value = pos,
        onValueChange = { pos = it },
        onValueChangeFinished = { onDone(snapped.coerceIn(range)) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        // Snapped in code above: Material tick marks get crowded past ~10 steps
        steps = ((range.last - range.first) / step - 1).takeIf { it <= MAX_SLIDER_TICKS } ?: 0,
        enabled = enabled,
    )
}

@Composable
private fun KernelCard(s: Snapshot) {
    SectionCard(Icons.Outlined.Shield, stringResource(R.string.kernel_title)) {
        InfoRow(stringResource(R.string.kernel_release), s.kernelRelease.ifEmpty { "-" })
        InfoRow(stringResource(R.string.kernel_build), s.kernelBuild.substringBefore(" ").ifEmpty { "-" })
        val suv = s.kernelRelease.contains("Suvkernel", ignoreCase = true)
        if (!suv) Text(stringResource(R.string.not_suvkernel), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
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
        Text(fmt("%.1f W", watts / 1e6), style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold)
        if (charging) {
            InfoRow(stringResource(R.string.power_input),
                fmt("%.2f V · %.2f A", s.usbVoltageUv / 1e6, s.usbCurrentUa / 1e6))
            if (s.usbType.isNotEmpty()) InfoRow(stringResource(R.string.power_charger), s.usbType)
            InfoRow(stringResource(R.string.power_into_battery),
                fmt("%.1f W", abs(s.battPowerUw) / 1e6))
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
                enabled = true,
                label = { stringResource(R.string.charge_limit_value, it, s.chargeStart.coerceAtMost(it)) },
                onDone = onLimit,
            )
        } else if (s.chargeLimitSupported) {
            Text(stringResource(R.string.charge_limit_off_hint, lastLimit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                enabled = true,
                label = { stringResource(R.string.dc_threshold_value, it) },
                onDone = onThreshold,
            )
            Text(stringResource(R.string.dc_threshold_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BatteryHealthCard(s: Snapshot) {
    SectionCard(Icons.Outlined.BatteryStd, stringResource(R.string.health_title)) {
        if (s.healthPercent > 0) {
            Text("${s.healthPercent}%", style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold)
        }
        InfoRow(stringResource(R.string.health_capacity),
            fmt("%d / %d mAh", s.chargeFullUah / 1000, s.chargeFullDesignUah / 1000))
        InfoRow(stringResource(R.string.health_cycles), s.cycles.toString())
        InfoRow(stringResource(R.string.health_state), s.health.ifEmpty { "-" })
    }
}

@Composable
private fun MemoryCard(s: Snapshot) {
    SectionCard(Icons.Outlined.Memory, stringResource(R.string.memory_title)) {
        InfoRow(stringResource(R.string.memory_ram),
            fmt("%.1f / %.1f GB free", s.memAvailableKb / 1048576.0, s.memTotalKb / 1048576.0))
        val algo = if (s.zramRecompAlgo.isNotEmpty()) "${s.zramAlgo} → ${s.zramRecompAlgo}" else s.zramAlgo
        InfoRow(stringResource(R.string.memory_zram_algo), algo.ifEmpty { "-" })
        if (s.zramComprBytes > 0) {
            InfoRow(stringResource(R.string.memory_zram_used),
                fmt("%.2f GB in %.2f GB (%.1fx)", s.zramOrigBytes / 1073741824.0,
                    s.zramComprBytes / 1073741824.0, s.zramOrigBytes.toDouble() / s.zramComprBytes))
        }
    }
}

private fun fmt(pattern: String, vararg args: Any) = String.format(Locale.US, pattern, *args)
