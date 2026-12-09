package com.suvkernel.suvparts.monitor

import android.content.Context
import android.os.BatteryManager
import com.suvkernel.suvparts.root.RootShell

/**
 * Straight from the battery's fuel gauge chip. Android's charge counter on
 * this phone only moves in steps of about 45 mAh every few minutes; the
 * gauge's remaining-capacity file moves in 1 mAh steps, and soc_decimal
 * gives the hundredths of a percent. Both need root to read.
 */
object Gauge {
    private const val Q = "/sys/class/qcom-battery"
    private const val B = "/sys/class/power_supply/battery"
    /** Remaining charge, µAh, in 1 mAh steps */
    private const val REMAINING = "$Q/fg1_rm"
    private const val DECIMAL = "$Q/soc_decimal"
    private const val HUNDRED = 100f

    data class Reading(
        val remainingUah: Long,
        /** Battery level to two decimals */
        val level: Float,
        val currentUa: Long,
        val voltageUv: Long,
        val tempDeciC: Int,
        val fine: Boolean,
    )

    suspend fun read(context: Context): Reading {
        val bm = context.getSystemService(BatteryManager::class.java)
        val r = RootShell.run("for f in $REMAINING $DECIMAL $B/capacity $B/current_now $B/voltage_now $B/temp; " +
            "do v=; read -r v < \$f; echo \"\${v:-x}\"; done 2>/dev/null")
        val v = r.out.map { it.trim().toLongOrNull() }
        val rm = v.getOrNull(0)?.takeIf { it > 0 }
        val cap = v.getOrNull(2) ?: bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).toLong()
        val dec = v.getOrNull(1)?.takeIf { it in 0..99 }
        return Reading(
            remainingUah = rm ?: bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),
            level = cap + (dec ?: 0) / HUNDRED,
            currentUa = v.getOrNull(3) ?: bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW),
            voltageUv = v.getOrNull(4) ?: 0,
            tempDeciC = v.getOrNull(5)?.toInt() ?: 0,
            fine = rm != null,
        )
    }
}
