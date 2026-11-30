package com.surikaks.grenade.domain

/** Highest card value; jack, queen and king all score this many points. */
private const val MAX_CARD_VALUE = 10

/** A playing card as sent by the server. Rank 1 is an ace; 11, 12 and 13 are J, Q and K. */
data class Card(val id: String, val suit: String, val rank: Int) {
    /** Short text shown on the card, for example "A♠" or "10♥". */
    val label: String
        get() = when (rank) {
            1 -> "A"
            11 -> "J"
            12 -> "Q"
            13 -> "K"
            else -> rank.toString()
        } + suit
}

/** A seat at the table. [count] is the number of cards in that player's hand. */
data class Player(
    val id: String,
    val name: String,
    val score: Int,
    val isOut: Boolean,
    val isConnected: Boolean,
    val count: Int,
)

/** Room options chosen by the host when the room is created. */
data class Settings(
    val scoreOthers: Boolean = true,
    val declareTiming: String = DECLARE_BEFORE,
) {
    companion object {
        const val DECLARE_BEFORE = "before"
        const val DECLARE_AFTER = "after"
    }
}

/** How one player's score changed at the end of a round. */
data class ScoreChange(
    val before: Int,
    val added: Int,
    val wasHalved: Boolean,
    val after: Int,
    val isOut: Boolean,
)

/** One player's revealed hand and score change after a declaration. */
data class RevealedHand(
    val name: String,
    val total: Int,
    val hand: List<Card>,
    val scoring: ScoreChange,
)

/** Outcome of a round, shown after somebody declares. */
data class RoundResult(
    val declarer: String,
    val total: Int,
    val wasCaught: Boolean,
    val hands: List<RevealedHand>,
)

/**
 * The most recent draw, so every player can animate it. [source] is "deck" or "previous".
 * [card] is only set for a draw from the previous play (those cards are public). [seq] increases with every draw.
 */
data class LastDraw(
    val byId: String,
    val source: String,
    val card: Card?,
    val seq: Long,
)

/**
 * Immutable snapshot of the room from the viewpoint of the local player.
 * The server is authoritative; the client never recomputes rules or scores.
 */
data class Game(
    val code: String,
    val hostId: String,
    val myId: String,
    val phase: String,
    val stage: String,
    val round: Int,
    val turnId: String,
    val message: String,
    val settings: Settings,
    val deckCount: Int,
    val available: List<Card>,
    val pending: List<Card>,
    val hand: List<Card>,
    val players: List<Player>,
    val result: RoundResult?,
    val winnerId: String,
    val lastDraw: LastDraw? = null,
) {
    /** True while a round is running and it is the local player's turn. */
    val isMyTurn: Boolean get() = phase == PHASE_PLAY && turnId == myId

    /** Sum of the local hand using the game's scoring (ace 1, face cards 10). */
    val handTotal: Int get() = hand.sumOf { minOf(it.rank, MAX_CARD_VALUE) }

    /** Whether the declare button should be enabled; the server still enforces turn-count rules. */
    val canDeclare: Boolean
        get() = isMyTurn && stage == if (settings.declareTiming == Settings.DECLARE_AFTER) STAGE_DECLARE else STAGE_DISCARD

    companion object {
        const val PHASE_LOBBY = "lobby"
        const val PHASE_PLAY = "play"
        const val PHASE_RESULTS = "results"
        const val PHASE_FINISHED = "finished"
        const val STAGE_DISCARD = "discard"
        const val STAGE_DRAW = "draw"
        const val STAGE_DECLARE = "declare"
    }
}
