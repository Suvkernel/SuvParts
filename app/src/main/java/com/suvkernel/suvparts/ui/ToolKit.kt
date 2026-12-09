package com.suvkernel.suvparts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Header of a full-screen tool: back arrow, title, a line under it, and an optional action */
@Composable
fun ToolHeader(title: String, sub: String?, onBack: () -> Unit, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("←", fontFamily = Mono, fontSize = 22.sp, color = Ink.Lime,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onBack).padding(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink.Text)
            if (sub != null) Text(sub, fontFamily = Mono, fontSize = 11.sp, color = Ink.Lime, maxLines = 1)
        }
        action?.invoke()
    }
}

/** Two or three tabs in a pill; the selected one is filled lime */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit,
                  modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Ink.Panel)
        .border(1.dp, Ink.Line, RoundedCornerShape(50)).padding(4.dp)) {
        options.forEach { o ->
            val on = o == selected
            Box(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) Ink.Lime else Ink.Panel)
                .clickable { onPick(o) }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(label(o), fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    color = if (on) Ink.Bg else Ink.Muted)
            }
        }
    }
}

/** Rounded search box with a clear button */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.Raised)
        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Search, null, tint = Ink.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = Ink.Faint, fontSize = 15.sp, maxLines = 1)
            BasicTextField(value, onChange, singleLine = true, cursorBrush = SolidColor(Ink.Lime),
                textStyle = TextStyle(color = Ink.Text, fontSize = 15.sp), modifier = Modifier.fillMaxWidth())
        }
        if (value.isNotEmpty()) Icon(Icons.Outlined.Close, null, tint = Ink.Muted,
            modifier = Modifier.size(20.dp).clip(RoundedCornerShape(50)).clickable { onChange("") })
    }
}

/** A rounded group of rows separated by thin lines, like a settings list */
@Composable
fun RowGroup(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink.Panel)
        .border(1.dp, Ink.Line, RoundedCornerShape(20.dp))) { content() }
}

@Composable
fun RowDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(Ink.Line))
}

/** Values longer than this go under their label instead of beside it */
private const val DETAIL_INLINE_CHARS = 22

/** A label and value; a long value goes on its own line under the label */
@Composable
fun DetailRow(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color = Ink.Text,
              modifier: Modifier = Modifier) {
    if (value.length <= DETAIL_INLINE_CHARS) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Ink.Muted, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(value, color = valueColor, fontFamily = Mono, fontSize = 14.sp)
        }
    } else {
        Column(modifier.fillMaxWidth()) {
            Text(label, color = Ink.Muted, fontSize = 15.sp)
            Text(value, color = valueColor, fontFamily = Mono, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

/** First, middle and last rows of a group drawn as separate lazy items, rounded only at the ends */
fun groupShape(index: Int, count: Int): androidx.compose.ui.graphics.Shape {
    val r = 20.dp
    return RoundedCornerShape(
        topStart = if (index == 0) r else 0.dp, topEnd = if (index == 0) r else 0.dp,
        bottomStart = if (index == count - 1) r else 0.dp, bottomEnd = if (index == count - 1) r else 0.dp,
    )
}

/** Size in kB or MB from bytes */
fun bytes(b: Long): String = when {
    b >= 1 shl 20 -> fmt("%.1f MB", b / 1048576.0)
    b >= 1 shl 10 -> fmt("%d kB", b / 1024)
    else -> "$b B"
}

/** Space between the rows of a tool screen */
val TOOL_GAP = Arrangement.spacedBy(10.dp)
