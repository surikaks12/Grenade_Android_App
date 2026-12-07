package com.surikaks.grenade.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.surikaks.grenade.feature.GameIntent
import com.surikaks.grenade.feature.UiState

/** After this many seconds of searching, the dialog offers a game against the computer instead. */
private const val COMPUTER_OFFER_SECONDS = 15

/**
 * Shown while quick match looks for other players. It counts the seconds, has a Cancel button (also used
 * by the back button or a tap outside), and from 15 seconds on offers a game against the computer, so
 * a player is never stuck waiting in an empty queue. That button calls [onPlayComputer], which stops the
 * search and opens the offline page, where the player chooses the number of opponents and the difficulty.
 */
@Composable
fun MatchSearchDialog(state: UiState, onIntent: (GameIntent) -> Unit, onPlayComputer: () -> Unit) {
    val offerComputer = state.searchSeconds >= COMPUTER_OFFER_SECONDS
    AlertDialog(
        onDismissRequest = { onIntent(GameIntent.CancelSearch) },
        title = { Text("Finding players") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                    Text("Searching\u2026 ${state.searchSeconds} s")
                }
                Text(
                    if (offerComputer) {
                        "Nobody else is searching yet. Keep waiting, or play the computer instead."
                    } else {
                        "The game starts as soon as another player is found."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            if (offerComputer) TextButton(onPlayComputer) { Text("Play computer") }
        },
        dismissButton = { TextButton({ onIntent(GameIntent.CancelSearch) }) { Text("Cancel") } },
    )
}
