package com.suvkernel.suvparts.data

import android.content.Context
import android.content.SharedPreferences

/**
 * What the user chose, so it can be applied again at boot. A setting the user
 * never touched is not stored and is left as the kernel starts it.
 */
class Prefs(context: Context) {
    private val prefs: SharedPreferences = context.createDeviceProtectedStorageContext()
        .getSharedPreferences("suvparts", Context.MODE_PRIVATE)

    var dcDimming: Boolean?
        get() = if (prefs.contains(KEY_DC)) prefs.getBoolean(KEY_DC, false) else null
        set(value) = update { if (value == null) remove(KEY_DC) else putBoolean(KEY_DC, value) }

    var dcThreshold: Int?
        get() = if (prefs.contains(KEY_DC_THR)) prefs.getInt(KEY_DC_THR, 0) else null
        set(value) = update { if (value == null) remove(KEY_DC_THR) else putInt(KEY_DC_THR, value) }

    var chargeLimit: Int?
        get() = if (prefs.contains(KEY_CHG)) prefs.getInt(KEY_CHG, 0) else null
        set(value) = update { if (value == null) remove(KEY_CHG) else putInt(KEY_CHG, value) }

    /** Charge limit the slider shows when the limit is switched on */
    var lastChargeLimit: Int
        get() = prefs.getInt(KEY_LAST_CHG, DEFAULT_CHARGE_LIMIT)
        set(value) = update { putInt(KEY_LAST_CHG, value) }

    /** Smart charging: stop charging at this battery temperature, °C; null is off */
    var heatPauseC: Int?
        get() = if (prefs.contains(KEY_HEAT)) prefs.getInt(KEY_HEAT, 0) else null
        set(value) { prefs.edit().apply { if (value == null) remove(KEY_HEAT) else putInt(KEY_HEAT, value) }.commit() }

    /** Smart charging: be at 100% by this time, minutes from midnight; null is off */
    var fullByMin: Int?
        get() = if (prefs.contains(KEY_FULL_BY)) prefs.getInt(KEY_FULL_BY, 0) else null
        set(value) { prefs.edit().apply { if (value == null) remove(KEY_FULL_BY) else putInt(KEY_FULL_BY, value) }.commit() }

    /** The kernel's charge control runs charging; the ROM's smart charging and charging control stay off */
    var romChargingOff: Boolean
        get() = prefs.getBoolean(KEY_ROM_CHG_OFF, true)
        set(value) = update { putBoolean(KEY_ROM_CHG_OFF, value) }

    /** Fast charging that ignores the charger's thermal limits; SuvParts keeps it set while plugged in */
    var forceFast: Boolean
        get() = prefs.getBoolean(KEY_FORCE_FAST, false)
        set(value) = update { putBoolean(KEY_FORCE_FAST, value) }

