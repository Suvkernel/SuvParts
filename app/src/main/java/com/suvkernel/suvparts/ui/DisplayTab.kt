package com.suvkernel.suvparts.ui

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
    item { DcPanel(snapOf(vm), vm::setDcDimming, vm::setDcThreshold) }
    item { HowDcWorks() }
    item { SectionLabel(1, stringResource(R.string.sec_touch)) }
    item { FeelPanels(vm) }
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

@Composable
private fun HowDcWorks() {
    Panel {
        Hint(stringResource(R.string.dc_how_1), Ink.Text)
        Hint(stringResource(R.string.dc_how_2), Ink.Text)
        Hint(stringResource(R.string.dc_how_3), Ink.Text)
    }
}

/** Strength steps; 16 of 255 is a step the hand can just tell apart */
private const val HAPTIC_STEP = 16
/** Length of the test buzz */
private const val TEST_BUZZ_MS = 60L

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
            if (f.paths.hapticGain == null) {
                NotInBuild(stringResource(R.string.missing_haptic))
            } else {
                val context = LocalContext.current
                StepSlider(stringResource(R.string.haptic_strength), f.hapticGain, 0..Hardware.HAPTIC_GAIN_MAX, HAPTIC_STEP,
                    { fmt("%d%%", it * 100 / Hardware.HAPTIC_GAIN_MAX) }) { gain ->
                    vm.setHapticGain(gain)
                }
                ActionButton(stringResource(R.string.haptic_test), primary = false) {
                    context.getSystemService(VibratorManager::class.java)?.defaultVibrator
                        ?.vibrate(VibrationEffect.createOneShot(TEST_BUZZ_MS, VibrationEffect.DEFAULT_AMPLITUDE))
                }
            }
        }
    }
}
