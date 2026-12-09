package com.suvkernel.suvparts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

/** Release notes are long; the panel shows the start and links to the full page */
private const val NOTES_PREVIEW_CHARS = 1500
private const val FLASH_LOG_LINES = 12
private const val BYTES_PER_MB = 1048576.0

fun updateTab(vm: MainViewModel): LazyListScope.() -> Unit = {
    item {
        val s = snapOf(vm)
        ScreenHeader(stringResource(R.string.tab_update), "installed · build #${s.buildNumber ?: "?"}")
    }
    item { UpdatePanel(vm) }
    item { NotesPanel(vm) }
}

@Composable
private fun Progress(fraction: Float? = null) {
    if (fraction == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = Ink.Lime, trackColor = Ink.Raised)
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
private fun NotesPanel(vm: MainViewModel) {
    val ota by vm.ota.collectAsStateWithLifecycle()
    val release: KernelOta.Release = when (val o = ota) {
        is OtaState.Found -> o.release
        is OtaState.Downloading -> o.release
        is OtaState.Ready -> o.release
        else -> return
    }
    Panel(stringResource(R.string.ota_notes)) {
        // Markdown shown as plain text: headings and bold marks dropped
        val notes = release.notes.replace(Regex("(?m)^#+\\s*"), "").replace("**", "").replace("`", "").trim()
        Hint(if (notes.length > NOTES_PREVIEW_CHARS) notes.take(NOTES_PREVIEW_CHARS) + "…" else notes, Ink.Text)
        Hint(release.pageUrl, Ink.Lime)
    }
}
