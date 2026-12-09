package com.suvkernel.suvparts.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Prefs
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
                prefs.dcThreshold?.let { KernelRepo.setDcThreshold(it) }
                prefs.dcDimming?.let { KernelRepo.setDcDimming(it) }
                prefs.chargeLimit?.let { KernelRepo.setChargeLimit(it) }
                Log.i(TAG, "Applied saved settings")
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "SuvParts"
    }
}
