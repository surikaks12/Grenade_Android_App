package com.surikaks.grenade.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.surikaks.grenade.R
import com.surikaks.grenade.domain.Card
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.domain.Player
import com.surikaks.grenade.feature.ActionType
import com.surikaks.grenade.feature.GameIntent
import com.surikaks.grenade.feature.UiState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// Table look: a padded black rail, a wooden race track, then green felt with a betting line.
private val RailColor = Color(0xFF1C1410)
private val RailSheen = Color(0xFF3A2D24)
private val WoodColor = Color(0xFF6B4423)
private val FeltLight = Color(0xFF2A8A4F)
private val FeltColor = Color(0xFF1B6B3A)
private val FeltDark = Color(0xFF0F4526)
private val BettingLine = Color(0xFFE8D9A0)
private val Gold = Color(0xFFFFC107)
private val LogoBackdrop = Color(0xFF0B2A1E)
private val BubbleColor = Color(0xFFFFF8E1)
private val BubbleInk = Color(0xFF3E2723)
private val AvatarColors = listOf(
    Color(0xFF5C6BC0), Color(0xFFEF5350), Color(0xFF26A69A), Color(0xFFAB47BC),
    Color(0xFFFFA726), Color(0xFF42A5F5), Color(0xFF8D6E63), Color(0xFF66BB6A),
)

// Table geometry. The table is at most TableHeight tall and shrinks (down to MinTableHeight) on short screens.
// The felt is much wider than tall so it reads as an oval, not a circle.
internal val TableHeight = 316.dp
internal val MinTableHeight = 250.dp
private val FeltTop = 36.dp
private val FeltBottomMargin = 30.dp
private val CenterContentOffset = 20.dp
private val LogoMinFeltHeight = 230.dp

// Cards.
private val CardFace = Color(0xFFFAFAFA)
private val CardEdge = Color(0xFF9E9E9E)
private val InkBlack = Color(0xFF1B1B1F)
private val InkRed = Color(0xFFC62828)
private val CardBackColor = Color(0xFF1E3A8A)
private val CardBackAccent = Color(0xFF93C5FD)
private val TableCardWidth = 36.dp
private val TableCardHeight = 52.dp
private val HandCardWidth = 66.dp
private val HandCardHeight = 96.dp
private val HandSpacing = 46.dp
private val HandAreaHeight = 150.dp
private val HandBaseY = 40.dp
private val SelectedLift = 30.dp
private const val FLIGHT_MILLIS = 550

/** A card travelling across the table. A null [card] is shown face down. [endScale] is its size on arrival. */
private data class Flight(val id: Long, val from: Offset, val to: Offset, val card: Card?, val endScale: Float)

/** Where one player sits: [theta] is degrees clockwise from the top, where the dealer is. */
private data class SeatSpec(val player: Player, val theta: Double, val isMe: Boolean)

/**
 * The table: a casino-style oval with a rail, race track and felt, the game logo in the middle, the dealer at the
 * top, and every player (you at the bottom) seated clockwise around it. Each seat shows a small fan with that
 * player's card count. [onSeatPositioned] reports where each seat is on screen, for animations.
 */
