package com.surikaks.grenade.offline

import com.surikaks.grenade.domain.Card
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.domain.LastDraw
import com.surikaks.grenade.domain.Player
import com.surikaks.grenade.domain.RevealedHand
import com.surikaks.grenade.domain.RoundResult
import com.surikaks.grenade.domain.ScoreChange
import com.surikaks.grenade.domain.Settings
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** A move the rules do not allow. The message is safe to show to the player. */
class RuleException(message: String) : Exception(message)

/** How well the computer players play. */
enum class Difficulty(val label: String, val description: String) {
    EASY("Easy", "Plays random legal moves and declares early, often getting caught."),
    MEDIUM("Medium", "Plays its highest-scoring group, takes low cards, and declares on a low total."),
    HARD("Hard", "Tracks the cards it has seen, declares early when it thinks your total is higher, and later only on a very low total."),
}

/** What the offline page shows about a saved game: enough to recognise it and decide whether to resume. */
data class SavedOfflineSummary(
    val opponents: Int,
    val difficulty: Difficulty,
    val round: Int,
    val playerName: String,
)

const val OFFLINE_CODE = "OFFLINE"
const val HUMAN_ID = "me"

private const val HAND_SIZE = 5
private const val MAX_CARD_VALUE = 10
private const val ACE_HIGH_RANK = 14
private const val MIN_RUN_LENGTH = 3
private const val MIN_DECLARE_TURN = 3
private const val HALVING_STEP = 50
private const val ELIMINATION_SCORE = 200
private const val MAX_NAME_LENGTH = 24

private val SUITS = listOf("\u2660", "\u2665", "\u2666", "\u2663")
private val BOT_NAMES = listOf("Rex", "Nova", "Bolt")

/** Ace 1, number cards face value, J/Q/K 10. */
internal fun cardValue(card: Card): Int = minOf(card.rank, MAX_CARD_VALUE)

internal fun handTotal(cards: List<Card>): Int = cards.sumOf { cardValue(it) }

/** All 52 cards in a fixed order. */
internal fun orderedDeck(): List<Card> =
    SUITS.flatMap { suit -> (1..13).map { rank -> Card("$suit$rank", suit, rank) } }

private fun isConsecutive(ranks: List<Int>): Boolean {
    val sorted = ranks.sorted()
    return sorted.indices.all { it == 0 || sorted[it] == sorted[it - 1] + 1 }
}

/**
 * Is this selection a legal play? A single card, a pair, three or four of a kind, or a same-suit run
 * of at least three. Aces are low or high; there is no wraparound (K-A-2 is invalid).
 */
internal fun isLegalPlay(cards: List<Card>): Boolean {
    if (cards.isEmpty()) return false
    if (cards.size == 1) return true
    if (cards.size <= 4 && cards.all { it.rank == cards[0].rank }) return true
    if (cards.size < MIN_RUN_LENGTH) return false
    if (!cards.all { it.suit == cards[0].suit }) return false
    val low = cards.map { it.rank }
    val high = cards.map { if (it.rank == 1) ACE_HIGH_RANK else it.rank }
    return isConsecutive(low) || isConsecutive(high)
}

/** Tells the player why a selection is not a legal play, in plain words. */
internal fun explainIllegalPlay(cards: List<Card>): String {
    if (cards.isEmpty()) return "Select at least one card to play."
    val sameSuit = cards.all { it.suit == cards[0].suit }
    return when {
        cards.size == 2 ->
            "Two cards must be a pair: the same rank, like two 7s. A run needs at least 3 cards."
        sameSuit ->
            "A run must be 3 or more cards of the same suit in order, like 4-5-6. Aces can be low or high, but K-A-2 does not wrap around."
        else ->
            "Those cards do not go together. Play one card, a pair, three or four of a kind, or a run of 3 or more cards in the same suit."
    }
}

/**
 * The fixed deal for the tutorial. You hold a pair of 7s, the computer holds a plain hand, and the first cards
 * drawn are low, so the first turns teach playing a pair and drawing without surprises.
 */
object TutorialDeck {
    /** The two 7s the tutorial asks the player to play first. */
    val PAIR_IDS: Set<String> = setOf("\u26607", "\u26657")

    fun cards(): List<Card> {
        val all = orderedDeck().associateBy { it.id }
        val head = listOf(
            "\u26607", "\u26657", "\u26662", "\u26634", "\u266013",
            "\u26639", "\u26665", "\u266512", "\u26603", "\u26668",
        )
        val drawOrder = listOf("\u26633", "\u26651", "\u26602", "\u26631")
        val used = (head + drawOrder).toSet()
        val rest = orderedDeck().filter { it.id !in used }
        return head.map { all.getValue(it) } + rest + drawOrder.reversed().map { all.getValue(it) }
    }
}

