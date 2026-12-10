package com.suvkernel.suvparts.data

import android.content.Context
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import com.suvkernel.suvparts.root.RootShell
import kotlin.math.roundToInt

/**
 * Screen refresh rate through Android's own min and peak settings. With the
 * minimum at the panel's lowest rate, the display drops to it when nothing
 * moves and goes back up for scrolling and animation.
 */
object RefreshRate {
    private const val KEY_MIN = "min_refresh_rate"
    private const val KEY_PEAK = "peak_refresh_rate"

    enum class Mode { Adaptive, AlwaysHigh, Saver }

    /** The panel's lowest and highest rates, Hz */
    data class State(val lowHz: Int, val highHz: Int, val minHz: Int, val peakHz: Int) {
        val mode: Mode?
            get() = when {
                minHz <= lowHz && peakHz >= highHz -> Mode.Adaptive
                minHz >= highHz && peakHz >= highHz -> Mode.AlwaysHigh
                peakHz <= lowHz -> Mode.Saver
                else -> null
            }
    }

    fun read(context: Context): State? {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val rates = display.supportedModes.map { it.refreshRate.roundToInt() }.distinct()
        if (rates.size < 2) return null
        val low = rates.min()
        val high = rates.max()
        val cr = context.contentResolver
        // Unset means no limit: the framework then runs between the panel's own bounds
        val min = Settings.System.getFloat(cr, KEY_MIN, low.toFloat()).roundToInt()
        val peak = Settings.System.getFloat(cr, KEY_PEAK, high.toFloat()).roundToInt()
        return State(low, high, min, peak)
    }

    suspend fun set(s: State, mode: Mode): Boolean {
        val (min, peak) = when (mode) {
            Mode.Adaptive -> s.lowHz to s.highHz
            Mode.AlwaysHigh -> s.highHz to s.highHz
            Mode.Saver -> s.lowHz to s.lowHz
        }
        return RootShell.run("settings put system $KEY_MIN $min.0; settings put system $KEY_PEAK $peak.0").ok
    }
}
