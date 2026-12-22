package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.R

/**
 * A few extra kernel settings, under Tuning → Extras, in plain words, and
 * the files power save uses. A value that costs battery carries the warning
 * shown before it is written. A setting is shown only when its file exists,
 * so one list serves the 6.18 and 7.3 kernels.
 */
object Knobs {
    enum class Group(val title: Int) {
        Speed(R.string.adv_perf),
        Network(R.string.adv_net),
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

    const val PELT = "/proc/sys/kernel/sched_pelt_multiplier"
    const val TOP_APP_UCLAMP_MIN = "/dev/cpuctl/top-app/cpu.uclamp.min"
    const val TIMER_MIGRATION = "/proc/sys/kernel/timer_migration"
    fun iowaitBoost(policy: Int) = Nodes.cpu(policy, "schedutil/iowait_boost")
    val IOWAIT_BOOST = Nodes.CPU_POLICIES.map { iowaitBoost(it.first) }

    private const val TCP = "/proc/sys/net/ipv4"
    /** The kernel's "no limit" for the send queue */
    private const val NO_LIMIT = "4294967295"
    /** A small send queue: data goes out in small steps, so replies come back sooner */
    private const val LOW_LAG_QUEUE = "16384"

    /** Extra speed at or above this share keeps the cores at high clocks */
    private const val UCLAMP_HIGH_PERCENT = 30.0

    /**
     * Only settings a user can judge without knowing the kernel: what each
     * does is said in everyday words, and the cost, if any, is battery.
     */
    val ALL: List<Knob> = listOf(
        Knob(Group.Speed, R.string.adv_uclamp, R.string.adv_uclamp_hint, listOf(TOP_APP_UCLAMP_MIN),
            listOf(Option("0", res = R.string.adv_off)) + listOf("10", "20", "30", "50").map { Option(it, "$it%") }) {
            if ((it.toDoubleOrNull() ?: 0.0) >= UCLAMP_HIGH_PERCENT) R.string.risk_uclamp else null
        },
        // The file says whether a connection slows down after a pause: 0 keeps the speed
        Knob(Group.Network, R.string.adv_slow_start, R.string.adv_slow_start_hint, listOf("$TCP/tcp_slow_start_after_idle"),
            listOf(Option("1", res = R.string.adv_off), Option("0", res = R.string.adv_on))),
        Knob(Group.Network, R.string.adv_notsent, R.string.adv_notsent_hint, listOf("$TCP/tcp_notsent_lowat"),
            listOf(Option(NO_LIMIT, res = R.string.adv_off), Option(LOW_LAG_QUEUE, res = R.string.adv_on))),
    )

    /** Files power save reads, beyond those of the settings above */
    private val POWER_SAVE_FILES = listOf(PELT, TIMER_MIGRATION) + IOWAIT_BOOST

    /** Every file the list reads, for the Tuning tab */
    val PATHS: List<String> get() = (ALL.flatMap { it.paths } + POWER_SAVE_FILES).distinct()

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
