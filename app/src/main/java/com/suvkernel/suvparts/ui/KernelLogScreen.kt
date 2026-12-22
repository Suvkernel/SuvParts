package com.suvkernel.suvparts.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.KernelLog
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Text sizes the size button cycles through, sp */
private val TEXT_SIZES = listOf(10, 12, 14)
/** Share sends text through Android, which takes a few hundred KB at most; Save has the whole log */
private const val SHARE_MAX_LINES = 1500
private const val LIVE_PULSE_MS = 700
/** The log keeps a terminal's near-black whatever the app's theme */
private val LOG_BG = Color(0xFF0D0F12)
private val LOG_TEXT = Color(0xFFD6DAE0)

/** Which lines the level chips let through */
private enum class Show { All, Warnings, Errors }

/** Tag colours, picked by the tag's name so a driver keeps its colour */
private val TAG_COLORS = listOf(
    Color(0xFF82AAFF), Color(0xFFC3E88D), Color(0xFFFFCB6B), Color(0xFFC792EA), Color(0xFF7FDBCA), Color(0xFFF78C6C),
)
private val ERROR_COLOR = Color(0xFFFF6B6B)
private val WARNING_COLOR = Color(0xFFFFB454)

private fun levelColor(l: KernelLog.Level): Color = when (l) {
    KernelLog.Level.Error -> ERROR_COLOR
    KernelLog.Level.Warning -> WARNING_COLOR
    else -> LOG_TEXT
}

/**
 * The kernel's log as it is written: each line with its time since boot,
 * level colour and driver tag. It follows new lines while at the bottom;
 * scroll up to read and it holds still. Full screen hides everything but the
 * log; the whole log can be saved as a file, copied or shared.
 */
