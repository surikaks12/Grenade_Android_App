package com.surikaks.grenade.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val HowToPlaySteps = listOf(
    "Goal" to "Keep your hand total low and declare at the right moment. Scores add up over rounds, and players who go over 200 are eliminated. The last player standing wins.",
    "Your turn" to "First play cards from your hand: a single card, a pair, three or four of a kind, or a same-suit run of 3 or more. Ace is low or high, with no wraparound.",
    "Draw" to "Then draw exactly one card, either from the deck or from the previous play. You can never draw from your own current play.",
    "Declare" to "When you think your hand is the lowest, declare. Declarations unlock on your third turn of each round. The room's setting decides whether you declare at the start of your turn or after playing and drawing.",
    "Getting caught" to "If any opponent has a tied or lower total, you are caught. You then add your own total plus the highest other active total to your score.",
    "Scoring" to "If your declaration succeeds, opponents score their hand totals or zero, depending on the room setting. A positive score that is an exact multiple of 50 is halved once.",
    "Next round" to "The winner of a round starts the next one. If a declaration is caught, the opponent with the lowest hand wins; ties go to the first player after the declarer.",
)

/** A card on the main page that expands to explain the game. Collapsed by default; the state survives rotation. */
@Composable
fun HowToPlaySection() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ElevatedCard(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("How to play", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(if (expanded) "▲" else "▼")
            }
            if (expanded) {
                HowToPlaySteps.forEachIndexed { index, (title, body) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${index + 1}. $title", style = MaterialTheme.typography.titleSmall)
                        Text(body, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
