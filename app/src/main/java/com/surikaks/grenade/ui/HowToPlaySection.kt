package com.surikaks.grenade.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.surikaks.grenade.domain.Settings

private val HowToPlaySteps = listOf(
    "Goal" to "Keep your hand total low and declare at the right moment. Scores add up over rounds, and players who go over 200 are eliminated. The last player standing wins.",
    "Your turn" to "First play cards from your hand: a single card, a pair, three or four of a kind, or a same-suit run of 3 or more. Ace is low or high, with no wraparound.",
    "Draw" to "Then draw exactly one card, either from the deck or from the previous play. You can never draw from your own current play.",
    "Declare" to "When you think your hand is the lowest, declare. Declarations unlock on your third turn of each round. The room's setting decides whether you declare at the start of your turn or after playing and drawing.",
    "Getting caught" to "If any opponent has a tied or lower total, you are caught. You add your own total plus the highest other active total to your score, and every opponent with a higher total than yours adds their own total. Opponents with a tied or lower total add nothing.",
    "Scoring" to "If your declaration succeeds, opponents score their hand totals or zero, depending on the room setting. If a round changes a player's score and it lands exactly on a positive multiple of 50, it is halved. A score that stays on a multiple of 50 because nothing was added is not halved again.",
    "Next round" to "The winner of a round starts the next one. If a declaration is caught, the opponent with the lowest hand wins; ties go to the first player after the declarer.",
)

/** A small round question-mark button that opens the rules. */
@Composable
fun HelpButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(36.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text("?", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * The rules as a full-screen overlay. The title bar with the close button stays put while the rules scroll,
 * and the phone's back button closes it too. [settings] adds the current room's options when there is a room.
 */
@Composable
fun RulesOverlay(settings: Settings?, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("How to play", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("\u2715", fontSize = 22.sp) }
                }
                HorizontalDivider()
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HowToPlaySteps.forEachIndexed { index, (title, body) ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("${index + 1}. $title", style = MaterialTheme.typography.titleSmall)
                            Text(body, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (settings != null) {
                        val timing = if (settings.declareTiming == Settings.DECLARE_AFTER) "after playing and drawing" else "at the start of your turn"
                        val others = if (settings.scoreOthers) "score their hand totals" else "score zero"
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("This room", style = MaterialTheme.typography.titleSmall)
                            Text("Declaring: $timing. On a successful declaration, opponents $others.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text("Rooms are deleted after 2 hours without activity.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
