package com.surikaks.grenade.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.surikaks.grenade.R
import com.surikaks.grenade.domain.Card
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.feature.ActionType
import com.surikaks.grenade.feature.GameIntent
import com.surikaks.grenade.feature.UiState
import com.surikaks.grenade.offline.Difficulty
import com.surikaks.grenade.offline.SavedOfflineSummary

private val ConnectedColor = Color(0xFF83D4B0)

// Error message appearance.
private val ErrorBannerColor = Color(0xFFC62828)
private val ErrorBannerTextColor = Color.White

// Playing-card appearance (results screen).
private val CardFaceColor = Color(0xFFFAFAFA)
private val CardInkBlack = Color(0xFF1B1B1F)
private val CardInkRed = Color(0xFFC62828)
private val CardEdgeColor = Color(0xFF9E9E9E)

// The first pages and the results are never wider than this, so on a wide screen they stay a column.
// Held sideways the first pages use two columns, so they may be wider.
private val PageMaxWidth = 480.dp
private val LandscapePageMaxWidth = 760.dp
private val ResultsMaxWidth = 560.dp

/**
 * The name boxes ask the keyboard to start the first letter as a capital. That is only a starting point: the player
 * can tap the shift key or delete the letter and type it in lower case, because the app never changes the letters.
 */
private val NameKeyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

/**
 * The tallest the table plus your fanned hand ever gets: the table at full size, the hand area (150 dp) and the
 * small gap between them. On screens taller than this the whole block is centered; on shorter screens it fills the
 * space and the table shrinks to fit.
 */
private val PlayAreaMaxHeight = TableHeight + 158.dp

/**
 * Root screen. Without a room it shows the start page, or the join page or offline page after tapping those buttons;
 * once a game snapshot arrives (online or offline) it shows the table, which fits the screen without scrolling, with the
 * actions pinned to the bottom. The settings button is on every page. The main page has a Quick match button, a How to
 * play button and a Tutorial button; the table has a ? button that opens a one-screen rules reminder, which leads on to
 * the swipeable slides. During the tutorial a coach box sits above the table, and while quick match searches a dialog
 * shows the progress; its Play computer button stops the search and opens the offline page. Held sideways, the first
 * pages use two columns and the table screens use the landscape layout in LandscapeTable.kt (table on the left, hand
 * and buttons on the right, results as a grid), so nothing needs scrolling.
 */
