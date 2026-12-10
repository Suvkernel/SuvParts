package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell
import org.json.JSONArray
import org.json.JSONObject

/**
 * The settings SuvParts puts back at boot, as a whole: applying them,
 * putting the kernel's own values back, and saving them to a file.
 */
object SavedSettings {
    /** Kernel files set outside the node list, with their own switches in the app */
    private val OWN_FILES = listOf(Nodes.DC_DIMMING, Nodes.DC_THRESHOLD, Nodes.CHARGE_END)
    private const val TOUCH_RATE_FILE = "switch_report_rate"
    /** Written twice: a lower max only takes once the min under it has come down, and the other way round */
    private const val PASSES = 2

    /**
     * The values of [paths] as they could be written back: a "[selected]"
     * choice is reduced to the selected word, and the touch rate, which reads
     * as "480HZ" but takes 1 or 0, is turned back into what it takes.
     */
    suspend fun currentValues(paths: Collection<String>): Map<String, String> {
        if (paths.isEmpty()) return emptyMap()
        val script = paths.joinToString("; ") { p ->
            val q = SysFs.quote(p)
            // head, not the shell's read: read takes a byte at a time, and /proc/sys files answer only the first read
            "v=\$(head -n1 $q 2>/dev/null) && echo $q=\"\$v\""
        }
        return RootShell.run(script).out.mapNotNull { l ->
            l.split('=', limit = 2).takeIf { it.size == 2 && it[1].isNotBlank() }?.let { it[0] to writable(it[0], it[1].trim()) }
        }.toMap()
    }

    private fun writable(path: String, v: String): String = when {
        path.endsWith(TOUCH_RATE_FILE) -> if (v == Nodes.TOUCH_RATE_FAST_READ) Nodes.TOUCH_RATE_FAST else Nodes.TOUCH_RATE_NORMAL
        '[' in v -> SysFs.selected(v)
        else -> v
    }

    /** Kernel values to record at boot, before anything saved is written */
    suspend fun bootValues(prefs: Prefs): Map<String, String> =
        KernelRepo.readBootDefaults() + currentValues(prefs.savedNodes.keys + OWN_FILES)

    /** Records the current values of the files [values] is about to change, the first time each is set */
    suspend fun rememberBefore(prefs: Prefs, paths: Collection<String>) {
        val known = prefs.bootDefaults
        val unseen = paths.filter { it !in known }
        if (unseen.isNotEmpty()) prefs.rememberDefaults(currentValues(unseen))
    }

    suspend fun rememberOwnFiles(prefs: Prefs) = rememberBefore(prefs, OWN_FILES)

    /** Writes every saved setting; returns how many kernel files took */
    suspend fun apply(prefs: Prefs): Int {
        prefs.dcThreshold?.let { KernelRepo.setDcThreshold(it) }
        prefs.dcDimming?.let { KernelRepo.setDcDimming(it) }
        prefs.chargeLimit?.let { KernelRepo.setChargeLimit(it) }
        val nodes = prefs.savedNodes
        var took = 0
        repeat(PASSES) { took = KernelRepo.writeAll(nodes).size }
        val modules = prefs.bootModules
        if (modules.isNotEmpty()) Modules.loadAtBoot(modules)
        return took
    }

    /** [restored] files went back to the kernel's value now; [later] are only right again after a reboot */
    data class Restore(val restored: Int, val later: Int)

    /**
     * Puts the values the kernel booted with back into every file SuvParts
     * set, then forgets the saved settings so boot leaves them alone. Files
     * whose boot value was never recorded come back on the next reboot.
     */
    suspend fun restoreDefaults(prefs: Prefs): Restore {
        val defaults = prefs.bootDefaults
        val saved = prefs.savedNodes.keys +
            listOfNotNull(
                Nodes.DC_DIMMING.takeIf { prefs.dcDimming != null },
                Nodes.DC_THRESHOLD.takeIf { prefs.dcThreshold != null },
                Nodes.CHARGE_END.takeIf { prefs.chargeLimit != null },
            )
        val values = saved.mapNotNull { p -> defaults[p]?.let { p to it } }.toMap()
        var ok = emptyMap<String, String>()
        repeat(PASSES) { ok = KernelRepo.writeAll(values) }
        prefs.clearAll()
        return Restore(ok.size, saved.size - ok.size)
    }

    // ---- Backup file ----

    private const val FORMAT = 1
    private const val APP = "SuvParts"

    /** One JSON document with each setting's type, so it reads back exactly */
    fun toJson(prefs: Prefs, appVersion: String, kernel: String): String {
        val values = JSONObject()
        for ((k, v) in prefs.exportAll().toSortedMap()) {
            val (type, value) = when (v) {
                is Boolean -> "bool" to v
                is Int -> "int" to v
                is Long -> "long" to v
                is Float -> "float" to v.toDouble()
                is String -> "string" to v
                is Set<*> -> "set" to JSONArray(v.filterIsInstance<String>().sorted())
                else -> continue
            }
            values.put(k, JSONObject().put("type", type).put("value", value))
        }
        return JSONObject()
            .put("app", APP)
            .put("format", FORMAT)
            .put("appVersion", appVersion)
            .put("kernel", kernel)
            .put("savedAt", System.currentTimeMillis())
            .put("settings", values)
            .toString(2)
    }

    /** What a backup file holds, before it is applied */
    data class Backup(val appVersion: String, val kernel: String, val savedAt: Long, val values: Map<String, Any?>) {
        val kernelFiles get() = values.keys.count { it.startsWith(Prefs.NODE_PREFIX) }
    }

    fun fromJson(text: String): Backup {
        val root = JSONObject(text)
        require(root.optString("app") == APP) { "Not a SuvParts backup" }
        require(root.optInt("format") <= FORMAT) { "Made by a newer SuvParts; update the app first" }
        val s = root.getJSONObject("settings")
        val values = s.keys().asSequence().associateWith { k ->
            val e = s.getJSONObject(k)
            when (e.getString("type")) {
                "bool" -> e.getBoolean("value")
                "int" -> e.getInt("value")
                "long" -> e.getLong("value")
                "float" -> e.getDouble("value").toFloat()
                "string" -> e.getString("value")
                "set" -> e.getJSONArray("value").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                else -> null
            }
        }
        return Backup(root.optString("appVersion"), root.optString("kernel"), root.optLong("savedAt"), values)
    }
}
