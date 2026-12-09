package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.R

/**
 * Restarts offered by the power menu. The full reboots go through
 * `svc power`, so Android shuts down cleanly (apps saved, storage synced)
 * instead of the phone being cut off.
 */
enum class PowerAction(val command: String, val label: Int, val hint: Int) {
    Reboot("svc power reboot", R.string.power_reboot, R.string.power_reboot_hint),
    Recovery("svc power reboot recovery", R.string.power_recovery, R.string.power_recovery_hint),
    Bootloader("svc power reboot bootloader", R.string.power_bootloader, R.string.power_bootloader_hint),
    Fastbootd("svc power reboot fastboot", R.string.power_fastbootd, R.string.power_fastbootd_hint),
    // Restarting zygote brings Android itself back up without restarting the kernel
    SoftReboot("setprop ctl.restart zygote", R.string.power_soft, R.string.power_soft_hint),
    // SystemUI is started again by the system as soon as it is gone
    SystemUi("killall com.android.systemui", R.string.power_systemui, R.string.power_systemui_hint),
    PowerOff("svc power shutdown", R.string.power_off, R.string.power_off_hint),
}
