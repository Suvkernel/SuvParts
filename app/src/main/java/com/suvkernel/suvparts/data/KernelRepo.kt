package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/** Suvkernel's controls: what to read, and how to change each one */
object KernelRepo {
    const val CHARGE_LIMIT_MIN = 55
    const val CHARGE_LIMIT_OFF = 100
    const val DC_THRESHOLD_MIN = 200
    const val DC_THRESHOLD_MAX = 800

    private val cpuLiveFiles = Nodes.CPU_POLICIES.flatMap { (p, _) ->
        listOf(Nodes.cpu(p, "scaling_cur_freq"), Nodes.cpu(p, "scaling_max_freq"), Nodes.cpu(p, "cpuinfo_max_freq"))
    }

    private val liveFiles = listOf(
        Nodes.OSRELEASE, Nodes.VERSION, Nodes.UPTIME, Nodes.MEMINFO,
        Nodes.DC_DIMMING, Nodes.DC_THRESHOLD, Nodes.CHARGE_END, Nodes.CHARGE_START,
        Nodes.CAPACITY, Nodes.STATUS, Nodes.BATT_CURRENT, Nodes.BATT_VOLTAGE, Nodes.BATT_POWER,
        Nodes.BATT_TEMP, Nodes.BOARD_TEMP, Nodes.CYCLES, Nodes.CHARGE_FULL, Nodes.CHARGE_FULL_DESIGN,
        Nodes.HEALTH, Nodes.CHARGE_TYPE, Nodes.USB_ONLINE, Nodes.USB_VOLTAGE, Nodes.USB_CURRENT, Nodes.USB_POWER,
        Nodes.USB_TYPE, Nodes.USB_INPUT_LIMIT, Nodes.INPUT_SUSPEND, Nodes.GPU_MODEL, Nodes.GPU_CLOCK, Nodes.GPU_BUSY,
        Nodes.ZRAM_ALGO, Nodes.ZRAM_RECOMP, Nodes.ZRAM_MM_STAT,
    ) + cpuLiveFiles

    suspend fun snapshot(): Snapshot? {
        val v = SysFs.readMany(liveFiles)
        if (v.isEmpty()) return null
        fun s(p: String) = v[p].orEmpty().lineSequence().firstOrNull().orEmpty().trim()
        fun l(p: String) = s(p).toLongOrNull() ?: 0
        fun i(p: String) = s(p).toIntOrNull() ?: 0
        val mem = v[Nodes.MEMINFO].orEmpty()
        fun memKb(key: String) =
            Regex("^$key:\\s+(\\d+)", RegexOption.MULTILINE).find(mem)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        val zram = s(Nodes.ZRAM_MM_STAT).split(Regex("\\s+"))
        return Snapshot(
            kernelRelease = s(Nodes.OSRELEASE),
            kernelVersion = s(Nodes.VERSION),
            uptimeSec = s(Nodes.UPTIME).substringBefore('.').toLongOrNull() ?: 0,
            dcSupported = v[Nodes.DC_DIMMING] != null,
            dcEnabled = s(Nodes.DC_DIMMING) == "Y" || s(Nodes.DC_DIMMING) == "1",
            dcThreshold = i(Nodes.DC_THRESHOLD),
            chargeLimitSupported = s(Nodes.CHARGE_END).toIntOrNull() != null,
            chargeEnd = s(Nodes.CHARGE_END).toIntOrNull() ?: CHARGE_LIMIT_OFF,
            chargeStart = i(Nodes.CHARGE_START),
            capacity = i(Nodes.CAPACITY),
            status = s(Nodes.STATUS),
            battCurrentUa = l(Nodes.BATT_CURRENT),
            battVoltageUv = l(Nodes.BATT_VOLTAGE),
            battPowerUw = l(Nodes.BATT_POWER),
            battTempDeciC = i(Nodes.BATT_TEMP),
            boardTempMilliC = i(Nodes.BOARD_TEMP),
            cycles = i(Nodes.CYCLES),
            chargeFullUah = l(Nodes.CHARGE_FULL),
            chargeFullDesignUah = l(Nodes.CHARGE_FULL_DESIGN),
            health = s(Nodes.HEALTH),
            chargeType = s(Nodes.CHARGE_TYPE),
            usbOnline = s(Nodes.USB_ONLINE) == "1",
            usbVoltageUv = l(Nodes.USB_VOLTAGE),
            usbCurrentUa = l(Nodes.USB_CURRENT),
            usbPowerUw = l(Nodes.USB_POWER),
            usbType = SysFs.selected(v[Nodes.USB_TYPE]),
            usbInputLimitUa = l(Nodes.USB_INPUT_LIMIT),
            inputSuspended = s(Nodes.INPUT_SUSPEND) == "1",
            powerSupported = v[Nodes.USB_POWER] != null && v[Nodes.BATT_POWER] != null,
            inputSuspendSupported = v[Nodes.INPUT_SUSPEND] != null,
            cpus = Nodes.CPU_POLICIES.map { (p, name) ->
                CpuCluster(
                    p, name, curKhz = l(Nodes.cpu(p, "scaling_cur_freq")),
                    maxKhz = l(Nodes.cpu(p, "scaling_max_freq")),
                    topKhz = l(Nodes.cpu(p, "cpuinfo_max_freq")),
                )
            },
            gpuModel = s(Nodes.GPU_MODEL),
            gpuClockHz = l(Nodes.GPU_CLOCK),
            gpuBusyPercent = s(Nodes.GPU_BUSY).filter { it.isDigit() }.toIntOrNull() ?: 0,
            zramAlgo = SysFs.selected(v[Nodes.ZRAM_ALGO]),
            zramRecompAlgo = SysFs.selected(v[Nodes.ZRAM_RECOMP]),
            zramOrigBytes = zram.getOrNull(0)?.toLongOrNull() ?: 0,
            zramComprBytes = zram.getOrNull(1)?.toLongOrNull() ?: 0,
            memTotalKb = memKb("MemTotal"),
            memAvailableKb = memKb("MemAvailable"),
        )
    }

