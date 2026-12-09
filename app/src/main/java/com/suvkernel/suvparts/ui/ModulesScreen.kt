package com.suvkernel.suvparts.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.Modules

private enum class ModulesMode(val label: Int) { Loaded(R.string.mod_mode_loaded), Library(R.string.mod_mode_library) }

/** Taint letters worth a word; the rest are shown as they are */
private val TAINT_WORDS = mapOf('O' to "out-of-tree", 'E' to "unsigned", 'F' to "forced", 'C' to "staging")

/** Loaded kernel modules with their parameters, and a library of .ko files to load */
@Composable
fun ModulesScreen(vm: MainViewModel, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { vm.loadModules() }
    var mode by rememberSaveable { mutableStateOf(ModulesMode.Loaded) }
    var query by rememberSaveable { mutableStateOf("") }
    val loaded by vm.modules.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val busy by vm.moduleBusy.collectAsStateWithLifecycle()
    val details by vm.moduleDetails.collectAsStateWithLifecycle()
    var detailsFor by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.messageShown() } }

    Box(Modifier.fillMaxSize().background(Ink.Bg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            val list = loaded
            ToolHeader(stringResource(R.string.mod_title),
                list?.let { stringResource(R.string.mod_sub, it.size, bytes(it.sumOf { m -> m.bytes })) }, onClose)
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = TOOL_GAP) {
                Segmented(ModulesMode.entries, mode, { stringResource(it.label) }, { mode = it; query = "" })
                SearchField(query, { query = it }, stringResource(R.string.mod_search))
                if (busy) SweepBar()
            }
            when (mode) {
                ModulesMode.Loaded -> LoadedList(list, query) { detailsFor = it; vm.openModule(it) }
                ModulesMode.Library -> LibraryList(vm, library, list.orEmpty().map { it.name }.toSet(), query)
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    detailsFor?.let { name ->
        val mod = loaded?.firstOrNull { it.name == name }
        ModuleSheet(vm, name, mod, details?.takeIf { it.name == name },
            onDismiss = { detailsFor = null; vm.closeModule() })
    }
}

@Composable
private fun LoadedList(list: List<Modules.Loaded>?, query: String, open: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        if (list == null) { item { Loader(stringResource(R.string.loading_modules)) }; return@LazyColumn }
        val shown = list.filter { query.isBlank() || it.name.contains(query, true) }
        item { Hint(stringResource(R.string.mod_loaded_hint), modifier = Modifier.padding(bottom = 12.dp)) }
        if (shown.isEmpty()) item { Hint(stringResource(R.string.mod_none_match)) }
        // One lazy item per module: there are a few hundred
        itemsIndexed(shown, key = { _, m -> m.name }) { i, m ->
            Column(Modifier.fillMaxWidth().clip(groupShape(i, shown.size)).background(Ink.Panel)) {
                    if (i > 0) RowDivider()
                    Row(Modifier.fillMaxWidth().clickable { open(m.name) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, fontFamily = Mono, fontSize = 14.sp, color = Ink.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val by = when {
                                m.permanent -> stringResource(R.string.mod_permanent)
                                m.usedBy.isNotEmpty() -> stringResource(R.string.mod_used_by, m.usedBy.joinToString(", "))
                                m.users > 0 -> stringResource(R.string.mod_users, m.users)
                                else -> null
                            }
                            if (by != null) Text(by, fontSize = 12.sp, color = Ink.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(bytes(m.bytes), fontFamily = Mono, fontSize = 12.sp, color = Ink.Lime)
                    }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ModuleSheet(vm: MainViewModel, name: String, mod: Modules.Loaded?, details: Modules.Details?, onDismiss: () -> Unit) {
    var editing by remember { mutableStateOf<Modules.Param?>(null) }
    var confirmUnload by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Ink.Panel) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(name, fontFamily = Mono, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink.Text)
            if (mod != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Tag(bytes(mod.bytes))
                Tag(mod.state, if (mod.state == "Live") Ink.Lime else Ink.Amber)
                if (mod.permanent) Tag(stringResource(R.string.mod_tag_permanent), Ink.Amber)
                mod.taint.forEach { c -> Tag(TAINT_WORDS[c] ?: "taint $c", Ink.Sky) }
            }
            if (details == null) { Loader(); return@Column }
            details.info["version"]?.let { DetailRow(stringResource(R.string.mod_version), it) }
            details.info["initstate"]?.let { DetailRow(stringResource(R.string.mod_state), it) }
            details.info["coresize"]?.toLongOrNull()?.let { DetailRow(stringResource(R.string.mod_code_size), bytes(it)) }
            details.info["refcnt"]?.let { DetailRow(stringResource(R.string.mod_refs), it) }
            details.info["srcversion"]?.let { DetailRow(stringResource(R.string.mod_srcversion), it) }
            val users = (mod?.usedBy.orEmpty() + details.holders).distinct()
            if (users.isNotEmpty()) DetailRow(stringResource(R.string.mod_needed_by), users.joinToString(", "))

            Text(stringResource(R.string.mod_params, details.params.size).uppercase(), fontFamily = Mono, fontSize = 11.sp,
                color = Ink.Muted, letterSpacing = 1.5.sp)
            if (details.params.isEmpty()) Hint(stringResource(R.string.mod_no_params))
            else RowGroup {
                details.params.forEachIndexed { i, p ->
                    if (i > 0) RowDivider()
                    Row(Modifier.fillMaxWidth().clickable(enabled = p.writable) { editing = p }
                        .padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, fontFamily = Mono, fontSize = 13.sp, color = Ink.Text, modifier = Modifier.weight(1f))
                        Text(p.value.ifEmpty { "—" }, fontFamily = Mono, fontSize = 13.sp,
                            color = if (p.writable) Ink.Lime else Ink.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            if (details.params.any { it.writable }) Hint(stringResource(R.string.mod_params_hint))

            val blocked = when {
                mod?.permanent == true -> stringResource(R.string.mod_cant_unload_permanent)
                (mod?.usedBy?.isNotEmpty() == true) -> stringResource(R.string.mod_cant_unload_used, mod.usedBy.joinToString(", "))
                else -> null
            }
            if (blocked != null) Hint(blocked, Ink.Amber)
            ActionButton(stringResource(R.string.mod_unload), primary = false, enabled = blocked == null) { confirmUnload = true }
        }
    }
    editing?.let { p ->
        ValueDialog(stringResource(R.string.mod_set_param, p.name), p.value, onDismiss = { editing = null }) {
            vm.setModuleParam(name, p.name, it); editing = null
        }
    }
    if (confirmUnload) AlertDialog(
        onDismissRequest = { confirmUnload = false }, containerColor = Ink.Panel,
        title = { Text(stringResource(R.string.mod_unload_q, name)) },
        text = { Text(stringResource(R.string.mod_unload_warn), color = Ink.Muted) },
        confirmButton = { TextButton({ confirmUnload = false; vm.unloadModule(name) }) { Text(stringResource(R.string.mod_unload), color = Ink.Coral) } },
        dismissButton = { TextButton({ confirmUnload = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun LibraryList(vm: MainViewModel, library: List<Modules.LibraryEntry>?, loaded: Set<String>, query: String) {
    val boot by vm.bootModules.collectAsStateWithLifecycle()
    val snap by vm.snap.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importModule) }
    var loading by remember { mutableStateOf<Modules.LibraryEntry?>(null) }
    var removing by remember { mutableStateOf<Modules.LibraryEntry?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = TOOL_GAP) {
        item {
            Panel(stringResource(R.string.mod_lib_title), explain(R.string.ex_mod_lib, R.string.ex_mod_lib_when)) {
                Hint(stringResource(R.string.mod_lib_hint))
                ActionButton(stringResource(R.string.mod_add)) { pick.launch(arrayOf("application/octet-stream", "*/*")) }
            }
        }
        if (library == null) { item { Loader(stringResource(R.string.loading_modules)) }; return@LazyColumn }
        val shown = library.filter { query.isBlank() || it.name.contains(query, true) || it.description.contains(query, true) }
        if (shown.isEmpty()) item { Hint(stringResource(R.string.mod_lib_empty)) }
        items(shown, key = { it.path }) { e ->
            val isLoaded = e.name in loaded
            val vermagic = e.info["vermagic"].orEmpty()
            val fits = vermagic.isEmpty() || vermagic.substringBefore(' ') == snap.kernelRelease
            Panel(accent = isLoaded) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.name, fontFamily = Mono, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink.Text)
                        Text(e.file, fontFamily = Mono, fontSize = 11.sp, color = Ink.Faint)
                    }
                    if (isLoaded) Tag(stringResource(R.string.mod_tag_loaded))
                }
                if (e.description.isNotEmpty()) Hint(e.description)
                e.info["version"]?.let { DetailRow(stringResource(R.string.mod_version), it) }
                e.info["depends"]?.takeIf { it.isNotBlank() }?.let { DetailRow(stringResource(R.string.mod_depends), it) }
                if (vermagic.isNotEmpty()) DetailRow(stringResource(R.string.mod_built_for), vermagic.substringBefore(' '),
                    if (fits) Ink.Text else Ink.Coral)
                if (!fits) Hint(stringResource(R.string.mod_vermagic_warn, snap.kernelRelease), Ink.Coral)
                if (e.params.isNotEmpty()) Hint(stringResource(R.string.mod_lib_params, e.params.joinToString("\n") { "• $it" }))
                SwitchRow(stringResource(R.string.mod_at_boot), boot[e.path]?.let { p ->
                    if (p.isBlank()) stringResource(R.string.mod_at_boot_on) else stringResource(R.string.mod_at_boot_params, p)
                } ?: stringResource(R.string.mod_at_boot_off), e.path in boot,
                    onChange = { on -> vm.setBootModule(e.path, if (on) boot[e.path].orEmpty() else null) })
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (isLoaded) ActionButton(stringResource(R.string.mod_unload), primary = false) { vm.unloadModule(e.name) }
                    else ActionButton(stringResource(R.string.mod_load)) { loading = e }
                    ActionButton(stringResource(R.string.mod_remove), primary = false) { removing = e }
                }
            }
        }
    }
    loading?.let { e ->
        ValueDialog(stringResource(R.string.mod_load_q, e.name), "", hint = stringResource(R.string.mod_load_params_hint),
            allowEmpty = true, onDismiss = { loading = null }) { params ->
            if (Modules.badParams(params).isEmpty()) {
                vm.loadLibraryModule(e, params)
                if (e.path in boot) vm.setBootModule(e.path, params)
            }
            loading = null
        }
    }
    removing?.let { e ->
        AlertDialog(onDismissRequest = { removing = null }, containerColor = Ink.Panel,
            title = { Text(stringResource(R.string.mod_remove_q, e.file)) },
            text = { Text(stringResource(R.string.mod_remove_warn), color = Ink.Muted) },
            confirmButton = { TextButton({ vm.removeLibraryModule(e); removing = null }) { Text(stringResource(R.string.mod_remove), color = Ink.Coral) } },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

/** A small dialog with one text field */
@Composable
private fun ValueDialog(title: String, initial: String, hint: String? = null, allowEmpty: Boolean = false,
                        onDismiss: () -> Unit, onOk: (String) -> Unit) {
    // The old value starts selected, so typing replaces it
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Ink.Panel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value, { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    textStyle = TextStyle(fontFamily = Mono, color = Ink.Text),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Ink.Lime, unfocusedBorderColor = Ink.Line, cursorColor = Ink.Lime))
                if (hint != null) Hint(hint)
            }
        },
        confirmButton = { TextButton({ onOk(value.text.trim()) }, enabled = allowEmpty || value.text.isNotBlank()) { Text(stringResource(R.string.power_go)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
