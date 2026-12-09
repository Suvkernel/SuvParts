package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/**
 * Battery use per app, from the kernel's own per-app counters: processor time
 * from /proc/uid_cputime and storage traffic from /proc/uid_io. A copy of both
 * is taken at every unplug (by the charge log loop), so the difference to now
 * is what each app used on this charge. Android's battery screen models usage;
 * these are the kernel's counts.
 */
object Drain {
    private const val CPU = "/proc/uid_cputime/show_uid_stat"
    private const val IO = "/proc/uid_io/stats"
    const val BOOT_ID = "/proc/sys/kernel/random/boot_id"
    const val BASE = "${Nodes.APP_ROOT_DIR}/uid_base"
    private const val CAPACITY = "/sys/class/power_supply/battery/capacity"
    private const val SEP = "@@"
    private const val NOW = "@@now"

    /** Header (time, percent, boot id), processor counts, then storage counts */
    private const val SNAP = "echo \"\$(date +%s) \$(cat $CAPACITY) \$(cat $BOOT_ID)\"; cat $CPU; echo $SEP; cat $IO"
    /** Shell command that saves a fresh starting point; also used by the charge log loop */
    const val SNAP_CMD = "{ $SNAP; } > $BASE.t && mv $BASE.t $BASE"

    private const val US_PER_MS = 1000L
    /** uid_io columns: uid, then fg rchar wchar read_bytes write_bytes, then the same for bg */
    private const val IO_FG_READ = 3
    private const val IO_FG_WRITE = 4
    private const val IO_BG_READ = 7
    private const val IO_BG_WRITE = 8

    data class Use(val uid: Int, val cpuMs: Long, val readBytes: Long, val writeBytes: Long, val bgWriteBytes: Long)

    data class Report(
        val sinceSec: Long,
        val startPercent: Int,
        val nowPercent: Int,
        val nowSec: Long,
        val uses: List<Use>,
    ) {
        val totalCpuMs = uses.sumOf { it.cpuMs }
        val totalWrite = uses.sumOf { it.writeBytes }
        val drop get() = (startPercent - nowPercent).coerceAtLeast(0)
    }

    private class Counts(val header: List<String>, val cpu: Map<Int, Long>, val io: Map<Int, LongArray>)

    suspend fun read(): Report? {
        val out = RootShell.run("cat $BASE 2>/dev/null; echo $NOW; $SNAP").out
        val cut = out.indexOf(NOW).takeIf { it >= 0 } ?: return null
        val now = parse(out.drop(cut + 1)) ?: return null
        // A base from an earlier boot counts from zero: the counters restarted
        val base = parse(out.take(cut))?.takeIf { it.header.getOrNull(2) == now.header.getOrNull(2) }
        val nowSec = now.header[0].toLongOrNull() ?: return null
        val uses = now.cpu.keys.union(now.io.keys).map { uid ->
            val io = now.io[uid]
            val io0 = base?.io?.get(uid)
            fun d(i: Int) = ((io?.getOrNull(i) ?: 0) - (io0?.getOrNull(i) ?: 0)).coerceAtLeast(0)
            Use(
                uid = uid,
                cpuMs = ((now.cpu[uid] ?: 0) - (base?.cpu?.get(uid) ?: 0)).coerceAtLeast(0) / US_PER_MS,
                readBytes = d(IO_FG_READ) + d(IO_BG_READ),
                writeBytes = d(IO_FG_WRITE) + d(IO_BG_WRITE),
                bgWriteBytes = d(IO_BG_WRITE),
            )
        }.filter { it.cpuMs > 0 || it.writeBytes > 0 }
        val startSec = base?.header?.getOrNull(0)?.toLongOrNull()
        return Report(
            sinceSec = startSec ?: (nowSec - uptimeSec()),
            startPercent = base?.header?.getOrNull(1)?.toIntOrNull() ?: now.header[1].toIntOrNull() ?: 0,
            nowPercent = now.header.getOrNull(1)?.toIntOrNull() ?: 0,
            nowSec = nowSec,
            uses = uses,
        )
    }

    /** Starts counting again from now */
    suspend fun reset(): Boolean = RootShell.run(SNAP_CMD).ok

    private suspend fun uptimeSec(): Long =
        RootShell.run("cat /proc/uptime").out.firstOrNull()?.substringBefore('.')?.toLongOrNull() ?: 0

    private fun parse(lines: List<String>): Counts? {
        val header = lines.firstOrNull()?.split(' ')?.takeIf { it.size >= 3 } ?: return null
        val sep = lines.indexOf(SEP).takeIf { it > 0 } ?: return null
        val cpu = lines.subList(1, sep).mapNotNull { l ->
            val uid = l.substringBefore(':').trim().toIntOrNull() ?: return@mapNotNull null
            val t = l.substringAfter(':').trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }
            if (t.size < 2) null else uid to t[0] + t[1]
        }.toMap()
        val io = lines.drop(sep + 1).mapNotNull { l ->
            val f = l.trim().split(Regex("\\s+")).map { it.toLongOrNull() ?: 0 }
            if (f.size <= IO_BG_WRITE) null else f[0].toInt() to f.toLongArray()
        }.toMap()
        return Counts(header, cpu, io)
    }
}
