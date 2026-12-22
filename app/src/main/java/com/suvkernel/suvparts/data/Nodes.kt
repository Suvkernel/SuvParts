package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/** Kernel files SuvParts reads and writes */
object Nodes {
    const val OSRELEASE = "/proc/sys/kernel/osrelease"
    const val VERSION = "/proc/version"
    const val UPTIME = "/proc/uptime"
    const val MEMINFO = "/proc/meminfo"

    private const val DRM = "/sys/module/msm_drm/parameters"
    const val DC_DIMMING = "$DRM/dc_dimming"
    const val DC_THRESHOLD = "$DRM/dc_dimming_threshold"
    const val BACKLIGHT = "/sys/class/backlight/panel0-backlight/brightness"

    private const val BATT = "/sys/class/power_supply/battery"
    const val CHARGE_END = "$BATT/charge_control_end_threshold"
    const val CHARGE_START = "$BATT/charge_control_start_threshold"
    const val CAPACITY = "$BATT/capacity"
    const val STATUS = "$BATT/status"
    const val BATT_CURRENT = "$BATT/current_now"
    const val BATT_VOLTAGE = "$BATT/voltage_now"
    const val BATT_POWER = "$BATT/power_now"
    const val BATT_TEMP = "$BATT/temp"
    const val CYCLES = "$BATT/cycle_count"
    const val CHARGE_FULL = "$BATT/charge_full"
    const val CHARGE_FULL_DESIGN = "$BATT/charge_full_design"
    const val HEALTH = "$BATT/health"
    /** Fast, Taper (topping up near full), Trickle or Standard */
    const val CHARGE_TYPE = "$BATT/charge_type"

    private const val USB = "/sys/class/power_supply/usb"
    const val USB_ONLINE = "$USB/online"
    const val USB_VOLTAGE = "$USB/voltage_now"
    const val USB_CURRENT = "$USB/current_now"
    const val USB_POWER = "$USB/power_now"
    const val USB_TYPE = "$USB/usb_type"
    /** Most current the phone draws from the charger; the charger's own limit for PD */
    const val USB_INPUT_LIMIT = "$USB/input_current_limit"

    /**
     * Suvkernel 4.7+: flashlight current in mA, 0 = what the camera HAL asks
     * for (125 mA on redwood). Only the flashlight; the camera's flash keeps its own.
     */
    const val FLASHLIGHT_MA = "/sys/module/camera/parameters/flashlight_ma"

    /** cpufreq policies on SM7325: little cores 0-3, big 4-6, prime 7 */
    val CPU_POLICIES = listOf(0 to "Little (0–3)", 4 to "Big (4–6)", 7 to "Prime (7)")
    const val CPUFREQ = "/sys/devices/system/cpu/cpufreq"
    fun cpu(policy: Int, file: String) = "$CPUFREQ/policy$policy/$file"
    /** Suvkernel splits schedutil's rate limit into a climb and a fall */
    fun upRate(policy: Int) = cpu(policy, "schedutil/up_rate_limit_us")
    fun downRate(policy: Int) = cpu(policy, "schedutil/down_rate_limit_us")

    private const val GPU = "/sys/class/kgsl/kgsl-3d0"
    const val GPU_CLOCK = "$GPU/gpuclk"
    const val GPU_BUSY = "$GPU/gpu_busy_percentage"
    const val GPU_MODEL = "$GPU/gpu_model"
    const val GPU_FREQS = "$GPU/devfreq/available_frequencies"
    const val GPU_GOVERNOR = "$GPU/devfreq/governor"
    /** Power levels count from 0 = fastest; the max level caps the clock */
    const val GPU_MAX_PWRLEVEL = "$GPU/max_pwrlevel"
    const val GPU_MIN_PWRLEVEL = "$GPU/min_pwrlevel"

    private const val ZRAM = "/sys/block/zram0"
    const val ZRAM_ALGO = "$ZRAM/comp_algorithm"
    const val ZRAM_RECOMP = "$ZRAM/recomp_algorithm"
    const val ZRAM_MM_STAT = "$ZRAM/mm_stat"
    const val ZRAM_SIZE = "$ZRAM/disksize"
    /** Writeback: a storage file behind zram that idle pages can be moved to */
    const val ZRAM_BACKING = "$ZRAM/backing_dev"
    /** Pages on storage now, pages read back, pages written, all in 4 KB pages */
    const val ZRAM_BD_STAT = "$ZRAM/bd_stat"
    const val ZRAM_IDLE = "$ZRAM/idle"
    const val ZRAM_WRITEBACK = "$ZRAM/writeback"
    const val ZRAM_WB_LIMIT = "$ZRAM/writeback_limit"
    const val ZRAM_WB_LIMIT_ON = "$ZRAM/writeback_limit_enable"

