package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/**
 * Where the phone is warm, and what the thermal system is holding back right
 * now. Read from the kernel's thermal zones and cooling devices.
 */
object Thermal {
    private const val ZONES = "/sys/class/thermal/thermal_zone*"
    private const val COOLERS = "/sys/class/thermal/cooling_device*"
    private const val MILLI = 1000f
    /** Readings outside this are unused sensors (0) or error values */
    private val SANE_C = 5f..130f

    /** A part of the phone and its hottest sensor */
    data class Spot(val part: Part, val tempC: Float)

    enum class Part { Cpu, Gpu, Battery, Charger, Skin, Memory, Modem, Camera, WiFi }

    /** A cooling device that is on: [level] of [max] */
    data class Limit(val what: Held, val detail: String, val level: Int, val max: Int)

    enum class Held { LittleCores, BigCores, PrimeCore, CoresOff, Gpu, Charging, Modem, Storage, AiEngine }

    data class State(val spots: List<Spot>, val limits: List<Limit>)

    /** Zone type to part; types are the names this SoC's device tree gives them */
    private fun partOf(type: String): Part? = when {
        type.startsWith("cpu") -> Part.Cpu
        type.startsWith("gpuss") -> Part.Gpu
        type == "battery" -> Part.Battery
        type.startsWith("charger_therm") -> Part.Charger
        type == "quiet_therm" || type.startsWith("xo-therm") -> Part.Skin
        type == "ddr" -> Part.Memory
        type.startsWith("mdmss") || type.startsWith("pa_therm") -> Part.Modem
        type.startsWith("camera") -> Part.Camera
        type == "wifi_therm" -> Part.WiFi
        else -> null
    }

    private fun heldOf(type: String): Pair<Held, String>? = when {
        type == "cpufreq-cpu0" || type == "cpu-cluster0" -> Held.LittleCores to "slower"
        type == "cpufreq-cpu4" -> Held.BigCores to "slower"
        type == "cpufreq-cpu7" -> Held.PrimeCore to "slower"
        type.startsWith("pause-cpu") || type.startsWith("cpu-hotplug") ->
            Held.CoresOff to "core ${type.filter { it.isDigit() }}"
        type.startsWith("thermal-pause") -> Held.CoresOff to "cores"
        type == "gpu" -> Held.Gpu to "slower"
        type == "battery" -> Held.Charging to "slower"
        type.startsWith("modem_") -> Held.Modem to type.removePrefix("modem_")
        type == "ufs" -> Held.Storage to "slower"
        type.startsWith("cdsp") -> Held.AiEngine to "slower"
        else -> null
    }

    suspend fun read(): State {
        // The shell's own read, not cat: some 200 files, and a process for each would keep root busy
        val script = "for z in $ZONES; do read t < \$z/type; read v < \$z/temp; echo \"z \$t \$v\"; done 2>/dev/null; " +
            "for c in $COOLERS; do read t < \$c/type; read s < \$c/cur_state; read m < \$c/max_state; " +
            "echo \"c \$t \$s \$m\"; done 2>/dev/null"
        val hottest = HashMap<Part, Float>()
        val limits = mutableListOf<Limit>()
        for (line in RootShell.run(script).out) {
            val p = line.trim().split(Regex("\\s+"))
            when (p.getOrNull(0)) {
                "z" -> {
                    val part = partOf(p.getOrNull(1).orEmpty()) ?: continue
                    val c = (p.getOrNull(2)?.toLongOrNull() ?: continue) / MILLI
                    if (c in SANE_C && c > (hottest[part] ?: Float.MIN_VALUE)) hottest[part] = c
                }
                "c" -> {
                    val (held, detail) = heldOf(p.getOrNull(1).orEmpty()) ?: continue
                    val cur = p.getOrNull(2)?.toIntOrNull() ?: continue
                    val max = p.getOrNull(3)?.toIntOrNull() ?: continue
                    if (cur > 0 && max > 0) limits += Limit(held, detail, cur, max)
                }
            }
        }
        // Several pause and hotplug devices can hold the same core; list each core once
        val merged = limits.groupBy { it.what to it.detail }.map { (_, l) -> l.maxBy { it.level } }
        return State(hottest.map { Spot(it.key, it.value) }.sortedByDescending { it.tempC }, merged)
    }
}
