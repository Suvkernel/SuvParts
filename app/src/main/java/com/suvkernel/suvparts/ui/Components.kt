package com.suvkernel.suvparts.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suvkernel.suvparts.R
import java.util.Locale
import kotlin.math.roundToInt

/** Tick marks get crowded past this many steps; above it the slider snaps without them */
private const val MAX_SLIDER_TICKS = 10
/** Lists this short show as chips; longer ones open a picker */
const val MAX_CHIP_CHOICES = 5
private val CHOICE_LIST_MAX_HEIGHT = 420.dp
private val PanelShape = RoundedCornerShape(22.dp)

/** Big screen title with a small mono line under it */
@Composable
fun ScreenHeader(title: String, sub: String, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(sub.uppercase(Locale.US), style = MaterialTheme.typography.labelSmall, color = Ink.Lime,
                fontFamily = Mono)
            Text(title, style = MaterialTheme.typography.headlineMedium)
        }
        action?.invoke()
    }
}

/** "01  POWER ————" divider that opens a group of panels */
@Composable
fun SectionLabel(index: Int, text: String) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("%02d".format(index), fontFamily = Mono, color = Ink.Faint, fontSize = 11.sp)
        Spacer(Modifier.width(10.dp))
        Text(text.uppercase(Locale.US), style = MaterialTheme.typography.labelSmall, color = Ink.Muted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Ink.Line))
    }
}

/**
 * A block of related controls. [explain] is the plain-words help that opens
 * from the ? on the title, so nobody has to guess what a switch does.
 */
@Composable
fun Panel(title: String? = null, explain: Explain? = null, accent: Boolean = false,
          onOpen: (() -> Unit)? = null, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(PanelShape).background(Ink.Panel)
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier)
            .border(BorderStroke(1.dp, if (accent) Ink.LimeDim else Ink.Line), PanelShape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (explain != null) HelpDot(open) { open = !open }
                if (onOpen != null) Text("→", fontFamily = Mono, color = Ink.Lime, fontSize = 20.sp,
                    modifier = Modifier.padding(start = 10.dp))
            }
        }
        if (explain != null) {
            AnimatedVisibility(open) { ExplainBox(explain) }
        }
        content()
        if (onOpen != null && title == null) {
            Text(stringResource(R.string.details_more), fontFamily = Mono, color = Ink.Lime, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.End))
        }
    }
}

/** Plain-words help for one control */
data class Explain(val what: String, val when_: String? = null, val default: String? = null)

@Composable
fun explain(what: Int, whenRes: Int? = null, default: Int? = null) = Explain(
    stringResource(what), whenRes?.let { stringResource(it) }, default?.let { stringResource(it) },
)

@Composable
private fun HelpDot(open: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(28.dp).clip(CircleShape)
            .background(if (open) Ink.Lime else Ink.Raised).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (open) "×" else "?", fontFamily = Mono, fontWeight = FontWeight.Bold,
            color = if (open) Ink.Bg else Ink.Muted, fontSize = 14.sp)
    }
}

@Composable
private fun ExplainBox(e: Explain) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.Raised).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ExplainLine(stringResource(R.string.explain_what), e.what)
        e.when_?.let { ExplainLine(stringResource(R.string.explain_when), it) }
        e.default?.let { ExplainLine(stringResource(R.string.explain_default), it) }
    }
}

@Composable
private fun ExplainLine(label: String, text: String) {
    Column {
        Text(label.uppercase(Locale.US), style = MaterialTheme.typography.labelSmall, color = Ink.Lime)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
    }
}

/** Label on the left, value on the right in mono */
/** Most of a row a label or a value may take when both are long; values get more */
private const val READING_LABEL_WEIGHT = 1f
private const val READING_VALUE_WEIGHT = 1.6f

@Composable
fun Reading(label: String, value: String, valueColor: Color = Ink.Text) {
    // Both sides take only the room they need; a long value wraps on its own side instead of
    // squeezing the label into a narrow column
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Ink.Muted,
            modifier = Modifier.weight(READING_LABEL_WEIGHT, fill = false))
        Text(value, fontFamily = Mono, fontSize = 14.sp, color = valueColor, textAlign = TextAlign.End,
            modifier = Modifier.padding(start = 12.dp).weight(READING_VALUE_WEIGHT, fill = false))
    }
}

@Composable
fun Hint(text: String, color: Color = Ink.Muted, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier)
}