    /** Processor and graphics values the kernel booted with, recorded at boot before anything is applied */
    var bootDefaults: Map<String, String>
        get() = prefs.getStringSet(KEY_BOOT_DEFAULTS, emptySet()).orEmpty()
            .mapNotNull { it.split(RESTORE_SEP, limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }
            .toMap()
        set(value) {
            prefs.edit().putStringSet(KEY_BOOT_DEFAULTS, value.map { (k, v) -> "$k$RESTORE_SEP$v" }.toSet()).commit()
        }

    /** Battery monitor notification; off until turned on */
    var batteryMonitor: Boolean
        get() = prefs.getBoolean(KEY_MONITOR, false)
        set(value) { prefs.edit().putBoolean(KEY_MONITOR, value).commit() }

    /** Battery monitor items switched off by the user, by name; all are shown until one is hidden */
    var monitorHidden: Set<String>
        get() = prefs.getStringSet(KEY_MONITOR_HIDDEN, emptySet()).orEmpty()
        set(value) { prefs.edit().putStringSet(KEY_MONITOR_HIDDEN, value).commit() }

    /** Full-charge capacity from the gauge, µAh, for the monitor, which runs without root */
    var chargeFullUah: Long
        get() = prefs.getLong(KEY_FULL_UAH, 0)
        set(value) = update { putLong(KEY_FULL_UAH, value) }

    /** The profile picked last; settles a tie when two profiles have the same values */
    var lastProfile: String?
        get() = prefs.getString(KEY_LAST_PROFILE, null)
        set(value) = update { if (value == null) remove(KEY_LAST_PROFILE) else putString(KEY_LAST_PROFILE, value) }

    /** App look: "System", "Dark" or "Light" */
    var themeMode: String
        get() = prefs.getString(KEY_THEME, "Dark") ?: "Dark"
        set(value) = update { putString(KEY_THEME, value) }

    /** Wallpaper colours (Material You) instead of the SuvParts lime */
    var materialYou: Boolean
        get() = prefs.getBoolean(KEY_MATERIAL_YOU, false)
        set(value) = update { putBoolean(KEY_MATERIAL_YOU, value) }

    /** Kernel files set from the Tuning tab or the node editor, path to value */
    val savedNodes: Map<String, String>
        get() = prefs.all.filterKeys { it.startsWith(NODE_PREFIX) }
            .mapNotNull { (k, v) -> (v as? String)?.let { k.removePrefix(NODE_PREFIX) to it } }
            .toMap()

    fun saveNodes(values: Map<String, String>) = update {
        values.forEach { (path, value) -> putString(NODE_PREFIX + path, value) }
    }

    fun forgetNode(path: String) = update { remove(NODE_PREFIX + path) }

    // ---- Boot safety ----

    /** Off until the user turns it on; a manual reboot twice in a row would trip it */
    var bootSafety: Boolean
        get() = prefs.getBoolean(KEY_SAFETY_ON, false)
        set(value) { prefs.edit().putBoolean(KEY_SAFETY_ON, value).commit() }

    /** Boots in a row that applied settings and did not stay up long enough to count as fine */
    var unstableBoots: Int
        get() = prefs.getInt(KEY_UNSTABLE, 0)
        set(value) { prefs.edit().putInt(KEY_UNSTABLE, value).commit() }

    /** Settings.Global.BOOT_COUNT of the boot the saved settings were last applied on */
    var appliedBoot: Int
        get() = prefs.getInt(KEY_APPLIED_BOOT, -1)
        set(value) { prefs.edit().putInt(KEY_APPLIED_BOOT, value).commit() }

    /** Set when boot safety stopped applying settings; cleared from the app */
    var safetyTripped: Boolean
        get() = prefs.getBoolean(KEY_TRIPPED, false)
        set(value) { prefs.edit().putBoolean(KEY_TRIPPED, value).commit() }

    // ---- Per-app rules ----

    val appRules: Map<String, String>
        get() = prefs.all.filterKeys { it.startsWith(APP_PREFIX) }
            .mapNotNull { (k, v) -> (v as? String)?.let { k.removePrefix(APP_PREFIX) to it } }
            .toMap()

    fun setAppRule(pkg: String, encoded: String?) = update {
        if (encoded == null) remove(APP_PREFIX + pkg) else putString(APP_PREFIX + pkg, encoded)
    }

    /** Values to put back when the app with a rule is left; kept so a restart can still undo it */
    var appRestore: Map<String, String>
        get() = prefs.getStringSet(KEY_RESTORE, emptySet()).orEmpty()
            .mapNotNull { it.split(RESTORE_SEP, limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }
            .toMap()
        set(value) {
            prefs.edit().putStringSet(KEY_RESTORE, value.map { (k, v) -> "$k$RESTORE_SEP$v" }.toSet()).commit()
        }

    /** Library modules loaded at every boot: path to its parameters */
    var bootModules: Map<String, String>
        get() = prefs.getStringSet(KEY_BOOT_MODULES, emptySet()).orEmpty()
            .mapNotNull { it.split(RESTORE_SEP, limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }
            .toMap()
        set(value) {
            prefs.edit().putStringSet(KEY_BOOT_MODULES, value.map { (k, v) -> "$k$RESTORE_SEP$v" }.toSet()).commit()
        }

    /** Put saved settings back when another kernel app (FKM and the like) changes them */
    var keepSettings: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SETTINGS, true)
        set(value) { prefs.edit().putBoolean(KEY_KEEP_SETTINGS, value).commit() }

    /** When saved settings were last put back, and how many */
    var guardLastAt: Long
        get() = prefs.getLong(KEY_GUARD_AT, 0)
        set(value) { prefs.edit().putLong(KEY_GUARD_AT, value).commit() }
    var guardLastCount: Int
        get() = prefs.getInt(KEY_GUARD_COUNT, 0)
        set(value) { prefs.edit().putInt(KEY_GUARD_COUNT, value).commit() }

    /** Daily check for new Suvkernel and SuvParts releases, with a notification */
    var updateAlerts: Boolean
        get() = prefs.getBoolean(KEY_UPDATE_ALERTS, true)
        set(value) { prefs.edit().putBoolean(KEY_UPDATE_ALERTS, value).commit() }

    /** Kernel build and app version already announced, so each is announced once */
    var alertedKernel: Int
        get() = prefs.getInt(KEY_ALERTED_KERNEL, 0)
        set(value) { prefs.edit().putInt(KEY_ALERTED_KERNEL, value).commit() }
    var alertedApp: String
        get() = prefs.getString(KEY_ALERTED_APP, "").orEmpty()
        set(value) { prefs.edit().putString(KEY_ALERTED_APP, value).commit() }

    /** Daily zram writeback while charging and idle; off until turned on */
    var zramWriteback: Boolean
        get() = prefs.getBoolean(KEY_WRITEBACK, false)
        set(value) { prefs.edit().putBoolean(KEY_WRITEBACK, value).commit() }

    /** Most the writeback may write to storage per run, MB */
    var writebackBudgetMb: Int
        get() = prefs.getInt(KEY_WRITEBACK_MB, DEFAULT_WRITEBACK_MB)
        set(value) { prefs.edit().putInt(KEY_WRITEBACK_MB, value).commit() }

    /** Last writeback: when it ran (ms) and how many MB it moved to storage */
    var lastWritebackAt: Long
        get() = prefs.getLong(KEY_WRITEBACK_AT, 0)
        set(value) { prefs.edit().putLong(KEY_WRITEBACK_AT, value).commit() }
    var lastWritebackMb: Int
        get() = prefs.getInt(KEY_WRITEBACK_LAST_MB, 0)
        set(value) { prefs.edit().putInt(KEY_WRITEBACK_LAST_MB, value).commit() }

    /** Adds the boot values of files about to be set for the first time, so they can be put back */
    fun rememberDefaults(values: Map<String, String>) {
        val known = bootDefaults
        val add = values.filterKeys { it !in known }
        if (add.isNotEmpty()) bootDefaults = known + add
    }

    // ---- Backup ----

    /**
     * Everything the user chose, by key, with its stored type kept. Facts about
     * this phone and this boot (boot defaults, crash counters, last alerts) are
     * left out: they would be wrong on another boot or another phone.
     */
    fun exportAll(): Map<String, Any?> = prefs.all.filterKeys { it !in NOT_BACKED_UP }

    /** Replaces the user's choices with [values], keeping this phone's facts */
    fun importAll(values: Map<String, Any?>) {
        val e = prefs.edit()
        prefs.all.keys.filter { it !in NOT_BACKED_UP }.forEach { e.remove(it) }
        for ((k, v) in values) {
            if (k in NOT_BACKED_UP) continue
            @Suppress("UNCHECKED_CAST")
            when (v) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is String -> e.putString(k, v)
                is Set<*> -> e.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
        }
        e.commit()
    }

    /** Forgets every saved setting; the kernel defaults come back on the next boot */
    fun clearAll() {
        val last = lastChargeLimit
        val rules = appRules
        val safety = bootSafety
        val modules = bootModules
        val defaults = bootDefaults
        val monitor = batteryMonitor
        val theme = themeMode
        val you = materialYou
        val hidden = monitorHidden
        val full = chargeFullUah
        val heat = heatPauseC
        val fullBy = fullByMin
        val alerts = updateAlerts
        val kAlerted = alertedKernel
        val aAlerted = alertedApp
        val writeback = zramWriteback
        val wbMb = writebackBudgetMb
        val wbAt = lastWritebackAt
        val wbLast = lastWritebackMb
        update { clear() }
        // Update alerts and the writeback job are app features, not kernel files
        updateAlerts = alerts
        alertedKernel = kAlerted
        alertedApp = aAlerted
        zramWriteback = writeback
        writebackBudgetMb = wbMb
        lastWritebackAt = wbAt
        lastWritebackMb = wbLast
        // Smart charging lives with the charging panels and runs outside boot
        // What the kernel booted with is a fact, not a setting
        bootDefaults = defaults
        batteryMonitor = monitor
        // The look is not a kernel setting
        themeMode = theme
        materialYou = you
        monitorHidden = hidden
        chargeFullUah = full
        heatPauseC = heat
        fullByMin = fullBy
        lastChargeLimit = last
        bootSafety = safety
        // Boot modules have their own screen, like per-app rules
        bootModules = modules
        // Per-app rules have their own screen and are not tuning values
        rules.forEach { (pkg, rule) -> setAppRule(pkg, rule) }
    }

    private inline fun update(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
    }

    companion object {
        const val KEY_DC = "dc_dimming"
        const val KEY_DC_THR = "dc_threshold"
        const val KEY_CHG = "charge_limit"
        const val KEY_LAST_CHG = "last_charge_limit"
        const val NODE_PREFIX = "node:"
        const val APP_PREFIX = "app:"
        const val KEY_UNSTABLE = "unstable_boots"
        const val KEY_APPLIED_BOOT = "applied_boot"
        const val KEY_TRIPPED = "safety_tripped"
        const val KEY_SAFETY_ON = "boot_safety"
        const val KEY_RESTORE = "app_restore"
        const val KEY_BOOT_MODULES = "boot_modules"
        const val KEY_HEAT = "heat_pause_c"
        const val KEY_ROM_CHG_OFF = "rom_charging_off"
        const val KEY_FORCE_FAST = "force_fast_charge"
        const val KEY_BOOT_DEFAULTS = "boot_defaults"
        const val KEY_MONITOR = "battery_monitor"
        const val KEY_THEME = "theme_mode"
        const val KEY_MATERIAL_YOU = "material_you"
        const val KEY_LAST_PROFILE = "last_profile"
        const val KEY_MONITOR_HIDDEN = "monitor_hidden"
        const val KEY_FULL_UAH = "charge_full_uah"
        const val KEY_FULL_BY = "full_by_min"
        /** Paths never hold a newline, so it can split a path from its value */
        const val RESTORE_SEP = "\n"
        const val DEFAULT_CHARGE_LIMIT = 80
        /** Facts about this phone and boot, not choices; see [exportAll] */
        val NOT_BACKED_UP = setOf(
            KEY_APPLIED_BOOT, KEY_UNSTABLE, KEY_TRIPPED, KEY_BOOT_DEFAULTS, KEY_RESTORE,
            KEY_ALERTED_KERNEL, KEY_ALERTED_APP, KEY_WRITEBACK_AT, KEY_WRITEBACK_LAST_MB, KEY_FULL_UAH,
            KEY_GUARD_AT, KEY_GUARD_COUNT,
        )
        const val KEY_KEEP_SETTINGS = "keep_settings"
        const val KEY_GUARD_AT = "guard_at"
        const val KEY_GUARD_COUNT = "guard_count"
        const val KEY_UPDATE_ALERTS = "update_alerts"
        const val KEY_ALERTED_KERNEL = "alerted_kernel"
        const val KEY_ALERTED_APP = "alerted_app"
        const val KEY_WRITEBACK = "zram_writeback"
        const val KEY_WRITEBACK_MB = "zram_writeback_mb"
        const val KEY_WRITEBACK_AT = "zram_writeback_at"
        const val KEY_WRITEBACK_LAST_MB = "zram_writeback_last_mb"
        /** A day's worth that still keeps storage wear tiny: under 100 GB a year */
        const val DEFAULT_WRITEBACK_MB = 256
    }
}
