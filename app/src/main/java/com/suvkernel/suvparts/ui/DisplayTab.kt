package com.suvkernel.suvparts.ui

import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import com.suvkernel.suvparts.data.Haptics
import com.suvkernel.suvparts.data.RefreshRate
import android.os.VibrationAttributes
import androidx.compose.foundation.lazy.LazyListScope
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.data.Hardware
import androidx.compose.ui.res.stringResource
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Snapshot

private const val DC_THRESHOLD_STEP = 10
/** Panel backlight runs 0..2047 in normal use */
private const val BACKLIGHT_MAX = 2047

fun displayTab(vm: MainViewModel): LazyListScope.() -> Unit = {
    item {
        val s = snapOf(vm)
        ScreenHeader(stringResource(R.string.tab_display),
            if (s.dcEnabled) "dc dimming on · below ${s.dcThreshold}" else "dc dimming off")
    }
    item { RefreshPanel(vm) }
    item { DcPanel(snapOf(vm), vm::setDcDimming, vm::setDcThreshold) }
    item { HowDcWorks() }
    item { SectionLabel(1, stringResource(R.string.sec_flashlight)) }
    item { FlashlightPanel(vm) }
    item { SectionLabel(2, stringResource(R.string.sec_touch)) }
    item { FeelPanels(vm) }
}

@Composable
private fun RefreshPanel(vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.loadRefresh() }
    val r by vm.refresh.collectAsStateWithLifecycle()
    val s = r ?: return
    Panel(stringResource(R.string.rr_title), explain(R.string.ex_rr, R.string.ex_rr_when, R.string.ex_rr_default),
        accent = s.mode == RefreshRate.Mode.Adaptive) {
        val c = LocalContext.current
        Chips(RefreshRate.Mode.entries, s.mode ?: RefreshRate.Mode.AlwaysHigh, { m ->
            when (m) {
                RefreshRate.Mode.Adaptive -> c.getString(R.string.rr_adaptive, s.lowHz, s.highHz)
                RefreshRate.Mode.AlwaysHigh -> c.getString(R.string.rr_always, s.highHz)
                RefreshRate.Mode.Saver -> c.getString(R.string.rr_saver, s.lowHz)
            }
        }, vm::setRefresh)
        Reading(stringResource(R.string.rr_now), fmt("%d–%d Hz", s.minHz, s.peakHz))
        Hint(stringResource(when (s.mode) {
            RefreshRate.Mode.Adaptive -> R.string.rr_adaptive_hint
            RefreshRate.Mode.Saver -> R.string.rr_saver_hint
            else -> R.string.rr_always_hint
        }))
    }
}

@Composable
private fun DcPanel(s: Snapshot, onToggle: (Boolean) -> Unit, onThreshold: (Int) -> Unit) {
    Panel(stringResource(R.string.dc_title), explain(R.string.ex_dc, R.string.ex_dc_when, R.string.ex_dc_default),
        accent = s.dcEnabled) {
        if (!s.dcSupported) {
            NotInBuild(stringResource(R.string.missing_dc))
            return@Panel
        }
        SwitchRow(stringResource(R.string.dc_switch), null, checked = s.dcEnabled, onChange = onToggle)
        if (s.dcEnabled) {
            StepSlider(stringResource(R.string.dc_threshold), s.dcThreshold,
                KernelRepo.DC_THRESHOLD_MIN..KernelRepo.DC_THRESHOLD_MAX, DC_THRESHOLD_STEP,
                { fmt("%d (%d%%)", it, it * 100 / BACKLIGHT_MAX) }, onThreshold)
            Hint(stringResource(R.string.dc_threshold_hint))
        }
        Hint(stringResource(R.string.dc_tile_hint))
    }
}

/** Flashlight steps in mA; 0 leaves it to the ROM (125 mA), 500 is the LED's own limit */
private val FLASHLIGHT_LEVELS = listOf(0 to R.string.flash_normal, 200 to R.string.flash_bright,
    300 to R.string.flash_brighter, 500 to R.string.flash_max)
/** What the ROM asks for when the setting is 0 */
private const val FLASHLIGHT_ROM_MA = 125
private const val FLASHLIGHT_MAX_MA = 500

