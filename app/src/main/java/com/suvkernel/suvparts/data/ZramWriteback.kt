package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/**
 * Moves zram pages nobody has touched for hours out to zram's backing file on
 * storage, so the RAM they took is free for apps. Each run may write at most
 * a set budget, which bounds the storage wear.
 */
object ZramWriteback {
    /** zram counts writeback in 4 KB pages */
    private const val PAGES_PER_MB = 256
    /** Only pages unused this long go to storage; reading one back is slower than from RAM */
    const val IDLE_AGE_S = 4 * 60 * 60
    private const val NO_BACKING = "none"

    /** [onDisk] pages stored now; [reads] and [writes] since boot, all in MB */
    data class Stat(val backing: String?, val onDiskMb: Int, val readsMb: Int, val writesMb: Int)

    suspend fun stat(): Stat {
        val r = RootShell.run("cat ${Nodes.ZRAM_BACKING} 2>/dev/null; cat ${Nodes.ZRAM_BD_STAT} 2>/dev/null").out
        val backing = r.getOrNull(0)?.trim()?.takeIf { it.isNotEmpty() && it != NO_BACKING }
        val n = r.getOrNull(1)?.trim()?.split(Regex("\\s+"))?.map { (it.toLongOrNull() ?: 0) / PAGES_PER_MB } ?: emptyList()
        return Stat(backing, n.getOrElse(0) { 0 }.toInt(), n.getOrElse(1) { 0 }.toInt(), n.getOrElse(2) { 0 }.toInt())
    }

    /** Runs one writeback of up to [budgetMb]; returns the MB written, or null when there is no backing file */
    suspend fun run(budgetMb: Int): Int? {
        val before = stat()
        if (before.backing == null) return null
        // Marking idle by age needs the kernel's access-time tracking; "all" is the fallback
        val script = "echo 1 > ${Nodes.ZRAM_WB_LIMIT_ON}; " +
            "echo ${budgetMb * PAGES_PER_MB} > ${Nodes.ZRAM_WB_LIMIT}; " +
            "echo $IDLE_AGE_S > ${Nodes.ZRAM_IDLE} 2>/dev/null || echo all > ${Nodes.ZRAM_IDLE}; " +
            // Stops by itself when the budget is used up, which it reports as an error
            "echo idle > ${Nodes.ZRAM_WRITEBACK} 2>/dev/null; true"
        RootShell.run(script)
        return (stat().writesMb - before.writesMb).coerceAtLeast(0)
    }
}
