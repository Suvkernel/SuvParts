package com.suvkernel.suvparts.ui

import androidx.compose.runtime.saveable.rememberSaveable
import com.suvkernel.suvparts.monitor.MonitorText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.pm.PackageManager
import android.Manifest
import com.suvkernel.suvparts.data.SmartCharge
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.TimePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Snapshot
import kotlin.math.abs

private const val CHARGE_LIMIT_STEP = 5
/** Health under this is worth knowing about; batteries are usually replaced near 80% */
private const val HEALTH_WARN_PERCENT = 85

fun powerTab(vm: MainViewModel, open: (Tool) -> Unit): LazyListScope.() -> Unit = {
    item {
        val s = snapOf(vm)
        ScreenHeader(stringResource(R.string.tab_power),
            if (s.usbOnline) "${s.usbType.ifEmpty { "charger" }} · ${s.capacity}%" else "on battery · ${s.capacity}%")
    }
    item { LivePowerPanel(snapOf(vm)) }
    item { MonitorPanel(vm) }
    item { SectionLabel(1, stringResource(R.string.sec_charging)) }
    item { ChargeGraphPanel(vm) }
    item { ChargeLimitPanel(snapOf(vm), vm.lastChargeLimit, vm::setChargeLimitOn, vm::setChargeLimit) }
    item { SmartChargePanel(vm) }
    item { ChargerInputPanel(snapOf(vm), vm::setInputSuspend) }
    item { SectionLabel(2, stringResource(R.string.sec_battery)) }
    item { HealthPanel(snapOf(vm)) }
    item { ToolRow(stringResource(R.string.drain_title), stringResource(R.string.drain_hint)) { open(Tool.Drain) } }
}

@Composable
private fun LivePowerPanel(s: Snapshot) {
    val charging = s.usbOnline
    Panel(accent = charging) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Tag(if (charging) stringResource(R.string.power_charging) else stringResource(R.string.power_discharging),
                if (charging) Ink.Lime else Ink.Sky)
        }
        val watts = if (charging && s.usbPowerUw > 0) s.usbPowerUw else abs(s.battPowerUw)
        BigNumber(fmt("%.1f", watts / 1e6), "W", if (charging) Ink.Lime else Ink.Text)
        Hint(stringResource(if (charging) R.string.power_hint_charging else R.string.power_hint_battery))
        if (!s.powerSupported) NotInBuild(stringResource(R.string.missing_power))
        if (charging) {
            Reading(stringResource(R.string.power_input),
                if (s.usbCurrentUa > 0) fmt("%.2f V · %.2f A", s.usbVoltageUv / 1e6, s.usbCurrentUa / 1e6)
                else fmt("%.2f V", s.usbVoltageUv / 1e6))
            if (s.usbType.isNotEmpty()) Reading(stringResource(R.string.power_charger), s.usbType)
        }
        Reading(stringResource(R.string.power_battery),
            fmt("%.2f V · %d mA", s.battVoltageUv / 1e6, abs(s.battCurrentUa) / 1000))
        Reading(stringResource(R.string.power_temp), fmt("%.1f °C", s.battTempDeciC / 10.0))
        Reading(stringResource(R.string.power_status), s.status.ifEmpty { "-" })
    }
}

@Composable
private fun ChargeLimitPanel(s: Snapshot, lastLimit: Int, onToggle: (Boolean) -> Unit, onLimit: (Int) -> Unit) {
    Panel(stringResource(R.string.charge_limit_title),
        explain(R.string.ex_charge_limit, R.string.ex_charge_limit_when, R.string.ex_charge_limit_default)) {
        if (!s.chargeLimitSupported) {
            NotInBuild(stringResource(R.string.missing_charge_limit))
            return@Panel
        }
        SwitchRow(stringResource(R.string.charge_limit_switch), null, checked = s.chargeLimitOn, onChange = onToggle)
        val limit = if (s.chargeLimitOn) s.chargeEnd else lastLimit
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Meter(s.capacity / 100f, if (s.usbOnline) Ink.Lime else Ink.Sky,
                mark = if (s.chargeLimitOn) limit / 100f else null, height = 12.dp)
            Row {
                Hint(fmt("now %d%%", s.capacity), modifier = Modifier.weight(1f))
                if (s.chargeLimitOn) Hint(fmt("stops at %d%%", limit), Ink.Text)
            }
        }
        if (s.chargeLimitOn) {
            StepSlider(
                stringResource(R.string.charge_limit_stop_at), s.chargeEnd,
                KernelRepo.CHARGE_LIMIT_MIN..(KernelRepo.CHARGE_LIMIT_OFF - CHARGE_LIMIT_STEP), CHARGE_LIMIT_STEP,
                { "$it%" }, onLimit,
            )
            Hint(stringResource(R.string.charge_limit_resume, s.chargeStart.coerceAtMost(s.chargeEnd)))
        } else if (s.chargeLimitSupported) {
            Hint(stringResource(R.string.charge_limit_off_hint, lastLimit))
        }
    }
}

