package com.suvkernel.suvparts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.Prefs

/** Round button beside the restart button that opens [SettingsScreen] */
@Composable
fun SettingsButton(onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(Ink.Raised).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Settings, stringResource(R.string.settings_title), tint = Ink.Lime)
    }
}

/** The app's own settings: how it looks */
@Composable
fun SettingsScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val prefs = Prefs(LocalContext.current).let { remember { it } }
    val look by Look.state.collectAsState()
    Column(Modifier.fillMaxSize().background(Ink.Bg).statusBarsPadding()) {
        ToolHeader(stringResource(R.string.settings_title), null, onClose)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel(stringResource(R.string.look_title)) {
                Text(stringResource(R.string.look_theme), style = MaterialTheme.typography.bodyLarge)
                val names = mapOf(
                    ThemeMode.System to stringResource(R.string.look_system),
                    ThemeMode.Dark to stringResource(R.string.look_dark),
                    ThemeMode.Light to stringResource(R.string.look_light),
                )
                Chips(ThemeMode.entries, look.mode, { names.getValue(it) }) { Look.setMode(prefs, it) }
                SwitchRow(stringResource(R.string.look_you),
                    stringResource(if (look.materialYou) R.string.look_you_on else R.string.look_you_off),
                    checked = look.materialYou, onChange = { Look.setMaterialYou(prefs, it) })
            }
        }
    }
}
