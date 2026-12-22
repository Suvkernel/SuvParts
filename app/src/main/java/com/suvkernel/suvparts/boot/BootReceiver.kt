package com.suvkernel.suvparts.boot

import com.suvkernel.suvparts.monitor.BatteryMonitor
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.suvkernel.suvparts.data.ChargeLog
import com.suvkernel.suvparts.data.SmartCharge
import com.suvkernel.suvparts.data.Detect
import com.suvkernel.suvparts.data.SavedSettings
import com.suvkernel.suvparts.data.SettingsGuard
import com.suvkernel.suvparts.data.Prefs
import com.suvkernel.suvparts.jobs.BackgroundJobs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Puts back the settings the user chose; the kernel starts with its own defaults */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED
        ) return

        val prefs = Prefs(context)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // After a switch to another kernel the saved files may mean something else
                if (Detect.check() != Detect.Result.Ok) {
                    Log.w(TAG, "Not Suvkernel, nothing applied")
                    return@launch
                }
                ChargeLog.ensureRunning()
                if (prefs.romChargingOff) SmartCharge.setRomCharging(true)
                BackgroundJobs.sync(context)
                if (prefs.batteryMonitor) BatteryMonitor.start(context)
                val decision = BootSafety.decide(context, prefs)
                if (decision == BootSafety.Decision.AlreadyApplied) return@launch
                // What the kernel booted with, before anything of ours is written
                SavedSettings.bootValues(prefs).takeIf { it.isNotEmpty() }?.let { prefs.bootDefaults = it }
                when (decision) {
                    BootSafety.Decision.AlreadyApplied -> return@launch
                    BootSafety.Decision.Skip -> {
                        Log.w(TAG, "Boot safety is holding the saved settings back")
                        return@launch
                    }
                    BootSafety.Decision.Apply -> Unit
                }
                val took = SavedSettings.apply(prefs)
                Log.i(TAG, "Applied saved settings ($took kernel files)")
                // Other kernel apps apply theirs after boot too; check again once they have
                if (prefs.keepSettings) SettingsGuard.scheduleAfterBoot(context)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "SuvParts"
    }
}
