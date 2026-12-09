package com.suvkernel.suvparts.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.suvkernel.suvparts.R
import java.util.Locale
import kotlin.math.roundToInt

/** Tick marks get crowded past this many steps; above it the slider snaps without them */
private const val MAX_SLIDER_TICKS = 10
private val CHOICE_LIST_MAX_HEIGHT = 420.dp

@Composable
fun SectionCard(icon: ImageVector, title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun BigValue(text: String) {
    Text(text, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, enabled: Boolean = true,
              onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (summary != null) Hint(summary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** Slider that only reports when the finger is lifted, so each drag is one kernel write */
@Composable
fun StepSlider(value: Int, range: IntRange, step: Int, label: @Composable (Int) -> String,
               onDone: (Int) -> Unit) {
    var pos by remember(value) { mutableFloatStateOf(value.toFloat()) }
    val snapped = ((pos / step).roundToInt() * step).coerceIn(range)
    Text(label(snapped), style = MaterialTheme.typography.labelLarge)
    Slider(
        value = pos,
        onValueChange = { pos = it },
        onValueChangeFinished = { onDone(snapped) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = ((range.last - range.first) / step - 1).takeIf { it <= MAX_SLIDER_TICKS } ?: 0,
    )
}

/** A row showing the current choice; tapping it opens a list to pick another */
@Composable
fun <T> ChoiceRow(title: String, current: T, choices: List<T>, label: (T) -> String,
                  onPick: (T) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = choices.isNotEmpty()) { open = true }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(label(current), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                LazyColumn(Modifier.heightIn(max = CHOICE_LIST_MAX_HEIGHT)) {
                    items(choices) { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable { open = false; if (c != current) onPick(c) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = c == current, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(label(c), Modifier.padding(vertical = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

fun fmt(pattern: String, vararg args: Any) = String.format(Locale.US, pattern, *args)

fun mhz(khz: Long) = if (khz > 0) fmt("%d MHz", khz / 1000) else "-"

fun duration(sec: Long): String {
    val d = sec / 86400; val h = sec % 86400 / 3600; val m = sec % 3600 / 60
    return if (d > 0) fmt("%dd %dh %dm", d, h, m) else fmt("%dh %dm", h, m)
}
