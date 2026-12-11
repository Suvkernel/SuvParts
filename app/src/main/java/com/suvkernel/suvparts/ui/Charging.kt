package com.suvkernel.suvparts.ui

import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.Snapshot
import kotlin.math.abs

private const val MS_PER_SEC = 1000L

/** The charger as people know it, from the USB type the charger driver reports */
@Composable
fun chargerName(usbType: String): String = stringResource(when (usbType) {
    "PD_PPS" -> R.string.charger_pps
    "PD", "PD_DRP" -> R.string.charger_pd
    "DCP" -> R.string.charger_wall
    "CDP" -> R.string.charger_pc_fast
    "SDP" -> R.string.charger_pc
    "C" -> R.string.charger_usb_c
    else -> R.string.charger_other
})

/** Charging, full, or held back (charge limit, smart charging, heat) */
@Composable
fun ChargeStateTag(s: Snapshot) = when {
    !s.usbOnline -> Tag(stringResource(R.string.power_discharging), Ink.Sky)
    s.isCharging -> Tag(stringResource(R.string.power_charging), Ink.Lime)
    s.status == "Full" -> Tag(stringResource(R.string.power_full), Ink.Lime)
    else -> Tag(stringResource(R.string.power_paused), Ink.Amber)
}

/** Watts for the big number: into the battery on the charger, out of it otherwise */
fun powerWatts(s: Snapshot): Double = if (s.usbOnline) s.chargeWatts else abs(s.battPowerUw) / 1e6

/** What a charger is doing, for the Home card; nothing without a charger */
@Composable
fun ChargingFacts(s: Snapshot) {
    if (!s.usbOnline) return
    Reading(stringResource(R.string.power_charger), chargerName(s.usbType))
    // What the charger is giving: its voltage and the most current the phone will draw from it
    val output = listOfNotNull(
        fmt("%.1f V", s.usbVoltageUv / 1e6).takeIf { s.usbVoltageUv > 0 },
        fmt("≤%.1f A", s.usbInputLimitUa / 1e6).takeIf { s.usbInputLimitUa > 0 },
    )
    if (output.isNotEmpty()) Reading(stringResource(R.string.charge_input_limit), output.joinToString(" · "))
    Reading(stringResource(R.string.charge_into_battery),
        fmt("%.2f A · %.2f V", abs(s.battCurrentUa) / 1e6, s.battVoltageUv / 1e6))
    chargeModeText(s.chargeType)?.let { Reading(stringResource(R.string.charge_mode), it) }
    if (s.isCharging) {
        val bm = LocalContext.current.getSystemService(BatteryManager::class.java)
        val left = bm?.computeChargeTimeRemaining() ?: -1
        if (left > 0) Reading(stringResource(R.string.charge_full_in), duration(left / MS_PER_SEC))
    }
}

@Composable
private fun chargeModeText(type: String): String? = when (type) {
    "Fast" -> stringResource(R.string.charge_mode_fast)
    "Taper" -> stringResource(R.string.charge_mode_taper)
    "Trickle" -> stringResource(R.string.charge_mode_trickle)
    "Standard", "Adaptive" -> stringResource(R.string.charge_mode_standard)
    else -> null
}
