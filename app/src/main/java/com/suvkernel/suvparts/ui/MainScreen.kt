package com.suvkernel.suvparts.ui

import com.suvkernel.suvparts.data.InfoDetail
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.ui.liquid.LiquidGlassBottomBar
import com.suvkernel.suvparts.ui.liquid.LiquidGlassBottomBarItem
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import kotlinx.coroutines.delay

/** How often the live values refresh while the app is visible */
private const val REFRESH_INTERVAL_MS = 1000L

private enum class Tab(val icon: ImageVector, val label: Int) {
    Home(Icons.Outlined.GridView, R.string.tab_home),
    Power(Icons.Outlined.BatteryChargingFull, R.string.tab_power),
    Display(Icons.Outlined.BrightnessMedium, R.string.tab_display),
    Tune(Icons.Outlined.Tune, R.string.tab_tuning),
    Update(Icons.Outlined.SystemUpdate, R.string.tab_update),
}

/** Full-screen tools opened from the Tune tab */
/** Cross-fade between the start-up check and the app */
private const val FADE_MS = 350

enum class Tool(val detail: InfoDetail.Kind? = null) {
    None, Files, Log, Apps, Modules, Drain, Settings,
    KernelInfo(InfoDetail.Kind.Kernel), BatteryInfo(InfoDetail.Kind.Battery), CpuInfo(InfoDetail.Kind.Processor),
    HeatInfo(InfoDetail.Kind.Heat), SleepInfo(InfoDetail.Kind.Sleep), MemInfo(InfoDetail.Kind.Memory),
}

@Composable
fun MainScreen(vm: MainViewModel = viewModel()) {
    val gate by vm.gate.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(Ink.Bg)) {
        // Fade between checking, blocked and the app instead of cutting
        Crossfade(gate, animationSpec = tween(FADE_MS), label = "gate") { g -> when (g) {
            Gate.Checking -> Centered {
                Text("SuvParts", color = Ink.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Loader(stringResource(R.string.loading_gate))
            }
            Gate.NoRoot -> Blocked("ROOT", stringResource(R.string.root_needed_title),
                stringResource(R.string.root_needed_body), vm::recheck)
            is Gate.NotSuvkernel -> Blocked("KERNEL", stringResource(R.string.not_suvkernel_title),
                stringResource(R.string.not_suvkernel_body, g.release.ifEmpty { "?" }), vm::recheck)
            Gate.Ready -> Tabs(vm)
        } }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) { content() }
}

@Composable
private fun Blocked(tag: String, title: String, body: String, onRetry: () -> Unit) = Centered {
    Tag(tag, Ink.Coral)
    Spacer(Modifier.height(16.dp))
    Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(10.dp))
    Text(body, style = MaterialTheme.typography.bodyMedium, color = Ink.Muted, textAlign = TextAlign.Center)
    Spacer(Modifier.height(28.dp))
    ActionButton(stringResource(R.string.retry), onClick = onRetry)
}

@Composable
private fun Tabs(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val openUpdates by MainActivity.openUpdates.collectAsStateWithLifecycle()
    LaunchedEffect(openUpdates) {
        if (openUpdates) { tab = Tab.Update.ordinal; MainActivity.openUpdates.value = false }
    }
    var tool by rememberSaveable { mutableStateOf(Tool.None) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vm.refreshLive()
                delay(REFRESH_INTERVAL_MS)
            }
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }

    val snap by vm.snap.collectAsStateWithLifecycle()
    if (snap.kernelRelease.isEmpty()) {
        Centered { Loader(stringResource(R.string.loading_kernel)) }
        return
    }

    // A list per tab, so each tab starts at its top. Kept above the tools, so
    // coming back from one returns to the same spot instead of the top.
    val state = rememberLazyListState()
    LaunchedEffect(tab) { state.scrollToItem(0) }

    when (tool) {
        Tool.Files -> { NodeEditor(vm, onClose = { tool = Tool.None }); return }
        Tool.Log -> { KernelLogScreen(vm, onClose = { tool = Tool.None }); return }
        Tool.Apps -> { AppsScreen(vm, onClose = { tool = Tool.None }); return }
        Tool.Modules -> { ModulesScreen(vm, onClose = { tool = Tool.None }); return }
        Tool.Drain -> { DrainScreen(vm, onClose = { tool = Tool.None }); return }
        Tool.Settings -> { SettingsScreen(vm, onClose = { tool = Tool.None }); return }
        Tool.None -> Unit
        else -> tool.detail?.let { DetailScreen(vm, it, onClose = { tool = Tool.None }); return }
    }

    // The page is drawn into a backdrop layer so the glass tab bar can blur and bend it
    val backdrop = rememberLayerBackdrop()
    val content: LazyListScope.() -> Unit = when (Tab.entries[tab]) {
        Tab.Home -> homeTab(vm, open = { tool = it })
        Tab.Power -> powerTab(vm, open = { tool = it })
        Tab.Display -> displayTab(vm)
        Tab.Tune -> tuneTab(vm, open = { tool = it })
        Tab.Update -> updateTab(vm)
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().layerBackdrop(backdrop).background(Ink.Bg).statusBarsPadding(),
            state = state,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = BAR_CLEARANCE),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
        GlassBar(tab, backdrop, Modifier.align(Alignment.BottomCenter)) { tab = it }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
            .padding(bottom = BAR_HEIGHT + 12.dp))
    }
}

/** Room under the last item so it can scroll clear of the floating tab bar */
private val BAR_HEIGHT = 64.dp
private val BAR_CLEARANCE = 120.dp
private val TAB_MIN_WIDTH = 66.dp

/** SuvMusic's liquid glass tab bar: drag across it or tap a tab */
@Composable
private fun GlassBar(selected: Int, backdrop: Backdrop, modifier: Modifier, onSelect: (Int) -> Unit) {
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
        LiquidGlassBottomBar(
            selectedIndex = selected,
            onSelected = onSelect,
            backdrop = backdrop,
            tabsCount = Tab.entries.size,
        ) { activate ->
            Tab.entries.forEachIndexed { i, t ->
                val on = i == selected
                LiquidGlassBottomBarItem(
                    selected = on, onClick = { activate(i) },
                    modifier = Modifier.defaultMinSize(minWidth = TAB_MIN_WIDTH),
                ) {
                    Icon(t.icon, stringResource(t.label), Modifier.size(22.dp))
                    Text(stringResource(t.label), fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
