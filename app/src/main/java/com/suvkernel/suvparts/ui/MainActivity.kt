package com.suvkernel.suvparts.ui

import com.suvkernel.suvparts.data.Prefs
import com.suvkernel.suvparts.jobs.BackgroundJobs
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.isSystemInDarkTheme
import android.graphics.Color as AndroidColor
import androidx.activity.SystemBarStyle
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    companion object {
        /** Set by an update notification: open on the Update tab */
        const val EXTRA_OPEN_UPDATES = "open_updates"
        /** Read and cleared by the main screen */
        val openUpdates = MutableStateFlow(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATES, false)) openUpdates.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATES, false)) openUpdates.value = true
        BackgroundJobs.sync(this)
        // Before the first frame, so it never flashes the wrong look
        Look.load(Prefs(this))
        setContent {
            val look by Look.state.collectAsState()
            val dark = when (look.mode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Dark -> true
                ThemeMode.Light -> false
            }
            // Status and navigation bar icons follow the chosen look, not the phone's
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
            }
            SuvPartsTheme(look.mode, look.materialYou) { MainScreen() }
        }
    }
}