@Composable
fun PokerTable(
    game: Game,
    modifier: Modifier = Modifier,
    tableHeight: Dp = TableHeight,
    onSeatPositioned: (String, Offset) -> Unit = { _, _ -> },
    center: @Composable BoxScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth().height(tableHeight)) {
        val feltHeight = tableHeight - FeltTop - FeltBottomMargin
        val compact = game.players.size > 5
        val seatWidth = if (compact) 76.dp else 90.dp
        val seatHeight = if (compact) 52.dp else 70.dp
        val cx = maxWidth / 2
        val cy = FeltTop + feltHeight / 2
        val rx = maxWidth / 2 - seatWidth / 2 - 2.dp
        // Seats straddle the rail, so the ring of seats is a little taller than the felt.
        val ry = feltHeight / 2 - seatHeight / 2 + 20.dp

        Canvas(Modifier.align(Alignment.TopCenter).padding(top = FeltTop).fillMaxWidth().height(feltHeight)) {
            val rail = 16.dp.toPx()
            val track = 30.dp.toPx()
            val line = 58.dp.toPx()
            fun inset(amount: Float) = Offset(amount, amount)
            fun insetSize(amount: Float) = Size(size.width - 2 * amount, size.height - 2 * amount)
            drawOval(RailColor, Offset.Zero, size)
            drawOval(RailSheen, inset(4.dp.toPx()), insetSize(4.dp.toPx()), style = Stroke(2.dp.toPx()))
            drawOval(WoodColor, inset(rail), insetSize(rail))
            drawOval(
                brush = Brush.radialGradient(
                    listOf(FeltLight, FeltColor, FeltDark),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = size.width / 1.6f,
                ),
                topLeft = inset(track),
                size = insetSize(track),
            )
            drawOval(BettingLine.copy(alpha = 0.55f), inset(line), insetSize(line), style = Stroke(1.5.dp.toPx()))
        }

        // The game logo and name in the middle of the table, as on a casino table. Skipped on very short screens.
        if (feltHeight >= LogoMinFeltHeight) {
            TableLogo(Modifier.align(Alignment.TopCenter).padding(top = FeltTop + 34.dp))
        }

        Box(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = FeltTop).fillMaxWidth().height(feltHeight)
                .offset(y = CenterContentOffset),
            contentAlignment = Alignment.Center,
            content = center,
        )

        // Dealer at the top of the table. The speech bubble only appears when there is a message.
        Text(
            text = "Dealer",
            color = Color.White,
            fontSize = 11.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.align(Alignment.TopStart).offset(x = cx - 28.dp - 50.dp, y = 12.dp).width(50.dp),
        )
        Box(
            modifier = Modifier.align(Alignment.TopCenter).size(40.dp).background(WoodColor, CircleShape)
                .border(3.dp, Gold, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text("\uD83E\uDD35", fontSize = 22.sp) }
        if (game.message.isNotBlank()) {
            Surface(
                modifier = Modifier.align(Alignment.TopStart).offset(x = cx + 28.dp, y = 2.dp).width(maxWidth - cx - 36.dp),
                shape = RoundedCornerShape(10.dp),
                color = BubbleColor,
            ) {
                Text(
                    text = game.message,
                    color = BubbleInk,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        // You sit at the bottom. The players after you in turn order go up the left side, and the rest continue
        // over the top (starting next to the dealer) and down the right side, so the order is clockwise for everyone.
        val meIndex = game.players.indexOfFirst { it.id == game.myId }
        val after = if (meIndex >= 0) game.players.drop(meIndex + 1) + game.players.take(meIndex) else game.players
        val leftCount = if (meIndex >= 0) (after.size + 1) / 2 else 0
        val left = after.take(leftCount)
        val right = after.drop(leftCount)
        val seats = buildList {
            left.forEachIndexed { j, p -> add(SeatSpec(p, 180.0 + (j + 1) * 140.0 / (left.size + 1), false)) }
            right.forEachIndexed { i, p -> add(SeatSpec(p, 180.0 - (right.size - i) * 140.0 / (right.size + 1), false)) }
            if (meIndex >= 0) add(SeatSpec(game.players[meIndex], 180.0, true))
        }
        seats.forEach { spec ->
            val theta = Math.toRadians(spec.theta)
            val x = cx + rx * sin(theta).toFloat() - seatWidth / 2
            val y = cy - ry * cos(theta).toFloat() - seatHeight / 2
            val player = spec.player
            val tags = if (player.id == game.hostId) " \u2605" else ""
            Seat(
                name = if (spec.isMe) "You$tags" else player.name + tags,
                colorKey = player.name,
                info = "${player.score} pts",
                cardCount = if (spec.isMe) game.hand.size else player.count.toString().toIntOrNull() ?: 0,
                isOut = player.isOut,
                isTurn = player.id == game.turnId && game.phase == Game.PHASE_PLAY,
                isMe = spec.isMe,
                compact = compact,
                width = seatWidth,
                modifier = Modifier.offset(x = x, y = y).onGloballyPositioned { onSeatPositioned(player.id, it.positionInWindow()) },
            )
        }
    }
}

/** The game logo (the launcher icon artwork) on a dark medallion, with the name under it. */
@Composable
private fun TableLogo(modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(42.dp).clip(CircleShape).background(LogoBackdrop)
                .border(2.dp, Gold.copy(alpha = 0.8f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "Grenade logo",
                modifier = Modifier.requiredSize(64.dp),
            )
        }
        Text(
            text = "GRENADE",
            color = Gold.copy(alpha = 0.9f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 3.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun Seat(
    name: String,
    colorKey: String,
    info: String,
    cardCount: Int,
    isOut: Boolean,
    isTurn: Boolean,
    isMe: Boolean,
    compact: Boolean,
    width: Dp,
    modifier: Modifier,
) {
    val avatar = if (compact) 32.dp else 40.dp
    val column = if (compact) 44.dp else 52.dp
    val ring = when {
        isTurn -> Gold
        isMe -> Color.White
        else -> Color.White.copy(alpha = 0.6f)
    }
    Row(
        modifier = modifier.width(width).alpha(if (isOut) 0.45f else 1f),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.width(column), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(avatar)
                    .background(AvatarColors[abs(colorKey.hashCode()) % AvatarColors.size], CircleShape)
                    .border(if (isTurn || isMe) 3.dp else 1.dp, ring, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(colorKey.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Text(name, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!compact) {
                Text(if (isOut) "Out" else info, color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp, maxLines = 1)
            }
        }
        if (!isOut) {
            MiniFan(
                count = cardCount,
                cardWidth = if (compact) 14.dp else 16.dp,
                width = if (compact) 28.dp else 34.dp,
                height = if (compact) 30.dp else 36.dp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
        }
    }
}

/** A small fan of face-down cards showing how many cards a player holds. */
@Composable
private fun MiniFan(count: Int, cardWidth: Dp, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    val shown = count.coerceIn(0, 10)
    val mid = (shown - 1) / 2f
    val angleStep = if (shown <= 1) 0f else minOf(10f, 60f / (shown - 1))
    val spacing = if (shown <= 1) 0.dp else minOf(4.dp, (width - cardWidth) / (shown - 1))
    Box(modifier.size(width, height)) {
        repeat(shown) { index ->
            val fromMid = index - mid
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (width - cardWidth) / 2 + spacing * fromMid)
                    .size(cardWidth, cardWidth * 1.5f)
                    .graphicsLayer {
                        rotationZ = fromMid * angleStep
                        transformOrigin = TransformOrigin(0.5f, 1.3f)
                    },
                shape = RoundedCornerShape(3.dp),
                color = CardBackColor,
                border = BorderStroke(1.dp, Color.White),
            ) {}
        }
    }
}

/**
 * The play area: the table with deck and previous play in the middle and your hand as a fan below it.
 * It fills the space it is given (the table shrinks on short screens) so nothing scrolls. The buttons are in
 * [PlayActionBar]. Every draw is animated: yours flies into your hand when you tap, and other players' draws
 * fly from the deck or the previous play to their seat.
 */
@Composable
fun PokerPlayArea(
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

    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var deckPos by remember { mutableStateOf(Offset.Zero) }
    var handPos by remember { mutableStateOf(Offset.Zero) }
    var handSize by remember { mutableStateOf(IntSize.Zero) }
    val availablePos = remember { HashMap<String, Offset>() }
    val seatPos = remember { HashMap<String, Offset>() }
    val flights = remember { mutableStateListOf<Flight>() }
    var nextFlightId by remember { mutableStateOf(0L) }
    var seenDrawSeq by remember { mutableStateOf(game.lastDraw?.seq ?: 0L) }

    fun startFlight(from: Offset, to: Offset, card: Card?, endScale: Float) {
        flights.add(Flight(nextFlightId++, from, to, card, endScale))
    }

    fun cardSizePx(): Offset = with(density) { Offset(TableCardWidth.toPx(), TableCardHeight.toPx()) }

    fun flyToMyHand(from: Offset, card: Card?) {
        val size = cardSizePx()
        val to = Offset(
            handPos.x + handSize.width / 2f - size.x / 2f,
            handPos.y + handSize.height * 0.6f - size.y / 2f,
        )
        startFlight(from, to, card, 1.8f)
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

    val sortedHand = game.hand.sortedWith(compareBy<Card> { it.rank }.thenBy { it.suit })
    val flyingIds = flights.mapNotNull { it.card?.id }.toSet()

    BoxWithConstraints(modifier.fillMaxWidth().onGloballyPositioned { rootOrigin = it.positionInWindow() }) {
        val tableHeight = (maxHeight - HandAreaHeight - 8.dp).coerceIn(MinTableHeight, TableHeight)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            PokerTable(game, tableHeight = tableHeight, onSeatPositioned = { id, pos -> seatPos[id] = pos }) {
                TableCenter(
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
            HandFan(
                cards = sortedHand,
                selectedIds = state.selectedCardIds,
                enabled = canSelect,
                onToggle = { onIntent(GameIntent.ToggleCard(it)) },
                modifier = Modifier.onGloballyPositioned {
                    handPos = it.positionInWindow()
                    handSize = it.size
                },
            )
        }
        flights.forEach { flight ->
            key(flight.id) { FlyingCard(flight, rootOrigin) { flights.remove(flight) } }
        }
    }
}

/** The play buttons, pinned to the bottom of the screen: whose turn it is, then Play (or End turn) and Declare. */
@Composable
fun PlayActionBar(state: UiState, game: Game, canAct: Boolean, onIntent: (GameIntent) -> Unit) {
    val myTurn = canAct && game.isMyTurn
    val canSelect = myTurn && game.stage == Game.STAGE_DISCARD
    val whoseTurn = if (game.isMyTurn) "Your turn" else "${game.players.find { it.id == game.turnId }?.name ?: "Player"}'s turn"
    val step = when (game.stage) {
        Game.STAGE_DISCARD -> "play cards"
        Game.STAGE_DRAW -> "draw one card"
        else -> "declare or end turn"
    }
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "$whoseTurn \u00b7 $step \u00b7 Hand ${game.handTotal}",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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

/** Deck on the left, previous play (open cards you may draw) on the right, the current play underneath. */
@Composable
private fun TableCenter(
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
                        .size(TableCardWidth + 6.dp, TableCardHeight + 6.dp)
                        .onGloballyPositioned { onDeckPositioned(it.positionInWindow()) }
                        .then(if (canDraw) Modifier.border(2.dp, Gold, RoundedCornerShape(8.dp)) else Modifier)
                        .clickable(enabled = canDraw, onClick = onDeckClick),
                ) {
                    CardBack(TableCardWidth, TableCardHeight, Modifier.offset(0.dp, 0.dp))
                    CardBack(TableCardWidth, TableCardHeight, Modifier.offset(3.dp, 3.dp))
                    CardBack(TableCardWidth, TableCardHeight, Modifier.offset(6.dp, 6.dp))
                }
                Text("Deck \u00b7 ${game.deckCount}", color = Color.White, fontSize = 10.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (game.available.isEmpty()) {
                    Box(Modifier.size(TableCardWidth + 6.dp, TableCardHeight + 6.dp), contentAlignment = Alignment.Center) {
                        Text("No cards", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                    }
                } else {
                    OverlappedCards(
                        cards = game.available,
                        cardWidth = TableCardWidth,
                        cardHeight = TableCardHeight,
                        maxTotalWidth = 96.dp,
                        maxStep = 22.dp,
                        highlight = canDraw,
                        hiddenIds = hiddenIds,
                        onPositioned = onAvailablePositioned,
                        onClick = if (canDraw) onPickAvailable else null,
                        modifier = Modifier.padding(top = 3.dp, bottom = 3.dp),
                    )
                }
                Text("Previous play", color = Color.White, fontSize = 10.sp)
            }
        }
        if (game.pending.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Current play", color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp)
                OverlappedCards(
                    cards = game.pending,
                    cardWidth = 26.dp,
                    cardHeight = 38.dp,
                    maxTotalWidth = 80.dp,
                    maxStep = 14.dp,
                    highlight = false,
                    hiddenIds = emptySet(),
                    onPositioned = { _, _ -> },
                    onClick = null,
                )
            }
        }
    }
}

@Composable
private fun OverlappedCards(
    cards: List<Card>,
    cardWidth: Dp,
    cardHeight: Dp,
    maxTotalWidth: Dp,
    maxStep: Dp,
    highlight: Boolean,
    hiddenIds: Set<String>,
    onPositioned: (String, Offset) -> Unit,
    onClick: ((Card) -> Unit)?,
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
                        .onGloballyPositioned { onPositioned(card.id, it.positionInWindow()) }
                        .clickable(enabled = onClick != null) { onClick?.invoke(card) },
                ) {
                    CardFaceView(
                        card = card,
                        width = cardWidth,
                        height = cardHeight,
                        rankSize = if (cardWidth < 30.dp) 8.sp else if (cardWidth < 40.dp) 9.sp else 12.sp,
                        suitSize = if (cardWidth < 30.dp) 11.sp else if (cardWidth < 40.dp) 14.sp else 20.sp,
                        highlight = highlight,
                    )
                }
            }
        }
    }
}

/** Your hand as a fan. Tapping a card toggles it, and a selected card rises out of the fan. */
@Composable
private fun HandFan(
    cards: List<Card>,
    selectedIds: Set<String>,
    enabled: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth().height(HandAreaHeight)) {
        val count = cards.size
        val mid = (count - 1) / 2f
        val spacing = if (count <= 1) 0.dp else minOf(HandSpacing, (maxWidth - HandCardWidth - 8.dp) / (count - 1))
        val angleStep = if (count <= 1) 0f else minOf(8f, 44f / (count - 1))
        cards.forEachIndexed { index, card ->
            key(card.id) {
                val fromMid = index - mid
                FanCard(
                    card = card,
                    selected = card.id in selectedIds,
                    enabled = enabled,
                    x = maxWidth / 2 + spacing * fromMid - HandCardWidth / 2,
                    baseY = HandBaseY + (fromMid * fromMid * 2.2f).dp,
                    angle = fromMid * angleStep,
                    order = index.toFloat(),
                    onClick = { onToggle(card.id) },
                )
            }
        }
    }
}