/** Large readout with a small unit beside it, like "16.5 W" */
@Composable
fun BigNumber(value: String, unit: String, color: Color = Ink.Text) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, style = MaterialTheme.typography.displaySmall, color = color)
        Spacer(Modifier.width(6.dp))
        Text(unit, fontFamily = Mono, color = Ink.Muted, fontSize = 16.sp, modifier = Modifier.padding(bottom = 6.dp))
    }
}

/** Thin bar for a value inside a range, with a marker for a limit when given */
@Composable
fun Meter(fraction: Float, color: Color = Ink.Lime, mark: Float? = null, height: Dp = 8.dp) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(METER_MOVE_MS), label = "meter")
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val r = size.height / 2
        drawLine(Ink.Raised, Offset(r, r), Offset(size.width - r, r), size.height, StrokeCap.Round)
        if (f > 0f) drawLine(color, Offset(r, r), Offset(r + (size.width - 2 * r) * f, r), size.height, StrokeCap.Round)
        mark?.let {
            val x = r + (size.width - 2 * r) * it.coerceIn(0f, 1f)
            drawLine(Ink.Text, Offset(x, -2f), Offset(x, size.height + 2f), 2.dp.toPx())
        }
    }
}

/** Ring gauge, used for the battery level */
@Composable
fun Ring(fraction: Float, color: Color, size: Dp, stroke: Dp = 10.dp, center: @Composable () -> Unit) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(METER_MOVE_MS), label = "ring")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = Stroke(stroke.toPx(), cap = StrokeCap.Round)
            val inset = stroke.toPx() / 2
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - 2 * inset, this.size.height - 2 * inset)
            drawArc(Ink.Raised, 135f, 270f, false, Offset(inset, inset), arcSize, style = s)
            drawArc(color, 135f, 270f * f, false, Offset(inset, inset), arcSize, style = s)
        }
        center()
    }
}

@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, enabled: Boolean = true,
              onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) Ink.Text else Ink.Faint)
            if (summary != null) Hint(summary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Ink.Lime, checkedThumbColor = Ink.Bg,
                uncheckedTrackColor = Ink.Raised, uncheckedThumbColor = Ink.Muted,
                uncheckedBorderColor = Ink.Line,
            ),
        )
    }
}

/** Slider that only reports when the finger is lifted, so each drag is one kernel write */
@Composable
fun StepSlider(title: String, value: Int, range: IntRange, step: Int, display: (Int) -> String,
               onDone: (Int) -> Unit) {
    var pos by remember(value) { mutableFloatStateOf(value.toFloat()) }
    val snapped = ((pos / step).roundToInt() * step).coerceIn(range)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(display(snapped), fontFamily = Mono, color = Ink.Lime, fontSize = 15.sp)
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { onDone(snapped) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = ((range.last - range.first) / step - 1).takeIf { it <= MAX_SLIDER_TICKS } ?: 0,
            colors = SliderDefaults.colors(
                thumbColor = Ink.Lime, activeTrackColor = Ink.Lime, inactiveTrackColor = Ink.Raised,
                activeTickColor = Ink.Bg, inactiveTickColor = Ink.Faint,
            ),
        )
    }
}

/** A short list of choices laid out as chips; the selected one is filled */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(choices: List<T>, current: T, label: (T) -> String, onPick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { c ->
            val on = c == current
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (on) Ink.Lime else Ink.Raised)
                    .border(1.dp, if (on) Ink.Lime else Ink.Line, RoundedCornerShape(50))
                    .clickable { if (!on) onPick(c) }.padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(label(c), fontFamily = Mono, fontSize = 13.sp,
                    color = if (on) Ink.Bg else Ink.Text, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

/** A title with chips when there are few choices, or a row that opens a picker */
@Composable
fun <T> Choice(title: String, current: T, choices: List<T>, label: (T) -> String, onPick: (T) -> Unit) {
    if (choices.size in 1..MAX_CHIP_CHOICES) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Chips(choices, current, label, onPick)
        }
    } else {
        PickerRow(title, current, choices, label, onPick)
    }
}

