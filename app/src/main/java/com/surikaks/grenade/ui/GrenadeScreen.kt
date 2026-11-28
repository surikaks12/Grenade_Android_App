package com.surikaks.grenade.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.surikaks.grenade.R
import com.surikaks.grenade.domain.Card
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.domain.Settings
import com.surikaks.grenade.feature.ActionType
import com.surikaks.grenade.feature.GameIntent
import com.surikaks.grenade.feature.UiState

private val ConnectedColor = Color(0xFF83D4B0)

// Error message appearance.
private val ErrorBannerColor = Color(0xFFC62828)
private val ErrorBannerTextColor = Color.White

// Playing-card appearance.
private val CardWidth = 58.dp
private val CardHeight = 84.dp
private val CardCornerRadius = 8.dp
private val SelectedCardLift = 10.dp
private val CardFaceColor = Color(0xFFFAFAFA)
private val CardInkBlack = Color(0xFF1B1B1F)
private val CardInkRed = Color(0xFFC62828)
private val CardEdgeColor = Color(0xFF9E9E9E)

/**
 * Root screen. Without a room it shows the start page, or the join page after tapping Join or resume;
 * once a room snapshot arrives it shows the table. Back returns toward the start page from every page.
 */
@Composable
fun GrenadeScreen(state: UiState, onIntent: (GameIntent) -> Unit) {
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showJoinPage by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val game = state.game

    // Reset the page choice once a room is entered, so leaving the table returns to the start page.
    LaunchedEffect(game != null) {
        if (game != null) showJoinPage = false
    }
    // The phone's back gesture: join page -> start page, table -> confirm, then start page.
    BackHandler(enabled = showJoinPage && game == null) { showJoinPage = false }
    BackHandler(enabled = game != null) { showLeaveDialog = true }

    // Errors appear as a red message pinned to the bottom of the screen, so they are visible
    // wherever the player has scrolled, and disappear on their own after a few seconds.
    // Once shown, the message is cleared so the same error can appear again later.
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
            onIntent(GameIntent.DismissError)
        }
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = ErrorBannerColor,
                    contentColor = ErrorBannerTextColor,
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (game == null) {
                if (showJoinPage) {
                    JoinPage(state, onIntent, onBack = { showJoinPage = false })
                } else {
                    StartPage(state, onIntent, onJoin = { showJoinPage = true })
                }
                LoadingBar(state)
            } else {
                Text("GRENADE", style = MaterialTheme.typography.headlineLarge)
                ConnectionStatus(state)
                LoadingBar(state)
                TableContent(state, game, onIntent, onBack = { showLeaveDialog = true })
            }
        }
    }

    if (state.showDeclareDialog) {
        AlertDialog(
            onDismissRequest = { onIntent(GameIntent.CancelDeclare) },
            title = { Text("Declare ${game?.handTotal}?") },
            text = { Text("This ends the round. Any opponent with a tied or lower total catches you.") },
            confirmButton = { TextButton({ onIntent(GameIntent.ConfirmDeclare) }) { Text("Declare") } },
            dismissButton = { TextButton({ onIntent(GameIntent.CancelDeclare) }) { Text("Cancel") } },
        )
    }
    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text("Back to the start page?") },
            text = { Text("Your seat stays in the room. Use Join or resume with the same room code to come back.") },
            confirmButton = { TextButton({ showLeaveDialog = false; onIntent(GameIntent.LeaveTable) }) { Text("Back to start") } },
            dismissButton = { TextButton({ showLeaveDialog = false }) { Text("Stay") } },
        )
    }
}

/** Connection label, shown at the table only. */
@Composable
private fun ConnectionStatus(state: UiState) {
    val label = when {
        state.isConnected -> "Connected"
        state.isConnecting -> "Connecting…"
        else -> "Offline"
    }
    val color = if (state.isConnected) ConnectedColor else MaterialTheme.colorScheme.onSurfaceVariant
    Text(label, color = color)
}

/** Thin loading bar shown while connecting or waiting on the server. */
@Composable
private fun LoadingBar(state: UiState) {
    if (state.isBusy || state.isConnecting || !state.isReady) LinearProgressIndicator(Modifier.fillMaxWidth())
}

/**
 * First page: the game logo, the name box, then Create new room and Join or resume side by side.
 * New rooms use the defaults: opponents score their hands on a successful declaration, and declaring
 * is allowed at the start of a turn (not after discarding and drawing).
 */
