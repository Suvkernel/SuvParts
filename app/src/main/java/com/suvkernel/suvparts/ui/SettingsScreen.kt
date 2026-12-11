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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Round button beside the restart button that opens [SettingsScreen] */
@Composable
fun SettingsButton(onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(Ink.Raised).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Settings, stringResource(R.string.settings_title), tint = Ink.Lime)
    }
}

/** Backup files are named by day, so a new one sits beside the old ones */
private const val BACKUP_NAME = "SuvParts-backup-%s.json"
private const val BACKUP_DATE = "yyyy-MM-dd"
private const val BACKUP_MIME = "application/json"

/** The app's own settings: how it looks, and the saved kernel settings as a whole */
@Composable
fun SettingsScreen(vm: MainViewModel, onClose: () -> Unit) {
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
            LanguagePanel()
            KernelDefaultsPanel(vm)
            BackupPanel(vm)
            Box(Modifier.navigationBarsPadding().padding(4.dp))
        }
    }
}

@Composable
private fun KernelDefaultsPanel(vm: MainViewModel) {
    val saved by vm.savedCount.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    Panel(stringResource(R.string.defaults_title), explain(R.string.ex_defaults, R.string.ex_defaults_when)) {
        Hint(pluralStringResource(R.plurals.saved_hint, saved, saved))
        ActionButton(stringResource(R.string.defaults_button), primary = false) { confirm = true }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = Ink.Panel,
            title = { Text(stringResource(R.string.defaults_confirm_title)) },
            text = { Text(stringResource(R.string.defaults_confirm_body)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; vm.restoreKernelDefaults() }) { Text(stringResource(R.string.defaults_button)) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun BackupPanel(vm: MainViewModel) {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME)) { uri ->
        uri?.let(vm::exportSettings)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::readBackup)
    }
    Panel(stringResource(R.string.settings_backup_title), explain(R.string.ex_settings_backup, R.string.ex_settings_backup_when)) {
        Hint(stringResource(R.string.settings_backup_hint))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(stringResource(R.string.settings_backup_save)) {
                save.launch(BACKUP_NAME.format(SimpleDateFormat(BACKUP_DATE, Locale.US).format(Date())))
            }
            ActionButton(stringResource(R.string.settings_backup_restore), primary = false) {
                // Some file managers label JSON as plain text or as nothing
                open.launch(arrayOf(BACKUP_MIME, "text/plain", "application/octet-stream"))
            }
        }
    }
    val pending by vm.pendingBackup.collectAsStateWithLifecycle()
    val b = pending?.second ?: return
    AlertDialog(
        onDismissRequest = vm::cancelImport,
        containerColor = Ink.Panel,
        title = { Text(stringResource(R.string.settings_backup_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Reading(stringResource(R.string.settings_backup_made), DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(Date(b.savedAt)))
                Reading(stringResource(R.string.settings_backup_app), b.appVersion.ifEmpty { "?" })
                Reading(stringResource(R.string.settings_backup_kernel), b.kernel.ifEmpty { "?" })
                Reading(stringResource(R.string.settings_backup_files), "${b.kernelFiles}")
                Hint(stringResource(R.string.settings_backup_confirm_body))
            }
        },
        confirmButton = { TextButton(onClick = vm::importSettings) { Text(stringResource(R.string.settings_backup_apply)) } },
        dismissButton = { TextButton(onClick = vm::cancelImport) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Languages the app is translated into; "" follows the phone */
private val APP_LANGUAGES = listOf("", "en", "ru", "zh-CN")

/** The app's own language, set through Android's per-app language setting */
@Composable
private fun LanguagePanel() {
    val context = LocalContext.current
    val lm = remember { context.getSystemService(android.app.LocaleManager::class.java) }
    var current by remember { mutableStateOf(lm.applicationLocales.get(0)?.toLanguageTag().orEmpty()) }
    val names = mapOf(
        "" to stringResource(R.string.lang_system),
        "en" to "English",
        "ru" to "Русский",
        "zh-CN" to "简体中文",
    )
    Panel(stringResource(R.string.lang_title)) {
        Chips(APP_LANGUAGES, current.takeIf { it in APP_LANGUAGES } ?: "", { names.getValue(it) }) { tag ->
            current = tag
            // Android restarts the screen in the new language
            lm.applicationLocales = if (tag.isEmpty()) android.os.LocaleList.getEmptyLocaleList()
                else android.os.LocaleList.forLanguageTags(tag)
        }
    }
}