@Composable
fun GrenadeScreen(state: UiState, onIntent: (GameIntent) -> Unit) {
    val context = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showJoinPage by rememberSaveable { mutableStateOf(false) }
    var showOfflinePage by rememberSaveable { mutableStateOf(false) }
    var showSlides by rememberSaveable { mutableStateOf(false) }
    var showCheatSheet by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var vibrationOn by remember { mutableStateOf(Haptics.isEnabled(context)) }
    val snackbarHostState = remember { SnackbarHostState() }
    val game = state.game

    // Reset the page choice once a game is entered, so leaving the table returns to the start page.
    LaunchedEffect(game != null) {
        if (game != null) {
            showJoinPage = false
            showOfflinePage = false
        }
    }
    // The phone's back gesture: join or offline page -> start page, table -> confirm, then start page.
    // (While the slides are open, back closes them first.)
    BackHandler(enabled = showJoinPage && game == null) { showJoinPage = false }
    BackHandler(enabled = showOfflinePage && game == null) { showOfflinePage = false }
    BackHandler(enabled = game != null) { showLeaveDialog = true }

    // Errors appear as a red message pinned to the bottom of the screen, so they are visible
    // wherever the player has scrolled, and disappear on their own after a few seconds.
    // At the table, a rejected move also makes the phone buzz twice (unless vibration is off in settings).
    // Once shown, the message is cleared so the same error can appear again later.
    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { message ->
            if (game != null && vibrationOn) Haptics.doubleBuzz(context)
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
            onIntent(GameIntent.DismissError)
        }
    }

    Scaffold(
        topBar = { if (game != null && state.isTutorial) TutorialCoach(state, onIntent) },
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = ErrorBannerColor,
                    contentColor = ErrorBannerTextColor,
                )
            }
        },
        // In landscape every table screen carries its own buttons (beside the table, or in the results header),
        // so there is no bottom bar and nothing is lost to it.
        bottomBar = { if (game != null && !landscape) GameBottomBar(state, game, onIntent) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (game == null) {
                Box(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    contentAlignment = if (landscape) Alignment.Center else Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = if (landscape) LandscapePageMaxWidth else PageMaxWidth)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = if (landscape) 8.dp else 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when {
                            showJoinPage -> JoinPage(state, onIntent, landscape, onBack = { showJoinPage = false })
                            showOfflinePage -> OfflinePage(state, onIntent, landscape, onBack = { showOfflinePage = false })
                            else -> StartPage(
                                state = state,
                                onIntent = onIntent,
                                onJoin = { showJoinPage = true },
                                onOffline = { showOfflinePage = true },
                                onHowToPlay = { showSlides = true },
                                landscape = landscape,
                            )
                        }
                        LoadingBar(state)
                    }
                }
                SettingsButton({ showSettings = true }, Modifier.align(Alignment.TopEnd).padding(12.dp))
            } else {
                TableScreen(
                    state = state,
                    game = game,
                    landscape = landscape,
                    onIntent = onIntent,
                    onBack = { showLeaveDialog = true },
                    onHelp = { showCheatSheet = true },
                    onSettings = { showSettings = true },
                )
            }
        }
    }

    if (showSlides) HowToPlaySlides(onClose = { showSlides = false })
    if (showCheatSheet) {
        QuickRulesDialog(
            onClose = { showCheatSheet = false },
            onFullGuide = {
                showCheatSheet = false
                showSlides = true
            },
        )
    }
    if (state.searching) {
        MatchSearchDialog(
            state = state,
            onIntent = onIntent,
            onPlayComputer = {
                onIntent(GameIntent.CancelSearch)
                showJoinPage = false
                showOfflinePage = true
            },
        )
    }
    if (showSettings) {
        SettingsDialog(
            vibrationOn = vibrationOn,
            onVibrationChange = { on ->
                vibrationOn = on
                Haptics.setEnabled(context, on)
                if (on) Haptics.doubleBuzz(context)
            },
            onClose = { showSettings = false },
        )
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
        val offline = state.isOffline
        val tutorial = state.isTutorial
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = {
                Text(
                    when {
                        tutorial -> "Leave the tutorial?"
                        offline -> "Leave this game?"
                        else -> "Back to the start page?"
                    },
                )
            },
            text = {
                Text(
                    when {
                        tutorial -> "You can play it again any time from the Tutorial button on the start page."
                        offline -> "Your progress is saved. Open Play offline to resume this game later."
                        else -> "Your seat stays in the room. Use Join or resume with the same room code to come back."
                    },
                )
            },
            confirmButton = {
                TextButton({ showLeaveDialog = false; onIntent(GameIntent.LeaveTable) }) {
                    Text(if (offline) "Leave" else "Back to start")
                }
            },
            dismissButton = { TextButton({ showLeaveDialog = false }) { Text("Stay") } },
        )
    }
}

/**
 * A back button drawn as an arrow icon, with no text. It is drawn here so the app needs no icon library.
 * It reads as "Back" to screen readers.
 */