    private val tuningFiles = Nodes.CPU_POLICIES.flatMap { (p, _) ->
        listOf("scaling_governor", "scaling_available_governors", "scaling_min_freq",
            "scaling_max_freq", "scaling_available_frequencies").map { Nodes.cpu(p, it) } +
            listOf(Nodes.upRate(p), Nodes.downRate(p))
    } + listOf(
        Nodes.GPU_GOVERNOR, Nodes.GPU_FREQS, Nodes.GPU_MAX_PWRLEVEL, Nodes.GPU_MIN_PWRLEVEL,
        Nodes.SWAPPINESS, Nodes.VFS_CACHE_PRESSURE, Nodes.DIRTY_RATIO, Nodes.MGLRU,
        Nodes.ioScheduler(Nodes.BLOCK_DEVICES.first()), Nodes.readAhead(Nodes.BLOCK_DEVICES.first()),
        Nodes.TCP_CONGESTION, Nodes.TCP_AVAILABLE, Nodes.SCHED_ENERGY_AWARE,
        Nodes.DEFAULT_QDISC, Nodes.SCHEDSTATS, Nodes.SCHED_BORE,
        Nodes.TEO_SCREEN_OFF_TICK,
        Nodes.ZRAM_ALGO, Nodes.ZRAM_SIZE, Nodes.PAGE_CLUSTER, Nodes.THP,
    ) + Knobs.PATHS

