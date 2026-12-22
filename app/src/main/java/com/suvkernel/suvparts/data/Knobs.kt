package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.R

/**
 * More kernel settings, under Tuning → More settings. Each says what it does,
 * and a value that can cost battery, heat, smoothness or apps in the
 * background carries the warning shown before it is written. A setting is
 * shown only when its file exists, so one list serves the 6.18 and 7.3 kernels.
 */
object Knobs {
    enum class Group(val title: Int) {
        Scheduler(R.string.adv_sched),
        Memory(R.string.adv_memory),
        Network(R.string.adv_net),
        Storage(R.string.adv_storage),
        Graphics(R.string.adv_gpu),
    }

    /** One choice: the value written, shown as [text] or, when set, the string [res] */
    data class Option(val value: String, val text: String = value, val res: Int = 0)

    data class Knob(
        val group: Group,
        val title: Int,
        val hint: Int,
        /** Every file is written with the same value; the first one is read for the current value */
        val paths: List<String>,
        val options: List<Option>,
        /** The warning for a value, or null when that value is harmless */
        val risk: (String) -> Int? = { null },
    )

    /** "10.00" and "10" are the same value: uclamp files read back with decimals */
    fun same(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        val x = a.trim().toDoubleOrNull()
        val y = b.trim().toDoubleOrNull()
        return if (x != null && y != null) x == y else a.trim() == b.trim()
    }

    private val ON = Option("1", res = R.string.adv_on)
    private val OFF = Option("0", res = R.string.adv_off)

    const val PELT = "/proc/sys/kernel/sched_pelt_multiplier"
    const val TOP_APP_UCLAMP_MIN = "/dev/cpuctl/top-app/cpu.uclamp.min"
    const val TIMER_MIGRATION = "/proc/sys/kernel/timer_migration"
    private const val BORE_OFFSET = "/proc/sys/kernel/sched_burst_penalty_offset"
    fun iowaitBoost(policy: Int) = Nodes.cpu(policy, "schedutil/iowait_boost")
    val IOWAIT_BOOST = Nodes.CPU_POLICIES.map { iowaitBoost(it.first) }

    private const val VM = "/proc/sys/vm"
    private const val TCP = "/proc/sys/net/ipv4"
    private fun queue(file: String) = Nodes.BLOCK_DEVICES.map { "/sys/block/$it/queue/$file" }

    /** Below this much kept free, a sudden need for memory can stall the phone */
    private const val MIN_FREE_LOW_KB = 30_000
    /** Above this, memory that could keep apps open sits unused */
    private const val MIN_FREE_HIGH_KB = 70_000
    /** Head start at or above this share keeps the cores at high clocks */
    private const val UCLAMP_HIGH_PERCENT = 30.0
    /** A GPU idle timer below this lets it sleep between frames */
    private const val GPU_IDLE_SHORT_MS = 50
    /** BORE offsets below this hold long tasks (games, exports) back noticeably */
    private const val BORE_OFFSET_LOW = 22

