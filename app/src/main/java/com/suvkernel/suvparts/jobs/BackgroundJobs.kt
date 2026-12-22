package com.suvkernel.suvparts.jobs

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Notification
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.Prefs
import com.suvkernel.suvparts.data.SettingsGuard
import com.suvkernel.suvparts.data.ZramWriteback
import com.suvkernel.suvparts.ota.AppOta
import com.suvkernel.suvparts.ota.KernelOta
import com.suvkernel.suvparts.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Work Android runs when it suits the battery: the daily check for new
 * releases, and zram writeback, which only runs while charging and idle.
 */
class BackgroundJobs : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val prefs = Prefs(this)
        running[params.jobId] = scope.launch {
            try {
                when (params.jobId) {
                    JOB_UPDATES -> if (prefs.updateAlerts) checkUpdates(this@BackgroundJobs, prefs)
                    JOB_WRITEBACK -> if (prefs.zramWriteback) writeback(prefs)
                    JOB_GUARD -> SettingsGuard.run(prefs)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Job ${params.jobId} failed: ${e.message}")
            } finally {
                running.remove(params.jobId)
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        // Periodic jobs come back on their own schedule
        return false
    }

    private suspend fun writeback(prefs: Prefs) {
        val mb = ZramWriteback.run(prefs.writebackBudgetMb) ?: return
        prefs.lastWritebackAt = System.currentTimeMillis()
        prefs.lastWritebackMb = mb
        Log.i(TAG, "zram writeback moved $mb MB to storage")
    }

    companion object {
        private const val TAG = "SuvParts"
        const val JOB_UPDATES = 1
        const val JOB_WRITEBACK = 2
        const val JOB_GUARD = 3
        /** The shortest period Android allows; each run only reads the saved files */
        private val GUARD_PERIOD_MS = TimeUnit.MINUTES.toMillis(15)
        private const val CHANNEL = "updates"
        private const val NOTE_KERNEL = 10
        private const val NOTE_APP = 11
        /** Releases come out days apart; once a day is plenty */
        private val UPDATE_PERIOD_MS = TimeUnit.DAYS.toMillis(1)
        /** One writeback a day; each is bounded by the budget */
        private val WRITEBACK_PERIOD_MS = TimeUnit.DAYS.toMillis(1)

        /** Brings both jobs in line with the settings; call at app start, at boot and when a setting changes */
        fun sync(context: Context) {
            val prefs = Prefs(context)
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            val service = ComponentName(context, BackgroundJobs::class.java)
            fun keep(id: Int, on: Boolean, build: JobInfo.Builder.() -> Unit) {
                val scheduled = js.getPendingJob(id) != null
                // A refused job must never take the app or the boot receiver down with it
                runCatching {
                    when {
                        on && !scheduled -> js.schedule(JobInfo.Builder(id, service).setPersisted(true).apply(build).build())
                        !on && scheduled -> js.cancel(id)
                    }
                }.onFailure { Log.w(TAG, "Could not schedule job $id: ${it.message}") }
            }
            keep(JOB_UPDATES, prefs.updateAlerts) {
                setPeriodic(UPDATE_PERIOD_MS)
                setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                setRequiresBatteryNotLow(true)
            }
            keep(JOB_GUARD, prefs.keepSettings) {
                setPeriodic(GUARD_PERIOD_MS)
            }
            keep(JOB_WRITEBACK, prefs.zramWriteback) {
                setPeriodic(WRITEBACK_PERIOD_MS)
                // On the charger and unused, so the writes cost no battery and nobody waits on them
                setRequiresCharging(true)
                setRequiresDeviceIdle(true)
            }
        }

        /** The running kernel's build number, from "#116 SMP …" in /proc/version */
        private fun runningBuild(): Int? = runCatching {
            Regex("#(\\d+)").find(File("/proc/version").readText())?.groupValues?.get(1)?.toInt()
        }.getOrNull()

        suspend fun checkUpdates(context: Context, prefs: Prefs) {
            runCatching { KernelOta.latest() }.getOrNull()?.let { r ->
                val running = runningBuild()
                if ((r.crossLine || running != null && r.build > running) && r.build != prefs.alertedKernel) {
                    notify(context, NOTE_KERNEL, context.getString(R.string.alert_kernel_title, r.build), r.title)
                    prefs.alertedKernel = r.build
                }
            }
            runCatching { AppOta.latest() }.getOrNull()?.let { r ->
                if (AppOta.isNewer(r.version, AppOta.installedVersion(context)) && r.version != prefs.alertedApp) {
                    notify(context, NOTE_APP, context.getString(R.string.alert_app_title, r.version), r.title)
                    prefs.alertedApp = r.version
                }
            }
        }

        private fun notify(context: Context, id: Int, title: String, text: String) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.alert_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
            val open = PendingIntent.getActivity(context, id,
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_UPDATES, true),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(id, Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_update)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build())
        }
    }
}