    suspend fun tuning(): Tuning? {
        val v = SysFs.readMany(tuningFiles)
        if (v.isEmpty()) return null
        fun s(p: String) = v[p].orEmpty().trim()
        fun i(p: String) = s(p).toIntOrNull() ?: 0
        val dev = Nodes.BLOCK_DEVICES.first()
        val mglru = s(Nodes.MGLRU)
        return Tuning(
            cpus = Nodes.CPU_POLICIES.map { (p, name) ->
                CpuCluster(
                    policy = p, name = name,
                    governor = s(Nodes.cpu(p, "scaling_governor")),
                    governors = SysFs.choices(v[Nodes.cpu(p, "scaling_available_governors")]),
                    minKhz = s(Nodes.cpu(p, "scaling_min_freq")).toLongOrNull() ?: 0,
                    maxKhz = s(Nodes.cpu(p, "scaling_max_freq")).toLongOrNull() ?: 0,
                    freqsKhz = SysFs.choices(v[Nodes.cpu(p, "scaling_available_frequencies")])
                        .mapNotNull { it.toLongOrNull() }.sorted(),
                    upRateUs = v[Nodes.upRate(p)]?.trim()?.toIntOrNull(),
                    downRateUs = v[Nodes.downRate(p)]?.trim()?.toIntOrNull(),
                )
            },
            gpuGovernor = s(Nodes.GPU_GOVERNOR),
            gpuFreqsHz = SysFs.choices(v[Nodes.GPU_FREQS]).mapNotNull { it.toLongOrNull() }.sortedDescending(),
            gpuMaxLevel = i(Nodes.GPU_MAX_PWRLEVEL),
            gpuMinLevel = i(Nodes.GPU_MIN_PWRLEVEL),
            swappiness = i(Nodes.SWAPPINESS),
            vfsCachePressure = i(Nodes.VFS_CACHE_PRESSURE),
            dirtyRatio = i(Nodes.DIRTY_RATIO),
            mglruSupported = v[Nodes.MGLRU] != null,
            mglruOn = mglru.isNotEmpty() && mglru != "0x0000" && mglru != "0",
            ioScheduler = SysFs.selected(v[Nodes.ioScheduler(dev)]),
            ioSchedulers = SysFs.choices(v[Nodes.ioScheduler(dev)]),
            readAheadKb = i(Nodes.readAhead(dev)),
            tcp = s(Nodes.TCP_CONGESTION),
            tcpChoices = SysFs.choices(v[Nodes.TCP_AVAILABLE]),
            energyAware = s(Nodes.SCHED_ENERGY_AWARE) == "1",
            qdisc = s(Nodes.DEFAULT_QDISC),
            schedstats = v[Nodes.SCHEDSTATS]?.let { it.trim() == "1" },
            bore = v[Nodes.SCHED_BORE]?.let { it.trim() == "1" },
            extra = Knobs.PATHS.mapNotNull { p -> v[p]?.trim()?.takeIf { it.isNotEmpty() }?.let { p to it } }.toMap(),
            teoScreenOffTick = v[Nodes.TEO_SCREEN_OFF_TICK]?.let { it.trim() == "Y" },
            pageCluster = i(Nodes.PAGE_CLUSTER),
            thp = SysFs.selected(v[Nodes.THP]),
            thpChoices = SysFs.choices(v[Nodes.THP]),
            zramAlgo = SysFs.selected(v[Nodes.ZRAM_ALGO]),
            zramSizeBytes = s(Nodes.ZRAM_SIZE).toLongOrNull() ?: 0,
        )
    }

    /** The kernel applies DC dimming on the next backlight write; repeat the current one */
    private const val NUDGE_BACKLIGHT =
        "b=${Nodes.BACKLIGHT}; c=\$(cat \$b); [ \"\$c\" -gt 0 ] && echo \$c > \$b"

    suspend fun setDcDimming(on: Boolean): Boolean {
        val ok = SysFs.write(Nodes.DC_DIMMING, if (on) "1" else "0")
        if (ok) RootShell.run(NUDGE_BACKLIGHT)
        return ok
    }

    suspend fun setDcThreshold(level: Int): Boolean {
        val ok = SysFs.write(Nodes.DC_THRESHOLD, level.coerceIn(DC_THRESHOLD_MIN, DC_THRESHOLD_MAX).toString())
        if (ok) RootShell.run(NUDGE_BACKLIGHT)
        return ok
    }

    /** [percent] of 100 turns the limit off */
    suspend fun setChargeLimit(percent: Int): Boolean =
        SysFs.write(Nodes.CHARGE_END, percent.coerceIn(CHARGE_LIMIT_MIN, CHARGE_LIMIT_OFF).toString())