@Composable
private fun FlashlightPanel(vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.loadFlashlight() }
    val read by vm.flashlightRead.collectAsStateWithLifecycle()
    val ma by vm.flashlight.collectAsStateWithLifecycle()
    if (!read) return
    Panel(stringResource(R.string.flash_title), accent = (ma ?: 0) > 0) {
        val now = ma
        if (now == null) {
            NotInBuild(stringResource(R.string.missing_flash))
            return@Panel
        }
        val c = LocalContext.current
        // A value set by hand shows as the nearest step
        val current = FLASHLIGHT_LEVELS.minBy { kotlin.math.abs(it.first - now) }.first
        Chips(FLASHLIGHT_LEVELS.map { it.first }, current, { level ->
            val name = c.getString(FLASHLIGHT_LEVELS.first { it.first == level }.second)
            fmt("%s · %d mA", name, if (level == 0) FLASHLIGHT_ROM_MA else level)
        }, vm::setFlashlight)
        Hint(stringResource(R.string.flash_hint))
        if (now >= FLASHLIGHT_MAX_MA) Hint(stringResource(R.string.flash_max_hint), Ink.Amber)
    }
}

@Composable
private fun HowDcWorks() {
    Panel {
        Hint(stringResource(R.string.dc_how_1), Ink.Text)
        Hint(stringResource(R.string.dc_how_2), Ink.Text)
        Hint(stringResource(R.string.dc_how_3), Ink.Text)
    }
}

/** Length of the sample buzz for calls and notifications */
private const val TEST_BUZZ_MS = 120L

private fun hapticLabel(c: android.content.Context, l: Haptics.Level) = c.getString(when (l) {
    Haptics.Level.Off -> R.string.haptic_off
    Haptics.Level.Light -> R.string.haptic_light
    Haptics.Level.Medium -> R.string.haptic_medium
    Haptics.Level.Strong -> R.string.haptic_strong
})

@Composable
private fun FeelPanels(vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.loadFeel() }
    val feel by vm.feel.collectAsStateWithLifecycle()
    val f = feel ?: return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel(stringResource(R.string.touch_title), explain(R.string.ex_touch, R.string.ex_touch_when, R.string.ex_touch_default)) {
            if (f.paths.touchRate == null) {
                NotInBuild(stringResource(R.string.missing_touch))
            } else {
                SwitchRow(stringResource(R.string.touch_fast),
                    stringResource(if (f.fastTouch) R.string.touch_fast_on else R.string.touch_fast_off),
                    f.fastTouch, onChange = vm::setFastTouch)
                if (f.paths.touchGame != null) {
                    SwitchRow(stringResource(R.string.touch_game), stringResource(R.string.touch_game_hint),
                        f.gameMode, onChange = vm::setGameMode)
                }
            }
        }
        Panel(stringResource(R.string.haptic_title), explain(R.string.ex_haptic, R.string.ex_haptic_when, R.string.ex_haptic_default)) {
            val context = LocalContext.current
            val levels by vm.haptics.collectAsStateWithLifecycle()
            val vibrator = remember { context.getSystemService(VibratorManager::class.java)?.defaultVibrator }
            Haptics.Kind.entries.forEach { kind ->
                Text(stringResource(if (kind == Haptics.Kind.Touch) R.string.haptic_touch else R.string.haptic_alerts),
                    style = MaterialTheme.typography.bodyLarge)
                Chips(Haptics.Level.entries, levels[kind] ?: Haptics.Level.Medium, { hapticLabel(context, it) }) { level ->
                    vm.setHaptic(kind, level)
                    // A sample of that kind right away, at the new level
                    val usage = if (kind == Haptics.Kind.Touch) VibrationAttributes.USAGE_TOUCH
                        else VibrationAttributes.USAGE_NOTIFICATION
                    val effect = if (kind == Haptics.Kind.Touch) VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                        else VibrationEffect.createOneShot(TEST_BUZZ_MS, VibrationEffect.DEFAULT_AMPLITUDE)
                    vibrator?.vibrate(effect, VibrationAttributes.createForUsage(usage))
                }
            }
            Hint(stringResource(R.string.haptic_how))
        }
    }
}
