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

    /** What the notification can show; the user picks which */
    enum class Item(val label: Int, val top: Boolean) {
        Level(R.string.mi_level, true), Current(R.string.mi_current, true), Power(R.string.mi_power, true),
        Temp(R.string.mi_temp, true), Voltage(R.string.mi_voltage, true),
        ScreenOn(R.string.monitor_screen_on, false), ScreenOff(R.string.monitor_screen_off, false),
        Sleep(R.string.mi_sleep, false), Total(R.string.mi_total, false), Left(R.string.mi_left, false),
        Capacity(R.string.mi_capacity, false),
    }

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

    fun lines(c: Context, g: Gauge.Reading, t: DrainStats.Totals, fullUah: Long, plugged: Boolean, chargeLeftMs: Long,
              shown: Set<Item>): Lines {
        val ma = abs(g.currentUa) / UA_PER_MA
        val watts = abs(g.currentUa) / 1e6 * g.voltageUv / 1e6
        val volts = g.voltageUv / 1e6
        val top = buildList {
            if (Item.Level in shown) add(f("%.2f%%", g.level))
            if (Item.Current in shown) add(f("%d mA", ma))
            if (Item.Power in shown) add(f("%.2f W", watts))
            if (Item.Temp in shown) add(f("%.1f °C", g.tempDeciC / DECI))
            if (Item.Voltage in shown) add(f("%.3f V", volts))
        }.joinToString(" · ")
        val capacity = c.getString(R.string.monitor_line_now, volts, g.remainingUah / UAH_PER_MAH, fullUah / UAH_PER_MAH)
        if (plugged) {
            val text = if (chargeLeftMs > 0) c.getString(R.string.monitor_full_in, span(chargeLeftMs))
                else c.getString(R.string.monitor_charging_text)
            val title = c.getString(R.string.monitor_charging_title, top)
            return Lines(title, text, if (Item.Capacity in shown) "$text\n$capacity" else text)
        }
        val on = t.on; val off = t.off
        val onRate = on.rate(fullUah); val offRate = off.rate(fullUah)
        val all = on + off
        val text = buildList {
            if (Item.ScreenOn in shown) add(c.getString(R.string.monitor_rate_on, onRate))
            if (Item.ScreenOff in shown) add(c.getString(R.string.monitor_rate_off, offRate))
            if (Item.Sleep in shown) add(c.getString(R.string.monitor_rate_sleep, off.sleepShare * PERCENT))
        }.joinToString(" · ")
        val big = buildList {
            if (Item.ScreenOn in shown) add(c.getString(R.string.monitor_line_on, span(on.ms), pct(on.used(fullUah)),
                on.uah / UAH_PER_MAH, onRate, on.avgMa))
            if (Item.ScreenOff in shown) add(c.getString(R.string.monitor_line_off, span(off.ms), pct(off.used(fullUah)),
                off.uah / UAH_PER_MAH, offRate, off.avgMa))
            if (Item.Sleep in shown) add(c.getString(R.string.monitor_line_sleep, span(off.sleepMs), off.sleepShare * PERCENT,
                span(off.awakeMs), if (off.ms > 0) off.awakeMs * PERCENT / off.ms else 0f))
            if (Item.Total in shown) add(c.getString(R.string.monitor_line_total, span(t.sinceMs), pct(all.used(fullUah)),
                all.uah / UAH_PER_MAH, span(all.awakeMs)))
            if (Item.Left in shown) add(c.getString(R.string.monitor_line_left, left(g.level, onRate), left(g.level, offRate)))
            if (Item.Capacity in shown) add(capacity)
        }.joinToString("\n")
        val measuring = t.on.ms + t.off.ms < MS_PER_MIN
        return Lines(top.ifEmpty { c.getString(R.string.monitor_title) }, text,
            if (measuring) c.getString(R.string.monitor_starting) else big.ifEmpty { text })
    }
}