    /** Files a tuning change writes, with their values; saved so boot can repeat them */
    fun cpuGovernor(policy: Int, gov: String) = mapOf(Nodes.cpu(policy, "scaling_governor") to gov)
    fun cpuMax(policy: Int, khz: Long) = mapOf(Nodes.cpu(policy, "scaling_max_freq") to khz.toString())
    fun upRate(policy: Int, us: Int) = mapOf(Nodes.upRate(policy) to us.toString())
    fun downRate(policy: Int, us: Int) = mapOf(Nodes.downRate(policy) to us.toString())
    fun cpuMin(policy: Int, khz: Long) = mapOf(Nodes.cpu(policy, "scaling_min_freq") to khz.toString())
    fun gpuMaxLevel(level: Int) = mapOf(Nodes.GPU_MAX_PWRLEVEL to level.toString())
    fun gpuMinLevel(level: Int) = mapOf(Nodes.GPU_MIN_PWRLEVEL to level.toString())
    fun swappiness(v: Int) = mapOf(Nodes.SWAPPINESS to v.toString())
    fun vfsCachePressure(v: Int) = mapOf(Nodes.VFS_CACHE_PRESSURE to v.toString())
    fun dirtyRatio(v: Int) = mapOf(Nodes.DIRTY_RATIO to v.toString())
    fun mglru(on: Boolean) = mapOf(Nodes.MGLRU to if (on) "y" else "n")
    fun ioScheduler(s: String) = Nodes.BLOCK_DEVICES.associate { Nodes.ioScheduler(it) to s }
    fun readAhead(kb: Int) = Nodes.BLOCK_DEVICES.associate { Nodes.readAhead(it) to kb.toString() }
    fun tcp(algo: String) = mapOf(Nodes.TCP_CONGESTION to algo)
    fun qdisc(q: String) = mapOf(Nodes.DEFAULT_QDISC to q)
    fun schedstats(on: Boolean) = mapOf(Nodes.SCHEDSTATS to if (on) "1" else "0")
    fun bore(on: Boolean) = mapOf(Nodes.SCHED_BORE to if (on) "1" else "0")
    /** Flashlight current in mA, or null on a kernel without the setting */
    suspend fun flashlightMa(): Int? = SysFs.readMany(listOf(Nodes.FLASHLIGHT_MA))[Nodes.FLASHLIGHT_MA]
        ?.trim()?.toIntOrNull()

    fun flashlight(ma: Int) = mapOf(Nodes.FLASHLIGHT_MA to ma.toString())

    fun teoScreenOffTick(on: Boolean) = mapOf(Nodes.TEO_SCREEN_OFF_TICK to if (on) "Y" else "N")
    fun energyAware(on: Boolean) = mapOf(Nodes.SCHED_ENERGY_AWARE to if (on) "1" else "0")
    fun pageCluster(v: Int) = mapOf(Nodes.PAGE_CLUSTER to v.toString())
    fun thp(mode: String) = mapOf(Nodes.THP to mode)

    /** Not kept for boot: a phone that boots and won't charge would look broken */
    suspend fun setInputSuspend(on: Boolean) = SysFs.write(Nodes.INPUT_SUSPEND, if (on) "1" else "0")

    enum class Profile { Default, Battery, Balanced, Gaming }

    /**
     * The processor and graphics values the kernel booted with, read at boot
     * before SuvParts writes anything; the Kernel default profile puts them back.
     */
    suspend fun readBootDefaults(): Map<String, String> {
        val files = "scaling_governor scaling_max_freq scaling_min_freq"
        val script = "for p in ${Nodes.CPUFREQ}/policy*; do for f in $files; do " +
            "v=; read -r v < \$p/\$f && echo \"\$p/\$f=\$v\"; done; done; " +
            "for f in ${Nodes.GPU_MAX_PWRLEVEL} ${Nodes.GPU_MIN_PWRLEVEL}; do v=; read -r v < \$f && echo \"\$f=\$v\"; done"
        return RootShell.run(script).out.mapNotNull { l ->
            l.split('=', limit = 2).takeIf { it.size == 2 && it[1].isNotBlank() }?.let { it[0] to it[1].trim() }
        }.toMap()
    }