@Composable
private fun FanCard(
    card: Card,
    selected: Boolean,
    enabled: Boolean,
    x: Dp,
    baseY: Dp,
    angle: Float,
    order: Float,
    onClick: () -> Unit,
) {
    val lift by animateDpAsState(if (selected) -SelectedLift else 0.dp, label = "cardLift")
    Box(
        modifier = Modifier
            .offset(x = x, y = baseY + lift)
            .zIndex(if (selected) 100f else order)
            .graphicsLayer {
                rotationZ = angle
                transformOrigin = TransformOrigin(0.5f, 1.5f)
            }
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        CardFaceView(card, HandCardWidth, HandCardHeight, rankSize = 18.sp, suitSize = 30.sp, highlight = selected)
    }
}

/** A card in flight: from the deck or the previous play into your hand, or to another player's seat. */
@Composable
private fun FlyingCard(flight: Flight, rootOrigin: Offset, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(flight.id) {
        progress.animateTo(1f, tween(durationMillis = FLIGHT_MILLIS, easing = FastOutSlowInEasing))
        onDone()
    }
    val arc = with(LocalDensity.current) { 36.dp.toPx() }
    Box(
        modifier = Modifier
            .offset {
                val p = progress.value
                IntOffset(
                    (lerp(flight.from.x, flight.to.x, p) - rootOrigin.x).roundToInt(),
                    (lerp(flight.from.y, flight.to.y, p) - rootOrigin.y - sin(PI.toFloat() * p) * arc).roundToInt(),
                )
            }
            .zIndex(1000f)
            .graphicsLayer {
                val scale = 1f + (flight.endScale - 1f) * progress.value
                scaleX = scale
                scaleY = scale
                rotationZ = -8f * progress.value
            },
    ) {
        if (flight.card == null) {
            CardBack(TableCardWidth, TableCardHeight)
        } else {
            CardFaceView(flight.card, TableCardWidth, TableCardHeight, rankSize = 9.sp, suitSize = 14.sp)
        }
    }
}

