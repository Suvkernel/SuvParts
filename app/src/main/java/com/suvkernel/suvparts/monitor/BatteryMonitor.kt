package com.suvkernel.suvparts.monitor

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.Prefs
import com.suvkernel.suvparts.ui.MainActivity

/**
 * Battery monitor in the notification shade: live current, power and
 * temperature, and how fast the battery drains with the screen on and off
 * since the last unplug. The numbers come from the fuel gauge (µAh and µA),
 * not from the percent, so they are exact rather than rounded.
 *
 * It only refreshes while the screen is on; with the screen off it waits for
 * the next screen or charger event, so it never wakes the phone by itself.
 */
class BatteryMonitor : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Events and refreshes take turns, so a stretch is never closed twice */
    private val lock = Mutex()
    private lateinit var stats: DrainStats
    private lateinit var bm: BatteryManager
    private var fullUah = 0L
    private var ticking: Job? = null

    private val events = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val action = i.action
            scope.launch {
                lock.withLock {
                    val g = Gauge.read(this@BatteryMonitor)
                    when (action) {
                        Intent.ACTION_POWER_DISCONNECTED -> { stats.reset(g.remainingUah, screenOn()); stats.fine = g.fine }
                        Intent.ACTION_POWER_CONNECTED -> stats.boundary(g.remainingUah, screenOn(), charging = true)
                        else -> stats.boundary(g.remainingUah, screenOn(), charging = charging())
                    }
                    post(g)
                }
                follow()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        stats = DrainStats(this)
        bm = getSystemService(BatteryManager::class.java)
        fullUah = readFullUah()
        val nm = getSystemService(NotificationManager::class.java)
        // Default importance keeps it in the main list instead of the folded silent row; no sound or buzz
        nm.deleteNotificationChannel(OLD_CHANNEL)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.monitor_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                description = getString(R.string.monitor_channel_hint)
            })
        startForeground(ID, build(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        registerReceiver(events, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED)
        })
        scope.launch {
            lock.withLock {
                val g = Gauge.read(this@BatteryMonitor)
                if (!stats.started || !stats.fine && g.fine) stats.reset(g.remainingUah, screenOn())
                else stats.boundary(g.remainingUah, screenOn(), charging())
                stats.fine = g.fine
                post(g)
            }
            follow()
        }
    }

    /** Refreshes while the screen is on; stops with it off, so the phone can sleep */
    private fun follow() {
        ticking?.cancel()
        if (!screenOn()) return
        ticking = scope.launch {
            while (isActive) {
                delay(REFRESH_MS)
                lock.withLock { post(Gauge.read(this@BatteryMonitor)) }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Prefs(this).batteryMonitor) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { unregisterReceiver(events) }
        super.onDestroy()
    }

    private fun screenOn() = getSystemService(PowerManager::class.java).isInteractive
    private fun charging() = sticky()?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)?.let { it != 0 } ?: false
    private fun sticky(): Intent? = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    /** Full-charge capacity from the gauge (saved by the app, which reads it as root) */
    private fun readFullUah(): Long {
        Prefs(this).chargeFullUah.takeIf { it > 0 }?.let { return it }
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (pct > 0) bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) * PERCENT / pct else 0
    }

    private fun post(g: Gauge.Reading) {
        getSystemService(NotificationManager::class.java).notify(ID, build(g))
    }

    private fun build(g: Gauge.Reading?): Notification {
        val lines = if (g == null) null else MonitorText.lines(this, g, stats.totals(g.remainingUah), fullUah,
            charging(), bm.computeChargeTimeRemaining(), shown(this))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_battery)
            .setContentTitle(lines?.title ?: getString(R.string.monitor_title))
            .setContentText(lines?.text)
            .setStyle(Notification.BigTextStyle().bigText(lines?.big))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val CHANNEL = "battery_monitor_live"
        /** The first channel was low importance, which Android folds away */
        private const val OLD_CHANNEL = "battery_monitor"
        private const val ID = 7
        /** While the screen is on; with it off nothing refreshes */
        private const val REFRESH_MS = 3000L
        private const val FULL_NODE = "/sys/class/power_supply/battery/charge_full"
        private const val PERCENT = 100

        /** The items the user left on; read on every refresh, so a change shows within seconds */
        fun shown(context: Context): Set<MonitorText.Item> {
            val hidden = Prefs(context).monitorHidden
            return MonitorText.Item.entries.filter { it.name !in hidden }.toSet()
        }

        fun start(context: Context) {
            context.startForegroundService(Intent(context, BatteryMonitor::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BatteryMonitor::class.java))
        }
    }
}
