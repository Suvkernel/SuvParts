package com.suvkernel.suvparts.data

/** Everything the main screen shows, read in one root call */
data class Snapshot(
    val kernelRelease: String = "",
    val kernelBuild: String = "",
    val dcSupported: Boolean = false,
    val dcEnabled: Boolean = false,
    val dcThreshold: Int = 0,
    val chargeLimitSupported: Boolean = false,
    val chargeEnd: Int = 100,
    val chargeStart: Int = 0,
    val capacity: Int = 0,
    val status: String = "",
    val battCurrentUa: Long = 0,
    val battVoltageUv: Long = 0,
    val battPowerUw: Long = 0,
    val battTempDeciC: Int = 0,
    val cycles: Int = 0,
    val chargeFullUah: Long = 0,
    val chargeFullDesignUah: Long = 0,
    val health: String = "",
    val usbOnline: Boolean = false,
    val usbVoltageUv: Long = 0,
    val usbCurrentUa: Long = 0,
    val usbPowerUw: Long = 0,
    val usbType: String = "",
    val zramAlgo: String = "",
    val zramRecompAlgo: String = "",
    val zramOrigBytes: Long = 0,
    val zramComprBytes: Long = 0,
    val memTotalKb: Long = 0,
    val memAvailableKb: Long = 0,
) {
    val charging get() = usbOnline && status.equals("Charging", ignoreCase = true)
    val healthPercent get() =
        if (chargeFullDesignUah > 0) (chargeFullUah * 100 / chargeFullDesignUah).toInt() else 0
    val chargeLimitOn get() = chargeEnd in 1..99
}
