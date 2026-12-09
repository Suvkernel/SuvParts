package com.suvkernel.suvparts.monitor

import android.content.Context
import com.suvkernel.suvparts.R
import java.util.Locale
import kotlin.math.abs

/** The monitor's words, shared by the notification and the Power tab */
object MonitorText {
    private const val MS_PER_MIN = 60_000L
    private const val MIN_PER_HOUR = 60L
    private const val HOUR_PER_DAY = 24L
    private const val UA_PER_MA = 1000
    private const val UAH_PER_MAH = 1000
    private const val PERCENT = 100f
    private const val DECI = 10f
    private const val MS_PER_HOUR = 3_600_000f

    data class Lines(val title: String, val text: String, val big: String)

    private fun f(pattern: String, vararg a: Any) = String.format(Locale.US, pattern, *a)

    fun span(ms: Long): String {
        val m = ms / MS_PER_MIN
        return when {
            m >= MIN_PER_HOUR * HOUR_PER_DAY -> f("%dd %dh", m / (MIN_PER_HOUR * HOUR_PER_DAY), m / MIN_PER_HOUR % HOUR_PER_DAY)
            m >= MIN_PER_HOUR -> f("%dh %02dm", m / MIN_PER_HOUR, m % MIN_PER_HOUR)
            else -> f("%dm", m)
        }
    }

    /** Time the rest of the battery lasts at a drain rate in %/h */
    private fun left(level: Float, ratePerHour: Float) =
        if (ratePerHour <= 0f) "-" else span((level / ratePerHour * MS_PER_HOUR).toLong())

    private fun pct(v: Float) = f("%.1f%%", v)

    fun lines(c: Context, g: Gauge.Reading, t: DrainStats.Totals, fullUah: Long, plugged: Boolean, chargeLeftMs: Long): Lines {
        val ma = abs(g.currentUa) / UA_PER_MA
        val watts = abs(g.currentUa) / 1e6 * g.voltageUv / 1e6
        val temp = g.tempDeciC / DECI
        val volts = g.voltageUv / 1e6
        if (plugged) {
            val title = c.getString(R.string.monitor_charging, g.level, watts, ma, temp)
            val text = if (chargeLeftMs > 0) c.getString(R.string.monitor_full_in, span(chargeLeftMs))
                else c.getString(R.string.monitor_charging_text)
            return Lines(title, text, "$text\n" + c.getString(R.string.monitor_detail_charging, volts,
                g.remainingUah / UAH_PER_MAH, fullUah / UAH_PER_MAH))
        }
        val on = t.on; val off = t.off
        val onRate = on.rate(fullUah); val offRate = off.rate(fullUah)
        val all = on + off
        val title = c.getString(R.string.monitor_discharging, g.level, ma, watts, temp)
        val text = c.getString(R.string.monitor_rates, onRate, offRate, off.sleepShare * PERCENT)
        val big = listOf(
            c.getString(R.string.monitor_line_on, span(on.ms), pct(on.used(fullUah)), on.uah / UAH_PER_MAH,
                onRate, on.avgMa),
            c.getString(R.string.monitor_line_off, span(off.ms), pct(off.used(fullUah)), off.uah / UAH_PER_MAH,
                offRate, off.avgMa),
            c.getString(R.string.monitor_line_sleep, span(off.sleepMs), off.sleepShare * PERCENT,
                span(off.awakeMs), if (off.ms > 0) off.awakeMs * PERCENT / off.ms else 0f),
            c.getString(R.string.monitor_line_total, span(t.sinceMs), pct(all.used(fullUah)), all.uah / UAH_PER_MAH,
                span(all.awakeMs)),
            c.getString(R.string.monitor_line_left, left(g.level, onRate), left(g.level, offRate)),
            c.getString(R.string.monitor_line_now, volts, g.remainingUah / UAH_PER_MAH, fullUah / UAH_PER_MAH),
        ).joinToString("\n")
        return Lines(title, text, if (t.on.ms + t.off.ms < MS_PER_MIN) c.getString(R.string.monitor_starting) else big)
    }
}