@Composable
private fun BackIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
        val color = LocalContentColor.current
        Canvas(Modifier.size(24.dp).semantics { contentDescription = "Back" }) {
            val stroke = 2.dp.toPx()
            val middle = size.height / 2f
            val tipX = size.width * 0.2f
            val tailX = size.width * 0.85f
            val headX = size.width * 0.5f
            drawLine(color, Offset(tailX, middle), Offset(tipX, middle), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(color, Offset(tipX, middle), Offset(headX, size.height * 0.2f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(color, Offset(tipX, middle), Offset(headX, size.height * 0.8f), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}

/** Connection label, shown at the table only. Offline games show the difficulty instead. */
@Composable
private fun ConnectionStatus(state: UiState) {
    val difficulty = state.offlineDifficulty
    if (difficulty != null) {
        Text("Offline \u00b7 ${difficulty.label}", color = ConnectedColor, style = MaterialTheme.typography.bodySmall)
        return
    }
    val label = when {
        state.isConnected -> "Connected"
        state.isConnecting -> "Connecting\u2026"
        else -> "Offline"
    }
    val color = if (state.isConnected) ConnectedColor else MaterialTheme.colorScheme.onSurfaceVariant
    Text(label, color = color, style = MaterialTheme.typography.bodySmall)
}

/**
 * Thin loading bar shown while connecting, while the app is still loading, and (on the first pages only) while
 * a create or join request is waiting on the server. [showWhileSending] is false at the table, so sending a move
 * to the server does not flash the bar. The buttons are still held back while a move is in flight.
 */
@Composable
private fun LoadingBar(state: UiState, showWhileSending: Boolean = true) {
    val sending = showWhileSending && state.isBusy
    if (!state.isOffline && (sending || state.isConnecting || !state.isReady)) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

/**
 * A page laid out as one column, or in landscape as two side-by-side columns (so it fits without scrolling).
 * [left] comes first (titles and explanations), [right] holds the controls.
 */
@Composable
private fun PageLayout(
    landscape: Boolean,
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
) {
    if (landscape) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { left() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { right() }
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            left()
            right()
        }
    }
}

/**
 * First page: the game logo, the name box, Create new room and Join or resume side by side, Quick match and Play
 * offline side by side (quick match finds other online players; offline is a game against the computer), and a
 * Tutorial button and a How to play button side by side. The Tutorial button is filled in until the player has
 * finished or skipped the tutorial once. New rooms use the defaults: opponents score their hands on a successful
 * declaration, and declaring is allowed at the start of a turn. In landscape the logo is on the left and the
 * controls on the right.
 */
@Composable
private fun StartPage(
    state: UiState,
    onIntent: (GameIntent) -> Unit,
    onJoin: () -> Unit,
    onOffline: () -> Unit,
    onHowToPlay: () -> Unit,
    landscape: Boolean,
) {
    val enabled = state.isReady && !state.isBusy && !state.isConnecting && !state.searching
    PageLayout(
        landscape = landscape,
        left = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "Grenade logo",
                    modifier = Modifier.size(if (landscape) 130.dp else 200.dp),
                )
                Text(
                    text = "GRENADE",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 6.sp,
                )
            }
        },
        right = {
            OutlinedTextField(
                value = state.name, onValueChange = { onIntent(GameIntent.ChangeName(it)) },
                label = { Text("Your name") }, singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = NameKeyboard,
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { onIntent(GameIntent.FindMatch) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) { Text("Quick match", textAlign = TextAlign.Center) }
                Button(
                    onClick = onOffline,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) { Text("Play offline", textAlign = TextAlign.Center) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.tutorialSeen) {
                    OutlinedButton(
                        onClick = { onIntent(GameIntent.StartTutorial) },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    ) { Text("Tutorial") }
                } else {
                    Button(
                        onClick = { onIntent(GameIntent.StartTutorial) },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    ) { Text("Tutorial") }
                }
                OutlinedButton(onClick = onHowToPlay, modifier = Modifier.weight(1f)) { Text("How to play") }
            }
        },
    )
}

/** Second page: asks for the room code, then joins or resumes that room. */
@Composable
private fun JoinPage(state: UiState, onIntent: (GameIntent) -> Unit, landscape: Boolean, onBack: () -> Unit) {
    val enabled = state.isReady && !state.isBusy && !state.isConnecting
    PageLayout(
        landscape = landscape,
        left = {
            BackIconButton(onBack, enabled = !state.isBusy)
            Text("Join or resume a room", style = MaterialTheme.typography.headlineSmall)
            Text("Enter the six-character room code. Rejoining with the same code on this device resumes your seat.")
        },
        right = {
            OutlinedTextField(
                value = state.code, onValueChange = { onIntent(GameIntent.ChangeCode(it)) },
                label = { Text("Room code") }, singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(),
            )
            Button({ onIntent(GameIntent.EnterRoom(create = false)) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text("Join or resume")
            }
        },
    )
}

/**
 * Offline page: if a game was left unfinished it shows a Resume card for it, then the choices for a new game
 * (how many computer players, how good they are). Starting a new game replaces the saved one.
 */
@Composable
private fun OfflinePage(state: UiState, onIntent: (GameIntent) -> Unit, landscape: Boolean, onBack: () -> Unit) {
    var opponents by rememberSaveable { mutableStateOf(1) }
    var difficultyName by rememberSaveable { mutableStateOf(Difficulty.MEDIUM.name) }
    val difficulties = Difficulty.values()
    val difficulty = Difficulty.valueOf(difficultyName)
    val saved = state.savedOffline
    PageLayout(
        landscape = landscape,
        left = {
            BackIconButton(onBack)
            Text("Play offline", style = MaterialTheme.typography.headlineSmall)
            Text("Play against the computer on this phone. No internet or room code needed.")
            OutlinedTextField(
                value = state.name, onValueChange = { onIntent(GameIntent.ChangeName(it)) },
                label = { Text("Your name") }, singleLine = true, enabled = state.isReady, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = NameKeyboard,
            )
            if (saved != null) {
                SavedGameCard(saved, enabled = state.isReady, onResume = { onIntent(GameIntent.ResumeOffline) })
            }
        },
        right = {
            if (saved != null) {
                Text("Or start a new game", style = MaterialTheme.typography.titleSmall)
                Text("A new game replaces the saved one.", style = MaterialTheme.typography.bodySmall)
            }
            Text("Computer opponents", style = MaterialTheme.typography.titleSmall)
            ChoiceRow(listOf("1", "2", "3"), selected = opponents - 1) { opponents = it + 1 }
            Text("Difficulty", style = MaterialTheme.typography.titleSmall)
            ChoiceRow(difficulties.map { it.label }, selected = difficulty.ordinal) { difficultyName = difficulties[it].name }
            Text(difficulty.description, style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { onIntent(GameIntent.StartOffline(opponents, difficulty)) },
                enabled = state.isReady,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (saved != null) "Start new game" else "Start game") }
        },
    )
}

/** The unfinished offline game, with a button to continue it. */
@Composable
private fun SavedGameCard(saved: SavedOfflineSummary, enabled: Boolean, onResume: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Game in progress", style = MaterialTheme.typography.titleSmall)
            val computers = if (saved.opponents == 1) "1 computer" else "${saved.opponents} computers"
            Text(
                "Round ${saved.round} \u00b7 ${saved.difficulty.label} \u00b7 $computers",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onResume, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Resume game") }
        }
    }
}