@Composable
private fun StartPage(state: UiState, onIntent: (GameIntent) -> Unit, onJoin: () -> Unit) {
    val enabled = state.isReady && !state.isBusy && !state.isConnecting
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "Grenade logo",
            modifier = Modifier.size(200.dp),
        )
        Text(
            text = "GRENADE",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Black,
            letterSpacing = 6.sp,
        )
    }
    OutlinedTextField(
        value = state.name, onValueChange = { onIntent(GameIntent.ChangeName(it)) },
        label = { Text("Your name") }, singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = { onIntent(GameIntent.EnterRoom(create = true)) },
            enabled = enabled,
            modifier = Modifier.weight(1f),
        ) { Text("Create new room", textAlign = TextAlign.Center) }
        Button(
            onClick = onJoin,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        ) { Text("Join or resume", textAlign = TextAlign.Center) }
    }
    HowToPlaySection()
}

/** Second page: asks for the room code, then joins or resumes that room. */
@Composable
private fun JoinPage(state: UiState, onIntent: (GameIntent) -> Unit, onBack: () -> Unit) {
    val enabled = state.isReady && !state.isBusy && !state.isConnecting
    TextButton(onBack, enabled = !state.isBusy) { Text("← Back") }
    Text("Join or resume a room", style = MaterialTheme.typography.headlineSmall)
    Text("Enter the six-character room code. Rejoining with the same code on this device resumes your seat.")
    OutlinedTextField(
        value = state.code, onValueChange = { onIntent(GameIntent.ChangeCode(it)) },
        label = { Text("Room code") }, singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(),
    )
    Button({ onIntent(GameIntent.EnterRoom(create = false)) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Text("Join or resume")
    }
}

/** The room: players, then lobby, play or results depending on the game phase. */
@Composable
private fun TableContent(state: UiState, game: Game, onIntent: (GameIntent) -> Unit, onBack: () -> Unit) {
    val canAct = state.isConnected && !state.isBusy
    val isHost = game.myId == game.hostId

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onBack) { Text("← Back to start") }
        OutlinedButton({ onIntent(GameIntent.ShareInvite) }) { Text("Invite friends") }
    }
    Text("Room ${game.code} · Round ${game.round}", style = MaterialTheme.typography.titleLarge)

    game.players.forEach { player ->
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                val tags = buildString {
                    if (player.id == game.myId) append(" (you)")
                    if (player.id == game.hostId) append(" · host")
                    if (player.id == game.turnId && game.phase == Game.PHASE_PLAY) append(" · TURN")
                }
                Text(player.name + tags)
                val status = if (player.isOut) "Eliminated" else "${player.count} cards"
                Text("${player.score} pts · $status")
            }
        }
    }

    when (game.phase) {
        Game.PHASE_LOBBY -> {
            Text("Waiting for friends. Only the host can start.")
            val canStart = canAct && isHost && game.players.size >= 2
            Button({ onIntent(GameIntent.SendAction(ActionType.START)) }, enabled = canStart) { Text("Start game") }
        }
        Game.PHASE_PLAY -> PlayContent(state, game, canAct, onIntent)
        Game.PHASE_RESULTS, Game.PHASE_FINISHED -> ResultsContent(game, canAct && isHost, onIntent)
    }

    HorizontalDivider()
    RulesSummary(game)
}

/** Turn controls: draw sources, hand, play, declare and end-turn buttons. */
@Composable
private fun PlayContent(state: UiState, game: Game, canAct: Boolean, onIntent: (GameIntent) -> Unit) {
    val myTurn = canAct && game.isMyTurn
    val whoseTurn = if (game.isMyTurn) "Your turn" else "${game.players.find { it.id == game.turnId }?.name ?: "Player"}'s turn"
    val step = when (game.stage) {
        Game.STAGE_DISCARD -> "play cards"
        Game.STAGE_DRAW -> "draw one card"
        else -> "declare or end turn"
    }
    Text("$whoseTurn · $step", style = MaterialTheme.typography.titleMedium)
    Text(game.message)

    Button({ onIntent(GameIntent.SendAction(ActionType.DRAW)) }, enabled = myTurn && game.stage == Game.STAGE_DRAW) {
        Text("Draw from deck · ${game.deckCount} left")
    }
    Text("Previous play · available to draw")
    CardRow(game.available, enabled = myTurn && game.stage == Game.STAGE_DRAW) {
        onIntent(GameIntent.SendAction(ActionType.DRAW, it))
    }
    if (game.pending.isNotEmpty()) {
        Text("Current play · cannot be drawn")
        CardRow(game.pending)
    }

    Text("Your hand · ${game.handTotal} points", style = MaterialTheme.typography.titleMedium)
    val sortedHand = game.hand.sortedWith(compareBy<Card> { it.rank }.thenBy { it.suit })
    CardRow(sortedHand, state.selectedCardIds, enabled = myTurn && game.stage == Game.STAGE_DISCARD) {
        onIntent(GameIntent.ToggleCard(it))
    }
    Button(
        { onIntent(GameIntent.SendAction(ActionType.PLAY)) },
        enabled = myTurn && game.stage == Game.STAGE_DISCARD && state.selectedCardIds.isNotEmpty(),
    ) { Text("Play selected (${state.selectedCardIds.size})") }
    OutlinedButton({ onIntent(GameIntent.RequestDeclare) }, enabled = canAct && game.canDeclare) {
        Text("Declare ${game.handTotal}")
    }
    Text("Declarations unlock on your third turn of each round; the referee checks this.", style = MaterialTheme.typography.bodySmall)
    if (game.stage == Game.STAGE_DECLARE) {
        Button({ onIntent(GameIntent.SendAction(ActionType.END)) }, enabled = myTurn) { Text("End turn") }
    }
}

