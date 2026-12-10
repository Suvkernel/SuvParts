package com.suvkernel.suvparts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.SysBrowser

/** How far down the value of a file shows in a list row */
private const val ROW_VALUE_LINES = 2
/** Longest value shown in the sheet before it scrolls */
private val SHEET_VALUE_MAX_HEIGHT = 180.dp

private enum class FilesMode(val label: Int) { Suvkernel(R.string.files_mode_known), Browse(R.string.files_mode_browse) }

/** What a known kernel file is about, for the headings of the Suvkernel list */
private enum class FileGroup(val label: Int) {
    Saved(R.string.files_group_saved), Display(R.string.files_group_display), Cpu(R.string.files_group_cpu),
    Gpu(R.string.files_group_gpu), Memory(R.string.files_group_memory), Storage(R.string.files_group_storage),
    Network(R.string.files_group_network), Power(R.string.files_group_power), Other(R.string.files_group_other),
}

private fun groupOf(path: String): FileGroup = when {
    "dc_" in path || "/panel" in path || "display" in path -> FileGroup.Display
    path.startsWith("/sys/devices/system/cpu") || "/sched_" in path -> FileGroup.Cpu
    "kgsl" in path -> FileGroup.Gpu
    path.startsWith("/proc/sys/vm") || "zram" in path || "/mm/" in path || "lru_gen" in path -> FileGroup.Memory
    path.startsWith("/sys/block") || "/queue/" in path -> FileGroup.Storage
    path.startsWith("/proc/sys/net") -> FileGroup.Network
    "power_supply" in path || "charg" in path || "thermal" in path -> FileGroup.Power
    else -> FileGroup.Other
}

/** Places to jump to in Browse */
private val PLACES = listOf(
    "CPU" to "/sys/devices/system/cpu/cpufreq",
    "GPU" to "/sys/class/kgsl/kgsl-3d0",
    "Battery" to "/sys/class/power_supply/battery",
    "Thermal" to "/sys/class/thermal",
    "VM" to "/proc/sys/vm",
    "Kernel" to "/proc/sys/kernel",
    "Block" to "/sys/block",
    "Modules" to "/sys/module",
)

