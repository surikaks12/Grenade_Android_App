package com.surikaks.grenade.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.feature.GameIntent
import com.surikaks.grenade.feature.TutorialStep
import com.surikaks.grenade.feature.UiState

/**
 * The coach box shown above the table during the guided tutorial. It says what to do next, has a Start or Finish
 * button on the first and last steps, and a Skip button on the others. The wording follows the tutorial step and,
 * on the last step, what actually happened in the round.
 */
@Composable
fun TutorialCoach(state: UiState, onIntent: (GameIntent) -> Unit) {
    val step = state.tutorialStep ?: return
    val game = state.game ?: return
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(coachText(step, game), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            when (step) {
                TutorialStep.INTRO -> Button({ onIntent(GameIntent.TutorialNext) }) { Text("Start") }
                TutorialStep.RESULT -> Button({ onIntent(GameIntent.TutorialNext) }) { Text("Finish") }
                else -> TextButton({ onIntent(GameIntent.LeaveTable) }) { Text("Skip") }
            }
        }
    }
}

private fun coachText(step: TutorialStep, game: Game): String = when (step) {
    TutorialStep.INTRO ->
        "Welcome! Everyone gets 5 cards. An ace is worth 1, J, Q and K are worth 10, and other cards are worth their number. " +
            "Keep your hand total low. Let's play a practice round."
    TutorialStep.PLAY_PAIR ->
        "Every turn starts by playing cards. Select both 7s (a pair), then tap Play. That removes 14 points from your hand."
    TutorialStep.DRAW ->
        "After playing you draw exactly one card: take it from the face-down deck, or pick one of the cards just played."
    TutorialStep.WAIT ->
        "Now the computer takes its turn. Watch what it plays and where it draws from."
    TutorialStep.FREE ->
        if (game.stage == Game.STAGE_DRAW) {
            "Draw one card, from the deck or from the previous play."
        } else {
            "Your turn. Play cards that lower your total: one card, a pair, three or four of a kind, or a run of 3 or more in the same suit."
        }
    TutorialStep.DECLARE_HINT ->
        "This is your third turn, so you can Declare. If every opponent's total is higher you win the round. " +
            "If anyone ties or is lower, you are caught. Declare when you are ready, or keep playing."
    TutorialStep.RESULT -> resultText(game)
}

private fun resultText(game: Game): String {
    val result = game.result ?: return "The round is over. Tap Finish to go back."
    val outcome = if (result.wasCaught) {
        "${result.declarer} was caught: an opponent had the same total or lower, so the declarer scores their own total " +
            "plus the highest opponent total."
    } else {
        "${result.declarer}'s declaration worked: every opponent had a higher total, so opponents score their hand totals."
    }
    return "$outcome Scores add up each round. Landing on 50, 100, 150 or 200 halves a score, and over 200 you are out. " +
        "That's the game!"
}

/** A one-screen reminder of the rules, opened from the ? button at the table. It can lead on to the full slides. */
@Composable
fun QuickRulesDialog(onClose: () -> Unit, onFullGuide: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Quick rules") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RuleLine("Goal", "Keep your hand total low. Ace 1, J, Q and K 10, other cards their number.")
                RuleLine("Your turn", "Play cards, then draw exactly one card from the deck or from the previous play.")
                RuleLine("Plays", "One card, a pair, three or four of a kind, or a run of 3 or more in the same suit. K-A-2 does not wrap.")
                RuleLine("Declare", "From your third turn. You are caught if any opponent has the same total or lower.")
                RuleLine("Caught", "You score your total plus the highest opponent total. Opponents with a higher total than yours score theirs.")
                RuleLine("Safe", "Opponents score their totals, or nothing, depending on the room setting.")
                RuleLine("Scores", "A changed score that lands on 50, 100, 150 or 200 is halved. Over 200 you are out.")
            }
        },
        confirmButton = { TextButton(onFullGuide) { Text("Full guide") } },
        dismissButton = { TextButton(onClose) { Text("Close") } },
    )
}

@Composable
private fun RuleLine(title: String, text: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
