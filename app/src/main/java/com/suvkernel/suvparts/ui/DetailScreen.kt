package com.suvkernel.suvparts.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.InfoDetail.Kind
import kotlinx.coroutines.delay

/** Live values refresh this often; kernel and build facts barely change, so slower */
private const val LIVE_REFRESH_MS = 2000L
private const val SLOW_REFRESH_MS = 10_000L

private fun titleOf(k: Kind) = when (k) {
    Kind.Kernel -> R.string.kernel_title
    Kind.Battery -> R.string.details_battery
    Kind.Processor -> R.string.cpu_now_title
    Kind.Heat -> R.string.heat_title
    Kind.Sleep -> R.string.sleep_title
    Kind.Memory -> R.string.memory_title
}

/** Everything the kernel says about one Home card, grouped and searchable */
@Composable
fun DetailScreen(vm: MainViewModel, kind: Kind, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(kind, lifecycle) {
        vm.clearDetail()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) {
            vm.loadDetail(kind)
            delay(if (kind == Kind.Kernel || kind == Kind.Sleep) SLOW_REFRESH_MS else LIVE_REFRESH_MS)
        } }
    }
    val sections by vm.detail.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(Ink.Bg).statusBarsPadding()) {
        val title = stringResource(titleOf(kind))
        ToolHeader(title, stringResource(R.string.details_live), onClose) {
            TextButton({
                val text = sections.orEmpty().joinToString("\n\n") { s ->
                    s.title + "\n" + s.rows.joinToString("\n") { "  ${it.label}: ${it.value}" }
                }
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText(title, "$title\n\n$text"))
            }) { Text(stringResource(R.string.details_copy), color = Ink.Lime) }
        }
        val all = sections
        if (all == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Loader() }; return@Column }
        val q = query.trim()
        val shown = all.map { s ->
            if (q.isEmpty() || s.title.contains(q, true)) s
            else s.copy(rows = s.rows.filter { it.label.contains(q, true) || it.value.contains(q, true) })
        }.filter { it.rows.isNotEmpty() }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = TOOL_GAP,
        ) {
            item { SearchField(query, { query = it }, stringResource(R.string.details_search)) }
            shown.forEachIndexed { i, s ->
                item(key = "h$i${s.title}") { SectionLabel(i + 1, s.title) }
                item(key = "g$i${s.title}") {
                    RowGroup {
                        s.rows.forEachIndexed { j, r ->
                            if (j > 0) RowDivider()
                            DetailRow(r.label, r.value, modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp))
                        }
                    }
                }
            }
            if (shown.isEmpty()) item { Hint(stringResource(R.string.details_none)) }
            item { Box(Modifier.navigationBarsPadding().padding(4.dp)) }
        }
    }
}
