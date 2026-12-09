package com.suvkernel.suvparts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.ota.KernelOta

/** Release notes are long; the card shows the start and links to the full page */
private const val NOTES_PREVIEW_CHARS = 1500
private const val FLASH_LOG_LINES = 12
private const val BYTES_PER_MB = 1048576.0

fun updateTab(vm: MainViewModel): LazyListScope.() -> Unit = {
    item { UpdateCard(vm) }
    item { NotesCard(vm) }
}

@Composable
private fun UpdateCard(vm: MainViewModel) {
    val ota by vm.ota.collectAsStateWithLifecycle()
    val snap by vm.snap.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }

    SectionCard(Icons.Outlined.SystemUpdate, stringResource(R.string.ota_title)) {
        InfoRow(stringResource(R.string.ota_installed), snap.buildNumber?.let { "#$it" } ?: "-")
        when (val o = ota) {
            OtaState.Idle -> {
                Hint(stringResource(R.string.ota_hint))
                Button(onClick = vm::checkOta) { Text(stringResource(R.string.ota_check)) }
            }
            OtaState.Checking -> {
                Hint(stringResource(R.string.ota_checking))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            is OtaState.Failed -> {
                Text(o.message, color = MaterialTheme.colorScheme.error)
                Button(onClick = vm::checkOta) { Text(stringResource(R.string.retry)) }
            }
            is OtaState.Found -> {
                InfoRow(stringResource(R.string.ota_latest), o.release.title)
                InfoRow(stringResource(R.string.ota_size), fmt("%.1f MB", o.release.zipBytes / BYTES_PER_MB))
                if (o.newer) {
                    Button(onClick = { vm.downloadOta(o.release) }) {
                        Text(stringResource(R.string.ota_download, o.release.build))
                    }
                } else {
                    Hint(stringResource(if (o.older) R.string.ota_installed_newer else R.string.ota_up_to_date))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = vm::checkOta) { Text(stringResource(R.string.ota_check)) }
                        // Only the same build can be put back; an older one is a downgrade
                        if (!o.older) OutlinedButton(onClick = { vm.downloadOta(o.release) }) {
                            Text(stringResource(R.string.ota_reinstall))
                        }
                    }
                }
            }
            is OtaState.Downloading -> {
                Hint(stringResource(R.string.ota_downloading, (o.progress * 100).toInt()))
                LinearProgressIndicator(progress = { o.progress }, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = vm::cancelOta) { Text(stringResource(R.string.cancel)) }
            }
            is OtaState.Ready -> {
                Hint(stringResource(R.string.ota_ready, o.release.build))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { confirm = true }) { Text(stringResource(R.string.ota_flash)) }
                    OutlinedButton(onClick = vm::cancelOta) { Text(stringResource(R.string.cancel)) }
                }
                if (confirm) {
                    AlertDialog(
                        onDismissRequest = { confirm = false },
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
                Hint(stringResource(R.string.ota_flashing))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            is OtaState.Flashed -> {
                if (o.ok) {
                    Text(stringResource(R.string.ota_flashed, o.release.build),
                        color = MaterialTheme.colorScheme.primary)
                } else {
                    Text(stringResource(R.string.ota_flash_failed), color = MaterialTheme.colorScheme.error)
                }
                Text(o.log.takeLast(FLASH_LOG_LINES).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (o.ok) Button(onClick = vm::reboot) { Text(stringResource(R.string.ota_reboot)) }
                    OutlinedButton(onClick = vm::cancelOta) { Text(stringResource(R.string.ota_done)) }
                }
            }
        }
    }
}

@Composable
private fun NotesCard(vm: MainViewModel) {
    val ota by vm.ota.collectAsStateWithLifecycle()
    val release: KernelOta.Release = when (val o = ota) {
        is OtaState.Found -> o.release
        is OtaState.Downloading -> o.release
        is OtaState.Ready -> o.release
        else -> return
    }
    SectionCard(Icons.Outlined.Notes, stringResource(R.string.ota_notes)) {
        val notes = release.notes.replace(Regex("(?m)^#+\\s*"), "").trim()
        Text(if (notes.length > NOTES_PREVIEW_CHARS) notes.take(NOTES_PREVIEW_CHARS) + "…" else notes,
            style = MaterialTheme.typography.bodySmall)
        Hint(release.pageUrl)
    }
}
