package com.suvkernel.suvparts.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import java.text.DateFormat
import java.util.Date
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.ota.KernelOta

private const val FLASH_LOG_LINES = 12
private const val BYTES_PER_MB = 1048576.0

fun updateTab(vm: MainViewModel): LazyListScope.() -> Unit = {
    item {
        val s = snapOf(vm)
        ScreenHeader(stringResource(R.string.tab_update), "installed · build #${s.buildNumber ?: "?"}")
    }
    item { UpdatePanel(vm) }
    item { ZipFlashPanel(vm) }
    item { AppUpdatePanel(vm) }
    item { AlertsPanel(vm) }
    item { BackupPanel(vm) }
    item { SectionLabel(1, stringResource(R.string.sec_changelog)) }
    item { ChangelogPanel(vm) }
}

@Composable
private fun Progress(fraction: Float? = null) {
    if (fraction == null) {
        SweepBar()
    } else {
        Meter(fraction)
    }
}

@Composable
private fun UpdatePanel(vm: MainViewModel) {
    val ota by vm.ota.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }

    Panel(stringResource(R.string.ota_title), explain(R.string.ex_ota, R.string.ex_ota_when), accent = ota is OtaState.Ready) {
        when (val o = ota) {
            OtaState.Idle -> {
                Hint(stringResource(R.string.ota_hint))
                ActionButton(stringResource(R.string.ota_check), onClick = vm::checkOta)
            }
            OtaState.Checking -> {
                Hint(stringResource(R.string.ota_checking))
                Progress()
            }
            is OtaState.Failed -> {
                Hint(o.message, Ink.Coral)
                ActionButton(stringResource(R.string.retry), onClick = vm::checkOta)
            }
            is OtaState.Found -> {
                Tag(when {
                    o.newer -> stringResource(R.string.ota_tag_new)
                    o.older -> stringResource(R.string.ota_tag_ahead)
                    else -> stringResource(R.string.ota_tag_current)
                }, if (o.newer) Ink.Lime else Ink.Sky)
                Text(o.release.title, fontSize = 18.sp)
                if (o.release.crossLine) {
                    Hint(stringResource(R.string.ota_cross_line, o.release.from?.label.orEmpty(), o.release.to?.label.orEmpty()), Ink.Text)
                }
                Reading(stringResource(R.string.ota_size), fmt("%.1f MB", o.release.zipBytes / BYTES_PER_MB))
                if (o.newer) {
                    ActionButton(stringResource(R.string.ota_download, o.release.build)) { vm.downloadOta(o.release) }
                } else {
                    Hint(stringResource(if (o.older) R.string.ota_installed_newer else R.string.ota_up_to_date))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(stringResource(R.string.ota_check), primary = false, onClick = vm::checkOta)
                        // Only the same build can be put back; an older one is a downgrade
                        if (!o.older) ActionButton(stringResource(R.string.ota_reinstall), primary = false) {
                            vm.downloadOta(o.release)
                        }
                    }
                }
            }
            is OtaState.Downloading -> {
                Reading(stringResource(R.string.ota_downloading_label), fmt("%d%%", (o.progress * 100).toInt()), Ink.Lime)
                Progress(o.progress)
                ActionButton(stringResource(R.string.cancel), primary = false, onClick = vm::cancelOta)
            }
            is OtaState.Ready -> {
                Tag(stringResource(R.string.ota_tag_verified))
                Hint(stringResource(R.string.ota_ready, o.release.build), Ink.Text)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(stringResource(R.string.ota_flash)) { confirm = true }
                    ActionButton(stringResource(R.string.cancel), primary = false, onClick = vm::cancelOta)
                }
                if (confirm) {
                    AlertDialog(
                        onDismissRequest = { confirm = false },
                        containerColor = Ink.Panel,
                        title = { Text(stringResource(R.string.ota_flash_confirm_title, o.release.build)) },
                        text = { Text(stringResource(R.string.ota_flash_confirm_body)) },
                        confirmButton = {
                            TextButton(onClick = { confirm = false; vm.flashOta(o.release, o.zip) }) {
                                Text(stringResource(R.string.ota_flash))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) }
                        },
                    )
                }
            }
            is OtaState.Flashing -> {
                Hint(stringResource(R.string.ota_flashing), Ink.Amber)
                Progress()
            }
            is OtaState.Flashed -> {
                if (o.ok) Tag(stringResource(R.string.ota_tag_flashed)) else Tag(stringResource(R.string.ota_tag_failed), Ink.Coral)
                Hint(if (o.ok) stringResource(R.string.ota_flashed, o.release.build) else stringResource(R.string.ota_flash_failed),
                    if (o.ok) Ink.Text else Ink.Coral)
                Text(o.log.takeLast(FLASH_LOG_LINES).joinToString("\n"), fontFamily = Mono, fontSize = 11.sp, color = Ink.Muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (o.ok) ActionButton(stringResource(R.string.ota_reboot), onClick = vm::reboot)
                    ActionButton(stringResource(R.string.ota_done), primary = false, onClick = vm::cancelOta)
                }
            }
        }
    }
}

