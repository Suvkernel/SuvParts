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

    /** Kernel files set from the Tuning tab or the node editor, path to value */
    val savedNodes: Map<String, String>
        get() = prefs.all.filterKeys { it.startsWith(NODE_PREFIX) }
            .mapNotNull { (k, v) -> (v as? String)?.let { k.removePrefix(NODE_PREFIX) to it } }
            .toMap()

    fun saveNodes(values: Map<String, String>) = update {
        values.forEach { (path, value) -> putString(NODE_PREFIX + path, value) }
    }

    fun forgetNode(path: String) = update { remove(NODE_PREFIX + path) }

    /** Forgets every saved setting; the kernel defaults come back on the next boot */
    fun clearAll() {
        val last = lastChargeLimit
        update { clear() }
        lastChargeLimit = last
    }

    private inline fun update(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
    }

    private companion object {
        const val KEY_DC = "dc_dimming"
        const val KEY_DC_THR = "dc_threshold"
        const val KEY_CHG = "charge_limit"
        const val KEY_LAST_CHG = "last_charge_limit"
        const val NODE_PREFIX = "node:"
        const val DEFAULT_CHARGE_LIMIT = 80
    }
}
