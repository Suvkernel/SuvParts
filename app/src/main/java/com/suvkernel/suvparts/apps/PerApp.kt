package com.suvkernel.suvparts.apps

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.suvkernel.suvparts.data.Hardware
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Nodes
import com.suvkernel.suvparts.data.Prefs
import com.suvkernel.suvparts.data.SysFs
import com.suvkernel.suvparts.root.RootShell

/**
 * Applies an app's rule when it comes to the front and puts every file back
 * when it leaves. The old values are read just before the change, so whatever
 * the user had set (saved or not) comes back exactly.
 */
object PerApp {
    private const val TAG = "SuvParts"
    /** Min and max frequencies can only be restored in the right order on a second pass */
    private const val RESTORE_PASSES = 2

    private fun watcherId(context: Context) = "${context.packageName}/${AppWatcher::class.java.name}"

    fun watcherOn(context: Context): Boolean =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { it.equals(watcherId(context), ignoreCase = true) }

    /**
     * Turns the app watcher on or off through root, which is what the
     * Accessibility screen would do; it keeps any other service the user has on.
     */
    suspend fun setWatcher(context: Context, on: Boolean): Boolean {
        val id = watcherId(context)
        val others = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').filter { it.isNotBlank() && !it.equals(id, ignoreCase = true) }
        val list = (if (on) others + id else others).joinToString(":")
        val put = if (list.isEmpty()) "settings delete secure enabled_accessibility_services"
            else "settings put secure enabled_accessibility_services ${SysFs.quote(list)}"
        val flag = if (on || others.isNotEmpty()) "1" else "0"
        return RootShell.run("$put && settings put secure accessibility_enabled $flag").ok
    }

    fun rules(prefs: Prefs): Map<String, AppRule> =
        prefs.appRules.mapValues { (pkg, s) -> AppRule.decode(pkg, s) }

    private suspend fun values(rule: AppRule): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        rule.profile?.let { p -> KernelRepo.tuning()?.let { out += KernelRepo.profile(p, it) } }
        if (rule.fastTouch) out += Hardware.touchValues(Hardware.paths(), fast = true, game = true)
        if (rule.bypassCharging) out[Nodes.INPUT_SUSPEND] = "1"
        return out
    }

    /** [rule] is now on screen; restores the previous app's changes first */
    suspend fun enter(prefs: Prefs, rule: AppRule) {
        restore(prefs)
        val want = values(rule)
        if (want.isEmpty()) return
        val before = SysFs.readMany(want.keys)
        val restore = want.keys.mapNotNull { k -> before[k]?.let { k to Hardware.writable(k, it) } }.toMap()
        // Saved before writing, so a crash in between still leaves a way back
        prefs.appRestore = restore
        KernelRepo.writeAll(want)
        Log.i(TAG, "Per-app: ${rule.pkg} rule applied (${want.size} files)")
    }

    /** Puts back what the last rule changed, if anything */
    suspend fun restore(prefs: Prefs) {
        val back = prefs.appRestore
        if (back.isEmpty()) return
        repeat(RESTORE_PASSES) { KernelRepo.writeAll(back) }
        prefs.appRestore = emptyMap()
        Log.i(TAG, "Per-app: restored ${back.size} files")
    }
}
