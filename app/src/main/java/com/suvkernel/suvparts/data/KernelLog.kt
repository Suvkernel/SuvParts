package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * The kernel's log (dmesg), read as the kernel writes it. With su, one
 * `dmesg -r -w` stays open: it prints the whole ring buffer once and then
 * every new line the moment it is written, so nothing is read twice and
 * nothing waits for a timer. With the ROM's helper, which has no such
 * stream, the buffer is read again every [POLL_MS] and only new lines are
 * passed on.
 */
object KernelLog {
    /** printk's levels, folded into the ones worth telling apart */
    enum class Level { Error, Warning, Notice, Info, Debug }

    /**
     * One log line. [seconds] is time since boot as the kernel stamps it
     * (it stops while the phone sleeps); [tag] is the driver or subsystem
     * the line starts with, when it has one.
     */
    data class Line(val id: Long, val seconds: Double, val tag: String, val text: String, val level: Level, val raw: String) {
        /** "1:15:15.289" from 4515.289 s */
        val time: String get() {
            val ms = (seconds * MS_PER_S).toLong()
            val h = ms / MS_PER_HOUR
            val m = ms / MS_PER_MIN % MIN_PER_HOUR
            val s = ms / MS_PER_S % SEC_PER_MIN
            return String.format(Locale.US, "%d:%02d:%02d.%03d", h, m, s, ms % MS_PER_S)
        }

        /** The line as dmesg prints it, for export and copy */
        val plain: String get() = String.format(Locale.US, "[%12.6f] %s", seconds, if (tag.isEmpty()) text else "$tag: $text")
    }

    private const val MS_PER_S = 1000L
    private const val SEC_PER_MIN = 60L
    private const val MIN_PER_HOUR = 60L
    private const val MS_PER_MIN = 60_000L
    private const val MS_PER_HOUR = 3_600_000L
    /** printk levels: 0–3 are errors and worse, 4 warning, 5 notice, 6 info, 7 debug */
    private const val LEVEL_MASK = 7
    private const val LEVEL_ERR = 3
    private const val LEVEL_WARNING = 4
    private const val LEVEL_NOTICE = 5
    private const val LEVEL_INFO = 6
    /** Polling interval when there is no su to keep dmesg open */
    private const val POLL_MS = 1000L

    /** "<6>[ 4515.297342] KernelSU: ksu fd installed" */
    private val RAW = Regex("^<(\\d+)>\\[\\s*(\\d+\\.\\d+)]\\s?(.*)$")
    /** "KernelSU: text" or "[drm:dsi_ctrl_isr] text" */
    private val TAG = Regex("^(?:([A-Za-z0-9_.\\-]{1,32}): |\\[([A-Za-z0-9_.:\\-]{1,48})] )(.*)$")

    fun parse(id: Long, raw: String): Line {
        val m = RAW.matchEntire(raw) ?: return Line(id, 0.0, "", raw, Level.Info, raw)
        val prio = (m.groupValues[1].toIntOrNull() ?: LEVEL_INFO) and LEVEL_MASK
        val level = when {
            prio <= LEVEL_ERR -> Level.Error
            prio == LEVEL_WARNING -> Level.Warning
            prio == LEVEL_NOTICE -> Level.Notice
            prio == LEVEL_INFO -> Level.Info
            else -> Level.Debug
        }
        val body = m.groupValues[3]
        val t = TAG.matchEntire(body)
        val tag = t?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }.orEmpty()
        val text = t?.groupValues?.get(3) ?: body
        return Line(id, m.groupValues[2].toDoubleOrNull() ?: 0.0, tag, text, level, raw)
    }

    /** Raw lines, the whole buffer first and then each new one as it comes */
    fun stream(): Flow<String> = channelFlow {
        if (!RootShell.viaHelper) {
            val p = runCatching { ProcessBuilder("su", "-c", "dmesg -r -w").redirectErrorStream(true).start() }.getOrNull()
            if (p != null) {
                var any = false
                // readLine blocks and ignores cancellation; destroying the process ends it
                val reader = launch(Dispatchers.IO) {
                    runCatching {
                        p.inputStream.bufferedReader().forEachLine { any = true; trySendBlocking(it) }
                    }
                }
                try {
                    reader.join()
                } finally {
                    p.destroy()
                }
                if (any) return@channelFlow
            }
        }
        // No su stream: read the buffer again and pass on what is newer than the last line seen
        var last = -1.0
        while (isActive) {
            for (line in RootShell.run("dmesg -r").out) {
                val t = RAW.matchEntire(line)?.groupValues?.get(2)?.toDoubleOrNull() ?: continue
                if (t > last) { last = t; send(line) }
            }
            delay(POLL_MS)
        }
    }.buffer(Channel.UNLIMITED)

    /** The whole buffer once, for export */
    suspend fun all(): List<Line> = RootShell.run("dmesg -r").out.mapIndexed { i, l -> parse(i.toLong(), l) }
}
