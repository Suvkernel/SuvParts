package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell
import java.util.Locale

/**
 * The full picture behind each Home card: a root script prints one line per
 * value as "section|label|value|format", and [format] turns raw kernel units
 * (µV, µA, m°C, kHz, kB…) into readable ones. One read per refresh, so a
 * detail screen costs a single round trip to the root shell.
 */
object InfoDetail {
    enum class Kind { Kernel, Battery, Processor, Heat, Sleep, Memory }

    data class Row(val label: String, val value: String)
    data class Section(val title: String, val rows: List<Row>)

    /** Kernel values that mean "none" for times (time_to_full while not charging) */
    private const val TIME_NONE = 65535L
    /** Wakeup sources listed on the Sleep screen */
    private const val WAKEUPS_LISTED = 25
    private const val SEC_PER_MIN = 60
    private const val SEC_PER_HOUR = 3600
    private const val SEC_PER_DAY = 86400

    private const val HELPERS =
        // rv SECTION LABEL FILE FORMAT (not r: mksh has an alias by that name): prints the line only when the file has a value
        // $(<file), not read: read takes a byte at a time and /proc/sys files answer only the
        // first read; $(<file) reads whole blocks without forking, then keep the first line
        "rv(){ v=\$(<\"\$3\") 2>/dev/null; v=\${v%%\"\n\"*}; [ -n \"\$v\" ] && echo \"\$1|\$2|\$v|\${4:-raw}\"; }; " +
        "ev(){ [ -n \"\$3\" ] && echo \"\$1|\$2|\$3|\${4:-raw}\"; }; "

