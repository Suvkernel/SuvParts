package com.suvkernel.suvparts.ui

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

fun powerTab(vm: MainViewModel): LazyListScope.() -> Unit = {
    item {
        val s = snapOf(vm)
        ScreenHeader(stringResource(R.string.tab_power),
            if (s.usbOnline) "${s.usbType.ifEmpty { "charger" }} · ${s.capacity}%" else "on battery · ${s.capacity}%")
    }
    item { LivePowerPanel(snapOf(vm)) }
    item { SectionLabel(1, stringResource(R.string.sec_charging)) }
    item { ChargeGraphPanel(vm) }
    item { ChargeLimitPanel(snapOf(vm), vm.lastChargeLimit, vm::setChargeLimitOn, vm::setChargeLimit) }
    item { ChargerInputPanel(snapOf(vm), vm::setInputSuspend) }
    item { SectionLabel(2, stringResource(R.string.sec_battery)) }
    item { HealthPanel(snapOf(vm)) }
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
        SwitchRow(stringResource(R.string.input_switch),
            stringResource(if (s.inputSuspended) R.string.input_on_hint else R.string.input_off_hint),
            checked = s.inputSuspended, onChange = onChange)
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