@Composable
fun <T> PickerRow(title: String, current: T, choices: List<T>, label: (T) -> String, onPick: (T) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(enabled = choices.isNotEmpty()) { open = true }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(label(current), fontFamily = Mono, color = Ink.Lime, fontSize = 15.sp)
        Text("  ▾", color = Ink.Muted)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = Ink.Panel,
            title = { Text(title) },
            text = {
                LazyColumn(Modifier.heightIn(max = CHOICE_LIST_MAX_HEIGHT)) {
                    items(choices) { c ->
                        val on = c == current
                        Text(
                            label(c), fontFamily = Mono, fontSize = 16.sp,
                            color = if (on) Ink.Lime else Ink.Text,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { open = false; if (!on) onPick(c) }.padding(vertical = 12.dp, horizontal = 8.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Filled and outlined buttons in the app's own shape */
@Composable
fun ActionButton(text: String, primary: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = when { !enabled -> Ink.Raised; primary -> Ink.Lime; else -> Color.Transparent }
    Box(
        Modifier.clip(RoundedCornerShape(14.dp)).background(bg)
            .border(1.dp, if (primary && enabled) Ink.Lime else Ink.Line, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Text(text, fontWeight = FontWeight.SemiBold,
            color = when { !enabled -> Ink.Faint; primary -> Ink.Bg; else -> Ink.Text })
    }
}

/**
 * Shown in place of a control the running kernel build does not have, so the
 * user knows it is the kernel and not the app, and what to do about it.
 */
@Composable
fun NotInBuild(why: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.Coral.copy(alpha = 0.08f))
            .border(1.dp, Ink.Coral.copy(alpha = 0.3f), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Tag(stringResource(R.string.missing_tag), Ink.Coral)
        Text(why, style = MaterialTheme.typography.bodySmall, color = Ink.Text)
    }
}

/** Small coloured status tag, like "LIVE" or "ON" */
@Composable
fun Tag(text: String, color: Color = Ink.Lime) {
    Text(
        text.uppercase(Locale.US), fontFamily = Mono, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        color = color, letterSpacing = 1.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

fun fmt(pattern: String, vararg args: Any) = String.format(Locale.US, pattern, *args)

fun mhz(khz: Long) = if (khz > 0) fmt("%d MHz", khz / 1000) else "-"

fun ghz(khz: Long) = if (khz > 0) fmt("%.2f GHz", khz / 1e6) else "-"

fun duration(sec: Long): String {
    val d = sec / 86400; val h = sec % 86400 / 3600; val m = sec % 3600 / 60
    return if (d > 0) fmt("%dd %dh %dm", d, h, m) else fmt("%dh %dm", h, m)
}

/** How long one bar of [Loader] takes to rise and fall */
private const val LOADER_CYCLE_MS = 900
/** Delay between neighbouring bars, so the bars ripple instead of jumping together */
private const val LOADER_STAGGER_MS = 110
private const val LOADER_BARS = 5
/** Shortest bar as a share of the tallest, so a bar never disappears */
private const val LOADER_MIN_HEIGHT = 0.25f

/**
 * Loading mark: a row of lime bars rising and falling in a ripple, like a
 * live meter, with a line saying what is being read.
 */
@Composable
fun Loader(label: String? = null, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "loader")
    Column(modifier.padding(vertical = 24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.height(36.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(LOADER_BARS) { i ->
                val h by t.animateFloat(
                    initialValue = LOADER_MIN_HEIGHT, targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        tween(LOADER_CYCLE_MS / 2, easing = FastOutSlowInEasing),
                        RepeatMode.Reverse, StartOffset(i * LOADER_STAGGER_MS)),
                    label = "bar$i")
                Box(Modifier.width(6.dp).fillMaxHeight(h).clip(RoundedCornerShape(3.dp))
                    .background(Ink.Lime.copy(alpha = 0.45f + 0.55f * h)))
            }
        }
        if (label != null) {
            Spacer(Modifier.height(14.dp))
            Text(label.uppercase(), color = Ink.Muted, fontFamily = Mono, fontSize = 12.sp, letterSpacing = 2.sp)
        }
    }
}

/** Width of the moving lime segment of [SweepBar], as a share of the track */
private const val SWEEP_WIDTH = 0.3f
/**
 * Meters glide to a new reading in this long; well under [Refresh.LIVE_MS], so the screen is
 * still between readings instead of redrawing at 120 Hz the whole time
 */
private const val METER_MOVE_MS = 200
private const val SWEEP_MS = 1200

/** Indeterminate progress: a lime segment sliding along a rounded track */
@Composable
fun SweepBar(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "sweep")
    val x by t.animateFloat(-SWEEP_WIDTH, 1f,
        infiniteRepeatable(tween(SWEEP_MS, easing = FastOutSlowInEasing)), label = "x")
    Canvas(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Ink.Raised)) {
        drawRoundRect(Ink.Lime, topLeft = Offset(x * size.width, 0f),
            size = Size(size.width * SWEEP_WIDTH, size.height), cornerRadius = CornerRadius(size.height / 2))
    }
}

/** Asks before a change that can make the phone hot, slow, stop charging or fail to boot */
@Composable
fun RiskDialog(text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ink.Panel,
        title = { Text(stringResource(R.string.risk_title)) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(stringResource(R.string.risk_go), color = Ink.Coral) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
