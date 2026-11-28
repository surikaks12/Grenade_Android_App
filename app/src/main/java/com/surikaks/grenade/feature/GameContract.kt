package com.surikaks.grenade.feature

import com.surikaks.grenade.domain.Game
import java.net.URI

/** Names of the server's `action` types. */
object ActionType {
    const val START = "start"
    const val REMOVE = "remove"
    const val PLAY = "play"
    const val DRAW = "draw"
    const val DECLARE = "declare"
    const val END = "end"
    const val NEXT = "next"
}

/** Everything the screen needs to render. Immutable; replaced as a whole on every change. */
data class UiState(
    val server: String = "",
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
)

/** User actions sent from the UI to the ViewModel (the "Intent" in MVI). */
sealed interface GameIntent {
    data class ChangeServer(val value: String) : GameIntent
    data class ChangeName(val value: String) : GameIntent
    data class ChangeCode(val value: String) : GameIntent
    data class ToggleScoreOthers(val value: Boolean) : GameIntent
    data class ToggleDeclareAfterDraw(val value: Boolean) : GameIntent
    data class EnterRoom(val create: Boolean) : GameIntent
    data class ToggleCard(val cardId: String) : GameIntent
    data class SendAction(val type: String, val targetId: String = "") : GameIntent
    data object RequestDeclare : GameIntent
    data object CancelDeclare : GameIntent
    data object ConfirmDeclare : GameIntent
    data object ShareInvite : GameIntent
    data object LeaveTable : GameIntent
}

/** One-time events the UI must perform exactly once (not part of [UiState]). */
sealed interface GameEffect {
    data class ShareInvite(val text: String) : GameEffect
}

/**
 * Applies a fresh server snapshot to the UI state. Card selection is kept only while the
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

/** Returns a clean http(s) origin such as `https://host:3000`, or null if [raw] is not one. */
fun normalizeServerOrigin(raw: String): String? {
    val uri = runCatching { URI(raw.trim().trimEnd('/')) }.getOrNull() ?: return null
    val hasValidScheme = uri.scheme == "https" || uri.scheme == "http"
    val isBareOrigin = uri.path.isNullOrEmpty() && uri.rawQuery == null && uri.rawFragment == null
    return if (hasValidScheme && !uri.host.isNullOrBlank() && isBareOrigin) uri.toString() else null
}
