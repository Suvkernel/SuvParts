package com.suvkernel.suvparts.apps

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityEvent
import com.suvkernel.suvparts.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Learns which app is on screen from window changes, the only way Android
 * tells an app this without polling. Reads nothing inside other apps' windows.
 */
class AppWatcher : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Only the newest app matters; older ones still queued are dropped */
    private val changes = Channel<String>(Channel.CONFLATED)
    private lateinit var prefs: Prefs
    private var current: String? = null

    override fun onServiceConnected() {
        prefs = Prefs(this)
        scope.launch {
            // A previous run may have died while a rule was on
            PerApp.restore(prefs)
            for (pkg in changes) onApp(pkg)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        // Only real activities count; the notification shade, dialogs and the keyboard do not
        if (pkg in OVERLAY_PACKAGES || !isActivity(pkg, cls)) return
        changes.trySend(pkg)
    }

    /**
     * An activity of an app this one can see is checked; for one it can't see
     * (Android hides most packages), a class outside android.* counts, since
     * views and dialogs of the framework are what this filter is for.
     */
    private fun isActivity(pkg: String, cls: String): Boolean = runCatching {
        packageManager.getActivityInfo(ComponentName(pkg, cls), PackageManager.ComponentInfoFlags.of(0))
    }.isSuccess || (!cls.startsWith("android.") && !isVisible(pkg))

    private fun isVisible(pkg: String) = runCatching {
        packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
    }.isSuccess

    private companion object {
        /** Windows over an app that do not mean the user left it */
        val OVERLAY_PACKAGES = setOf("com.android.systemui")
    }

    private suspend fun onApp(pkg: String) {
        if (pkg == current) return
        current = pkg
        val rule = PerApp.rules(prefs)[pkg]
        if (rule != null && !rule.isEmpty) PerApp.enter(prefs, rule) else PerApp.restore(prefs)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (::prefs.isInitialized) {
            scope.launch { PerApp.restore(prefs) }.invokeOnCompletion { scope.cancel() }
        } else {
            scope.cancel()
        }
        super.onDestroy()
    }
}