@Composable
private fun AppUpdatePanel(vm: MainViewModel) {
    val state by vm.appOta.collectAsStateWithLifecycle()
    Panel(stringResource(R.string.app_ota_title), explain(R.string.ex_app_ota, R.string.ex_app_ota_when),
        accent = (state as? AppOtaState.Found)?.newer == true) {
        when (val o = state) {
            AppOtaState.Idle -> {
                Hint(stringResource(R.string.app_ota_hint))
                ActionButton(stringResource(R.string.ota_check), onClick = vm::checkAppOta)
            }
            AppOtaState.Checking -> {
                Hint(stringResource(R.string.ota_checking))
                Progress()
            }
            is AppOtaState.Failed -> {
                Hint(o.message, Ink.Coral)
                ActionButton(stringResource(R.string.retry), onClick = vm::checkAppOta)
            }
            is AppOtaState.Found -> {
                Tag(stringResource(if (o.newer) R.string.ota_tag_new else R.string.ota_tag_current), if (o.newer) Ink.Lime else Ink.Sky)
                Text(o.release.title, fontSize = 18.sp)
                Reading(stringResource(R.string.app_ota_installed), o.installed)
                Reading(stringResource(R.string.ota_size), fmt("%.1f MB", o.release.apk.bytes / BYTES_PER_MB))
                if (o.newer) {
                    ActionButton(stringResource(R.string.app_ota_update, o.release.version)) { vm.updateApp(o.release) }
                } else {
                    Hint(stringResource(R.string.ota_up_to_date))
                    ActionButton(stringResource(R.string.ota_check), primary = false, onClick = vm::checkAppOta)
                }
            }
            is AppOtaState.Downloading -> {
                Reading(stringResource(R.string.ota_downloading_label), fmt("%d%%", (o.progress * 100).toInt()), Ink.Lime)
                Progress(o.progress)
                ActionButton(stringResource(R.string.cancel), primary = false, onClick = vm::cancelAppOta)
            }
            is AppOtaState.Installing -> {
                Hint(stringResource(R.string.app_ota_installing, o.release.version), Ink.Amber)
                Progress()
            }
        }
    }
}

@Composable
private fun AlertsPanel(vm: MainViewModel) {
    val on by vm.updateAlerts.collectAsStateWithLifecycle()
    Panel(stringResource(R.string.alerts_title), explain(R.string.ex_alerts, R.string.ex_alerts_when, R.string.ex_alerts_default)) {
        SwitchRow(stringResource(R.string.alerts_switch), stringResource(R.string.alerts_hint), on, onChange = vm::setUpdateAlerts)
    }
}

/** Each release's notes are cut here in the list; the full text is on GitHub */
private const val ENTRY_PREVIEW_CHARS = 600

/** zip files, and the generic type some file managers report for them */
private val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")

@Composable
private fun ZipFlashPanel(vm: MainViewModel) {
    val z by vm.zip.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::pickZip) }
    Panel(stringResource(R.string.zip_title), explain(R.string.ex_zip, R.string.ex_zip_when), accent = z is ZipState.Ready) {
        when (val s = z) {
            ZipState.Idle -> {
                Hint(stringResource(R.string.zip_hint))
                ActionButton(stringResource(R.string.zip_pick), primary = false) { pick.launch(ZIP_TYPES) }
            }
            ZipState.Reading -> {
                Hint(stringResource(R.string.zip_reading))
                Progress()
            }
            is ZipState.Failed -> {
                Hint(s.message, Ink.Coral)
                ActionButton(stringResource(R.string.zip_pick), primary = false) { pick.launch(ZIP_TYPES) }
            }
            is ZipState.Ready -> {
                val i = s.info
                Tag(stringResource(if (i.suvkernel) R.string.zip_tag_suvkernel else R.string.zip_tag_other),
                    if (i.suvkernel) Ink.Lime else Ink.Sky)
                Text(i.kernel ?: i.name, fontSize = 18.sp)
                Reading(stringResource(R.string.zip_file), i.name)
                Reading(stringResource(R.string.ota_size), fmt("%.1f MB", i.bytes / BYTES_PER_MB))
                if (i.devices.isNotEmpty()) Reading(stringResource(R.string.zip_devices), i.devices.distinct().joinToString(", "))
                if (!i.fitsPhone) Hint(stringResource(if (i.deviceCheck) R.string.zip_wrong_device_blocked
                    else R.string.zip_wrong_device), Ink.Coral)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(stringResource(R.string.ota_flash), enabled = i.fitsPhone || !i.deviceCheck) { confirm = true }
                    ActionButton(stringResource(R.string.cancel), primary = false, onClick = vm::clearZip)
                }
                if (confirm) {
                    AlertDialog(
                        onDismissRequest = { confirm = false },
                        containerColor = Ink.Panel,
                        title = { Text(stringResource(R.string.zip_confirm_title, i.kernel ?: i.name)) },
                        text = { Text(stringResource(if (i.suvkernel) R.string.zip_confirm_body else R.string.zip_confirm_body_other)) },
                        confirmButton = {
                            TextButton(onClick = { confirm = false; vm.flashZip() }) { Text(stringResource(R.string.ota_flash)) }
                        },
                        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
                    )
                }
            }
            is ZipState.Flashing -> {
                Hint(stringResource(R.string.ota_flashing), Ink.Amber)
                Progress()
            }
            is ZipState.Flashed -> {
                if (s.ok) Tag(stringResource(R.string.ota_tag_flashed)) else Tag(stringResource(R.string.ota_tag_failed), Ink.Coral)
                Hint(stringResource(if (s.ok) R.string.zip_flashed else R.string.ota_flash_failed), if (s.ok) Ink.Text else Ink.Coral)
                Text(s.log.takeLast(FLASH_LOG_LINES).joinToString("\n"), fontFamily = Mono, fontSize = 11.sp, color = Ink.Muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.ok) ActionButton(stringResource(R.string.ota_reboot), onClick = vm::reboot)
                    ActionButton(stringResource(R.string.ota_done), primary = false, onClick = vm::clearZip)
                }
            }
        }
    }
}