/** A row of equal-width buttons where the chosen one is filled in. */
@Composable
private fun ChoiceRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            if (index == selected) {
                Button({ onSelect(index) }, Modifier.weight(1f)) { Text(label) }
            } else {
                OutlinedButton({ onSelect(index) }, Modifier.weight(1f)) { Text(label) }
            }
        }
    }
}

/**
 * The room. In the lobby and during play the table and your hand fill the screen with no scrolling;
 * the actions live in the bottom bar (portrait) or beside the table (landscape). Round and game results are a
 * compact layout that fits without scrolling in both orientations.
 */
@Composable
private fun TableScreen(
    state: UiState,
    game: Game,
    landscape: Boolean,
    onIntent: (GameIntent) -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
) {
    val canAct = state.isConnected && !state.isBusy
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BackIconButton(onBack)
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (state.isOffline) {
                        "Vs computer \u00b7 Round ${game.round}"
                    } else {
                        "Room ${game.code} \u00b7 Round ${game.round}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ConnectionStatus(state)
            }
            if (!state.isOffline) OutlinedButton({ onIntent(GameIntent.ShareInvite) }) { Text("Invite") }
            HelpAndSettings(onHelp, onSettings, Modifier.padding(start = 8.dp))
        }
        LoadingBar(state, showWhileSending = false)
        when (game.phase) {
            Game.PHASE_LOBBY -> if (landscape) {
                LandscapeLobby(game, canAct, onIntent, Modifier.weight(1f))
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    PokerTable(
                        game,
                        modifier = Modifier.align(Alignment.Center),
                        tableHeight = (maxHeight - 8.dp).coerceIn(MinTableHeight, TableHeight),
                    ) {
                        Text("Waiting for players", color = Color.White.copy(alpha = 0.85f))
                    }
                }
            }
            // The table and your hand are one block, centered between the header and the buttons. On a tall screen
            // the block stays together in the middle instead of spreading apart; on a short one it fills the space
            // and the table shrinks to fit. In landscape the hand and buttons sit beside the table instead.
            Game.PHASE_PLAY -> if (landscape) {
                LandscapePlayArea(state, game, canAct, onIntent, Modifier.weight(1f))
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PokerPlayArea(
                        state = state,
                        game = game,
                        canAct = canAct,
                        onIntent = onIntent,
                        modifier = Modifier.heightIn(max = PlayAreaMaxHeight),
                    )
                }
            }
            else -> if (landscape) {
                LandscapeResults(state, game, canAct, onIntent, Modifier.weight(1f))
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    PortraitResults(game, Modifier.fillMaxHeight())
                }
            }
        }
    }
}

