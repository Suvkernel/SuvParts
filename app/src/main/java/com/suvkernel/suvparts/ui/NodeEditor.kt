package com.suvkernel.suvparts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R

private const val VALUE_PREVIEW_LINES = 3

/** Lists Suvkernel's kernel files with their values; any of them can be changed by hand */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeEditor(vm: MainViewModel, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { vm.loadNodes() }
    val nodes by vm.nodes.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var customPath by rememberSaveable { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nodes_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, null) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Hint(stringResource(R.string.nodes_custom_hint))
                        OutlinedTextField(
                            value = customPath, onValueChange = { customPath = it.trim() },
                            label = { Text(stringResource(R.string.nodes_custom_path)) },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            enabled = customPath.startsWith("/"),
                            onClick = { vm.loadNodes(customPath); editing = customPath },
                        ) { Text(stringResource(R.string.nodes_open_path)) }
                    }
                }
            }
            items(nodes, key = { it.path }) { n ->
                Card(Modifier.fillMaxWidth().clickable { editing = n.path }) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(n.path, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f))
                            if (n.saved) Icon(Icons.Outlined.PushPin, stringResource(R.string.nodes_saved),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                        Text(n.value ?: stringResource(R.string.nodes_unreadable),
                            fontFamily = FontFamily.Monospace, maxLines = VALUE_PREVIEW_LINES,
                            overflow = TextOverflow.Ellipsis,
                            color = if (n.value == null) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }

    editing?.let { path ->
        val node = nodes.firstOrNull { it.path == path }
        EditDialog(
            path = path,
            current = node?.value.orEmpty(),
            saved = node?.saved == true,
            editable = vm.isEditable(path),
            onDismiss = { editing = null },
            onWrite = { value, keep -> vm.writeNode(path, value, keep); editing = null },
            onForget = { vm.forgetNode(path); editing = null },
        )
    }
}

@Composable
private fun EditDialog(path: String, current: String, saved: Boolean, editable: Boolean,
                       onDismiss: () -> Unit, onWrite: (String, Boolean) -> Unit, onForget: () -> Unit) {
    // Bracketed choices like "none [mq-deadline] kyber" are written without the brackets
    var value by rememberSaveable(path) {
        mutableStateOf(Regex("\\[([^\\]]+)]").find(current)?.groupValues?.get(1) ?: current.lineSequence().firstOrNull().orEmpty())
    }
    var keep by rememberSaveable(path) { mutableStateOf(saved) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(path.substringAfterLast('/')) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(path, style = MaterialTheme.typography.labelSmall)
                Text(current.ifEmpty { "-" }, fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall)
                if (editable) {
                    OutlinedTextField(value = value, onValueChange = { value = it },
                        label = { Text(stringResource(R.string.nodes_new_value)) }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { keep = !keep }) {
                        Checkbox(checked = keep, onCheckedChange = { keep = it })
                        Text(stringResource(R.string.nodes_keep))
                    }
                } else {
                    Hint(stringResource(R.string.nodes_read_only))
                }
            }
        },
        confirmButton = {
            if (editable) TextButton(onClick = { onWrite(value.trim(), keep) }) {
                Text(stringResource(R.string.nodes_write))
            }
        },
        dismissButton = {
            Row {
                if (saved) TextButton(onClick = onForget) { Text(stringResource(R.string.nodes_forget)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
