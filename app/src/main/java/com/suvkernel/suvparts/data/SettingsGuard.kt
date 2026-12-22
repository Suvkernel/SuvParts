package com.suvkernel.suvparts.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Keeps the settings saved in SuvParts in place when another kernel app,
 * such as Franco Kernel Manager, writes the same files. Whatever writes last
 * wins, and those apps apply their own values a while after boot and again
 * later, so SuvParts checks a few times after boot and then every
 * [BackgroundJobs][com.suvkernel.suvparts.jobs.BackgroundJobs] guard period,
 * and writes back only the files that no longer hold the saved value.
 */
object SettingsGuard {
    private const val TAG = "SuvParts"

    /** Kernel apps that write the same files, by package */
    private val MANAGERS = linkedMapOf(
        "com.franco.kernel" to "Franco Kernel Manager",
        "com.smartpack.kernelmanager" to "SmartPack-Kernel Manager",
        "com.smartpack.kernelmanager.pro" to "SmartPack-Kernel Manager",
        "com.grarak.kerneladiutor" to "Kernel Adiutor",
        "flar2.exkernelmanager" to "EX Kernel Manager",
    )

    /**
     * After boot: other apps apply theirs within seconds to a few minutes of
     * BOOT_COMPLETED, and some apply again after a delay set by the user.
     */
    private val AFTER_BOOT_MS = listOf(45_000L, 180_000L, 600_000L)

    /** Names of the kernel apps installed next to SuvParts */
    fun otherManagers(context: Context): List<String> = MANAGERS.filter { (pkg, _) ->
        runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
    }.values.distinct()

    /**
     * Writes back every saved file that holds another value now. Returns the
     * files put back; empty when all were in place or nothing is saved.
     */
    suspend fun enforce(prefs: Prefs): List<String> {
        // Files a SuvParts per-app rule holds right now are its own change, not another app's
        val perApp = prefs.appRestore.keys
        val saved = prefs.savedNodes.filterKeys { it !in perApp }
        if (saved.isEmpty()) return emptyList()
        val now = SavedSettings.currentValues(saved.keys)
        // A file that can't be read (a LUN this phone lacks) is left alone
        val changed = saved.filter { (path, value) ->
            val v = now[path] ?: return@filter false
            when {
                Knobs.same(v, value) -> false
                // Heat limits lower the max the file shows without touching the saved value: only a raise is another app
                path.endsWith(MAX_FREQ_FILE) -> (v.toLongOrNull() ?: 0) > (value.toLongOrNull() ?: Long.MAX_VALUE)
                else -> true
            }
        }
        if (changed.isEmpty()) return emptyList()
        // Twice, as at boot: a lower max only takes once the min under it has come down
        var ok = emptyMap<String, String>()
        repeat(2) { ok = KernelRepo.writeAll(changed) }
        prefs.guardLastAt = System.currentTimeMillis()
        prefs.guardLastCount = ok.size
        Log.i(TAG, "Put back ${ok.size} saved settings another app had changed: ${ok.keys.joinToString()}")
        return ok.keys.toList()
    }

    /** Runs the check; on a kernel that isn't Suvkernel, or held back by boot safety, it does nothing */
    suspend fun run(prefs: Prefs): List<String> {
        if (!prefs.keepSettings || prefs.safetyTripped) return emptyList()
        if (Detect.check() != Detect.Result.Ok) return emptyList()
        return enforce(prefs)
    }

    /** Called once settings are applied at boot */
    fun scheduleAfterBoot(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        AFTER_BOOT_MS.forEachIndexed { i, delay ->
            val pi = PendingIntent.getBroadcast(context, REQUEST_BASE + i, Intent(context, Receiver::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            // Inexact: a check a little late is fine, and it lets the phone sleep
            am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + delay, pi)
        }
    }

    private const val REQUEST_BASE = 40
    private const val MAX_FREQ_FILE = "scaling_max_freq"

    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pending = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    run(Prefs(context))
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
