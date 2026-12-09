package com.suvkernel.suvparts.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.PowerAction

private fun PowerAction.icon(): ImageVector = when (this) {
    PowerAction.Reboot -> Icons.Outlined.RestartAlt
    PowerAction.Recovery -> Icons.Outlined.Healing
    PowerAction.Bootloader -> Icons.Outlined.Usb
    PowerAction.Fastbootd -> Icons.Outlined.DeveloperMode
    PowerAction.SoftReboot -> Icons.Outlined.Refresh
    PowerAction.SystemUi -> Icons.Outlined.Wallpaper
    PowerAction.PowerOff -> Icons.Outlined.PowerSettingsNew
}

/** Round power button for a screen header; opens the restart menu */
@Composable
fun PowerButton(onAction: (PowerAction) -> Unit) {
    var menu by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf<PowerAction?>(null) }
    Box(Modifier.size(44.dp).clip(CircleShape).background(Ink.Raised).clickable { menu = true },
        contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.PowerSettingsNew, stringResource(R.string.power_title), tint = Ink.Lime)
    }
    if (menu) {
        AlertDialog(
            onDismissRequest = { menu = false },
            containerColor = Ink.Panel,
            title = { Text(stringResource(R.string.power_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PowerAction.entries.forEach { a ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.Raised)
                            .clickable { menu = false; asking = a }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(a.icon(), null, tint = if (a == PowerAction.PowerOff) Ink.Coral else Ink.Lime)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(stringResource(a.label), color = Ink.Text, fontSize = 15.sp)
                                Text(stringResource(a.hint), color = Ink.Muted, fontSize = 12.sp, lineHeight = 16.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ menu = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    asking?.let { a ->
        AlertDialog(
            onDismissRequest = { asking = null },
            containerColor = Ink.Panel,
            icon = { Icon(a.icon(), null, tint = Ink.Lime) },
            title = { Text(stringResource(a.label)) },
            text = { Text(stringResource(a.hint), color = Ink.Muted) },
            confirmButton = { TextButton({ asking = null; onAction(a) }) { Text(stringResource(R.string.power_go)) } },
            dismissButton = { TextButton({ asking = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