    /** Share of the top frequency each profile allows, per cluster type */
    private const val BATTERY_LITTLE_CAP = 0.85
    private const val BATTERY_BIG_CAP = 0.70
    private const val GAMING_LITTLE_FLOOR = 0.55
    private const val GAMING_BIG_FLOOR = 0.45

    /**
     * Files and values for a profile, worked out from the frequencies this
     * phone really has. Balanced is the kernel's own full range.
     */
    fun profile(p: Profile, t: Tuning, bootDefaults: Map<String, String> = emptyMap()): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        // Until a boot has recorded them, the kernel default is the full range, like Balanced
        val defaults = p == Profile.Default && bootDefaults.isNotEmpty()
        t.cpus.forEach { c ->
            val f = c.freqsKhz
            if (f.isEmpty()) return@forEach
            val top = f.last()
            val little = c.policy == 0
            fun atMost(share: Double) = f.lastOrNull { it <= top * share } ?: f.first()
            fun atLeast(share: Double) = f.firstOrNull { it >= top * share } ?: f.last()
            val (min, max) = when (p) {
                Profile.Battery -> f.first() to atMost(if (little) BATTERY_LITTLE_CAP else BATTERY_BIG_CAP)
                Profile.Default, Profile.Balanced -> f.first() to top
                Profile.Gaming -> atLeast(if (little) GAMING_LITTLE_FLOOR else GAMING_BIG_FLOOR) to top
            }
            val gov = Nodes.cpu(c.policy, "scaling_governor")
            val maxF = Nodes.cpu(c.policy, "scaling_max_freq")
            val minF = Nodes.cpu(c.policy, "scaling_min_freq")
            if (defaults) {
                bootDefaults[gov]?.let { out[gov] = it }
                out[maxF] = bootDefaults[maxF] ?: top.toString()
                out[minF] = bootDefaults[minF] ?: f.first().toString()
                return@forEach
            }
            if ("schedutil" in c.governors) out[gov] = "schedutil"
            // Max first so a raised min never sits above the old max
            out[maxF] = max.toString()
            out[minF] = min.toString()
        }
        val levels = t.gpuFreqsHz.size
        if (levels > 0) {
            val slowest = levels - 1
            val (gMax, gMin) = when (p) {
                Profile.Battery -> minOf(1, slowest) to slowest
                Profile.Default, Profile.Balanced -> 0 to slowest
                Profile.Gaming -> 0 to minOf(1, slowest)
            }.let { (mx, mn) ->
                if (!defaults) mx to mn
                else (bootDefaults[Nodes.GPU_MAX_PWRLEVEL]?.toIntOrNull() ?: mx) to
                    (bootDefaults[Nodes.GPU_MIN_PWRLEVEL]?.toIntOrNull() ?: mn)
            }
            out[Nodes.GPU_MAX_PWRLEVEL] = gMax.toString()
            out[Nodes.GPU_MIN_PWRLEVEL] = gMin.toString()
        }
        return out
    }

    /**
     * Profiles whose values are the ones SuvParts sets at boot, in menu order.
     * Compared with what was saved, not with the live files: the ROM's heat
     * limits move the live max frequency all the time. Nothing saved for these
     * files means the kernel keeps its own values, which is Kernel default.
     */
    fun matchingProfiles(t: Tuning, saved: Map<String, String>, bootDefaults: Map<String, String>): List<Profile> {
        val paths = profile(Profile.Balanced, t).keys
        if (paths.none { it in saved }) return listOf(Profile.Default)
        return Profile.entries.filter { p ->
            p != Profile.Default && profile(p, t, bootDefaults).all { (path, v) -> saved[path] == v }
        }
    }

    /**
     * Writes each file; a LUN that does not exist is skipped. Returns the files
     * that took the value.
     */
    suspend fun writeAll(values: Map<String, String>): Map<String, String> {
        val ok = LinkedHashMap<String, String>()
        for ((path, value) in values) if (SysFs.write(path, value)) ok[path] = value
        return ok
    }
}