@Composable
private fun ChargerInputPanel(s: Snapshot, onChange: (Boolean) -> Unit) {
    Panel(stringResource(R.string.input_title), explain(R.string.ex_input, R.string.ex_input_when, R.string.ex_input_default)) {
        if (!s.inputSuspendSupported) {
            NotInBuild(stringResource(R.string.missing_input))
            return@Panel
        }
        var ask by remember { mutableStateOf(false) }
        SwitchRow(stringResource(R.string.input_switch),
            stringResource(if (s.inputSuspended) R.string.input_on_hint else R.string.input_off_hint),
            checked = s.inputSuspended, onChange = { on -> if (on) ask = true else onChange(false) })
        if (ask) RiskDialog(stringResource(R.string.risk_input), onConfirm = { onChange(true) }, onDismiss = { ask = false })
        if (s.inputSuspended) Hint(stringResource(R.string.input_warning), Ink.Amber)
    }
}

@Composable
private fun HealthPanel(s: Snapshot) {
    Panel(stringResource(R.string.health_title), explain(R.string.ex_health, R.string.ex_health_when)) {
        val warn = s.healthPercent in 1 until HEALTH_WARN_PERCENT
        BigNumber("${s.healthPercent}", stringResource(R.string.health_unit), if (warn) Ink.Amber else Ink.Lime)
        Meter(s.healthPercent / 100f, if (warn) Ink.Amber else Ink.Lime)
        Reading(stringResource(R.string.health_capacity),
            fmt("%d / %d mAh", s.chargeFullUah / 1000, s.chargeFullDesignUah / 1000))
        Reading(stringResource(R.string.health_cycles), s.cycles.toString())
        Reading(stringResource(R.string.health_state), s.health.ifEmpty { "-" })
    }
}

/** How often the graph re-reads the charge log while the tab is open */
private const val GRAPH_REFRESH_MS = 10_000L

@Composable
private fun ChargeGraphPanel(vm: MainViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Only while the app is on screen
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) {
            vm.loadCharge()
            delay(GRAPH_REFRESH_MS)
        } }
    }
    val samples by vm.charge.collectAsStateWithLifecycle()
    val s = snapOf(vm)
    Panel(stringResource(if (s.usbOnline) R.string.graph_title_now else R.string.graph_title_last),
        explain(R.string.ex_graph, R.string.ex_graph_when), accent = s.usbOnline) {
        ChargeSession(samples, live = s.usbOnline, target = if (s.chargeLimitOn) s.chargeEnd else KernelRepo.CHARGE_LIMIT_OFF)
    }
}

