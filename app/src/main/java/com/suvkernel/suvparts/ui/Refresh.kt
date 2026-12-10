package com.suvkernel.suvparts.ui

import android.os.SystemClock
import kotlinx.coroutines.delay

/** How often on-screen readings are read again; all in one place so the pace is easy to tune */
object Refresh {
    /** Clocks, load, battery current: as quick as DevCheck, still far under one core's worth of work */
    const val LIVE_MS = 500L
    /** Temperatures move slowly, so twice as long is plenty */
    const val HEAT_MS = 1000L
    /** Kernel and sleep details barely change while you look at them */
    const val SLOW_MS = 10_000L
}

/**
 * Runs [block] every [periodMs], counting from the start of each run, so a slow root read
 * doesn't stretch the gap; if one run takes longer than the period the next starts at once.
 */
suspend fun everyMs(periodMs: Long, block: suspend () -> Unit) {
    while (true) {
        val start = SystemClock.uptimeMillis()
        block()
        delay((periodMs - (SystemClock.uptimeMillis() - start)).coerceAtLeast(0))
    }
}