/** Round or game result with every revealed hand and its score change. */
@Composable
private fun ResultsContent(game: Game, canAdvance: Boolean, onIntent: (GameIntent) -> Unit) {
    if (game.phase == Game.PHASE_FINISHED) {
        val winner = game.players.find { it.id == game.winnerId }?.name ?: "Nobody"
        Text("$winner wins the game!", style = MaterialTheme.typography.headlineSmall)
    }
    Text(game.message)
    game.result?.let { result ->
        Text("${result.declarer} declared ${result.total} · ${if (result.wasCaught) "caught" else "successful"}")
        result.hands.forEach { hand ->
            Text("${hand.name} · hand total ${hand.total}", style = MaterialTheme.typography.titleMedium)
            CardRow(hand.hand)
            val score = hand.scoring
            val halved = if (score.wasHalved) " → halved" else ""
            val eliminated = if (score.isOut) " · ELIMINATED" else ""
            Text("${score.before} + ${score.added}$halved = ${score.after}$eliminated")
        }
    }
    if (game.phase == Game.PHASE_RESULTS) {
        Button({ onIntent(GameIntent.SendAction(ActionType.NEXT)) }, enabled = canAdvance) { Text("Next round") }
    }
}

/** Rules, hidden behind a toggle so they do not crowd the table. The state survives rotation. */
@Composable
private fun RulesSummary(game: Game) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide rules ▲" else "Show rules ▼")
    }
    if (expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Play a single card, a pair, three or four of a kind, or a same-suit run of 3 or more. Ace is low or high, with no wraparound. Then draw exactly one card from the deck or the previous play, never your own current play.")
            Text("A tied or lower opponent catches your declaration. If caught, you add your total plus the highest other active total. Positive exact multiples of 50 halve once, then scores over 200 are eliminated.")
            Text("The winner of a round starts the next one. If a declaration is caught, the opponent with the lowest hand wins; ties go to the first player after the declarer.")
            val timing = if (game.settings.declareTiming == Settings.DECLARE_AFTER) "after playing and drawing" else "at the start of your turn"
            val others = if (game.settings.scoreOthers) "score their hand totals" else "score zero"
            Text("Declaring: $timing. On a successful declaration, opponents $others.")
            Text("Rooms are deleted after 24 hours without activity.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Cards laid out left to right that wrap onto new lines instead of scrolling sideways. */
@Composable
private fun CardRow(
    cards: List<Card>,
    selectedIds: Set<String> = emptySet(),
    enabled: Boolean = false,
    onClick: (String) -> Unit = {},
) {
    if (cards.isEmpty()) {
        Text("No cards", style = MaterialTheme.typography.bodySmall)
        return
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = SelectedCardLift),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        cards.forEach { card ->
            key(card.id) {
                PlayingCard(card, isSelected = card.id in selectedIds, enabled = enabled) { onClick(card.id) }
            }
        }
    }
}

/** One playing card: white face, rank and suit in the corner, a large suit symbol in the middle. */
@Composable
private fun PlayingCard(card: Card, isSelected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val ink = if (card.isRed()) CardInkRed else CardInkBlack
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(CardWidth, CardHeight).offset(y = if (isSelected) -SelectedCardLift else 0.dp),
        shape = RoundedCornerShape(CardCornerRadius),
        color = CardFaceColor,
        border = BorderStroke(
            width = if (isSelected) 3.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else CardEdgeColor,
        ),
        shadowElevation = if (isSelected) 8.dp else 2.dp,
    ) {
        Box(Modifier.fillMaxSize().padding(5.dp)) {
            Column(Modifier.align(Alignment.TopStart), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(card.rankText(), color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(card.suit, color = ink, fontSize = 14.sp)
            }
            Text(card.suit, color = ink, fontSize = 30.sp, modifier = Modifier.align(Alignment.Center))
        }
    }
}

/** Hearts and diamonds are printed in red, spades and clubs in black. */
private fun Card.isRed(): Boolean = suit == "♥" || suit == "♦"

/** The rank as printed on a card: A, 2-10, J, Q or K. */
private fun Card.rankText(): String = when (rank) {
    1 -> "A"
    11 -> "J"
    12 -> "Q"
    13 -> "K"
    else -> rank.toString()
}