private fun clock(min: Int) = fmt("%d:%02d", min / 60, min % 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartChargePanel(vm: MainViewModel) {
    val smart by vm.smart.collectAsStateWithLifecycle()
    val s = snapOf(vm)
    var picking by remember { mutableStateOf(false) }
    Panel(stringResource(R.string.smart_title), explain(R.string.ex_smart, R.string.ex_smart_when, R.string.ex_smart_default)) {
        if (!s.chargeLimitSupported || !s.inputSuspendSupported) {
            NotInBuild(stringResource(R.string.missing_charge_limit))
            return@Panel
        }
        SwitchRow(stringResource(R.string.smart_rom_off),
            stringResource(if (smart.romOff) R.string.smart_rom_off_on else R.string.smart_rom_off_off),
            checked = smart.romOff, onChange = vm::setRomChargingOff)
        if (smart.romOff) {
            SwitchRow(stringResource(R.string.smart_fast), stringResource(R.string.smart_fast_hint),
                checked = smart.forceFast, onChange = vm::setForceFast)
        }
        when (val st = smart.state) {
            is SmartCharge.State.Hot -> Hint(stringResource(R.string.smart_state_hot, st.tempC), Ink.Amber)
            SmartCharge.State.Holding -> Hint(stringResource(R.string.smart_state_hold, s.chargeEnd,
                clock(SmartCharge.fillStartMin(smart.fullByMin ?: 0))), Ink.Lime)
            SmartCharge.State.Filling -> Hint(stringResource(R.string.smart_state_fill, clock(smart.fullByMin ?: 0)), Ink.Lime)
            SmartCharge.State.Idle -> Unit
        }
        val heat = smart.heatC
        SwitchRow(stringResource(R.string.smart_heat),
            if (heat != null) stringResource(R.string.smart_heat_on, heat, heat - SmartCharge.COOL_DROP_C) else stringResource(R.string.smart_off),
            checked = heat != null, onChange = { vm.setHeatPause(if (it) SmartCharge.DEFAULT_HEAT_C else null) })
        if (heat != null) {
            StepSlider(stringResource(R.string.smart_heat_at), heat, SmartCharge.HEAT_RANGE, 1, { "$it °C" },
                { vm.setHeatPause(it) })
        }
        val fullBy = smart.fullByMin
        SwitchRow(stringResource(R.string.smart_full),
            if (fullBy != null) stringResource(R.string.smart_full_on, vm.lastChargeLimit, clock(fullBy))
            else stringResource(R.string.smart_off),
            checked = fullBy != null, onChange = { vm.setFullBy(if (it) SmartCharge.DEFAULT_FULL_BY_MIN else null) })
        if (fullBy != null) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { picking = true }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.smart_full_by), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(clock(fullBy), fontFamily = Mono, color = Ink.Lime, style = MaterialTheme.typography.titleMedium)
            }
            Hint(stringResource(R.string.smart_full_hint, clock(SmartCharge.fillStartMin(fullBy))))
        }
    }
    if (picking) {
        val state = rememberTimePickerState(initialHour = (smart.fullByMin ?: 0) / 60,
            initialMinute = (smart.fullByMin ?: 0) % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.smart_full_by)) },
            text = { TimePicker(state) },
            confirmButton = { TextButton({ picking = false; vm.setFullBy(state.hour * 60 + state.minute) }) {
                Text(stringResource(R.string.smart_set)) } },
            dismissButton = { TextButton({ picking = false }) { Text(stringResource(R.string.cancel)) } },
            containerColor = Ink.Panel,
        )
    }
}

@Composable
private fun MonitorPanel(vm: MainViewModel) {
    val on by vm.monitor.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setMonitor(true)
    }
    Panel(stringResource(R.string.monitor_title), explain(R.string.ex_monitor, R.string.ex_monitor_when, R.string.ex_monitor_default)) {
        SwitchRow(stringResource(R.string.monitor_switch),
            stringResource(if (on) R.string.monitor_on else R.string.monitor_off), checked = on,
            onChange = { want ->
                val allowed = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                if (want && !allowed) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.setMonitor(want)
            })
        WhyExact()
        if (!on) return@Panel
        val shown by vm.monitorShown.collectAsStateWithLifecycle()
        Text(stringResource(R.string.mi_top), style = MaterialTheme.typography.labelSmall, color = Ink.Muted)
        MultiChips(MonitorText.Item.entries.filter { it.top }, shown, { stringResource(it.label) }, vm::toggleMonitorItem)
        Text(stringResource(R.string.mi_detail), style = MaterialTheme.typography.labelSmall, color = Ink.Muted)
        MultiChips(MonitorText.Item.entries.filter { !it.top }, shown, { stringResource(it.label) }, vm::toggleMonitorItem)
        val lines by vm.monitorLines.collectAsStateWithLifecycle()
        lines?.let { l ->
            Text(l.title, fontFamily = Mono, color = Ink.Lime, fontSize = 13.sp)
            Text(l.big, fontFamily = Mono, color = Ink.Text, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

/** Chips where any number can be on; tapping one flips it */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> MultiChips(choices: List<T>, on: Set<T>, label: @Composable (T) -> String, onFlip: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { c ->
            val sel = c in on
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (sel) Ink.Lime else Ink.Raised)
                    .border(1.dp, if (sel) Ink.Lime else Ink.Line, RoundedCornerShape(50))
                    .clickable { onFlip(c) }.padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(label(c), fontSize = 13.sp, color = if (sel) Ink.Bg else Ink.Text,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

/** What makes these figures exact; folded until tapped */
@Composable
private fun WhyExact() {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.Raised)
            .clickable { open = !open }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.why_title), color = Ink.Lime, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            Text(if (open) "−" else "+", fontFamily = Mono, color = Ink.Lime)
        }
        if (open) {
            listOf(R.string.why_gauge, R.string.why_decimal, R.string.why_sleep, R.string.why_split,
                R.string.why_cost, R.string.why_source).forEach { Hint("• " + stringResource(it), Ink.Text) }
        }
    }
}