    val ALL: List<Knob> = listOf(
        Knob(Group.Scheduler, R.string.adv_pelt, R.string.adv_pelt_hint, listOf(PELT),
            listOf(Option("1", "32 ms"), Option("2", "16 ms"), Option("4", "8 ms"))) {
            if (it == "4") R.string.risk_pelt else null
        },
        Knob(Group.Scheduler, R.string.adv_uclamp, R.string.adv_uclamp_hint, listOf(TOP_APP_UCLAMP_MIN),
            listOf("0", "10", "20", "30", "50").map { Option(it, "$it%") }) {
            if ((it.toDoubleOrNull() ?: 0.0) >= UCLAMP_HIGH_PERCENT) R.string.risk_uclamp else null
        },
        Knob(Group.Scheduler, R.string.adv_iowait, R.string.adv_iowait_hint, IOWAIT_BOOST, listOf(OFF, ON)),
        Knob(Group.Scheduler, R.string.adv_timer_migration, R.string.adv_timer_migration_hint, listOf(TIMER_MIGRATION),
            listOf(OFF, ON)) { if (it == "0") R.string.risk_timer_migration else null },
        Knob(Group.Scheduler, R.string.adv_bore_offset, R.string.adv_bore_offset_hint, listOf(BORE_OFFSET),
            listOf("20", "22", "24", "26", "28").map { Option(it) }) {
            if ((it.toIntOrNull() ?: BORE_OFFSET_LOW) < BORE_OFFSET_LOW) R.string.risk_bore_offset else null
        },

        Knob(Group.Memory, R.string.adv_min_free, R.string.adv_min_free_hint, listOf("$VM/min_free_kbytes"),
            listOf(22528, 45056, 67584, 90112).map { Option(it.toString(), "${it / 1024} MB") }) {
            val kb = it.toIntOrNull() ?: return@Knob null
            when {
                kb < MIN_FREE_LOW_KB -> R.string.risk_min_free_low
                kb > MIN_FREE_HIGH_KB -> R.string.risk_min_free_high
                else -> null
            }
        },
        Knob(Group.Memory, R.string.adv_watermark, R.string.adv_watermark_hint, listOf("$VM/watermark_scale_factor"),
            listOf("10", "100", "200", "300").map { Option(it) }) { if (it == "10") R.string.risk_watermark else null },
        Knob(Group.Memory, R.string.adv_compaction, R.string.adv_compaction_hint, listOf("$VM/compaction_proactiveness"),
            listOf(Option("0", res = R.string.adv_off), Option("20"), Option("50"))) {
            if (it == "50") R.string.risk_compaction else null
        },
        Knob(Group.Memory, R.string.adv_dirty_bg, R.string.adv_dirty_bg_hint, listOf("$VM/dirty_background_ratio"),
            listOf("5", "10", "20").map { Option(it, "$it%") }) { if (it == "20") R.string.risk_dirty_bg else null },
        Knob(Group.Memory, R.string.adv_stat_interval, R.string.adv_stat_interval_hint, listOf("$VM/stat_interval"),
            listOf("1", "5", "10").map { Option(it, "$it s") }),
        Knob(Group.Memory, R.string.adv_min_ttl, R.string.adv_min_ttl_hint, listOf("/sys/kernel/mm/lru_gen/min_ttl_ms"),
            listOf(Option("0", res = R.string.adv_off), Option("1000", "1 s"), Option("5000", "5 s"))) {
            if (it != "0") R.string.risk_min_ttl else null
        },

        Knob(Group.Network, R.string.adv_ecn, R.string.adv_ecn_hint, listOf("$TCP/tcp_ecn"),
            listOf(OFF, ON, Option("2", res = R.string.adv_ecn_asked))) { if (it == "1") R.string.risk_ecn else null },
        Knob(Group.Network, R.string.adv_fastopen, R.string.adv_fastopen_hint, listOf("$TCP/tcp_fastopen"),
            listOf(OFF, ON, Option("3", res = R.string.adv_fastopen_both))),
        Knob(Group.Network, R.string.adv_slow_start, R.string.adv_slow_start_hint, listOf("$TCP/tcp_slow_start_after_idle"),
            listOf(OFF, ON)),
        Knob(Group.Network, R.string.adv_notsent, R.string.adv_notsent_hint, listOf("$TCP/tcp_notsent_lowat"),
            listOf(Option("4294967295", res = R.string.adv_off), Option("131072", "128 KB"), Option("16384", "16 KB"))),

        Knob(Group.Storage, R.string.adv_iostats, R.string.adv_iostats_hint, queue("iostats"), listOf(OFF, ON)) {
            if (it == "0") R.string.risk_iostats else null
        },
        Knob(Group.Storage, R.string.adv_rq_affinity, R.string.adv_rq_affinity_hint, queue("rq_affinity"),
            listOf(Option("0", res = R.string.adv_rq_any), Option("1", res = R.string.adv_rq_group),
                Option("2", res = R.string.adv_rq_same))),

        Knob(Group.Graphics, R.string.adv_gpu_idle, R.string.adv_gpu_idle_hint, listOf("/sys/class/kgsl/kgsl-3d0/idle_timer"),
            listOf("40", "58", "80", "120").map { Option(it, "$it ms") }) {
            if ((it.toIntOrNull() ?: GPU_IDLE_SHORT_MS) < GPU_IDLE_SHORT_MS) R.string.risk_gpu_idle else null
        },
    )

    /** Every file the list reads, for the Tuning tab */
    val PATHS: List<String> get() = ALL.flatMap { it.paths }

    /** The setting [path] belongs to */
    fun of(path: String): Knob? = ALL.firstOrNull { path in it.paths }

    // ---- Power save ----

    /** PELT's slowest load tracking: a busy task raises the clock about twice as slowly */
    private const val POWER_SAVE_PELT = "1"
    /** schedutil waits this long before climbing to a higher clock */
    private const val POWER_SAVE_UP_RATE_US = "4000"

    /**
     * The scheduler's power save mode, from the files this kernel has: load
     * is tracked slowly, clocks climb late, storage waits get no boost, the
     * app on screen gets no head start, and energy-aware placement is on.
     */
    fun powerSave(t: Tuning): Map<String, String> = buildMap {
        if (t.extra[PELT] != null) put(PELT, POWER_SAVE_PELT)
        if (t.extra[TOP_APP_UCLAMP_MIN] != null) put(TOP_APP_UCLAMP_MIN, "0")
        if (t.extra[TIMER_MIGRATION] != null) put(TIMER_MIGRATION, "1")
        IOWAIT_BOOST.filter { t.extra[it] != null }.forEach { put(it, "0") }
        t.cpus.filter { it.upRateUs != null }.forEach { put(Nodes.upRate(it.policy), POWER_SAVE_UP_RATE_US) }
        put(Nodes.SCHED_ENERGY_AWARE, "1")
    }

    /** Power save is on when every one of its files holds its value */
    fun powerSaveOn(t: Tuning): Boolean {
        val want = powerSave(t)
        val now = t.extra + t.cpus.associate { Nodes.upRate(it.policy) to it.upRateUs?.toString() } +
            (Nodes.SCHED_ENERGY_AWARE to if (t.energyAware) "1" else "0")
        return want.size > 1 && want.all { (p, v) -> same(now[p], v) }
    }
}