    private val scripts = mapOf(
        Kind.Kernel to """
            v=${'$'}(cat /proc/version)
            c=; [ -f /proc/config.gz ] && c=${'$'}(zcat /proc/config.gz)
            cf(){ echo "${'$'}c" | grep -m1 "^CONFIG_${'$'}1=" | cut -d= -f2 | tr -d '"'; }
            ev Overview Release "${'$'}(uname -r)"
            ev Overview Build "${'$'}(echo "${'$'}v" | grep -o '#[0-9]*' | head -1)"
            ev Overview "Built on" "${'$'}(echo "${'$'}v" | grep -oE '[A-Z][a-z]{2} [A-Z][a-z]{2} +[0-9]+ [0-9:]+ [A-Z]+ [0-9]{4}')"
            ev Overview Uptime "${'$'}(cut -d' ' -f1 /proc/uptime)" sec
            ev Overview "Last reboot" "${'$'}(getprop ro.boot.bootreason)"
            ev Overview Slot "${'$'}(getprop ro.boot.slot_suffix | tr -d _)"
            ev Overview "Load (1, 5, 15 min)" "${'$'}(cut -d' ' -f1-3 /proc/loadavg)"
            ev Toolchain Compiler "${'$'}(echo "${'$'}v" | grep -oE 'clang version [0-9.]+|gcc version [0-9.]+' | head -1)"
            ev Toolchain "Compiler build" "${'$'}(echo "${'$'}v" | grep -oE '\+[a-z]+(, \+[a-z]+)*' | head -1 | tr -d +)"
            ev Toolchain Linker "${'$'}(echo "${'$'}v" | grep -oE 'LLD [0-9.]+' | head -1)"
            ev Toolchain "Optimised for" "${'$'}(echo "${'$'}c" | grep -m1 -oE '^CONFIG_CC_OPTIMIZE_FOR_[A-Z]+=y' | sed 's/CONFIG_CC_OPTIMIZE_FOR_//; s/=y//' | tr A-Z a-z)"
            ev Toolchain "Link-time optimisation" "${'$'}(echo "${'$'}c" | grep -m1 -oE '^CONFIG_LTO_CLANG_[A-Z]+=y' | sed 's/CONFIG_LTO_CLANG_//; s/=y//' | tr A-Z a-z)"
            ev Toolchain "Build flags" "${'$'}(uname -v | sed 's/^#[0-9]* //; s/ [A-Z][a-z][a-z] [A-Z][a-z][a-z] .*//')"
            ev Suvkernel "LZ4 library" "${'$'}( [ "${'$'}(cf LZ4_CORE)" = y ] && echo 1.11.1 || echo 1.8.3 )"
            ev Suvkernel "Split speed-up / slow-down wait" "${'$'}( [ -f /sys/devices/system/cpu/cpufreq/policy0/schedutil/up_rate_limit_us ] && echo 1 || echo 0)" bool
            ev Suvkernel "DC dimming" "${'$'}( [ -f ${Nodes.DC_DIMMING} ] && echo 1 || echo 0)" bool
            ev Suvkernel "Charge limit" "${'$'}( [ -f ${Nodes.CHARGE_END} ] && echo 1 || echo 0)" bool
            ev Suvkernel "Real power readings" "${'$'}( [ -f ${Nodes.BATT_POWER} ] && echo 1 || echo 0)" bool
            ev Suvkernel "fq by default" "${'$'}( [ "${'$'}(cf DEFAULT_FQ)" = y ] && echo 1 || echo 0)" bool
            for p in /sys/devices/system/cpu/cpufreq/policy*; do
              g=; read -r g < ${'$'}p/scaling_governor; u=; d=
              read -r u < ${'$'}p/schedutil/up_rate_limit_us 2>/dev/null; read -r d < ${'$'}p/schedutil/down_rate_limit_us 2>/dev/null
              ev Scheduler "Cores ${'$'}(cat ${'$'}p/related_cpus | tr ' ' ,)" "${'$'}g${'$'}{u:+ · up ${'$'}u µs}${'$'}{d:+ · down ${'$'}d µs}"
            done
            ev Scheduler Preemption "${'$'}(echo "${'$'}c" | grep -oE '^CONFIG_PREEMPT(_RT|_VOLUNTARY|_NONE|_LAZY)?=y' | head -1 | cut -d= -f1 | sed 's/CONFIG_//')${'$'}( [ "${'$'}(cf PREEMPT_DYNAMIC)" = y ] && echo ' (dynamic)')"
            ev Scheduler "Timer frequency" "${'$'}(cf HZ)" hz
            rv Scheduler "Energy aware" /proc/sys/kernel/sched_energy_aware bool
            rv Scheduler "BORE" /proc/sys/kernel/sched_bore bool
            rv Scheduler "Idle governor" /sys/devices/system/cpu/cpuidle/current_governor
            rv Scheduler "Top app boost (uclamp min)" /dev/cpuctl/top-app/cpu.uclamp.min pct
            rv Scheduler "Statistics" /proc/sys/kernel/sched_schedstats bool
            ev Memory "Page size" "${'$'}(getconf PAGESIZE)" bytes
            rv Memory "ZRAM compression" /sys/block/zram0/comp_algorithm bracket
            rv Memory "ZRAM backing file" /sys/block/zram0/backing_dev
            rv Memory "Multi-gen LRU" /sys/kernel/mm/lru_gen/enabled
            rv Memory "Huge pages" /sys/kernel/mm/transparent_hugepage/enabled bracket
            rv Memory Swappiness /proc/sys/vm/swappiness
            ev Memory "Address space" "${'$'}(cf ARM64_VA_BITS)" bits
            rv Storage Scheduler /sys/block/sda/queue/scheduler bracket
            rv Storage "Read-ahead" /sys/block/sda/queue/read_ahead_kb kb
            ev Storage "File systems" "${'$'}(grep -v nodev /proc/filesystems | tr -d '\t' | tr '\n' ' ')"
            ev Network "TCP congestion" "${'$'}(cat /proc/sys/net/ipv4/tcp_congestion_control)"
            ev Network "Available" "${'$'}(cat /proc/sys/net/ipv4/tcp_available_congestion_control)"
            ev Network "Default queue" "${'$'}(cat /proc/sys/net/core/default_qdisc)"
            ev Network "Wi-Fi queue" "${'$'}(tc qdisc show dev wlan0 2>/dev/null | grep -m1 -oE 'qdisc fq[_a-z]*|qdisc pfifo[_a-z]*|qdisc cake' | cut -d' ' -f2)"
            ev Security SELinux "${'$'}(getenforce)"
            k=${'$'}( [ -x /data/adb/ksud ] && /data/adb/ksud -V 2>/dev/null )
            ev Security Root "${'$'}{k:-${'$'}(magisk -v 2>/dev/null)}"
            ev Security "Verified boot" "${'$'}(getprop ro.boot.verifiedbootstate)"
            rv Security "Kernel address hiding" /proc/sys/kernel/kptr_restrict
            ev Security "Address randomisation" "${'$'}( [ "${'$'}(cf RANDOMIZE_BASE)" = y ] && echo 1 || echo 0)" bool
            ev Security "Shadow call stack" "${'$'}( [ "${'$'}(cf SHADOW_CALL_STACK)" = y ] && echo 1 || echo 0)" bool
            ev Security "Memory error sampling (KFENCE)" "${'$'}( [ "${'$'}(cf KFENCE)" = y ] && echo 1 || echo 0)" bool
            ev Modules Loaded "${'$'}(wc -l < /proc/modules)"
            ev Modules "From outside the kernel tree" "${'$'}(grep -c '(O' /proc/modules)"
            ev Modules "Signed modules" "${'$'}( [ "${'$'}(cf MODULE_SIG)" = y ] && echo 1 || echo 0)" bool
            rv Modules "Taint" /proc/sys/kernel/tainted taint
            if [ -n "${'$'}c" ]; then
              ev Config "Built in" "${'$'}(echo "${'$'}c" | grep -c '=y${'$'}')"
              ev Config "Built as modules" "${'$'}(echo "${'$'}c" | grep -c '=m${'$'}')"
              ev Config "Local version" "${'$'}(cf LOCALVERSION)"
              ev Config "Most cores" "${'$'}(cf NR_CPUS)"
            fi
            ev Android Version "${'$'}(getprop ro.build.version.release)"
            ev Android "Security patch" "${'$'}(getprop ro.build.version.security_patch)"
            ev Android ROM "${'$'}(getprop ro.custom.version)"
            ev Android Build "${'$'}(getprop ro.build.id)"
            ev Android Device "${'$'}(getprop ro.product.model)"
            ev Android Chip "${'$'}(getprop ro.soc.model)"
            ev Android Baseband "${'$'}(getprop gsm.version.baseband | cut -d, -f1)"
        """,
        Kind.Battery to """
            B=/sys/class/power_supply/battery; U=/sys/class/power_supply/usb; Q=/sys/class/qcom-battery
            rv Now Level ${'$'}B/capacity pct
            rv Now Status ${'$'}B/status
            rv Now Current ${'$'}B/current_now ua
            rv Now Power ${'$'}B/power_now uw
            rv Now "Average power" ${'$'}B/power_avg uw
            rv Now Voltage ${'$'}B/voltage_now uv
            rv Now "Resting voltage" ${'$'}B/voltage_ocv uv
            rv Now Temperature ${'$'}B/temp decic
            rv Now "Room (gauge)" ${'$'}Q/fg1_tambient centic
            rv Now "Time to full" ${'$'}B/time_to_full_now sec
            rv Now "Time to empty" ${'$'}B/time_to_empty_avg sec
            rv Capacity "Charge now" ${'$'}B/charge_counter uah
            rv Capacity "Full charge" ${'$'}B/charge_full uah
            rv Capacity Design ${'$'}B/charge_full_design uah
            rv Capacity "Health (gauge)" ${'$'}Q/fg1_soh pct
            rv Capacity Cycles ${'$'}B/cycle_count
            rv Capacity State ${'$'}B/health
            rv Capacity "Top voltage" ${'$'}B/voltage_max uv
            rv Capacity Chemistry ${'$'}B/technology
            rv Capacity Pack ${'$'}B/model_name
            rv Charger Plugged ${'$'}U/online bool
            rv Charger Type ${'$'}Q/real_type
            rv Charger "USB-C" ${'$'}Q/typec_mode
            rv Charger "USB voltage" ${'$'}U/voltage_now uv
            rv Charger "USB current" ${'$'}U/current_now ua
            rv Charger "USB power" ${'$'}U/power_now uw
            rv Charger "Power delivery checked" ${'$'}Q/pd_verifed bool
            rv Charger "Fast charging" ${'$'}Q/fastchg_mode bool
            rv Charger "Connector" ${'$'}Q/connector_temp decic
            rv Charger "Stops at" ${'$'}B/charge_control_end_threshold pct
            rv Charger "Charger ignored" ${'$'}Q/input_suspend bool
            rv Charger "Smart battery" ${'$'}Q/smart_batt bool
        """,
        Kind.Processor to """
            for p in /sys/devices/system/cpu/cpufreq/policy*; do
              s="Cores ${'$'}(<${'$'}p/related_cpus)"
              rv "${'$'}s" Governor ${'$'}p/scaling_governor
              rv "${'$'}s" Now ${'$'}p/scaling_cur_freq khz
              rv "${'$'}s" "Allowed min" ${'$'}p/scaling_min_freq khz
              rv "${'$'}s" "Allowed max" ${'$'}p/scaling_max_freq khz
              rv "${'$'}s" "Chip min" ${'$'}p/cpuinfo_min_freq khz
              rv "${'$'}s" "Chip max" ${'$'}p/cpuinfo_max_freq khz
              b=; bt=0; while read -r f t; do [ "${'$'}t" -gt "${'$'}bt" ] && { b=${'$'}f; bt=${'$'}t; }; done < ${'$'}p/stats/time_in_state 2>/dev/null
              ev "${'$'}s" "Most used speed" "${'$'}b" khz
              set -- ${'$'}(<${'$'}p/scaling_available_frequencies) 2>/dev/null; ev "${'$'}s" Steps "${'$'}#"
            done
            for c in /sys/devices/system/cpu/cpu[0-9]*; do
              n=${'$'}{c##*cpu}; o=1; read -r o < ${'$'}c/online 2>/dev/null
              if [ "${'$'}o" = 1 ]; then rv "Each core" "CPU ${'$'}n" ${'$'}c/cpufreq/scaling_cur_freq khz
              else ev "Each core" "CPU ${'$'}n" off; fi
            done
            G=/sys/class/kgsl/kgsl-3d0
            rv Graphics Model ${'$'}G/gpu_model
            rv Graphics Now ${'$'}G/gpuclk hz
            rv Graphics Busy ${'$'}G/gpu_busy_percentage
            rv Graphics "Allowed min" ${'$'}G/min_clock_mhz mhz
            rv Graphics "Allowed max" ${'$'}G/max_clock_mhz mhz
            rv Graphics Governor ${'$'}G/devfreq/governor
            rv Graphics Temperature ${'$'}G/temp millic
            rv Graphics "Heat limited" ${'$'}G/throttling bool
            set -- ${'$'}(</proc/loadavg)
            ev Load "Last 1, 5, 15 min" "${'$'}1 ${'$'}2 ${'$'}3"
            ev Load "Running / all tasks" "${'$'}4"
            rv Load "Processor pressure" /proc/pressure/cpu psi
        """,
        Kind.Heat to """
            for z in /sys/class/thermal/thermal_zone*; do
              t=; n=; read -r n < ${'$'}z/type 2>/dev/null; read -r t < ${'$'}z/temp 2>/dev/null
              [ -n "${'$'}t" ] && [ "${'$'}t" -gt 0 ] 2>/dev/null && echo "Sensors|${'$'}n|${'$'}t|millic"
            done
            for d in /sys/class/thermal/cooling_device*; do
              n=; c=0; m=0; read -r n < ${'$'}d/type; read -r c < ${'$'}d/cur_state; read -r m < ${'$'}d/max_state
              [ "${'$'}c" -gt 0 ] 2>/dev/null && echo "Holding back now|${'$'}n|${'$'}c / ${'$'}m|raw"
            done 2>/dev/null
        """,
        Kind.Sleep to """
            S=/sys/power/suspend_stats
            rv Sleep "Times asleep" ${'$'}S/success
            rv Sleep "Failed tries" ${'$'}S/fail
            rv Sleep "Last failure" ${'$'}S/last_failed_dev
            rv Sleep "Last failed step" ${'$'}S/last_failed_step
            rv Sleep "Sleep kind" /sys/power/mem_sleep bracket
            for w in ${Nodes.WAKEUP_CLASS}/*; do
              t=0; c=0; n=; read t < ${'$'}w/total_time_ms; read c < ${'$'}w/active_count; read n < ${'$'}w/name
              [ "${'$'}t" -gt 0 ] && echo "${'$'}t ${'$'}c ${'$'}n"
            done 2>/dev/null | sort -rn | head -n $WAKEUPS_LISTED | while read t c n; do
              echo "Kept awake by|${'$'}n|${'$'}t ${'$'}c|wake"
            done
        """,
        Kind.Memory to """
            while read -r k v u; do echo "Memory|${'$'}{k%:}|${'$'}v|kb"; done < /proc/meminfo
            Z=/sys/block/zram0
            rv Zram Size ${'$'}Z/disksize bytes
            rv Zram Compression ${'$'}Z/comp_algorithm bracket
            set -- ${'$'}(<${'$'}Z/mm_stat) 2>/dev/null
            ev Zram "Stored" "${'$'}1" bytes
            ev Zram "Takes up" "${'$'}2" bytes
            ev Zram "Memory used" "${'$'}3" bytes
            ev Zram "Same-page pages" "${'$'}6"
            rv Settings Swappiness /proc/sys/vm/swappiness
            rv Settings "Cache pressure" /proc/sys/vm/vfs_cache_pressure
            rv Settings "Dirty ratio" /proc/sys/vm/dirty_ratio pct
            rv Settings "Background dirty ratio" /proc/sys/vm/dirty_background_ratio pct
            rv Settings "Kept free" /proc/sys/vm/min_free_kbytes kb
            rv Settings "Watermark scale" /proc/sys/vm/watermark_scale_factor
            rv Settings "Multi-gen LRU" /sys/kernel/mm/lru_gen/enabled
            rv Pressure Memory /proc/pressure/memory psi
            rv Pressure Storage /proc/pressure/io psi
            rv Pressure Processor /proc/pressure/cpu psi
        """,
    )

