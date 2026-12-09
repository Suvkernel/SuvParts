package com.suvkernel.suvparts.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.ChargeLog

private val GRAPH_HEIGHT = 150.dp
/** Charge speed over this window decides the time-to-full estimate */
private const val ESTIMATE_WINDOW_SEC = 600L
/** Too few samples make a wild estimate */
private const val ESTIMATE_MIN_SAMPLES = 6
private const val SEC_PER_MIN = 60.0
private val GRID_PERCENTS = listOf(25, 50, 75)

/**
 * The current or last charge: battery percent (lime) and charger watts (blue)
 * over time, then the numbers people ask about.
 */
@Composable
fun ChargeSession(samples: List<ChargeLog.Sample>, live: Boolean, target: Int) {
    if (samples.size < 2) {
        Hint(stringResource(R.string.graph_empty))
        return
    }
    val t0 = samples.first().atSec
    val span = (samples.last().atSec - t0).coerceAtLeast(1)
    val peakW = samples.maxOf { it.usbW }.coerceAtLeast(1f)
    Canvas(Modifier.fillMaxWidth().height(GRAPH_HEIGHT)) {
        fun x(s: ChargeLog.Sample) = (s.atSec - t0).toFloat() / span * size.width
        GRID_PERCENTS.forEach { p ->
            val y = size.height * (1 - p / 100f)
            drawLine(Ink.Line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        }
        val watts = Path().apply {
            samples.forEachIndexed { i, s ->
                val y = size.height * (1 - s.usbW / peakW)
                if (i == 0) moveTo(x(s), y) else lineTo(x(s), y)
            }
        }
        drawPath(watts, Ink.Sky, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        val percent = Path().apply {
            samples.forEachIndexed { i, s ->
                val y = size.height * (1 - s.percent / 100f)
                if (i == 0) moveTo(x(s), y) else lineTo(x(s), y)
            }
        }
        drawPath(percent, Ink.Lime, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tag(stringResource(R.string.graph_percent), Ink.Lime)
        Tag(stringResource(R.string.graph_watts, fmt("%.0f", peakW)), Ink.Sky)
    }
    val first = samples.first()
    val last = samples.last()
    Reading(stringResource(R.string.graph_from_to), fmt("%d%% → %d%%", first.percent, last.percent))
    Reading(stringResource(R.string.graph_time), duration(span))
    Reading(stringResource(R.string.graph_peak), fmt("%.1f W", samples.maxOf { it.usbW }))
    val hottest = samples.maxOf { it.tempC }
    Reading(stringResource(R.string.graph_hottest), fmt("%.1f °C", hottest))
    if (live) estimate(samples, target)?.let { min ->
        Reading(stringResource(R.string.graph_eta, target), duration((min * SEC_PER_MIN).toLong()), Ink.Lime)
    }
}

/** Minutes to [target] at the speed of the last few minutes, or null when it can't be told */
private fun estimate(samples: List<ChargeLog.Sample>, target: Int): Double? {
    val last = samples.last()
    if (last.percent >= target) return null
    val recent = samples.filter { it.atSec >= last.atSec - ESTIMATE_WINDOW_SEC }
    if (recent.size < ESTIMATE_MIN_SAMPLES) return null
    val gained = last.percent - recent.first().percent
    val secs = last.atSec - recent.first().atSec
    if (gained <= 0 || secs <= 0) return null
    return (target - last.percent) * secs / gained.toDouble() / SEC_PER_MIN
}
