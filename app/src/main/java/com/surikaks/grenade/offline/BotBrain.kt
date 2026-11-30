package com.surikaks.grenade.offline

import com.surikaks.grenade.domain.Card
import kotlin.random.Random

/** What the computer knows about one opponent: how many cards they hold and which are publicly known. */
internal class Opponent(val handCount: Int, val knownCards: List<Card>)

/**
 * Everything a computer player is allowed to look at: its own hand, the previous play (the cards it may draw),
 * the average value of cards it has not seen, and the table. It never sees other players' hidden cards.
 */
internal class BotView(
    val hand: List<Card>,
    val available: List<Card>,
    val unseenAverage: Double,
    val opponents: List<Opponent>,
    val difficulty: Difficulty,
    val random: Random,
)

/** Decisions for the computer players, one set per difficulty. */
internal object BotBrain {
    /** Opponents tend to dump their high cards, so unknown cards count for less than the average. */
    private const val OPPONENT_DUMP_FACTOR = 0.6

    /** How much a hand's best next play lowers its worth. */
    private const val SYNERGY_WEIGHT = 0.4

    fun shouldDeclare(view: BotView): Boolean {
        val mine = handTotal(view.hand)
        return when (view.difficulty) {
            Difficulty.EASY -> mine <= 10
            Difficulty.MEDIUM -> mine <= 7
            Difficulty.HARD -> {
                if (mine <= 5) {
                    true
                } else {
                    val lowestOpponent = view.opponents.minOfOrNull { estimate(it, view.unseenAverage) }
                    lowestOpponent != null && mine <= 12 && mine + 3 < lowestOpponent
                }
            }
        }
    }

    fun choosePlay(view: BotView): List<Card> {
        val plays = legalPlays(view.hand)
        return when (view.difficulty) {
            Difficulty.EASY -> plays[view.random.nextInt(plays.size)]
            Difficulty.MEDIUM -> {
                val best = plays.maxOf { handTotal(it) }
                val top = plays.filter { handTotal(it) == best }
                top[view.random.nextInt(top.size)]
            }
            Difficulty.HARD -> plays.minByOrNull { hardScore(view, it) } ?: plays.first()
        }
    }

    /** The card to take from the previous play, or null to draw from the deck. */
    fun chooseDraw(view: BotView): Card? {
        if (view.available.isEmpty()) return null
        return when (view.difficulty) {
            Difficulty.EASY ->
                if (view.random.nextBoolean()) view.available[view.random.nextInt(view.available.size)] else null
            Difficulty.MEDIUM -> view.available.minByOrNull { cardValue(it) }?.takeIf { cardValue(it) <= 4 }
            Difficulty.HARD -> {
                val deckScore = handScore(view.hand) + view.unseenAverage
                val best = view.available.minByOrNull { handScore(view.hand + it) }
                if (best != null && handScore(view.hand + best) < deckScore) best else null
            }
        }
    }

    private fun estimate(opponent: Opponent, unseenAverage: Double): Double {
        val unknown = (opponent.handCount - opponent.knownCards.size).coerceAtLeast(0)
        return handTotal(opponent.knownCards) + unknown * unseenAverage * OPPONENT_DUMP_FACTOR
    }

    /** Lower is better: the hand's total, reduced a little if it holds a big group to play next turn. */
    private fun handScore(hand: List<Card>): Double {
        val bestPlay = legalPlays(hand).maxOfOrNull { handTotal(it) } ?: 0
        return handTotal(hand) - SYNERGY_WEIGHT * bestPlay
    }

    /** Expected hand after playing [play] and then taking the best draw, plus a penalty for handing over low cards. */
    private fun hardScore(view: BotView, play: List<Card>): Double {
        val remaining = view.hand.filter { card -> play.none { it.id == card.id } }
        val options = view.available.map { handScore(remaining + it) } + (handScore(remaining) + view.unseenAverage)
        val giveAway = play.count { cardValue(it) <= 3 }.toDouble()
        return (options.minOrNull() ?: 0.0) + giveAway
    }

    private fun combinations(items: List<Card>, size: Int): List<List<Card>> {
        if (size == 0) return listOf(emptyList())
        if (items.size < size) return emptyList()
        val head = items.first()
        val tail = items.drop(1)
        return combinations(tail, size - 1).map { listOf(head) + it } + combinations(tail, size)
    }

    /** Every legal play in a hand: singles, pairs, trips, quads and same-suit runs of three or more. */
    fun legalPlays(hand: List<Card>): List<List<Card>> {
        val plays = mutableListOf<List<Card>>()
        hand.forEach { plays += listOf(it) }
        hand.groupBy { it.rank }.values.forEach { group ->
            for (size in 2..group.size) plays += combinations(group, size)
        }
        hand.groupBy { it.suit }.values.forEach { suited ->
            val variants = if (suited.any { it.rank == 1 }) 2 else 1
            for (variant in 0 until variants) {
                val items = suited.map { (if (variant == 1 && it.rank == 1) 14 else it.rank) to it }.sortedBy { it.first }
                for (start in items.indices) {
                    var end = start
                    while (end + 1 < items.size && items[end + 1].first == items[end].first + 1) {
                        end++
                        if (end - start + 1 >= 3) plays += items.subList(start, end + 1).map { it.second }
                    }
                }
            }
        }
        return plays.filter { isLegalPlay(it) }.distinctBy { play -> play.map { it.id }.sorted() }
    }
}
