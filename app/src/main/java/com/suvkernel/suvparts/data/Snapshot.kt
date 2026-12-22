package com.suvkernel.suvparts.data

import kotlin.math.abs

data class CpuCluster(
    val policy: Int,
    val name: String,
    val curKhz: Long = 0,
    val governor: String = "",
    val governors: List<String> = emptyList(),
    val minKhz: Long = 0,
    val maxKhz: Long = 0,
    /** Fastest the hardware can go, whatever the current cap */
    val topKhz: Long = 0,
    val freqsKhz: List<Long> = emptyList(),
    /** schedutil's wait before raising or lowering the clock; null without Suvkernel's split limits */
    val upRateUs: Int? = null,
    val downRateUs: Int? = null,
)

/** Live values for the Home and Power tabs, read once a second */

data class Snapshot(
    val kernelRelease: String = "",
    val kernelVersion: String = "",
    val uptimeSec: Long = 0,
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
    val boardTempMilliC: Int = 0,
    val cycles: Int = 0,
    val chargeFullUah: Long = 0,
    val chargeFullDesignUah: Long = 0,
    val health: String = "",
    val chargeType: String = "",
    val usbOnline: Boolean = false,
    val usbVoltageUv: Long = 0,
    val usbCurrentUa: Long = 0,
    val usbPowerUw: Long = 0,
    val usbType: String = "",
    val usbInputLimitUa: Long = 0,
    val inputSuspended: Boolean = false,
    /** Real watts from power_now; older Suvkernel builds do not have it */
    val powerSupported: Boolean = false,
    val inputSuspendSupported: Boolean = false,
    val cpus: List<CpuCluster> = emptyList(),
    val gpuModel: String = "",
    val gpuClockHz: Long = 0,
    val gpuBusyPercent: Int = 0,
    val zramAlgo: String = "",
    val zramRecompAlgo: String = "",
    val zramOrigBytes: Long = 0,
    val zramComprBytes: Long = 0,
    val memTotalKb: Long = 0,
    val memAvailableKb: Long = 0,
) {
    /** "#111" out of "... #111 SMP PREEMPT ..." */
    val buildNumber: Int? get() = Regex("#(\\d+)").find(kernelVersion)?.groupValues?.get(1)?.toIntOrNull()
    val healthPercent get() =
        if (chargeFullDesignUah > 0) (chargeFullUah * 100 / chargeFullDesignUah).toInt() else 0
    val chargeLimitOn get() = chargeEnd in 1..99
    /**
     * Charging speed: the power going into the battery. The USB side's own
     * reading is useless behind the charge pump (a PPS charger reads under 1 W
     * while 22 W go in), so this comes from the fuel gauge; the gauge counts
     * charging as negative.
     */
    val chargeWatts: Double get() = when {
        battPowerUw != 0L -> abs(battPowerUw) / 1e6
        else -> abs(battCurrentUa) / 1e6 * battVoltageUv / 1e6
    }
    val isCharging get() = status == "Charging"
}

/** Values for the Tuning tab, read when it opens and after each change */
data class Tuning(
    val cpus: List<CpuCluster> = emptyList(),
    val gpuGovernor: String = "",
    /** Frequencies in Hz, index = power level (0 is the fastest) */
    val gpuFreqsHz: List<Long> = emptyList(),
    val gpuMaxLevel: Int = 0,
    val gpuMinLevel: Int = 0,
    val swappiness: Int = 0,
    val vfsCachePressure: Int = 0,
    val dirtyRatio: Int = 0,
    val mglruOn: Boolean = false,
    val mglruSupported: Boolean = false,
    val ioScheduler: String = "",
    val ioSchedulers: List<String> = emptyList(),
    val readAheadKb: Int = 0,
    val tcp: String = "",
    val tcpChoices: List<String> = emptyList(),
    val energyAware: Boolean = false,
    val qdisc: String = "",
    /** Null when the kernel was built without schedstats */
    val schedstats: Boolean? = null,
    /** Null when the kernel has no BORE (every 6.18 build) */
    val bore: Boolean? = null,
    /** Values of the More settings files ([Knobs]) this kernel has, by path */
    val extra: Map<String, String> = emptyMap(),
    /** Null when the kernel has no such teo knob */
    val teoScreenOffTick: Boolean? = null,
    val pageCluster: Int = 0,
    val thp: String = "",
    val thpChoices: List<String> = emptyList(),
    val zramAlgo: String = "",
    val zramSizeBytes: Long = 0,
)
