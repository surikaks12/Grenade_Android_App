package com.surikaks.grenade.feature

import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.offline.Difficulty
import com.surikaks.grenade.offline.SavedOfflineSummary

/** Names of the gameplay actions the referee function accepts. */
object ActionType {
    const val START = "start"
    const val PLAY = "play"
    const val DRAW = "draw"
    const val DECLARE = "declare"
    const val END = "end"
    const val NEXT = "next"
}

/** Where the player is in the guided tutorial. */
enum class TutorialStep { INTRO, PLAY_PAIR, DRAW, WAIT, FREE, DECLARE_HINT, RESULT }

/** Everything the screen needs to render. Immutable; replaced as a whole on every change. */
data class UiState(
    val name: String = "",
    val code: String = "",
    val scoreOthers: Boolean = true,
    val declareAfterDraw: Boolean = false,
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val isBusy: Boolean = false,
    val game: Game? = null,
    val selectedCardIds: Set<String> = emptySet(),
    val errorMessage: String? = null,
    val showDeclareDialog: Boolean = false,
    val isReady: Boolean = false,
    /** Set while playing offline against the computer; null for online games. */
    val offlineDifficulty: Difficulty? = null,
    /** The offline game saved on this phone, if any, so the offline page can offer to resume it. */
    val savedOffline: SavedOfflineSummary? = null,
    /** Set while the guided tutorial is running; null otherwise. */
    val tutorialStep: TutorialStep? = null,
    /** Whether the player has finished or skipped the tutorial before. */
    val tutorialSeen: Boolean = true,
    /** True while quick match is looking for other players. */
    val searching: Boolean = false,
    /** How many seconds the current search has lasted. */
    val searchSeconds: Int = 0,
) {
    val isOffline: Boolean get() = offlineDifficulty != null
    val isTutorial: Boolean get() = tutorialStep != null
}

/** User actions sent from the UI to the ViewModel (the "Intent" in MVI). */
sealed interface GameIntent {
    data class ChangeName(val value: String) : GameIntent
    data class ChangeCode(val value: String) : GameIntent
    data class ToggleScoreOthers(val value: Boolean) : GameIntent
    data class ToggleDeclareAfterDraw(val value: Boolean) : GameIntent
    data class EnterRoom(val create: Boolean) : GameIntent

    /** Start an offline game against [opponents] computer players (1 to 3). Replaces any saved offline game. */
    data class StartOffline(val opponents: Int, val difficulty: Difficulty) : GameIntent

    /** Continue the offline game saved on this phone. */
    data object ResumeOffline : GameIntent

    /** Start the guided practice round. It never touches the saved offline game. */
    data object StartTutorial : GameIntent

    /** The coach box's button: start the lesson, or finish the tutorial. */
    data object TutorialNext : GameIntent

    /** Quick match: look for other online players and start a game with whoever is found. */
    data object FindMatch : GameIntent

    /** Stop searching for a quick match. */
    data object CancelSearch : GameIntent

    /** Stop searching and start an offline game against one computer player instead. */
    data object SearchPlayComputer : GameIntent
    data class ToggleCard(val cardId: String) : GameIntent
    data class SendAction(val type: String, val targetId: String = "") : GameIntent
    data object RequestDeclare : GameIntent
    data object CancelDeclare : GameIntent
    data object ConfirmDeclare : GameIntent
    data object ShareInvite : GameIntent
    data object LeaveTable : GameIntent

    /** The current error message has been shown; clear it so the same error can appear again. */
    data object DismissError : GameIntent
}

/** One-time events the UI must perform exactly once (not part of [UiState]). */
sealed interface GameEffect {
    data class ShareInvite(val text: String) : GameEffect
}

/**
 * Applies a fresh snapshot to the UI state. Card selection is kept only while the
 * turn, stage and round are unchanged and the selected cards are still in the hand.
 */
fun reduceSnapshot(state: UiState, game: Game): UiState {
    val previous = state.game
    val contextChanged = previous == null ||
        previous.turnId != game.turnId ||
        previous.stage != game.stage ||
        previous.round != game.round
    val selection = if (contextChanged) {
        emptySet()
    } else {
        state.selectedCardIds.intersect(game.hand.map { it.id }.toSet())
    }
    return state.copy(
        game = game,
        code = game.code,
        selectedCardIds = selection,
        showDeclareDialog = false,
        isConnecting = false,
    )
}
