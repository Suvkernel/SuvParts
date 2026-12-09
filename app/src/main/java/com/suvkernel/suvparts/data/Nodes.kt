package com.suvkernel.suvparts.data

/** Kernel files SuvParts reads and writes */
object Nodes {
    const val OSRELEASE = "/proc/sys/kernel/osrelease"
    const val VERSION = "/proc/version"

    private const val DRM = "/sys/module/msm_drm/parameters"
    const val DC_DIMMING = "$DRM/dc_dimming"
    const val DC_THRESHOLD = "$DRM/dc_dimming_threshold"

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

    private const val USB = "/sys/class/power_supply/usb"
    const val USB_ONLINE = "$USB/online"
    const val USB_VOLTAGE = "$USB/voltage_now"
    const val USB_CURRENT = "$USB/current_now"
    const val USB_POWER = "$USB/power_now"
    const val USB_TYPE = "$USB/usb_type"

    private const val ZRAM = "/sys/block/zram0"
    const val ZRAM_ALGO = "$ZRAM/comp_algorithm"
    const val ZRAM_RECOMP = "$ZRAM/recomp_algorithm"
    const val ZRAM_MM_STAT = "$ZRAM/mm_stat"
    const val MEMINFO = "/proc/meminfo"
}