/** Suvkernel's kernel files by topic, and a browser for any folder of /sys and /proc/sys */
@Composable
fun NodeEditor(vm: MainViewModel, onClose: () -> Unit) {
    var mode by rememberSaveable { mutableStateOf(FilesMode.Suvkernel) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var editingWritable by rememberSaveable { mutableStateOf(true) }
    val folder by vm.folder.collectAsStateWithLifecycle()
    val nodes by vm.nodes.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadNodes() }
    LaunchedEffect(mode) { if (mode == FilesMode.Browse && folder.entries == null) vm.openFolder(folder.path) }

    val atRoot = folder.path in SysBrowser.ROOTS
    // Back goes up a folder first, then leaves
    BackHandler {
        if (mode == FilesMode.Browse && !atRoot) vm.openFolder(folder.path.substringBeforeLast('/')) else onClose()
    }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.messageShown() } }
    val open: (String, Boolean) -> Unit = { p, w -> editing = p; editingWritable = w }

    Box(Modifier.fillMaxSize().background(Ink.Bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            val savedCount = nodes.count { it.saved }
            ToolHeader(
                stringResource(R.string.nodes_title),
                if (mode == FilesMode.Suvkernel) stringResource(R.string.files_sub_known, nodes.size, savedCount)
                else folder.path,
                onBack = onClose,
            )
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = TOOL_GAP) {
                Segmented(FilesMode.entries, mode, { stringResource(it.label) }, { mode = it; query = "" })
                SearchField(query, { query = it },
                    stringResource(if (mode == FilesMode.Suvkernel) R.string.files_search else R.string.files_search_folder))
            }
            when (mode) {
                FilesMode.Suvkernel -> KnownList(nodes, query, open)
                FilesMode.Browse -> BrowseList(vm, folder, query, onPath = { p ->
                    query = ""
                    vm.openFolder(p)
                }, open)
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    editing?.let { path ->
        val node = nodes.firstOrNull { it.path == path }
        FileSheet(vm, path, saved = node?.saved == true,
            writable = vm.isEditable(path) && editingWritable, onDismiss = { editing = null })
    }
}

@Composable
private fun KnownList(nodes: List<NodeValue>, query: String, open: (String, Boolean) -> Unit) {
    val shown = nodes.filter { query.isBlank() || it.path.contains(query, true) || it.value.orEmpty().contains(query, true) }
    val groups = shown.groupBy { if (it.saved) FileGroup.Saved else groupOf(it.path) }.toSortedMap()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = TOOL_GAP) {
        if (nodes.isEmpty()) item { Loader(stringResource(R.string.loading_files)) }
        var index = 1
        groups.forEach { (group, list) ->
            val i = index++
            item(key = "h-$group") { SectionLabel(i, stringResource(group.label)) }
            item(key = "g-$group") {
                RowGroup {
                    list.forEachIndexed { n, node ->
                        if (n > 0) RowDivider()
                        FileRow(node.path.substringAfterLast('/'), node.path.substringBeforeLast('/'),
                            node.value, saved = node.saved, writable = true, onClick = { open(node.path, true) })
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowseList(vm: MainViewModel, folder: MainViewModel.Folder, query: String,
                       onPath: (String) -> Unit, open: (String, Boolean) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = TOOL_GAP) {
        item { Breadcrumbs(folder.path, onPath) }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (SysBrowser.ROOTS.map { it to it } + PLACES).forEach { (label, path) ->
                    val on = folder.path == path
                    Text(label, fontFamily = Mono, fontSize = 12.sp, color = if (on) Ink.Bg else Ink.Text,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Ink.Lime else Ink.Raised)
                            .clickable { onPath(path) }.padding(horizontal = 12.dp, vertical = 7.dp))
                }
            }
        }
        // Typing a full path jumps there
        if (query.startsWith("/")) item {
            RowGroup {
                FileRow(stringResource(R.string.files_go_to), query, null, saved = false, writable = true, folder = true,
                    onClick = { if (SysBrowser.allowed(query.trimEnd('/'))) onPath(query.trimEnd('/')) else open(query, true) })
            }
        }
        val entries = folder.entries
        when {
            entries == null -> item { Loader(stringResource(R.string.loading_folder)) }
            folder.failed -> item { Hint(stringResource(R.string.files_cannot_open), Ink.Coral) }
            else -> {
                val shown = if (query.isBlank() || query.startsWith("/")) entries
                    else entries.filter { it.name.contains(query, true) || it.preview.orEmpty().contains(query, true) }
                item { Hint(stringResource(R.string.files_folder_count, shown.count { it.dir }, shown.count { !it.dir })) }
                if (shown.isNotEmpty()) item {
                    RowGroup {
                        shown.forEachIndexed { n, e ->
                            if (n > 0) RowDivider()
                            val path = "${folder.path}/${e.name}"
                            FileRow(e.name, null, e.preview, saved = false, writable = e.writable, folder = e.dir,
                                onClick = { if (e.dir) onPath(path) else open(path, e.writable) })
                        }
                    }
                }
            }
        }
    }
}

/** Longest folder path shown under a file name; longer ones keep their end, where they differ */
private const val PARENT_MAX_CHARS = 34

private fun shortPath(p: String) = if (p.length <= PARENT_MAX_CHARS) p else "…" + p.takeLast(PARENT_MAX_CHARS - 1)

/**
 * The file that lists what a file accepts, next to it: the governors for a
 * governor, the frequencies for a min or max frequency.
 */
private fun choicesFile(path: String): String? {
    val dir = path.substringBeforeLast('/')
    return when (val name = path.substringAfterLast('/')) {
        "scaling_governor" -> "$dir/scaling_available_governors"
        "scaling_max_freq", "scaling_min_freq" -> "$dir/scaling_available_frequencies"
        "governor" -> "$dir/available_governors"
        "max_freq", "min_freq" -> "$dir/available_frequencies"
        "tcp_congestion_control" -> "$dir/tcp_available_congestion_control"
        else -> if (name.endsWith("_governor")) "$dir/available_governors" else null
    }
}

/** The folder path as tappable parts, scrolled to its end */
@Composable
private fun Breadcrumbs(path: String, onPath: (String) -> Unit) {
    val parts = path.trim('/').split('/')
    val scroll = rememberScrollState()
    LaunchedEffect(path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(Modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { i, part ->
            val target = "/" + parts.take(i + 1).joinToString("/")
            val last = i == parts.lastIndex
            if (i > 0) Text(" / ", color = Ink.Faint, fontFamily = Mono, fontSize = 13.sp)
            Text(part, fontFamily = Mono, fontSize = 13.sp, color = if (last) Ink.Lime else Ink.Muted,
                fontWeight = if (last) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = !last) { onPath(target) }
                    .padding(horizontal = 4.dp, vertical = 4.dp))
        }
    }
}

@Composable
private fun FileRow(name: String, parent: String?, value: String?, saved: Boolean, writable: Boolean,
                    folder: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (folder) {
            Icon(Icons.Outlined.Folder, null, tint = Ink.Lime, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = Ink.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (saved) { Spacer(Modifier.width(8.dp)); Tag(stringResource(R.string.files_tag_boot)) }
                if (!writable && !folder) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Outlined.Lock, stringResource(R.string.files_read_only_short), tint = Ink.Faint,
                        modifier = Modifier.size(13.dp))
                }
            }
            if (parent != null) Text(shortPath(parent), fontFamily = Mono, fontSize = 11.sp, color = Ink.Faint,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (folder) {
            Text("›", color = Ink.Muted, fontSize = 20.sp)
        } else {
            Spacer(Modifier.width(12.dp))
            Text(value ?: "—", fontFamily = Mono, fontSize = 13.sp, color = if (value == null) Ink.Faint else Ink.Lime,
                maxLines = ROW_VALUE_LINES, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 150.dp))
        }
    }
}