@Composable
private fun CardBack(width: Dp, height: Dp, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(width, height),
        shape = RoundedCornerShape(6.dp),
        color = CardBackColor,
        border = BorderStroke(2.dp, Color.White),
        shadowElevation = 3.dp,
    ) {
        Box(Modifier.fillMaxSize().padding(4.dp).border(1.dp, CardBackAccent, RoundedCornerShape(3.dp)))
    }
}

@Composable
private fun CardFaceView(
    card: Card,
    width: Dp,
    height: Dp,
    rankSize: TextUnit,
    suitSize: TextUnit,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    val ink = if (card.suit == "\u2665" || card.suit == "\u2666") InkRed else InkBlack
    val rankText = when (card.rank) {
        1 -> "A"
        11 -> "J"
        12 -> "Q"
        13 -> "K"
        else -> card.rank.toString()
    }
    Surface(
        modifier = modifier.size(width, height),
        shape = RoundedCornerShape(7.dp),
        color = CardFace,
        border = BorderStroke(if (highlight) 3.dp else 1.dp, if (highlight) Gold else CardEdge),
        shadowElevation = if (highlight) 8.dp else 3.dp,
    ) {
        Box(Modifier.fillMaxSize().padding(3.dp)) {
            Column(Modifier.align(Alignment.TopStart), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(rankText, color = ink, fontSize = rankSize, fontWeight = FontWeight.Bold)
                Text(card.suit, color = ink, fontSize = rankSize * 0.8f)
            }
            Text(card.suit, color = ink, fontSize = suitSize, modifier = Modifier.align(Alignment.Center))
        }
    }
}
