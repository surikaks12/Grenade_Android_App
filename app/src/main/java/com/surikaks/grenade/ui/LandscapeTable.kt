package com.surikaks.grenade.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.surikaks.grenade.domain.Card
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.feature.ActionType
import com.surikaks.grenade.feature.GameIntent
import com.surikaks.grenade.feature.UiState
import kotlin.math.roundToInt

/*
 * Landscape table screens. A phone held sideways is only about 360 dp tall, so the portrait layout (table above,
 * fanned hand below, buttons at the bottom) does not fit. Here the table is on the left at a fixed oval width, and
 * your hand and the buttons are in a column on the right. Draw animations work as in portrait. The results screen
 * is a compact grid so it fits without scrolling. The portrait layout is unchanged.
 */

private val LsGold = Color(0xFFFFC107)
private val LsCardFace = Color(0xFFFAFAFA)
private val LsEdge = Color(0xFF9E9E9E)
private val LsInkBlack = Color(0xFF1B1B1F)
private val LsInkRed = Color(0xFFC62828)
private val LsBack = Color(0xFF1E3A8A)

private val LsTableCardW = 34.dp
private val LsTableCardH = 50.dp
private val LsHandCardW = 44.dp
private val LsMinTableHeight = 220.dp
private val LsSelectedLift = 8.dp
private const val LsFlightMillis = 550

/** A card traveling across the table. A null [card] is shown face down. [endScale] is its size on arrival. */
private data class LsFlight(val id: Long, val from: Offset, val to: Offset, val card: Card?, val endScale: Float)

/** The table is a bit over half the width, never wider than a normal oval and never narrower than its seats need. */
private fun landscapeTableWidth(available: Dp): Dp = (available * 0.56f).coerceIn(340.dp, 460.dp)

/** The table height for the space available: the full height, but never shorter than the seats need. */
private fun landscapeTableHeight(available: Dp): Dp = (available - 4.dp).coerceIn(LsMinTableHeight, TableHeight)

/** The lobby in landscape: the table on the left, the waiting message and the Start button on the right. */
@Composable
fun LandscapeLobby(game: Game, canAct: Boolean, onIntent: (GameIntent) -> Unit, modifier: Modifier = Modifier) {
    val isHost = game.myId == game.hostId
    val canStart = canAct && isHost && game.players.size >= 2
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Read the size here: inside the Row below, the Row's own scope hides this box's maxWidth and maxHeight.
        val tableWidth = landscapeTableWidth(maxWidth)
        val tableHeight = landscapeTableHeight(maxHeight)
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PokerTable(
                game,
                modifier = Modifier.width(tableWidth),
                tableHeight = tableHeight,
            ) {
                Text("Waiting for players", color = Color.White.copy(alpha = 0.85f))
            }
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (isHost) "Waiting for friends. Start when everyone has joined." else "Waiting for friends. Only the host can start.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    { onIntent(GameIntent.SendAction(ActionType.START)) },
                    enabled = canStart,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Start game") }
            }
        }
    }
}

/**
 * The play screen in landscape: the table on the left, your hand and the Play and Declare buttons on the right.
 * Every draw is animated like in portrait: yours flies into your hand when you tap, and other players' draws fly from
 * the deck or the previous play to their seat.
 */
