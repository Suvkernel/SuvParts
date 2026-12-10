package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/**
 * Charging rules the charge log loop follows while plugged in: stop charging
 * while the battery is hot, and hold at the charge limit overnight, then fill
 * to 100% just before a set time. The loop reads [CONF] on every sample, so a
 * change takes effect within seconds and needs the app to stay open for none of it.
 */
object SmartCharge {
    const val CONF = "${Nodes.APP_ROOT_DIR}/chgrules.conf"
    const val STATE = "${Nodes.APP_ROOT_DIR}/chgrules.state"

    /** Hot-pause range offered, in °C; batteries age fastest charging above about 40 °C */
    val HEAT_RANGE = 38..46
    const val DEFAULT_HEAT_C = 42
    /** Charging starts again this much cooler, so it does not flip on and off every sample */
    const val COOL_DROP_C = 3
    /** Time to fill from the overnight hold to 100%, minutes; the charger slows near full */
    private const val TOPUP_MIN = 90
    /** Holding starts at this time of day, in minutes from midnight (8 pm) */
    private const val NIGHT_START_MIN = 20 * 60
    /** The fill to 100% is kept this long after the set time, then the day limit returns */
    private const val AFTER_MIN = 120
    /** 7:00, in minutes from midnight */
    const val DEFAULT_FULL_BY_MIN = 7 * 60
    private const val DAY_MIN = 24 * 60

    data class Config(val heatC: Int?, val fullByMin: Int?, val holdPercent: Int, val dayPercent: Int,
                      val romOff: Boolean = true, val forceFast: Boolean = false)

    /** What the loop is doing right now */
    sealed interface State {
        data object Idle : State
        data class Hot(val tempC: Int) : State
        data object Holding : State
        data object Filling : State
    }

    /** Writes the rules; turning one off also undoes what it had set */
    suspend fun apply(c: Config): Boolean {
        val heat = c.heatC?.coerceIn(HEAT_RANGE) ?: 0
        val fullBy = c.fullByMin?.coerceIn(0, DAY_MIN - 1) ?: -1
        val conf = listOf(
            "HEAT=$heat", "COOL=$COOL_DROP_C", "FULLBY=$fullBy", "TOPUP=$TOPUP_MIN",
            "AFTER=$AFTER_MIN", "NIGHT=$NIGHT_START_MIN",
            "HOLD=${c.holdPercent.coerceIn(KernelRepo.CHARGE_LIMIT_MIN, KernelRepo.CHARGE_LIMIT_OFF)}",
            "DAY=${c.dayPercent.coerceIn(KernelRepo.CHARGE_LIMIT_MIN, KernelRepo.CHARGE_LIMIT_OFF)}",
            "ROMOFF=${if (c.romOff) 1 else 0}",
            "FAST=${if (c.romOff && c.forceFast) 1 else 0}",
        ).joinToString("\n")
        val undo = buildString {
            if (fullBy < 0) append("echo ${c.dayPercent} > ${Nodes.CHARGE_END}; ")
        }
        return RootShell.run("mkdir -p ${Nodes.APP_ROOT_DIR} && printf '%s\\n' ${SysFs.quote(conf)} > $CONF; $undo true").ok
    }

    /**
     * The ROM has charging features of its own that act on the same charger:
     * its smart charging and force fast charging (persist.sys.smart_charging and
     * persist.sys.force_fast_charge, which its init writes to the firmware's
     * smart_batt and thermal_remove at boot) and LineageOS charging control (the
     * health HAL cuts the charger through input_suspend). Any of them can undo
     * what the kernel's charge limit and these rules set, so with [off] all are
     * turned off in the ROM and the charge loop owns smart_batt and
     * thermal_remove; the ROM's own settings show them off. Turning [off] back
     * to false gives the ROM its defaults: smart charging on, the other two off.
     */
    suspend fun setRomCharging(off: Boolean): Boolean {
        val v = if (off) 0 else 1
        val lineage = if (off) "settings put system $LINEAGE_CHARGING_CONTROL 0; " else ""
        return RootShell.run(
            "setprop $ROM_SMART_PROP $v; [ -w ${Nodes.SMART_BATT} ] && echo $v > ${Nodes.SMART_BATT}; " +
                "setprop $ROM_FAST_PROP 0; [ -w ${Nodes.THERMAL_REMOVE} ] && echo 0 > ${Nodes.THERMAL_REMOVE}; ${lineage}true",
        ).ok
    }

    private const val ROM_SMART_PROP = "persist.sys.smart_charging"
    private const val ROM_FAST_PROP = "persist.sys.force_fast_charge"
    private const val LINEAGE_CHARGING_CONTROL = "charging_control_enabled"

    suspend fun state(): State {
        val s = RootShell.run("cat $STATE 2>/dev/null").out.firstOrNull()?.trim().orEmpty()
        return when {
            s.startsWith("hot") -> State.Hot(s.removePrefix("hot").trim().toIntOrNull() ?: 0)
            s == "hold" -> State.Holding
            s == "fill" -> State.Filling
            else -> State.Idle
        }
    }

    /** When the fill to 100% starts for a given finish time, minutes from midnight */
    fun fillStartMin(fullByMin: Int) = (fullByMin - TOPUP_MIN + DAY_MIN) % DAY_MIN
}