/** The actions for the current phase, pinned to the bottom of the screen (portrait only). */
@Composable
private fun GameBottomBar(state: UiState, game: Game, onIntent: (GameIntent) -> Unit) {
    val canAct = state.isConnected && !state.isBusy
    val isHost = game.myId == game.hostId
    when (game.phase) {
        Game.PHASE_PLAY -> PlayActionBar(state, game, canAct, onIntent)
        Game.PHASE_LOBBY -> BottomBarSurface {
            val canStart = canAct && isHost && game.players.size >= 2
            Text(
                if (isHost) "Waiting for friends. Start when everyone has joined." else "Waiting for friends. Only the host can start.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button({ onIntent(GameIntent.SendAction(ActionType.START)) }, enabled = canStart, modifier = Modifier.fillMaxWidth()) {
                Text("Start game")
            }
        }
        Game.PHASE_RESULTS -> BottomBarSurface {
            if (isHost) {
                Button(
                    { onIntent(GameIntent.SendAction(ActionType.NEXT)) },
                    enabled = canAct,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Next round") }
            } else {
                Text("Waiting for the host to start the next round.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Game.PHASE_FINISHED -> if (state.isOffline) {
            BottomBarSurface {
                Button({ onIntent(GameIntent.LeaveTable) }, modifier = Modifier.fillMaxWidth()) { Text("Back to start") }
            }
        }
    }
}

@Composable
private fun BottomBarSurface(content: @Composable ColumnScope.() -> Unit) {
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

/**
 * Round or game results in portrait, laid out to fit without scrolling: the message and who declared at the top,
 * then every player's revealed hand as small cards with their score change under it (one column for up to 4
 * players, two columns for more). The Next round button is in the bottom bar. Scrolling stays only as a fallback
 * for very short screens or very large text.
 */
@Composable
private fun PortraitResults(game: Game, modifier: Modifier = Modifier) {
    val result = game.result
    val columns = if (game.players.size <= 4) 1 else 2
    val cardWidth = if (columns == 1) 36.dp else 24.dp
    Column(
        modifier = modifier.widthIn(max = ResultsMaxWidth).fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (game.phase == Game.PHASE_FINISHED) {
                val winner = game.players.find { it.id == game.winnerId }?.name ?: "Nobody"
                Text("$winner wins the game!", style = MaterialTheme.typography.headlineSmall)
            }
            Text(game.message, style = MaterialTheme.typography.bodyMedium)
            if (result != null) {
                Text(
                    "${result.declarer} declared ${result.total} \u00b7 ${if (result.wasCaught) "caught" else "successful"}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (result != null) {
            result.hands.chunked(columns).forEach { rowHands ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowHands.forEach { hand ->
                        val score = hand.scoring
                        val halved = if (score.wasHalved) " \u2192 halved" else ""
                        val eliminated = if (score.isOut) " \u00b7 OUT" else ""
                        ResultHandCell(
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
                Text("${player.name} \u00b7 ${player.score} pts", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** One player's revealed hand and score change on the portrait results screen. */
@Composable
private fun ResultHandCell(header: String, cards: List<Card>, cardWidth: Dp, footer: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(header, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            cards.forEach { card ->
                key(card.id) { ResultCard(card, cardWidth) }
            }
        }
        Text(footer, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small playing card: white face, rank in the corner, a large suit symbol in the middle. */
@Composable
private fun ResultCard(card: Card, width: Dp) {
    val ink = if (card.isRed()) CardInkRed else CardInkBlack
    Surface(
        modifier = Modifier.size(width, width * 1.45f),
        shape = RoundedCornerShape(5.dp),
        color = CardFaceColor,
        border = BorderStroke(1.dp, CardEdgeColor),
        shadowElevation = 2.dp,
    ) {
        Box(Modifier.fillMaxSize().padding(2.dp)) {
            Text(
                card.rankText(),
                color = ink,
                fontSize = (width.value * 0.3f).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart),
            )
            Text(card.suit, color = ink, fontSize = (width.value * 0.5f).sp, modifier = Modifier.align(Alignment.Center))
        }
    }
}

/** Hearts and diamonds are printed in red, spades and clubs in black. */
private fun Card.isRed(): Boolean = suit == "\u2665" || suit == "\u2666"

/** The rank as printed on a card: A, 2-10, J, Q or K. */
private fun Card.rankText(): String = when (rank) {
    1 -> "A"
    11 -> "J"
    12 -> "Q"
    13 -> "K"
    else -> rank.toString()
}
