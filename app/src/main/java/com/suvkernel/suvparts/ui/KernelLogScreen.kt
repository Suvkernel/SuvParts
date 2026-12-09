package com.suvkernel.suvparts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R

/** Kernel messages worth a colour: errors red, warnings amber */
private val ERROR_WORDS = Regex("(?i)\\b(error|fail(ed)?|panic|bug|oops)\\b")
private val WARN_WORDS = Regex("(?i)\\b(warn(ing)?|denied|timeout)\\b")

/** The kernel's own log (dmesg), newest at the bottom, with a filter */
@Composable
fun KernelLogScreen(vm: MainViewModel, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { vm.loadLog() }
    val log by vm.log.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("") }
    val shown = remember(log, filter) {
        if (filter.isBlank()) log else log.filter { it.contains(filter, ignoreCase = true) }
    }
    val state = rememberLazyListState()
    LaunchedEffect(shown.size) { if (shown.isNotEmpty()) state.scrollToItem(shown.lastIndex) }

    Column(Modifier.fillMaxSize().background(Ink.Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontFamily = Mono, fontSize = 22.sp, color = Ink.Lime,
                modifier = Modifier.clickable(onClick = onClose).padding(end = 14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.log_title), fontSize = 22.sp)
                Hint(stringResource(R.string.log_count, shown.size))
            }
            ActionButton(stringResource(R.string.log_refresh), primary = false, onClick = vm::loadLog)
        }
        OutlinedTextField(
            value = filter, onValueChange = { filter = it }, singleLine = true,
            label = { Text(stringResource(R.string.log_filter)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        LazyColumn(
            Modifier.fillMaxSize(), state = state,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(shown) { line ->
                Text(line, fontFamily = Mono, fontSize = 11.sp, lineHeight = 14.sp,
                    color = when {
                        ERROR_WORDS.containsMatchIn(line) -> Ink.Coral
                        WARN_WORDS.containsMatchIn(line) -> Ink.Amber
                        else -> Ink.Muted
                    })
            }
        }
    }
}
