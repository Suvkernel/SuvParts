package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/** Reads and writes Suvkernel's controls through the root shell */
object KernelRepo {
    const val CHARGE_LIMIT_MIN = 55
    const val CHARGE_LIMIT_OFF = 100
    const val DC_THRESHOLD_MIN = 200
    const val DC_THRESHOLD_MAX = 800

    private val readList = linkedMapOf(
        "release" to Nodes.OSRELEASE,
        "version" to Nodes.VERSION,
        "dc" to Nodes.DC_DIMMING,
        "dc_thr" to Nodes.DC_THRESHOLD,
        "chg_end" to Nodes.CHARGE_END,
        "chg_start" to Nodes.CHARGE_START,
        "cap" to Nodes.CAPACITY,
        "status" to Nodes.STATUS,
        "b_cur" to Nodes.BATT_CURRENT,
        "b_volt" to Nodes.BATT_VOLTAGE,
        "b_pow" to Nodes.BATT_POWER,
        "b_temp" to Nodes.BATT_TEMP,
        "cycles" to Nodes.CYCLES,
        "full" to Nodes.CHARGE_FULL,
        "full_design" to Nodes.CHARGE_FULL_DESIGN,
        "health" to Nodes.HEALTH,
        "u_on" to Nodes.USB_ONLINE,
        "u_volt" to Nodes.USB_VOLTAGE,
        "u_cur" to Nodes.USB_CURRENT,
        "u_pow" to Nodes.USB_POWER,
        "u_type" to Nodes.USB_TYPE,
        "z_algo" to Nodes.ZRAM_ALGO,
        "z_recomp" to Nodes.ZRAM_RECOMP,
        "z_mm" to Nodes.ZRAM_MM_STAT,
    )

    /** One shell line per file: key=first line of the file (empty if unreadable) */
    private val readScript = buildString {
        readList.forEach { (key, path) ->
            append("printf '%s=%s\\n' $key \"\$(head -n1 $path 2>/dev/null)\";")
        }
        append("grep -E '^(MemTotal|MemAvailable):' ${Nodes.MEMINFO}")
    }

    suspend fun snapshot(): Snapshot? {
        val result = RootShell.run(readScript)
        if (!result.ok) return null
        val v = HashMap<String, String>()
        result.out.forEach { line ->
            val mem = Regex("^(MemTotal|MemAvailable):\\s+(\\d+)").find(line)
            if (mem != null) {
                v[mem.groupValues[1]] = mem.groupValues[2]
            } else {
                val eq = line.indexOf('=')
                if (eq > 0) v[line.substring(0, eq)] = line.substring(eq + 1).trim()
            }
        }
        val zram = v["z_mm"].orEmpty().trim().split(Regex("\\s+"))
        return Snapshot(
            kernelRelease = v["release"].orEmpty(),
            kernelBuild = v["version"].orEmpty().substringAfter("#", "").let {
                if (it.isEmpty()) "" else "#$it"
            },
            dcSupported = v["dc"].orEmpty().isNotEmpty(),
            dcEnabled = v["dc"] == "Y" || v["dc"] == "1",
            dcThreshold = v["dc_thr"]?.toIntOrNull() ?: 0,
            chargeLimitSupported = v["chg_end"]?.toIntOrNull() != null,
            chargeEnd = v["chg_end"]?.toIntOrNull() ?: CHARGE_LIMIT_OFF,
            chargeStart = v["chg_start"]?.toIntOrNull() ?: 0,
            capacity = v["cap"]?.toIntOrNull() ?: 0,
            status = v["status"].orEmpty(),
            battCurrentUa = v["b_cur"]?.toLongOrNull() ?: 0,
            battVoltageUv = v["b_volt"]?.toLongOrNull() ?: 0,
            battPowerUw = v["b_pow"]?.toLongOrNull() ?: 0,
            battTempDeciC = v["b_temp"]?.toIntOrNull() ?: 0,
            cycles = v["cycles"]?.toIntOrNull() ?: 0,
            chargeFullUah = v["full"]?.toLongOrNull() ?: 0,
            chargeFullDesignUah = v["full_design"]?.toLongOrNull() ?: 0,
            health = v["health"].orEmpty(),
            usbOnline = v["u_on"] == "1",
            usbVoltageUv = v["u_volt"]?.toLongOrNull() ?: 0,
            usbCurrentUa = v["u_cur"]?.toLongOrNull() ?: 0,
            usbPowerUw = v["u_pow"]?.toLongOrNull() ?: 0,
            usbType = Regex("\\[(\\w+)]").find(v["u_type"].orEmpty())?.groupValues?.get(1).orEmpty(),
            zramAlgo = Regex("\\[([\\w-]+)]").find(v["z_algo"].orEmpty())?.groupValues?.get(1).orEmpty(),
            zramRecompAlgo = Regex("\\[([\\w-]+)]").find(v["z_recomp"].orEmpty())?.groupValues?.get(1).orEmpty(),
            zramOrigBytes = zram.getOrNull(0)?.toLongOrNull() ?: 0,
            zramComprBytes = zram.getOrNull(1)?.toLongOrNull() ?: 0,
            memTotalKb = v["MemTotal"]?.toLongOrNull() ?: 0,
            memAvailableKb = v["MemAvailable"]?.toLongOrNull() ?: 0,
        )
    }

    private suspend fun write(path: String, value: String) =
        RootShell.run("echo $value > $path").ok

    /** The kernel applies DC dimming on the next backlight write; repeat the current one */
    private const val NUDGE_BACKLIGHT =
        "b=/sys/class/backlight/panel0-backlight/brightness; " +
            "c=\$(cat \$b); [ \"\$c\" -gt 0 ] && echo \$c > \$b"

    suspend fun setDcDimming(on: Boolean): Boolean {
        val ok = write(Nodes.DC_DIMMING, if (on) "1" else "0")
        if (ok) RootShell.run(NUDGE_BACKLIGHT)
        return ok
    }

    suspend fun setDcThreshold(level: Int): Boolean {
        val ok = write(Nodes.DC_THRESHOLD, level.coerceIn(DC_THRESHOLD_MIN, DC_THRESHOLD_MAX).toString())
        if (ok) RootShell.run(NUDGE_BACKLIGHT)
        return ok
    }

    /** [percent] of 100 turns the limit off */
    suspend fun setChargeLimit(percent: Int): Boolean =
        write(Nodes.CHARGE_END, percent.coerceIn(CHARGE_LIMIT_MIN, CHARGE_LIMIT_OFF).toString())
}