    const val SWAPPINESS = "/proc/sys/vm/swappiness"
    const val VFS_CACHE_PRESSURE = "/proc/sys/vm/vfs_cache_pressure"
    const val DIRTY_RATIO = "/proc/sys/vm/dirty_ratio"
    const val MGLRU = "/sys/kernel/mm/lru_gen/enabled"

    /** UFS LUNs; the scheduler and read-ahead are set on all of them together */
    val BLOCK_DEVICES = listOf("sda", "sdb", "sdc", "sdd", "sde", "sdf")
    fun ioScheduler(dev: String) = "/sys/block/$dev/queue/scheduler"
    fun readAhead(dev: String) = "/sys/block/$dev/queue/read_ahead_kb"

    const val TCP_CONGESTION = "/proc/sys/net/ipv4/tcp_congestion_control"
    const val TCP_AVAILABLE = "/proc/sys/net/ipv4/tcp_available_congestion_control"
    /** Queue discipline new network links get; bbr paces best on fq */
    const val DEFAULT_QDISC = "/proc/sys/net/core/default_qdisc"
    /** Scheduler statistics: costs a little on every task switch, only tracing tools read it */
    const val SCHEDSTATS = "/proc/sys/kernel/sched_schedstats"

    /** Suvkernel teo: Y lets idle cores stop the tick more readily while the screen is off */
    const val TEO_SCREEN_OFF_TICK = "/sys/module/teo/parameters/screen_off_tick"

    const val PAGE_CLUSTER = "/proc/sys/vm/page-cluster"
    const val THP = "/sys/kernel/mm/transparent_hugepage/enabled"
    /** Xiaomi charger: 1 cuts power from the charger, the phone runs on battery */
    const val INPUT_SUSPEND = "/sys/class/qcom-battery/input_suspend"
    /** Xiaomi charger firmware's own smart charging; the ROM sets it from persist.sys.smart_charging */
    const val SMART_BATT = "/sys/class/qcom-battery/smart_batt"
    /** Xiaomi charger: 1 ignores the thermal current limits; the ROM sets it from persist.sys.force_fast_charge */
    const val THERMAL_REMOVE = "/sys/class/qcom-battery/thermal_remove"
    const val WAKEUP_CLASS = "/sys/class/wakeup"

    const val SCHED_ENERGY_AWARE = "/proc/sys/kernel/sched_energy_aware"
    /** BORE (Burst-Oriented Response Enhancer) on top of EEVDF; only the 7.3 kernel has it */
    const val SCHED_BORE = "/proc/sys/kernel/sched_bore"
    /** Xiaomi thermal: the board temperature in millidegrees */
    const val BOARD_TEMP = "/sys/class/thermal/thermal_message/board_sensor_temp"

    /**
     * Touch and vibration drivers are vendor modules whose sysfs paths carry bus
     * addresses, so they are found by pattern; redwood ships two touch panels.
     */
    const val TOUCH_RATE_GLOB = "/sys/bus/spi/devices/*/switch_report_rate"
    const val TOUCH_GAME_FILE = "game_mode"
    const val HAPTIC_GAIN_GLOB = "/sys/bus/i2c/drivers/awinic_haptic/*/gain"
    /** Goodix report rate: writing 1 picks 480 Hz, 0 picks 240 Hz; it reads back as "480HZ" */
    const val TOUCH_RATE_FAST = "1"
    const val TOUCH_RATE_NORMAL = "0"
    const val TOUCH_RATE_FAST_READ = "480HZ"

    /** Root-only home for the kernel backup and the charge log, on a rooted phone */
    private const val ROOT_HOME = "/data/adb/suvparts"
    /** The same, when a ROM ships SuvParts with its suvpartsd helper instead of root */
    private const val HELPER_HOME = "/data/misc/suvparts"
    val APP_ROOT_DIR get() = if (RootShell.viaHelper) HELPER_HOME else ROOT_HOME
    /** Scratch space root can hand to pm and the zip installer */
    val ROOT_TMP_DIR get() = if (RootShell.viaHelper) "$HELPER_HOME/tmp" else "/data/local/tmp"

    /** Only files under these may be read or written from the node editor */
    val EDITABLE_ROOTS = listOf("/sys/", "/proc/sys/")
}