@Composable
private fun BackupPanel(vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.loadBackup() }
    val b by vm.backup.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    Panel(stringResource(R.string.backup_title), explain(R.string.ex_backup, R.string.ex_backup_when), accent = b.restored) {
        val info = b.info
        when {
            !b.loaded -> Progress()
            info == null -> Hint(stringResource(R.string.backup_none))
            else -> {
                Reading(stringResource(R.string.backup_kernel), info.label, Ink.Lime)
                Reading(stringResource(R.string.backup_when), DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(Date(info.savedAt)))
            }
        }
        if (b.busy) Progress()
        if (b.restored) {
            Tag(stringResource(R.string.backup_restored_tag))
            Hint(stringResource(R.string.backup_restored), Ink.Text)
            ActionButton(stringResource(R.string.ota_reboot), onClick = vm::reboot)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(stringResource(R.string.backup_now), primary = false, enabled = !b.busy, onClick = vm::backupNow)
                if (info != null) ActionButton(stringResource(R.string.backup_restore), primary = false, enabled = !b.busy) {
                    confirm = true
                }
            }
        }
        if (confirm && info != null) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                containerColor = Ink.Panel,
                title = { Text(stringResource(R.string.backup_confirm_title, info.label)) },
                text = { Text(stringResource(R.string.backup_confirm_body)) },
                confirmButton = {
                    TextButton(onClick = { confirm = false; vm.restoreBackup() }) { Text(stringResource(R.string.backup_restore)) }
                },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

@Composable
private fun ChangelogPanel(vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.loadHistory() }
    val history by vm.history.collectAsStateWithLifecycle()
    val failed by vm.historyFailed.collectAsStateWithLifecycle()
    val installed = snapOf(vm).buildNumber
    val list = history
    when {
        failed -> Panel { Hint(stringResource(R.string.changelog_failed), Ink.Coral); ActionButton(stringResource(R.string.retry), onClick = vm::loadHistory) }
        list == null -> Panel { Progress() }
        else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.forEach { e -> ChangelogEntry(e, installed) }
        }
    }
}

@Composable
private fun ChangelogEntry(e: KernelOta.Entry, installed: Int?) {
    var open by rememberSaveable(e.pageUrl) { mutableStateOf(false) }
    val running = !e.crossLine && e.build != null && e.build == installed
    val newer = e.crossLine || e.build != null && installed != null && e.build > installed
    Panel(accent = running || newer) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            e.build?.let { Tag("#$it", Ink.Text) }
            if (running) Tag(stringResource(R.string.changelog_running), Ink.Lime)
            if (newer) Tag(stringResource(R.string.changelog_newer), Ink.Amber)
            Tag(e.publishedAt, Ink.Muted)
        }
        Text(e.title, fontSize = 16.sp)
        // Markdown shown as plain text: headings and bold marks dropped
        val notes = e.notes.replace(Regex("(?m)^#+\\s*"), "").replace("**", "").replace("`", "").trim()
        if (notes.isNotEmpty()) {
            val long = notes.length > ENTRY_PREVIEW_CHARS
            Hint(if (open || !long) notes else notes.take(ENTRY_PREVIEW_CHARS) + "…", Ink.Text,
                Modifier.clickable(enabled = long) { open = !open })
            if (long) Hint(stringResource(if (open) R.string.changelog_less else R.string.changelog_more), Ink.Lime,
                Modifier.clickable { open = !open })
        }
    }
}
