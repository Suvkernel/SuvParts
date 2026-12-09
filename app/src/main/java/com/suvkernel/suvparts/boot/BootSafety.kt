package com.suvkernel.suvparts.boot

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.suvkernel.suvparts.data.Prefs

/**
 * Guards against a saved setting that makes the phone crash or reboot soon
 * after boot. Each boot that applies settings counts as unstable until the
 * phone has stayed up for [STABLE_AFTER_MS]; after [MAX_UNSTABLE_BOOTS] such
 * boots in a row, nothing is applied until the user says so in the app.
 */
object BootSafety {
    /** Long enough for a bad CPU or GPU value to have crashed the phone */
    private const val STABLE_AFTER_MS = 120_000L
    const val MAX_UNSTABLE_BOOTS = 2
    private const val TAG = "SuvParts"

    enum class Decision { Apply, AlreadyApplied, Skip }

    /** Call once per boot broadcast, before applying anything */
    fun decide(context: Context, prefs: Prefs): Decision {
        val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        // LOCKED_BOOT_COMPLETED and BOOT_COMPLETED both arrive; count the boot once
        if (boot >= 0 && boot == prefs.appliedBoot) return Decision.AlreadyApplied
        prefs.appliedBoot = boot
        if (!prefs.bootSafety) return Decision.Apply
        if (prefs.safetyTripped) return Decision.Skip
        if (prefs.unstableBoots >= MAX_UNSTABLE_BOOTS) {
            Log.w(TAG, "Boot safety: ${prefs.unstableBoots} short boots in a row, settings not applied")
            prefs.safetyTripped = true
            prefs.unstableBoots = 0
            return Decision.Skip
        }
        prefs.unstableBoots = prefs.unstableBoots + 1
        scheduleStableCheck(context)
        return Decision.Apply
    }

    private fun scheduleStableCheck(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, 0, Intent(context, StableReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Inexact is fine: a late check only means the counter resets a little later
        am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + STABLE_AFTER_MS, pi)
    }

    /** The phone stayed up: the settings are fine */
    class StableReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Prefs(context).unstableBoots = 0
            Log.i(TAG, "Boot safety: boot is stable")
        }
    }
}
