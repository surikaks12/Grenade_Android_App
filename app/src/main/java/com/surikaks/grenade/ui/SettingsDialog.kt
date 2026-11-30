package com.surikaks.grenade.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A small round settings (gear) button. */
@Composable
fun SettingsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(36.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text("\u2699\uFE0E", fontSize = 20.sp)
        }
    }
}

/** The settings and rules buttons, side by side. They are on every screen. */
@Composable
fun HelpAndSettings(onHelp: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsButton(onSettings)
        HelpButton(onHelp)
    }
}

/** The settings window. Right now it has one option: vibration on or off. */
@Composable
fun SettingsDialog(vibrationOn: Boolean, onVibrationChange: (Boolean) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Settings") },
        text = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Vibration", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Two short buzzes when the game rejects a move.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = vibrationOn, onCheckedChange = onVibrationChange)
            }
        },
        confirmButton = { TextButton(onClose) { Text("Done") } },
    )
}
