package com.suvkernel.suvparts.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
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
    item { SectionLabel(1, stringResource(R.string.sec_how)) }
    item { HowDcWorks() }
}

@Composable
private fun DcPanel(s: Snapshot, onToggle: (Boolean) -> Unit, onThreshold: (Int) -> Unit) {
    Panel(stringResource(R.string.dc_title), explain(R.string.ex_dc, R.string.ex_dc_when, R.string.ex_dc_default),
        accent = s.dcEnabled) {
        SwitchRow(stringResource(R.string.dc_switch),
            if (s.dcSupported) null else stringResource(R.string.dc_unsupported),
            checked = s.dcEnabled, enabled = s.dcSupported, onChange = onToggle)
        if (s.dcSupported && s.dcEnabled) {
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
