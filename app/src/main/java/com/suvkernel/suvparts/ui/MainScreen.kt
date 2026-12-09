package com.suvkernel.suvparts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suvkernel.suvparts.R
import kotlinx.coroutines.delay

/** How often the live values refresh while the app is visible */
private const val REFRESH_INTERVAL_MS = 1000L

private enum class Tab(val icon: ImageVector, val label: Int) {
    Home(Icons.Outlined.Home, R.string.tab_home),
    Power(Icons.Outlined.BatteryChargingFull, R.string.tab_power),
    Display(Icons.Outlined.BrightnessMedium, R.string.tab_display),
    Tuning(Icons.Outlined.Tune, R.string.tab_tuning),
    Update(Icons.Outlined.SystemUpdate, R.string.tab_update),
}

@Composable
fun MainScreen(vm: MainViewModel = viewModel()) {
    val gate by vm.gate.collectAsStateWithLifecycle()
    when (val g = gate) {
        Gate.Checking -> Centered { CircularProgressIndicator() }
        Gate.NoRoot -> Blocked(stringResource(R.string.root_needed_title),
            stringResource(R.string.root_needed_body), vm::recheck)
        is Gate.NotSuvkernel -> Blocked(stringResource(R.string.not_suvkernel_title),
            stringResource(R.string.not_suvkernel_body, g.release.ifEmpty { "?" }), vm::recheck)
        Gate.Ready -> Tabs(vm)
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
private fun Blocked(title: String, body: String, onRetry: () -> Unit) = Centered {
    Icon(Icons.Outlined.Shield, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.error)
    Spacer(Modifier.size(16.dp))
    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.size(8.dp))
    Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.size(24.dp))
    Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Tabs(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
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
        message?.let {
            snackbar.showSnackbar(it)
            vm.messageShown()
        }
    }
    var editor by rememberSaveable { mutableIntStateOf(0) }

    if (editor == 1) {
        NodeEditor(vm, onClose = { editor = 0 })
        return
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(Tab.entries[tab].label)) }) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(t.icon, null) },
                        label = { Text(stringResource(t.label)) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val content: LazyListScope.() -> Unit = when (Tab.entries[tab]) {
            Tab.Home -> homeTab(vm)
            Tab.Power -> powerTab(vm)
            Tab.Display -> displayTab(vm)
            Tab.Tuning -> tuningTab(vm, openEditor = { editor = 1 })
            Tab.Update -> updateTab(vm)
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}
