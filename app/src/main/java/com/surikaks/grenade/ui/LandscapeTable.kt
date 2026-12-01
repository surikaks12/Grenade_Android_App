package com.surikaks.grenade.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.surikaks.grenade.domain.Card
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.feature.ActionType
import com.surikaks.grenade.feature.GameIntent
import com.surikaks.grenade.feature.UiState

/*
 * Landscape table screens. A phone held sideways is only about 360 dp tall, so the portrait layout (table above,
 * fanned hand below, buttons at the bottom) does not fit. Here the table is on the left at a fixed oval width, and
 * your hand and the buttons are in a column on the right. The portrait layout is unchanged. Card flight animations
 * are only in the portrait layout.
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
private val LsHandCardH = 64.dp
private val LsMinTableHeight = 220.dp
private val LsSelectedLift = 8.dp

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

/** The play screen in landscape: the table on the left, your hand and the Play and Declare buttons on the right. */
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
    val sortedHand = game.hand.sortedWith(compareBy<Card> { it.rank }.thenBy { it.suit })
    val whoseTurn = if (game.isMyTurn) "Your turn" else "${game.players.find { it.id == game.turnId }?.name ?: "Player"}'s turn"
    val step = when (game.stage) {
        Game.STAGE_DISCARD -> "play cards"
        Game.STAGE_DRAW -> "draw one card"
        else -> "declare or end turn"
    }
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
                LsTableCenter(
                    game = game,
                    canDraw = canDraw,
                    onDeck = { onIntent(GameIntent.SendAction(ActionType.DRAW)) },
                    onPick = { card -> onIntent(GameIntent.SendAction(ActionType.DRAW, card.id)) },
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
                        modifier = Modifier.fillMaxWidth().padding(top = LsSelectedLift + 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        sortedHand.forEach { card ->
                            key(card.id) {
                                LsCardFace(
                                    card = card,
                                    width = LsHandCardW,
                                    height = LsHandCardH,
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
    }
}

/** Deck on the left, previous play (open cards you may draw) on the right, the current play underneath. */
@Composable
private fun LsTableCenter(game: Game, canDraw: Boolean, onDeck: () -> Unit, onPick: (Card) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(LsTableCardW + 6.dp, LsTableCardH + 6.dp)
                        .then(if (canDraw) Modifier.border(2.dp, LsGold, RoundedCornerShape(8.dp)) else Modifier)
                        .clickable(enabled = canDraw, onClick = onDeck),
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
                        onPick = if (canDraw) onPick else null,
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
                    onPick = null,
                )
            }
        }
    }
}

/** Cards laid out left to right, overlapping when there are many. */
@Composable
private fun LsOverlapped(
    cards: List<Card>,
    cardWidth: Dp,
    cardHeight: Dp,
    maxTotalWidth: Dp,
    maxStep: Dp,
    highlight: Boolean,
    onPick: ((Card) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val step = if (cards.size <= 1) 0.dp else minOf(maxStep, (maxTotalWidth - cardWidth) / (cards.size - 1))
    Box(modifier.width(cardWidth + step * (cards.size - 1)).height(cardHeight)) {
        cards.forEachIndexed { index, card ->
            key(card.id) {
                LsCardFace(
                    card = card,
                    width = cardWidth,
                    height = cardHeight,
                    modifier = Modifier.offset(x = step * index),
                    highlight = highlight,
                    onClick = onPick?.let { pick -> { pick(card) } },
                )
            }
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