    /** Friendlier names for the /proc/meminfo lines people look at most */
    private val MEMINFO = mapOf(
        "MemTotal" to "Total", "MemFree" to "Free", "MemAvailable" to "Available", "Buffers" to "Buffers",
        "Cached" to "File cache", "SwapTotal" to "Swap total", "SwapFree" to "Swap free",
        "Active" to "Recently used", "Inactive" to "Not recently used", "Shmem" to "Shared",
        "Slab" to "Kernel objects", "KernelStack" to "Kernel stacks", "PageTables" to "Page tables",
        "AnonPages" to "App memory", "Mapped" to "Mapped files", "Dirty" to "Waiting to be written",
        "VmallocUsed" to "Kernel virtual", "CmaTotal" to "Reserved (CMA)", "CmaFree" to "Reserved free",
    )

    suspend fun read(kind: Kind): List<Section> {
        val out = RootShell.run("( $HELPERS ${scripts.getValue(kind).trimIndent()} ) 2>/dev/null").out
        val rows = out.mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 4) return@mapNotNull null
            p[0] to Row(label(kind, p[1]), format(p[2].trim(), p[3].trim()) ?: return@mapNotNull null)
        }
        var sections = rows.groupBy({ it.first }, { it.second }).map { (t, r) -> Section(t, r) }
        if (kind == Kind.Memory) {
            // The well-known lines first, the rest after
            sections = sections.map { s ->
                if (s.title != "Memory") s else s.copy(rows = s.rows.sortedBy { r ->
                    MEMINFO.values.indexOf(r.label).let { if (it < 0) Int.MAX_VALUE else it }
                })
            }
        }
        if (kind == Kind.Heat) {
            sections = sections.map { s ->
                if (s.title != "Sensors") s
                else s.copy(rows = s.rows.sortedByDescending { it.value.substringBefore(' ').toFloatOrNull() ?: 0f })
            }
        }
        return sections
    }

    private fun label(kind: Kind, raw: String) =
        if (kind == Kind.Memory) MEMINFO[raw] ?: raw else raw

    private fun f(pattern: String, vararg a: Any) = String.format(Locale.US, pattern, *a)

    /** Raw kernel value to readable text; null drops the row */
    private fun format(v: String, how: String): String? {
        val n = v.toLongOrNull()
        return when (how) {
            "pct" -> "$v%"
            "ua" -> n?.let { f("%d mA", it / 1000) }
            "uv" -> n?.let { f("%.3f V", it / 1e6) }
            "uw" -> n?.let { f("%.2f W", it / 1e6) }
            "uah" -> n?.let { f("%d mAh", it / 1000) }
            "decic" -> n?.let { f("%.1f °C", it / 10.0) }
            "centic" -> n?.let { f("%.1f °C", it / 100.0) }
            "millic" -> n?.let { f("%.1f °C", it / 1000.0) }
            "khz" -> n?.let { if (it >= 1_000_000) f("%.2f GHz", it / 1e6) else f("%d MHz", it / 1000) }
            "hz" -> n?.let { if (it >= 1_000_000) f("%d MHz", it / 1_000_000) else f("%d Hz", it) }
            "mhz" -> "$v MHz"
            "kb" -> n?.let { bytes(it * 1024) }
            "bytes" -> n?.let { bytes(it) }
            "bool" -> when (v) { "1", "Y", "y" -> "Yes"; "0", "N", "n" -> "No"; else -> v }
            "bracket" -> Regex("\\[([^]]+)]").find(v)?.groupValues?.get(1) ?: v
            "sec" -> (v.substringBefore('.').toLongOrNull())?.let { if (it <= 0 || it >= TIME_NONE) "-" else time(it) }
            "psi" -> Regex("avg10=([0-9.]+) avg60=([0-9.]+) avg300=([0-9.]+)").find(v)?.groupValues
                ?.let { "${it[1]}% · ${it[2]}% · ${it[3]}%" } ?: v
            "taint" -> n?.let(::taint)
            "bits" -> "$v-bit"
            "wake" -> v.split(' ').let { p ->
                val ms = p.getOrNull(0)?.toLongOrNull() ?: 0
                f("%s · %s×", time(ms / 1000), p.getOrNull(1) ?: "?")
            }
            else -> v
        }
    }

    /** Kernel taint letters, bit by bit (Documentation/admin-guide/tainted-kernels.rst) */
    private const val TAINT_LETTERS = "PFSRMBUDAWCIOELKXTN"
    private val TAINT_MEANING = mapOf(
        'O' to "out-of-tree module", 'E' to "unsigned module", 'W' to "warning seen",
        'P' to "proprietary module", 'C' to "staging driver", 'D' to "oops seen", 'L' to "soft lockup seen",
    )

    private fun taint(mask: Long): String {
        if (mask == 0L) return "None"
        val letters = TAINT_LETTERS.filterIndexed { i, _ -> mask and (1L shl i) != 0L }
        val why = letters.mapNotNull { TAINT_MEANING[it] }.joinToString(", ")
        return if (why.isEmpty()) "$letters ($mask)" else "$letters · $why"
    }

    private fun bytes(b: Long): String = when {
        b >= 1L shl 30 -> f("%.2f GB", b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> f("%.1f MB", b / (1L shl 20).toDouble())
        b >= 1L shl 10 -> f("%.0f kB", b / 1024.0)
        else -> "$b B"
    }

    private fun time(sec: Long): String = when {
        sec >= SEC_PER_DAY -> f("%dd %dh", sec / SEC_PER_DAY, sec % SEC_PER_DAY / SEC_PER_HOUR)
        sec >= SEC_PER_HOUR -> f("%dh %dm", sec / SEC_PER_HOUR, sec % SEC_PER_HOUR / SEC_PER_MIN)
        sec >= SEC_PER_MIN -> f("%dm %ds", sec / SEC_PER_MIN, sec % SEC_PER_MIN)
        else -> f("%ds", sec)
    }
}