@Composable
fun LandscapePlayArea(
    state: UiState,
    game: Game,
    canAct: Boolean,
    onIntent: (GameIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val myTurn = canAct && game.isMyTurn
    val canDraw = myTurn && game.stage == Game.STAGE_DRAW
    val canSelect = myTurn && game.stage == Game.STAGE_DISCARD
    val density = LocalDensity.current
    val sortedHand = game.hand.sortedWith(compareBy<Card> { it.rank }.thenBy { it.suit })
    val handCardW = if (sortedHand.size > 10) 38.dp else LsHandCardW
    val handCardH = handCardW * 1.45f
    val handScale = handCardW / LsTableCardW
    val whoseTurn = if (game.isMyTurn) "Your turn" else "${game.players.find { it.id == game.turnId }?.name ?: "Player"}'s turn"
    val step = when (game.stage) {
        Game.STAGE_DISCARD -> "play cards"
        Game.STAGE_DRAW -> "draw one card"
        else -> "declare or end turn"
    }

    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var deckPos by remember { mutableStateOf(Offset.Zero) }
    var handPos by remember { mutableStateOf(Offset.Zero) }
    var handSize by remember { mutableStateOf(IntSize.Zero) }
    val availablePos = remember { HashMap<String, Offset>() }
    val seatPos = remember { HashMap<String, Offset>() }
    val flights = remember { mutableStateListOf<LsFlight>() }
    var nextFlightId by remember { mutableStateOf(0L) }
    var seenDrawSeq by remember { mutableStateOf(game.lastDraw?.seq ?: 0L) }

    fun startFlight(from: Offset, to: Offset, card: Card?, endScale: Float) {
        flights.add(LsFlight(nextFlightId++, from, to, card, endScale))
    }

    fun cardSizePx(): Offset = with(density) { Offset(LsTableCardW.toPx(), LsTableCardH.toPx()) }

    fun flyToMyHand(from: Offset, card: Card?) {
        val size = cardSizePx()
        val to = Offset(
            handPos.x + handSize.width / 2f - size.x / 2f,
            handPos.y + handSize.height * 0.5f - size.y / 2f,
        )
        startFlight(from, to, card, handScale)
    }

    // Show other players' draws: the card leaves the deck (face down) or the previous play (face up) for their seat.
    LaunchedEffect(game.lastDraw?.seq) {
        val draw = game.lastDraw ?: return@LaunchedEffect
        if (draw.seq <= seenDrawSeq) return@LaunchedEffect
        seenDrawSeq = draw.seq
        if (draw.byId == game.myId) return@LaunchedEffect
        val seat = seatPos[draw.byId] ?: return@LaunchedEffect
        val card = if (draw.source == "previous") draw.card else null
        val from = card?.let { availablePos[it.id] } ?: deckPos
        val size = cardSizePx()
        val to = Offset(
            seat.x + with(density) { 26.dp.toPx() } - size.x / 2f,
            seat.y + with(density) { 20.dp.toPx() } - size.y / 2f,
        )
        startFlight(from, to, card, 0.8f)
    }

    val flyingIds = flights.mapNotNull { it.card?.id }.toSet()

    BoxWithConstraints(modifier.fillMaxWidth().onGloballyPositioned { rootOrigin = it.positionInWindow() }) {
        // Read the size here: inside the Row below, the Row's own scope hides this box's maxWidth and maxHeight.
        val tableWidth = landscapeTableWidth(maxWidth)
        val tableHeight = landscapeTableHeight(maxHeight)
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PokerTable(
                game,
                modifier = Modifier.width(tableWidth),
                tableHeight = tableHeight,
                onSeatPositioned = { id, pos -> seatPos[id] = pos },
            ) {
                LsTableCenter(
                    game = game,
                    canDraw = canDraw,
                    hiddenIds = flyingIds,
                    onDeckPositioned = { deckPos = it },
                    onAvailablePositioned = { id, pos -> availablePos[id] = pos },
                    onDeckClick = {
                        onIntent(GameIntent.SendAction(ActionType.DRAW))
                        flyToMyHand(deckPos, null)
                    },
                    onPickAvailable = { card ->
                        onIntent(GameIntent.SendAction(ActionType.DRAW, card.id))
                        availablePos[card.id]?.let { flyToMyHand(it, card) }
                    },
                )
            }
            Box(Modifier.weight(1f).fillMaxHeight().padding(end = 12.dp), contentAlignment = Alignment.Center) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "$whoseTurn \u00b7 $step \u00b7 Hand ${game.handTotal}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = LsSelectedLift + 2.dp).onGloballyPositioned {
                            handPos = it.positionInWindow()
                            handSize = it.size
                        },
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        sortedHand.forEach { card ->
                            key(card.id) {
                                LsCardFace(
                                    card = card,
                                    width = handCardW,
                                    height = handCardH,
                                    selected = card.id in state.selectedCardIds,
                                    onClick = if (canSelect) ({ onIntent(GameIntent.ToggleCard(card.id)) }) else null,
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (game.stage == Game.STAGE_DECLARE) {
                            Button(
                                { onIntent(GameIntent.SendAction(ActionType.END)) },
                                enabled = myTurn,
                                modifier = Modifier.weight(1f),
                            ) { Text("End turn") }
                        } else {
                            Button(
                                { onIntent(GameIntent.SendAction(ActionType.PLAY)) },
                                enabled = canSelect && state.selectedCardIds.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                            ) { Text("Play (${state.selectedCardIds.size})") }
                        }
                        OutlinedButton(
                            { onIntent(GameIntent.RequestDeclare) },
                            enabled = canAct && game.canDeclare,
                            modifier = Modifier.weight(1f),
                        ) { Text("Declare ${game.handTotal}") }
                    }
                }
            }
        }
        flights.forEach { flight ->
            key(flight.id) { LsFlyingCard(flight, rootOrigin) { flights.remove(flight) } }
        }
    }
}