private fun Card.toJson(): JSONObject = JSONObject().put("id", id).put("suit", suit).put("rank", rank)

private fun JSONObject.toCard(): Card = Card(getString("id"), getString("suit"), getInt("rank"))

private fun List<Card>.toJsonArray(): JSONArray {
    val array = JSONArray()
    for (card in this) array.put(card.toJson())
    return array
}

private fun JSONArray.toCards(): MutableList<Card> = MutableList(length()) { index -> getJSONObject(index).toCard() }

private class Seat(val id: String, val name: String, val isBot: Boolean) {
    var score = 0
    var isOut = false
    var hand: MutableList<Card> = mutableListOf()
    var turnsStarted = 0
}

/**
 * A complete Grenade game that runs on the phone: the same rules as the online referee in functions/game.js,
 * with the player at seat "me" and 1 to 3 computer players. Room options are the defaults (opponents score their
 * hands after a successful declaration, and declaring is allowed at the start of a turn).
 *
 * The whole game can be saved with [toJson] and brought back with [fromJson], so an offline game can be resumed.
 * [scriptedDeck], if given, is used instead of a shuffle for round 1 (the tutorial uses it).
 */
class OfflineGame(
    humanName: String,
    botCount: Int,
    val difficulty: Difficulty,
    private val random: Random = Random.Default,
    saved: JSONObject? = null,
    private val scriptedDeck: List<Card>? = null,
) {
    private val human = Seat(HUMAN_ID, humanName.trim().take(MAX_NAME_LENGTH).ifEmpty { "Player" }, isBot = false)
    private val seats: List<Seat> = listOf(human) +
        (1..botCount.coerceIn(1, BOT_NAMES.size)).map { Seat("bot$it", BOT_NAMES[it - 1], isBot = true) }
    private val settings = Settings()

    private var phase = Game.PHASE_LOBBY
    private var stage = ""
    private var round = 0
    private var turn = ""
    private var message = ""
    private var deck: MutableList<Card> = mutableListOf()
    private var discard: MutableList<Card> = mutableListOf()
    private var available: List<Card> = emptyList()
    private var pending: List<Card> = emptyList()
    private var lastDraw: LastDraw? = null
    private var drawSeq = 0L
    private var result: RoundResult? = null
    private var winnerId = ""
    private var roundWinnerId = ""

    /** Cards a player is publicly known to hold because they took them from the previous play. */
    private val known = mutableMapOf<String, MutableList<Card>>()

    init {
        if (saved != null) restore(saved) else startRound()
    }

    val isBotTurn: Boolean
        get() = phase == Game.PHASE_PLAY && seats.first { it.id == turn }.isBot

    fun humanPlay(ids: List<String>) = play(human, ids)

    fun humanDraw(source: String, id: String) = draw(human, source, id)

    fun humanDeclare() = declare(human)

    fun humanNextRound() {
        if (phase != Game.PHASE_RESULTS) throw RuleException("The round is not over yet.")
        startRound()
    }

    /** The computer whose turn it is takes its next step: declare or play, or draw. */
    fun botAct() {
        if (phase != Game.PHASE_PLAY) return
        val seat = seats.first { it.id == turn }
        if (!seat.isBot) return
        when (stage) {
            Game.STAGE_DISCARD -> botDiscardStep(seat)
            Game.STAGE_DRAW -> botDrawStep(seat)
        }
    }

    /** The table as the human sees it. */
    fun snapshot(): Game = Game(
        code = OFFLINE_CODE,
        hostId = HUMAN_ID,
        myId = HUMAN_ID,
        phase = phase,
        stage = stage,
        round = round,
        turnId = turn,
        message = message,
        settings = settings,
        deckCount = deck.size,
        available = available,
        pending = pending,
        hand = human.hand.toList(),
        players = seats.map { Player(it.id, it.name, it.score, it.isOut, true, it.hand.size) },
        result = result,
        winnerId = winnerId,
        lastDraw = lastDraw,
    )

    /** A short description of this game for the offline page. */
    fun summary(): SavedOfflineSummary = SavedOfflineSummary(seats.size - 1, difficulty, round, human.name)

    /** Everything needed to continue this game later, including every hand and the deck. */
    fun toJson(): JSONObject {
        val seatsJson = JSONArray()
        for (seat in seats) {
            seatsJson.put(
                JSONObject()
                    .put("id", seat.id)
                    .put("score", seat.score)
                    .put("isOut", seat.isOut)
                    .put("turnsStarted", seat.turnsStarted)
                    .put("hand", seat.hand.toJsonArray()),
            )
        }
        val knownJson = JSONObject()
        for ((seatId, cards) in known) knownJson.put(seatId, cards.toJsonArray())
        val json = JSONObject()
            .put("version", SAVE_VERSION)
            .put("humanName", human.name)
            .put("botCount", seats.size - 1)
            .put("difficulty", difficulty.name)
            .put("phase", phase)
            .put("stage", stage)
            .put("round", round)
            .put("turn", turn)
            .put("message", message)
            .put("deck", deck.toJsonArray())
            .put("discard", discard.toJsonArray())
            .put("available", available.toJsonArray())
            .put("pending", pending.toJsonArray())
            .put("drawSeq", drawSeq)
            .put("winnerId", winnerId)
            .put("roundWinnerId", roundWinnerId)
            .put("seats", seatsJson)
            .put("known", knownJson)
        val draw = lastDraw
        if (draw != null) {
            val drawJson = JSONObject().put("byId", draw.byId).put("source", draw.source).put("seq", draw.seq)
            val drawnCard = draw.card
            if (drawnCard != null) drawJson.put("card", drawnCard.toJson())
            json.put("lastDraw", drawJson)
        }
        val roundResult = result
        if (roundResult != null) json.put("result", resultToJson(roundResult))
        return json
    }

    private fun resultToJson(roundResult: RoundResult): JSONObject {
        val handsJson = JSONArray()
        for (revealed in roundResult.hands) {
            val score = revealed.scoring
            handsJson.put(
                JSONObject()
                    .put("name", revealed.name)
                    .put("total", revealed.total)
                    .put("hand", revealed.hand.toJsonArray())
                    .put(
                        "scoring",
                        JSONObject()
                            .put("before", score.before)
                            .put("added", score.added)
                            .put("wasHalved", score.wasHalved)
                            .put("after", score.after)
                            .put("isOut", score.isOut),
                    ),
            )
        }
        return JSONObject()
            .put("declarer", roundResult.declarer)
            .put("total", roundResult.total)
            .put("wasCaught", roundResult.wasCaught)
            .put("hands", handsJson)
    }

    private fun resultFromJson(json: JSONObject): RoundResult {
        val handsJson = json.getJSONArray("hands")
        val hands = List(handsJson.length()) { index ->
            val handJson = handsJson.getJSONObject(index)
            val scoreJson = handJson.getJSONObject("scoring")
            RevealedHand(
                name = handJson.getString("name"),
                total = handJson.getInt("total"),
                hand = handJson.getJSONArray("hand").toCards(),
                scoring = ScoreChange(
                    scoreJson.getInt("before"),
                    scoreJson.getInt("added"),
                    scoreJson.getBoolean("wasHalved"),
                    scoreJson.getInt("after"),
                    scoreJson.getBoolean("isOut"),
                ),
            )
        }
        return RoundResult(json.getString("declarer"), json.getInt("total"), json.getBoolean("wasCaught"), hands)
    }

    /** Loads a game written by [toJson]. The seats were already created from the saved name and opponent count. */
    private fun restore(json: JSONObject) {
        phase = json.getString("phase")
        stage = json.getString("stage")
        round = json.getInt("round")
        turn = json.getString("turn")
        message = json.optString("message")
        deck = json.getJSONArray("deck").toCards()
        discard = json.getJSONArray("discard").toCards()
        available = json.getJSONArray("available").toCards()
        pending = json.getJSONArray("pending").toCards()
        drawSeq = json.getLong("drawSeq")
        winnerId = json.optString("winnerId")
        roundWinnerId = json.optString("roundWinnerId")
        val seatsJson = json.getJSONArray("seats")
        for (index in 0 until seatsJson.length()) {
            val seatJson = seatsJson.getJSONObject(index)
            val seat = seats.first { it.id == seatJson.getString("id") }
            seat.score = seatJson.getInt("score")
            seat.isOut = seatJson.getBoolean("isOut")
            seat.turnsStarted = seatJson.getInt("turnsStarted")
            seat.hand = seatJson.getJSONArray("hand").toCards()
        }
        known.clear()
        val knownJson = json.optJSONObject("known")
        if (knownJson != null) {
            for (seatId in knownJson.keys()) known[seatId] = knownJson.getJSONArray(seatId).toCards()
        }
        val drawJson = json.optJSONObject("lastDraw")
        lastDraw = if (drawJson == null) {
            null
        } else {
            LastDraw(
                drawJson.getString("byId"),
                drawJson.getString("source"),
                drawJson.optJSONObject("card")?.toCard(),
                drawJson.getLong("seq"),
            )
        }
        val resultJson = json.optJSONObject("result")
        result = if (resultJson == null) null else resultFromJson(resultJson)
    }

    private fun startRound() {
        val active = seats.filter { !it.isOut }
        if (active.size < 2) {
            phase = Game.PHASE_FINISHED
            winnerId = active.firstOrNull()?.id ?: ""
            return
        }
        round += 1
        val scripted = scriptedDeck
        deck = if (round == 1 && scripted != null) {
            scripted.toMutableList()
        } else {
            orderedDeck().shuffled(random).toMutableList()
        }
        discard = mutableListOf()
        pending = emptyList()
        lastDraw = null
        result = null
        known.clear()
        for (seat in seats) {
            seat.hand = if (seat.isOut) mutableListOf() else MutableList(HAND_SIZE) { deck.removeAt(0) }
            seat.turnsStarted = 0
        }
        val first = deck.removeAt(deck.lastIndex)
        discard.add(first)
        available = listOf(first)
        val starter = active.firstOrNull { it.id == roundWinnerId } ?: active[(round - 1) % active.size]
        turn = starter.id
        starter.turnsStarted = 1
        phase = Game.PHASE_PLAY
        stage = Game.STAGE_DISCARD
        message = "Round $round started."
    }

    /** Draw from the deck, recycling older discards if it is empty. */
    private fun drawFromDeck(): Card {
        if (deck.isEmpty()) {
            val reserved = available.map { it.id }.toSet()
            val recycled = discard.filter { it.id !in reserved }
            discard = discard.filter { it.id in reserved }.toMutableList()
            deck = recycled.shuffled(random).toMutableList()
        }
        if (deck.isEmpty()) throw RuleException("No deck cards remain. Pick a card from the previous play.")
        return deck.removeAt(deck.lastIndex)
    }

    private fun advance() {
        val active = seats.filter { !it.isOut }
        val index = active.indexOfFirst { it.id == turn }
        val next = active[(index + 1) % active.size]
        turn = next.id
        stage = Game.STAGE_DISCARD
        next.turnsStarted += 1
    }

    private fun play(seat: Seat, ids: List<String>) {
        if (phase != Game.PHASE_PLAY || turn != seat.id || stage != Game.STAGE_DISCARD) {
            throw RuleException("It is not your discard step.")
        }
        if (ids.toSet().size != ids.size) throw RuleException("Invalid selection.")
        val cards = ids.mapNotNull { id -> seat.hand.find { it.id == id } }
        if (cards.size != ids.size) throw RuleException("Invalid selection.")
        if (!isLegalPlay(cards)) throw RuleException(explainIllegalPlay(cards))
        seat.hand.removeAll { it.id in ids }
        known[seat.id]?.removeAll { it.id in ids }
        pending = cards
        stage = Game.STAGE_DRAW
        message = "${seat.name} played ${cards.size} card(s)."
    }

    private fun draw(seat: Seat, source: String, id: String) {
        if (phase != Game.PHASE_PLAY || turn != seat.id || stage != Game.STAGE_DRAW) {
            throw RuleException("Discard before drawing.")
        }
        val card: Card = when (source) {
            "deck" -> drawFromDeck()
            "previous" -> {
                val taken = available.find { it.id == id } ?: throw RuleException("Choose a card from the previous play.")
                discard.removeAll { it.id == id }
                known.getOrPut(seat.id) { mutableListOf() }.add(taken)
                taken
            }
            else -> throw RuleException("Invalid draw source.")
        }
        seat.hand.add(card)
        drawSeq += 1
        lastDraw = LastDraw(seat.id, source, if (source == "previous") card else null, drawSeq)
        discard.addAll(pending)
        available = pending
        pending = emptyList()
        advance()
    }

    /** The winner of a round: a successful declarer, or if caught, the lowest hand after the declarer. */
    private fun roundWinner(active: List<Seat>, declarer: Seat, caught: Boolean): Seat {
        if (!caught) return declarer
        val index = active.indexOf(declarer)
        val afterDeclarer = active.drop(index + 1) + active.take(index)
        return afterDeclarer.reduce { best, seat -> if (handTotal(seat.hand) < handTotal(best.hand)) seat else best }
    }

    /**
     * Caught (an opponent has an equal or lower total): the declarer adds their total plus the highest opposing
     * total, and every opponent with a higher total than the declarer adds their own total; opponents with an
     * equal or lower total add nothing. Successful: opponents add their totals if the room option is on.
     * A player whose score changed this round and now sits on a positive exact multiple of 50 is halved once; a
     * score that did not change (for example one already halved to 50 that adds nothing) is not halved again.
     */
    private fun declare(seat: Seat) {
        if (phase != Game.PHASE_PLAY || turn != seat.id || stage != Game.STAGE_DISCARD) {
            throw RuleException("You cannot declare at this point in your turn.")
        }
        if (seat.turnsStarted < MIN_DECLARE_TURN) {
            throw RuleException("You cannot declare until your third turn of this round.")
        }
        val active = seats.filter { !it.isOut }
        val others = active.filter { it !== seat }
        val declared = handTotal(seat.hand)
        val caught = others.any { handTotal(it.hand) <= declared }
        val winner = roundWinner(active, seat, caught)
        val before = active.associate { it.id to it.score }

        if (caught) {
            seat.score += declared + others.maxOf { handTotal(it.hand) }
            others.filter { handTotal(it.hand) > declared }.forEach { it.score += handTotal(it.hand) }
        } else if (settings.scoreOthers) {
            others.forEach { it.score += handTotal(it.hand) }
        }

        val hands = active.map { s ->
            val beforeRound = before.getValue(s.id)
            val beforeHalving = s.score
            val changed = beforeHalving != beforeRound
            val halved = changed && beforeHalving > 0 && beforeHalving % HALVING_STEP == 0
            if (halved) s.score /= 2
            s.isOut = s.score > ELIMINATION_SCORE
            RevealedHand(
                name = s.name,
                total = handTotal(s.hand),
                hand = s.hand.toList(),
                scoring = ScoreChange(beforeRound, beforeHalving - beforeRound, halved, s.score, s.isOut),
            )
        }
        result = RoundResult(seat.name, declared, caught, hands)
        roundWinnerId = winner.id
        phase = Game.PHASE_RESULTS

        val survivors = seats.filter { !it.isOut }
        val startsNext = if (survivors.size > 1) " and starts the next round" else ""
        message = if (caught) {
            "${seat.name} was caught! ${winner.name} wins the round$startsNext."
        } else {
            "${seat.name} wins the round$startsNext."
        }
        when {
            survivors.size <= 1 -> {
                phase = Game.PHASE_FINISHED
                winnerId = survivors.firstOrNull()?.id ?: ""
            }
            human.isOut -> {
                phase = Game.PHASE_FINISHED
                winnerId = survivors.minBy { it.score }.id
                message = "You were eliminated. The game is over."
            }
        }
    }

    private fun viewFor(seat: Seat): BotView {
        val seenIds = (seat.hand + discard + pending + known.values.flatten()).map { it.id }.toSet()
        val unseen = orderedDeck().filter { it.id !in seenIds }
        val average = if (unseen.isEmpty()) 6.5 else handTotal(unseen).toDouble() / unseen.size
        val opponents = seats.filter { !it.isOut && it.id != seat.id }
            .map { Opponent(it.hand.size, known[it.id]?.toList() ?: emptyList()) }
        return BotView(seat.hand.toList(), available, average, opponents, difficulty, random, seat.turnsStarted)
    }

    private fun botDiscardStep(seat: Seat) {
        val view = viewFor(seat)
        if (seat.turnsStarted >= MIN_DECLARE_TURN && BotBrain.shouldDeclare(view)) {
            declare(seat)
            return
        }
        play(seat, BotBrain.choosePlay(view).map { it.id })
    }

    private fun botDrawStep(seat: Seat) {
        val pick = BotBrain.chooseDraw(viewFor(seat))
        if (pick != null) {
            draw(seat, "previous", pick.id)
            return
        }
        try {
            draw(seat, "deck", "")
        } catch (error: RuleException) {
            draw(seat, "previous", available.first().id)
        }
    }

    companion object {
        private const val SAVE_VERSION = 1

        /** Rebuilds a game saved with [toJson]. Throws if the saved text is damaged. */
        fun fromJson(json: JSONObject, random: Random = Random.Default): OfflineGame = OfflineGame(
            humanName = json.getString("humanName"),
            botCount = json.getInt("botCount"),
            difficulty = Difficulty.valueOf(json.getString("difficulty")),
            random = random,
            saved = json,
        )

        /** Reads only the summary of a saved game, without rebuilding it. Throws if the saved text is damaged. */
        fun summaryOf(json: JSONObject): SavedOfflineSummary = SavedOfflineSummary(
            opponents = json.getInt("botCount"),
            difficulty = Difficulty.valueOf(json.getString("difficulty")),
            round = json.getInt("round"),
            playerName = json.getString("humanName"),
        )
    }
}
