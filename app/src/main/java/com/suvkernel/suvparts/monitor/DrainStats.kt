package com.suvkernel.suvparts.monitor

import android.content.Context
import android.os.SystemClock

/**
 * Screen-on and screen-off drain since the last unplug, measured in µAh from
 * the fuel gauge's charge counter rather than in whole percent, so a short
 * stretch still gives a true rate. Time spent in deep sleep comes from the
 * gap between the clock that counts sleep and the one that does not.
 *
 * The running stretch (screen on or off) is stored too, so a restart of the
 * app or the phone's process killer loses nothing.
 */
class DrainStats(context: Context) {
    private val p = context.createDeviceProtectedStorageContext()
        .getSharedPreferences("drain_stats", Context.MODE_PRIVATE)

    data class Part(val uah: Long, val ms: Long, val sleepMs: Long) {
        fun rate(fullUah: Long): Float =
            if (ms < MIN_RATE_MS || fullUah <= 0) 0f else uah * PERCENT / fullUah / (ms / MS_PER_HOUR)
        fun used(fullUah: Long): Float = if (fullUah <= 0) 0f else uah * PERCENT / fullUah
        val sleepShare get() = if (ms > 0) sleepMs.toFloat() / ms else 0f
        val awakeMs get() = (ms - sleepMs).coerceAtLeast(0)
        /** Average current over the stretch, mA */
        val avgMa get() = if (ms < MIN_RATE_MS) 0f else uah / (ms / MS_PER_HOUR) / UA_PER_MA
        operator fun plus(o: Part) = Part(uah + o.uah, ms + o.ms, sleepMs + o.sleepMs)
    }

    data class Totals(val on: Part, val off: Part, val sinceMs: Long, val charging: Boolean)

    private fun sleptMs() = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()

    /** Counts from zero: the phone was just unplugged */
    fun reset(counterUah: Long, screenOn: Boolean) {
        p.edit().clear()
            .putLong(K_SINCE, SystemClock.elapsedRealtime())
            .putBoolean(K_CHARGING, false)
            .apply { openSegment(this, counterUah, screenOn) }
            .commit()
    }

    private fun openSegment(e: android.content.SharedPreferences.Editor, counterUah: Long, screenOn: Boolean) {
        e.putLong(K_SEG_UAH, counterUah).putLong(K_SEG_AT, SystemClock.elapsedRealtime())
            .putLong(K_SEG_SLEPT, sleptMs()).putBoolean(K_SEG_ON, screenOn)
    }

    /** The stretch running now, up to this moment; nothing while charging */
    private fun openPart(counterUah: Long): Pair<Boolean, Part>? {
        if (p.getBoolean(K_CHARGING, false) || !p.contains(K_SEG_AT)) return null
        val at = p.getLong(K_SEG_AT, 0)
        // A reboot restarts the clocks; that stretch cannot be measured
        if (at > SystemClock.elapsedRealtime()) return null
        val part = Part(
            uah = (p.getLong(K_SEG_UAH, counterUah) - counterUah).coerceAtLeast(0),
            ms = SystemClock.elapsedRealtime() - at,
            sleepMs = (sleptMs() - p.getLong(K_SEG_SLEPT, 0)).coerceAtLeast(0),
        )
        return p.getBoolean(K_SEG_ON, true) to part
    }

    private fun stored(on: Boolean) = if (on) Part(p.getLong(K_ON_UAH, 0), p.getLong(K_ON_MS, 0), p.getLong(K_ON_SLEPT, 0))
        else Part(p.getLong(K_OFF_UAH, 0), p.getLong(K_OFF_MS, 0), p.getLong(K_OFF_SLEPT, 0))

    /** Screen turned on or off, or the charger came or went: close the stretch, open the next */
    fun boundary(counterUah: Long, screenOn: Boolean, charging: Boolean) {
        val e = p.edit()
        openPart(counterUah)?.let { (on, part) ->
            val sum = stored(on) + part
            if (on) e.putLong(K_ON_UAH, sum.uah).putLong(K_ON_MS, sum.ms).putLong(K_ON_SLEPT, sum.sleepMs)
            else e.putLong(K_OFF_UAH, sum.uah).putLong(K_OFF_MS, sum.ms).putLong(K_OFF_SLEPT, sum.sleepMs)
        }
        e.putBoolean(K_CHARGING, charging)
        openSegment(e, counterUah, screenOn)
        e.commit()
    }

    fun totals(counterUah: Long): Totals {
        var on = stored(true)
        var off = stored(false)
        openPart(counterUah)?.let { (isOn, part) -> if (isOn) on += part else off += part }
        val since = p.getLong(K_SINCE, SystemClock.elapsedRealtime())
        return Totals(on, off, (SystemClock.elapsedRealtime() - since).coerceAtLeast(0),
            p.getBoolean(K_CHARGING, false))
    }

    val started get() = p.contains(K_SINCE)

    /** Whether the counts so far come from the gauge's fine counter; a coarse start is replaced */
    var fine: Boolean
        get() = p.getBoolean(K_FINE, false)
        set(value) { p.edit().putBoolean(K_FINE, value).apply() }

    private companion object {
        /** A rate over less than this swings too much to be worth showing */
        const val MIN_RATE_MS = 60_000L
        const val MS_PER_HOUR = 3_600_000f
        const val PERCENT = 100f
        const val UA_PER_MA = 1000f
        const val K_FINE = "fine"
        const val K_ON_SLEPT = "on_slept"
        const val K_SINCE = "since"
        const val K_CHARGING = "charging"
        const val K_ON_UAH = "on_uah"
        const val K_ON_MS = "on_ms"
        const val K_OFF_UAH = "off_uah"
        const val K_OFF_MS = "off_ms"
        const val K_OFF_SLEPT = "off_slept"
        const val K_SEG_UAH = "seg_uah"
        const val K_SEG_AT = "seg_at"
        const val K_SEG_SLEPT = "seg_slept"
        const val K_SEG_ON = "seg_on"
    }
}