/**
 * Round or game results in landscape, with no scrolling: on the left (three quarters of the width) the message, who
 * declared and a grid of every player's revealed hand and score change; on the right a column with the Next round or
 * Back to start button centered both ways in the empty space.
 */
@Composable
fun LandscapeResults(
    state: UiState,
    game: Game,
    canAct: Boolean,
    onIntent: (GameIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isHost = game.myId == game.hostId
    val result = game.result
    val columns = when {
        game.players.size <= 4 -> 2
        game.players.size <= 6 -> 3
        else -> 4
    }
    val cardWidth = if (columns >= 4) 24.dp else 30.dp
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(3f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.fillMaxWidth()) {
                if (game.phase == Game.PHASE_FINISHED) {
                    val winner = game.players.find { it.id == game.winnerId }?.name ?: "Nobody"
                    Text("$winner wins the game!", style = MaterialTheme.typography.titleMedium)
                }
                Text(game.message, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (result != null) {
                    Text(
                        "${result.declarer} declared ${result.total} \u00b7 ${if (result.wasCaught) "caught" else "successful"}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (result != null) {
                result.hands.chunked(columns).forEach { rowHands ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowHands.forEach { hand ->
                            val score = hand.scoring
                            val halved = if (score.wasHalved) " \u2192 halved" else ""
                            val eliminated = if (score.isOut) " \u00b7 OUT" else ""
                            LsHandCell(
                                header = "${hand.name} \u00b7 total ${hand.total}",
                                cards = hand.hand,
                                cardWidth = cardWidth,
                                footer = "${score.before} + ${score.added}$halved = ${score.after}$eliminated",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - rowHands.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            } else {
                game.players.forEach { player ->
                    Text("${player.name} \u00b7 ${player.score} pts", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            when {
                game.phase == Game.PHASE_RESULTS && isHost -> Button(
                    { onIntent(GameIntent.SendAction(ActionType.NEXT)) },
                    enabled = canAct,
                ) { Text("Next round") }
                game.phase == Game.PHASE_RESULTS -> Text(
                    "Waiting for the host to start the next round.",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
                game.phase == Game.PHASE_FINISHED && state.isOffline -> Button({ onIntent(GameIntent.LeaveTable) }) {
                    Text("Back to start")
                }
            }
        }
    }
}

/** One player's revealed hand and score change in the landscape results grid. */
@Composable
private fun LsHandCell(header: String, cards: List<Card>, cardWidth: Dp, footer: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(header, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            cards.forEach { card ->
                key(card.id) { LsCardFace(card = card, width = cardWidth, height = cardWidth * 1.45f) }
            }
        }
        Text(footer, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Deck on the left, previous play (open cards you may draw) on the right, the current play underneath. */
@Composable
private fun LsTableCenter(
    game: Game,
    canDraw: Boolean,
    hiddenIds: Set<String>,
    onDeckPositioned: (Offset) -> Unit,
    onAvailablePositioned: (String, Offset) -> Unit,
    onDeckClick: () -> Unit,
    onPickAvailable: (Card) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(LsTableCardW + 6.dp, LsTableCardH + 6.dp)
                        .onGloballyPositioned { onDeckPositioned(it.positionInWindow()) }
                        .then(if (canDraw) Modifier.border(2.dp, LsGold, RoundedCornerShape(8.dp)) else Modifier)
                        .clickable(enabled = canDraw, onClick = onDeckClick),
                ) {
                    LsCardBack(Modifier.offset(0.dp, 0.dp))
                    LsCardBack(Modifier.offset(3.dp, 3.dp))
                    LsCardBack(Modifier.offset(6.dp, 6.dp))
                }
                Text("Deck \u00b7 ${game.deckCount}", color = Color.White, fontSize = 10.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (game.available.isEmpty()) {
                    Box(Modifier.size(LsTableCardW + 6.dp, LsTableCardH + 6.dp), contentAlignment = Alignment.Center) {
                        Text("No cards", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                    }
                } else {
                    LsOverlapped(
                        cards = game.available,
                        cardWidth = LsTableCardW,
                        cardHeight = LsTableCardH,
                        maxTotalWidth = 96.dp,
                        maxStep = 22.dp,
                        highlight = canDraw,
                        hiddenIds = hiddenIds,
                        onPositioned = onAvailablePositioned,
                        onPick = if (canDraw) onPickAvailable else null,
                        modifier = Modifier.padding(top = 3.dp, bottom = 3.dp),
                    )
                }
                Text("Previous play", color = Color.White, fontSize = 10.sp)
            }
        }
        if (game.pending.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Current play", color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp)
                LsOverlapped(
                    cards = game.pending,
                    cardWidth = 26.dp,
                    cardHeight = 38.dp,
                    maxTotalWidth = 80.dp,
                    maxStep = 14.dp,
                    highlight = false,
                    hiddenIds = emptySet(),
                    onPositioned = { _, _ -> },
                    onPick = null,
                )
            }
        }
    }
}

/** Cards laid out left to right, overlapping when there are many. Hidden cards keep their place but are invisible. */
@Composable
private fun LsOverlapped(
    cards: List<Card>,
    cardWidth: Dp,
    cardHeight: Dp,
    maxTotalWidth: Dp,
    maxStep: Dp,
    highlight: Boolean,
    hiddenIds: Set<String>,
    onPositioned: (String, Offset) -> Unit,
    onPick: ((Card) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val step = if (cards.size <= 1) 0.dp else minOf(maxStep, (maxTotalWidth - cardWidth) / (cards.size - 1))
    Box(modifier.width(cardWidth + step * (cards.size - 1)).height(cardHeight)) {
        cards.forEachIndexed { index, card ->
            key(card.id) {
                Box(
                    modifier = Modifier
                        .offset(x = step * index)
                        .alpha(if (card.id in hiddenIds) 0f else 1f)
                        .onGloballyPositioned { onPositioned(card.id, it.positionInWindow()) },
                ) {
                    LsCardFace(
                        card = card,
                        width = cardWidth,
                        height = cardHeight,
                        highlight = highlight,
                        onClick = onPick?.let { pick -> { pick(card) } },
                    )
                }
            }
        }
    }
}

/** A card in flight from [LsFlight.from] to [LsFlight.to] (window positions), growing or shrinking to [LsFlight.endScale]. */
@Composable
private fun LsFlyingCard(flight: LsFlight, rootOrigin: Offset, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(flight.id) {
        progress.animateTo(1f, tween(durationMillis = LsFlightMillis, easing = FastOutSlowInEasing))
        onDone()
    }
    val t = progress.value
    Box(
        Modifier
            .offset {
                IntOffset(
                    (lerp(flight.from.x, flight.to.x, t) - rootOrigin.x).roundToInt(),
                    (lerp(flight.from.y, flight.to.y, t) - rootOrigin.y).roundToInt(),
                )
            }
            .zIndex(10f)
            .graphicsLayer {
                val scale = lerp(1f, flight.endScale, t)
                scaleX = scale
                scaleY = scale
            },
    ) {
        if (flight.card != null) {
            LsCardFace(card = flight.card, width = LsTableCardW, height = LsTableCardH)
        } else {
            LsCardBack()
        }
    }
}

/** One card face: white, rank in the corner, a big suit symbol in the middle. A selected card rises and gets a gold edge. */
@Composable
private fun LsCardFace(
    card: Card,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    highlight: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val ink = if (card.suit == "\u2665" || card.suit == "\u2666") LsInkRed else LsInkBlack
    val tap = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    val gold = selected || highlight
    Surface(
        modifier = modifier.offset(y = if (selected) -LsSelectedLift else 0.dp).size(width, height).then(tap),
        shape = RoundedCornerShape(5.dp),
        color = LsCardFace,
        border = BorderStroke(if (gold) 2.dp else 1.dp, if (gold) LsGold else LsEdge),
        shadowElevation = if (selected) 6.dp else 2.dp,
    ) {
        Box(Modifier.fillMaxSize().padding(2.dp)) {
            Text(
                text = lsRank(card),
                color = ink,
                fontSize = (width.value * 0.3f).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart),
            )
            Text(
                text = card.suit,
                color = ink,
                fontSize = (width.value * 0.5f).sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@Composable
private fun LsCardBack(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(LsTableCardW, LsTableCardH),
        shape = RoundedCornerShape(4.dp),
        color = LsBack,
        border = BorderStroke(1.5.dp, Color.White),
        shadowElevation = 2.dp,
    ) {}
}

private fun lsRank(card: Card): String = when (card.rank) {
    1 -> "A"
    11 -> "J"
    12 -> "Q"
    13 -> "K"
    else -> card.rank.toString()
}