/** One file: its full value, and a way to change it and keep it at boot */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileSheet(vm: MainViewModel, path: String, saved: Boolean, writable: Boolean, onDismiss: () -> Unit) {
    var current by remember(path) { mutableStateOf<String?>(null) }
    var loaded by remember(path) { mutableStateOf(false) }
    var offered by remember(path) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(path) {
        current = vm.readFile(path); loaded = true
        offered = choicesFile(path)?.let { vm.readFile(it) }?.split(Regex("\\s+"))?.filter { it.isNotBlank() }.orEmpty()
    }
    // "[selected]" files list their own choices; others may have a list next to them
    val choices = remember(current, offered) {
        if (current?.contains('[') == true) com.suvkernel.suvparts.data.SysFs.choices(current) else offered
    }
    var value by rememberSaveable(path, loaded) {
        mutableStateOf(com.suvkernel.suvparts.data.SysFs.selected(current).ifEmpty { current?.lineSequence()?.firstOrNull().orEmpty() })
    }
    var keep by rememberSaveable(path) { mutableStateOf(saved) }
    var askKeep by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Ink.Panel) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(path.substringAfterLast('/'), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink.Text)
                    Text(path, fontFamily = Mono, fontSize = 11.sp, color = Ink.Faint)
                }
                Icon(Icons.Outlined.ContentCopy, stringResource(R.string.files_copy_path), tint = Ink.Muted,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { clipboard.setText(AnnotatedString(path)) }.padding(10.dp))
            }
            Text(stringResource(R.string.files_current).uppercase(), fontFamily = Mono, fontSize = 11.sp,
                color = Ink.Muted, letterSpacing = 1.5.sp)
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.Raised)
                .heightIn(max = SHEET_VALUE_MAX_HEIGHT).verticalScroll(rememberScrollState()).padding(14.dp)) {
                SelectionContainer {
                    Text(when { !loaded -> "…"; current == null -> stringResource(R.string.nodes_unreadable); else -> current!!.ifEmpty { "(empty)" } },
                        fontFamily = Mono, fontSize = 13.sp, color = if (loaded && current == null) Ink.Coral else Ink.Text)
                }
            }
            if (writable) {
                if (choices.size > 1) Chips(choices, value, { it }) { value = it }
                if (choices.size > 1 && value !in choices) Hint(stringResource(R.string.files_not_listed), Ink.Amber)
                OutlinedTextField(value, { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.nodes_new_value)) },
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = Mono, color = Ink.Text),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Ink.Lime, unfocusedBorderColor = Ink.Line,
                        focusedLabelColor = Ink.Lime, cursorColor = Ink.Lime))
                SwitchRow(stringResource(R.string.nodes_keep), stringResource(R.string.files_keep_hint), keep, onChange = { keep = it })
                if (askKeep) RiskDialog(stringResource(R.string.risk_node_keep),
                    onConfirm = { vm.writeNode(path, value.trim(), true); onDismiss() }, onDismiss = { askKeep = false })
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionButton(stringResource(R.string.nodes_write), enabled = loaded && value.isNotBlank()) {
                        if (keep) askKeep = true else { vm.writeNode(path, value.trim(), false); onDismiss() }
                    }
                    if (saved) ActionButton(stringResource(R.string.nodes_forget), primary = false) {
                        vm.forgetNode(path); onDismiss()
                    }
                }
            } else {
                Hint(stringResource(if (vm.isEditable(path)) R.string.files_read_only else R.string.nodes_read_only))
            }
        }
    }
}