@Composable
fun KernelLogScreen(vm: MainViewModel, onClose: () -> Unit) {
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (fullScreen) fullScreen = false else onClose() }

    // Follow the log only while the screen is visible; leaving stops the su reader
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.startLog()
            try { awaitCancellation() } finally { vm.stopLog() }
        }
    }
    SystemBars(hidden = fullScreen)

    val all by vm.klog.collectAsStateWithLifecycle()
    var live by rememberSaveable { mutableStateOf(true) }
    // Paused keeps the lines as they were; the reader goes on underneath
    var frozen by remember { mutableStateOf<List<KernelLog.Line>?>(null) }
    val log = if (live) all else frozen ?: all
    val toggleLive = {
        frozen = if (live) all else null
        live = !live
    }
    var filter by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(Show.All) }
    var wrap by rememberSaveable { mutableStateOf(true) }
    var sizeIndex by rememberSaveable { mutableIntStateOf(0) }
    val shown = remember(log, filter, show) {
        log.filter { l ->
            val levelOk = when (show) {
                Show.All -> true
                Show.Warnings -> l.level <= KernelLog.Level.Warning
                Show.Errors -> l.level == KernelLog.Level.Error
            }
            levelOk && (filter.isBlank() || l.raw.contains(filter, ignoreCase = true))
        }
    }
    val errors = remember(log) { log.count { it.level == KernelLog.Level.Error } }
    val warnings = remember(log) { log.count { it.level == KernelLog.Level.Warning } }

    val state = rememberLazyListState()
    // Follow new lines while at the bottom; scrolling up stops it, back down starts it again
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress to state.canScrollForward }
            .collect { (moving, more) -> if (moving) follow = !more }
    }
    var seen by remember { mutableIntStateOf(0) }
    LaunchedEffect(shown, follow) {
        if (follow && shown.isNotEmpty()) {
            state.scrollToItem(shown.lastIndex)
            seen = shown.size
        }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri?.let(vm::exportLog)
    }
    val copied = stringResource(R.string.log_copied)
    val lineCopied = stringResource(R.string.log_line_copied)

    Column(Modifier.fillMaxSize().background(if (fullScreen) LOG_BG else Ink.Bg)
        .then(if (fullScreen) Modifier else Modifier.statusBarsPadding().navigationBarsPadding())) {
        if (!fullScreen) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("←", fontFamily = Mono, fontSize = 22.sp, color = Ink.Lime,
                    modifier = Modifier.clickable(onClick = onClose).padding(end = 14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.log_title), fontSize = 22.sp)
                    Hint(stringResource(R.string.log_count, shown.size))
                }
                LiveChip(live, toggleLive)
            }
            // Level chips double as counts
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LevelChip(stringResource(R.string.log_all), log.size, Ink.Text, show == Show.All) { show = Show.All }
                LevelChip(stringResource(R.string.log_warnings), warnings + errors, WARNING_COLOR, show == Show.Warnings) { show = Show.Warnings }
                LevelChip(stringResource(R.string.log_errors), errors, ERROR_COLOR, show == Show.Errors) { show = Show.Errors }
            }
            OutlinedTextField(
                value = filter, onValueChange = { filter = it }, singleLine = true,
                label = { Text(stringResource(R.string.log_filter)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                ToolIcon(Icons.AutoMirrored.Rounded.WrapText, stringResource(R.string.log_wrap), wrap) { wrap = !wrap }
                ToolIcon(Icons.Rounded.TextFields, stringResource(R.string.log_text_size), sizeIndex > 0) {
                    sizeIndex = (sizeIndex + 1) % TEXT_SIZES.size
                }
                ToolIcon(Icons.Rounded.Fullscreen, stringResource(R.string.log_fullscreen), false) { fullScreen = true }
                ToolIcon(Icons.Rounded.ContentCopy, stringResource(R.string.log_copy), false) {
                    copy(context, shown.joinToString("\n") { it.plain })
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                }
                ToolIcon(Icons.Rounded.Share, stringResource(R.string.log_share), false) {
                    share(context, shown.takeLast(SHARE_MAX_LINES).joinToString("\n") { it.plain })
                }
                ToolIcon(Icons.Rounded.Save, stringResource(R.string.log_save), false) {
                    save.launch("dmesg-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt")
                }
            }
        }
        Box(Modifier.fillMaxSize().background(LOG_BG)) {
            val size = TEXT_SIZES[sizeIndex]
            val sideScroll = rememberScrollState()
            LazyColumn(
                Modifier.fillMaxSize().then(if (wrap) Modifier else Modifier.horizontalScroll(sideScroll)),
                state = state,
                contentPadding = PaddingValues(start = 8.dp, end = 10.dp, top = 6.dp, bottom = 80.dp),
            ) {
                items(shown, key = { it.id }) { line ->
                    LogRow(line, size, wrap) {
                        copy(context, line.plain)
                        Toast.makeText(context, lineCopied, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (fullScreen) {
                Row(Modifier.align(Alignment.TopEnd).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    LiveChip(live, toggleLive)
                    ToolIcon(Icons.Rounded.FullscreenExit, stringResource(R.string.log_fullscreen), true) { fullScreen = false }
                }
            }
            if (!follow) {
                val fresh = (shown.size - seen).coerceAtLeast(0)
                Box(Modifier.align(Alignment.BottomEnd).padding(16.dp).clip(RoundedCornerShape(50))
                    .background(Ink.Lime).clickable {
                        follow = true
                        scope.launch { if (shown.isNotEmpty()) state.scrollToItem(shown.lastIndex) }
                    }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(if (fresh > 0) stringResource(R.string.log_new, fresh) else stringResource(R.string.log_latest),
                        color = Ink.Bg, fontSize = 13.sp)
                }
            }
        }
    }
}

/** One line: a level bar, the time, the tag in its colour, then the text. Long-press copies it */
@Composable
private fun LogRow(line: KernelLog.Line, sizeSp: Int, wrap: Boolean, onCopy: () -> Unit) {
    val marked = line.level <= KernelLog.Level.Warning
    val text = remember(line) {
        val tagColor = TAG_COLORS[(line.tag.hashCode() and Int.MAX_VALUE) % TAG_COLORS.size]
        buildAnnotatedString {
            withStyle(SpanStyle(color = Color(0xFF5C6370))) { append(line.time) }
            append("  ")
            if (line.tag.isNotEmpty()) {
                withStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.Bold)) { append(line.tag) }
                append("  ")
            }
            withStyle(SpanStyle(color = if (marked) levelColor(line.level) else LOG_TEXT.copy(alpha = 0.85f))) {
                append(line.text)
            }
        }
    }
    Row(Modifier.height(IntrinsicSize.Min).pointerInput(line.id) { detectTapGestures(onLongPress = { onCopy() }) }
        .padding(vertical = 1.dp)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (marked) levelColor(line.level) else Color.Transparent))
        Spacer(Modifier.width(6.dp))
        Text(text, fontFamily = Mono, fontSize = sizeSp.sp, lineHeight = (sizeSp + 4).sp,
            softWrap = wrap, maxLines = if (wrap) Int.MAX_VALUE else 1, overflow = TextOverflow.Clip)
    }
}

/** Hides the status and navigation bars while [hidden]; they come back on leaving */
@Composable
private fun SystemBars(hidden: Boolean) {
    val view = LocalView.current
    DisposableEffect(hidden) {
        val window = (view.context as? Activity)?.window
        val c = window?.let { WindowCompat.getInsetsController(it, view) }
        if (hidden) {
            c?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            c?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { c?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
private fun LevelChip(label: String, count: Int, color: Color, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(if (on) color.copy(alpha = 0.18f) else Ink.Raised)
        .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = if (on) color else Ink.Muted)
        Spacer(Modifier.width(6.dp))
        Text("$count", fontFamily = Mono, fontSize = 12.sp, color = color)
    }
}

@Composable
private fun ToolIcon(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).clip(CircleShape).background(if (on) Ink.Lime.copy(alpha = 0.2f) else Ink.Raised)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = if (on) Ink.Lime else Ink.Muted, modifier = Modifier.size(20.dp))
    }
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Kernel log", text))
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}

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
