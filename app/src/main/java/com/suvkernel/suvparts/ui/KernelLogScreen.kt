package com.suvkernel.suvparts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.clip
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    var live by rememberSaveable { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Read the log again every second while live and on screen
    LaunchedEffect(live, lifecycle) {
        vm.refreshLog()
        if (live) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(LOG_LIVE_MS)
                vm.refreshLog()
            }
        }
    }
    val log by vm.log.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("") }
    val shown = remember(log, filter) {
        if (filter.isBlank()) log else log.filter { it.contains(filter, ignoreCase = true) }
    }
    val state = rememberLazyListState()
    // Follow new lines while the list is at the bottom; scrolling up stops it,
    // scrolling back down (or Latest) starts it again
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress to state.canScrollForward }
            .collect { (moving, more) -> if (moving) follow = !more }
    }
    LaunchedEffect(shown, follow) { if (follow && shown.isNotEmpty()) state.scrollToItem(shown.lastIndex) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().background(Ink.Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontFamily = Mono, fontSize = 22.sp, color = Ink.Lime,
                modifier = Modifier.clickable(onClick = onClose).padding(end = 14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.log_title), fontSize = 22.sp)
                Hint(stringResource(R.string.log_count, shown.size))
            }
            LiveChip(live) { live = !live }
        }
        OutlinedTextField(
            value = filter, onValueChange = { filter = it }, singleLine = true,
            label = { Text(stringResource(R.string.log_filter)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Box(Modifier.fillMaxSize()) {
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
        if (!follow) {
            Box(Modifier.align(Alignment.BottomEnd).padding(16.dp).clip(RoundedCornerShape(50))
                .background(Ink.Lime).clickable {
                    follow = true
                    scope.launch { if (shown.isNotEmpty()) state.scrollToItem(shown.lastIndex) }
                }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(stringResource(R.string.log_latest), color = Ink.Bg, fontSize = 13.sp)
            }
        }
        }
    }
}

/** How often the live log is read again */
private const val LOG_LIVE_MS = 1000L
private const val LIVE_PULSE_MS = 700

/** "LIVE" with a pulsing dot, or "PAUSED"; tap to switch */
@Composable
private fun LiveChip(live: Boolean, onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "live").animateFloat(0.3f, 1f,
        infiniteRepeatable(tween(LIVE_PULSE_MS), RepeatMode.Reverse), label = "dot")
    Row(Modifier.clip(RoundedCornerShape(50)).background(Ink.Raised).clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape)
            .background(if (live) Ink.Lime.copy(alpha = pulse) else Ink.Faint))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (live) R.string.log_live else R.string.log_paused),
            fontFamily = Mono, fontSize = 12.sp, letterSpacing = 1.5.sp, color = if (live) Ink.Lime else Ink.Muted)
    }
}
