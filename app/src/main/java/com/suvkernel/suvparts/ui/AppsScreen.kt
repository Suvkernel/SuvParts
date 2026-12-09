package com.suvkernel.suvparts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.apps.AppRule
import com.suvkernel.suvparts.data.KernelRepo.Profile

private val ICON_SIZE = 40.dp
private const val ICON_PX = 96

/** Pick apps and what changes while each one is on screen */
@Composable
fun AppsScreen(vm: MainViewModel, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { vm.loadApps() }
    // The user may have switched the watcher in Android's own settings meanwhile
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshWatcher() }
    val apps by vm.apps.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val watcherOn by vm.watcherOn.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<LaunchableApp?>(null) }

    Column(Modifier.fillMaxSize().background(Ink.Bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontFamily = Mono, fontSize = 22.sp, color = Ink.Lime,
                modifier = Modifier.clickable(onClick = onClose).padding(end = 14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.apps_title), fontSize = 22.sp)
                Hint(stringResource(R.string.apps_count, rules.size))
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Panel(stringResource(R.string.apps_watcher_title), explain(R.string.ex_apps, R.string.ex_apps_when),
                    accent = watcherOn) {
                    SwitchRow(stringResource(R.string.apps_watcher_switch),
                        stringResource(if (watcherOn) R.string.apps_watcher_on else R.string.apps_watcher_off),
                        watcherOn, onChange = vm::setWatcher)
                }
            }
            item {
                OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text(stringResource(R.string.apps_search)) })
            }
            val list = apps
            if (list == null) {
                item { CircularProgressIndicator(color = Ink.Lime) }
            } else {
                val shown = list.filter { filter.isBlank() || it.label.contains(filter, true) || it.pkg.contains(filter, true) }
                    // Apps with a rule first
                    .sortedBy { if (it.pkg in rules) 0 else 1 }
                items(shown, key = { it.pkg }) { app -> AppRow(app, rules[app.pkg]) { editing = app } }
            }
        }
    }
    editing?.let { app ->
        RuleDialog(app, rules[app.pkg] ?: AppRule(app.pkg), onDismiss = { editing = null }) {
            vm.setRule(it)
            editing = null
        }
    }
}

@Composable
private fun AppRow(app: LaunchableApp, rule: AppRule?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (rule != null) Ink.Panel else Ink.Bg).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = remember(app.pkg) { app.icon?.toBitmap(ICON_PX, ICON_PX)?.asImageBitmap() }
        if (icon != null) Image(icon, null, Modifier.size(ICON_SIZE).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Hint(rule?.let { ruleSummary(it) } ?: app.pkg)
        }
    }
}

@Composable
private fun ruleSummary(r: AppRule): String = listOfNotNull(
    r.profile?.let { profileName(it) },
    if (r.fastTouch) stringResource(R.string.rule_fast_touch_short) else null,
    if (r.bypassCharging) stringResource(R.string.rule_bypass_short) else null,
).joinToString(" · ")

@Composable
private fun profileName(p: Profile) = stringResource(when (p) {
    Profile.Battery -> R.string.profile_battery
    Profile.Balanced -> R.string.profile_balanced
    Profile.Gaming -> R.string.profile_gaming
})

@Composable
private fun RuleDialog(app: LaunchableApp, start: AppRule, onDismiss: () -> Unit, onSave: (AppRule) -> Unit) {
    var rule by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Ink.Panel,
        title = { Text(app.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.rule_profile))
                val choices = listOf<Profile?>(null) + Profile.entries
                val names = choices.associateWith { p -> p?.let { profileName(it) } ?: stringResource(R.string.rule_profile_none) }
                Chips(choices, rule.profile, { names.getValue(it) }) {
                    rule = rule.copy(profile = it)
                }
                SwitchRow(stringResource(R.string.rule_fast_touch), stringResource(R.string.rule_fast_touch_hint),
                    rule.fastTouch) { rule = rule.copy(fastTouch = it) }
                SwitchRow(stringResource(R.string.rule_bypass), stringResource(R.string.rule_bypass_hint),
                    rule.bypassCharging) { rule = rule.copy(bypassCharging = it) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(rule) }) { Text(stringResource(R.string.rule_save)) } },
        dismissButton = {
            Row {
                if (!start.isEmpty) TextButton(onClick = { onSave(AppRule(app.pkg)) }) { Text(stringResource(R.string.rule_remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
