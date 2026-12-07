package com.surikaks.grenade.feature

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.surikaks.grenade.data.GameRepository
import com.surikaks.grenade.data.NetworkEvent
import com.surikaks.grenade.data.OfflineSaveStore
import com.surikaks.grenade.data.Session
import com.surikaks.grenade.data.SessionStore
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.offline.Difficulty
import com.surikaks.grenade.offline.OfflineGame
import com.surikaks.grenade.offline.RuleException
import com.surikaks.grenade.offline.TutorialDeck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

private const val ROOM_CODE_LENGTH = 6
private const val MAX_NAME_LENGTH = 24

/** Pause before each computer move, so the player can follow what happened. */
private const val BOT_THINK_MS = 1200L

/** Fixed seed so the tutorial's computer player behaves the same way every time. */
private const val TUTORIAL_SEED = 11

/** While searching for a quick match, ask the server this often (in seconds). */
private const val MATCH_POLL_SECONDS = 3

/** Give up searching after this many seconds. */
private const val MATCH_TIMEOUT_SECONDS = 60

/** A name always starts with a capital letter, whatever the keyboard typed. */
private fun capitalizeName(value: String): String = value.trimStart().take(MAX_NAME_LENGTH).replaceFirstChar { it.uppercaseChar() }

/** Holds the screen state, turns user intents into referee calls and applies private snapshots. */
class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GameRepository(application)
    private val sessionStore = SessionStore(application)
    private val offlineStore = OfflineSaveStore(application)

    private val mutableState = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = mutableState.asStateFlow()

    private val effectChannel = Channel<GameEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()

    private var session = Session()

    /** Set after the user taps create (true) or join (false); consumed when the connection is ready. */
    private var pendingCreate: Boolean? = null
    private var entryJob: Job? = null
    private var isInRoom = false

    /** Set after the user taps Quick match; the search starts once the connection is ready. */
    private var pendingMatch = false
    private var searchJob: Job? = null

    /** The running offline game, or null when playing online or not at a table. */
    private var offline: OfflineGame? = null
    private var botJob: Job? = null

    /** How many cards the player has drawn in the tutorial so far; decides which lesson comes next. */
    private var tutorialDraws = 0

    init {
        viewModelScope.launch {
            runCatching { sessionStore.read() }
                .onSuccess { saved ->
                    session = saved
                    mutableState.update { it.copy(name = capitalizeName(saved.name), code = saved.code) }
                }
                .onFailure { mutableState.update { it.copy(errorMessage = "Could not load the saved session.") } }
            refreshSavedOffline()
            mutableState.update { it.copy(tutorialSeen = offlineStore.isTutorialSeen()) }
            mutableState.update { it.copy(isReady = true) }
        }
        viewModelScope.launch { repository.events.collect(::onNetworkEvent) }
    }

    /** Single entry point for everything the UI can do. */
    fun dispatch(intent: GameIntent) {
        val current = state.value
        when (intent) {
            is GameIntent.ChangeName -> mutableState.update { it.copy(name = capitalizeName(intent.value)) }
            is GameIntent.ChangeCode -> mutableState.update { it.copy(code = intent.value.trim().uppercase().take(ROOM_CODE_LENGTH)) }
            is GameIntent.ToggleScoreOthers -> mutableState.update { it.copy(scoreOthers = intent.value) }
            is GameIntent.ToggleDeclareAfterDraw -> mutableState.update { it.copy(declareAfterDraw = intent.value) }
            is GameIntent.EnterRoom -> enterRoom(intent.create, current)
            is GameIntent.StartOffline -> startOffline(intent.opponents, intent.difficulty, current)
            GameIntent.ResumeOffline -> resumeOffline(current)
            GameIntent.StartTutorial -> startTutorial(current)
            GameIntent.TutorialNext -> tutorialNext()
            GameIntent.FindMatch -> findMatch(current)
            GameIntent.CancelSearch -> stopSearch(notifyServer = true)
            GameIntent.SearchPlayComputer -> {
                stopSearch(notifyServer = true)
                startOffline(1, Difficulty.MEDIUM, state.value)
            }
            is GameIntent.ToggleCard -> toggleCard(intent.cardId, current)
            is GameIntent.SendAction -> sendAction(intent.type, intent.targetId)
            GameIntent.RequestDeclare -> if (current.game?.canDeclare == true) {
                mutableState.update { it.copy(showDeclareDialog = true) }
            }
            GameIntent.CancelDeclare -> mutableState.update { it.copy(showDeclareDialog = false) }
            GameIntent.ConfirmDeclare -> {
                mutableState.update { it.copy(showDeclareDialog = false) }
                sendAction(ActionType.DECLARE)
            }
            GameIntent.ShareInvite -> current.game?.takeIf { !current.isOffline }?.let { game ->
                val text = "Join my Grenade game! Open the app, tap Join and enter room code ${game.code}."
                viewModelScope.launch { effectChannel.send(GameEffect.ShareInvite(text)) }
            }
            GameIntent.LeaveTable -> leaveTable()
            GameIntent.DismissError -> mutableState.update { it.copy(errorMessage = null) }
        }
    }

    private fun onNetworkEvent(event: NetworkEvent) {
        if (offline != null) return
        when (event) {
            NetworkEvent.Connected -> onConnected()
            NetworkEvent.Disconnected -> mutableState.update { it.copy(isConnected = false, isBusy = false) }
            is NetworkEvent.Failure -> mutableState.update { it.copy(errorMessage = event.message, isConnecting = false) }
            is NetworkEvent.Snapshot -> mutableState.update { reduceSnapshot(it, event.game) }
        }
    }

    /** After (re)connecting, start a quick-match search, or rejoin the current room, or finish the create/join the user asked for. */
    private fun onConnected() {
        mutableState.update { it.copy(isConnected = true, errorMessage = null) }
        if (pendingMatch) {
            pendingMatch = false
            runSearch()
            return
        }
        if (entryJob?.isActive == true) return
        entryJob = viewModelScope.launch {
            val current = state.value
            val create = pendingCreate
            if (isInRoom) {
                submitEntry(create = false, code = session.code)
            } else if (create != null) {
                pendingCreate = null
                submitEntry(create, current.code)
            }
        }
    }

    private fun enterRoom(create: Boolean, current: UiState) {
        if (!current.isReady || current.isBusy || current.isConnecting || current.searching) return
        if (!create && current.code.length != ROOM_CODE_LENGTH) {
            showError("Enter the six-character room code.")
            return
        }
        isInRoom = false
        pendingMatch = false
        pendingCreate = create
        mutableState.update { it.copy(isConnecting = true, errorMessage = null) }
        runCatching { repository.connect() }
            .onFailure { error -> mutableState.update { it.copy(isConnecting = false, errorMessage = error.message) } }
    }

    /** Quick match: connect, then ask the server for a game every few seconds until one forms. */
    private fun findMatch(current: UiState) {
        if (!current.isReady || current.isBusy || current.isConnecting || current.searching) return
        isInRoom = false
        pendingCreate = null
        pendingMatch = true
        mutableState.update { it.copy(isConnecting = true, errorMessage = null) }
        runCatching { repository.connect() }.onFailure { error ->
            pendingMatch = false
            mutableState.update { it.copy(isConnecting = false, errorMessage = error.message) }
        }
    }

    /** Asks the server for a match now and then, counting seconds so the screen can show progress. */
    private fun runSearch() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            mutableState.update { it.copy(searching = true, searchSeconds = 0, isConnecting = false) }
            var seconds = 0
            try {
                while (isActive) {
                    if (seconds % MATCH_POLL_SECONDS == 0) {
                        val code = pollMatch()
                        if (code != null) {
                            joinMatchedRoom(code)
                            return@launch
                        }
                    }
                    delay(1000)
                    seconds += 1
                    mutableState.update { it.copy(searchSeconds = seconds) }
                    if (seconds >= MATCH_TIMEOUT_SECONDS) {
                        stopSearch(notifyServer = true)
                        showError("No players found right now. Try again, or play the computer.")
                        return@launch
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                stopSearch(notifyServer = true)
                showError(error.message ?: "Could not find a match.")
            }
        }
    }

    /** One round trip to the server. Returns the room code if a match formed, or null to keep waiting. */
    private suspend fun pollMatch(): String? = try {
        val payload = JSONObject().put("type", "findMatch").put("name", state.value.name)
        val reply = repository.sendAction(payload)
        check(reply.optBoolean("ok")) { reply.optString("error", "Could not find a match.") }
        if (reply.optString("status") == "matched") reply.getString("code") else null
    } catch (timeout: TimeoutCancellationException) {
        null
    }

    /** A match formed: listen to the new room's private view, and remember the code like any other room. */
    private fun joinMatchedRoom(code: String) {
        val current = state.value
        isInRoom = true
        session = Session(code = code, name = current.name)
        repository.observeRoom(code)
        mutableState.update { it.copy(searching = false, searchSeconds = 0, isConnecting = false, isConnected = true) }
        viewModelScope.launch { runCatching { sessionStore.save(session) } }
    }

    /**
     * Stops the search. With [notifyServer], the server is told so the player leaves the queue; if a match
     * formed at that very moment, the player joins it rather than leaving others waiting for them.
     */
    private fun stopSearch(notifyServer: Boolean) {
        val wasSearching = state.value.searching
        searchJob?.cancel()
        searchJob = null
        pendingMatch = false
        mutableState.update { it.copy(searching = false, searchSeconds = 0, isConnecting = false) }
        if (!wasSearching || !notifyServer) return
        viewModelScope.launch {
            val reply = runCatching { repository.sendAction(JSONObject().put("type", "cancelMatch")) }.getOrNull()
            val matched = reply?.takeIf { it.optString("status") == "matched" }?.optString("code")
            when {
                offline != null || isInRoom -> Unit
                matched != null -> joinMatchedRoom(matched)
                else -> {
                    repository.close()
                    mutableState.update { it.copy(isConnected = false) }
                }
            }
        }
    }

    /** Starts a new game on this phone against 1 to 3 computer players. No network is used. It replaces any saved game. */
    private fun startOffline(opponents: Int, difficulty: Difficulty, current: UiState) {
        if (!current.isReady || current.isBusy || current.isConnecting || current.searching) return
        val engine = OfflineGame(current.name, opponents.coerceIn(1, 3), difficulty)
        enterOffline(engine)
        session = Session(code = session.code, name = current.name)
        viewModelScope.launch { runCatching { sessionStore.save(session) } }
        persistOffline(engine)
        runBots(engine)
    }

    /** Continues the offline game saved on this phone. A damaged save is discarded with a message. */
    private fun resumeOffline(current: UiState) {
        if (!current.isReady || current.isBusy || current.isConnecting || current.searching) return
        val engine = runCatching { OfflineGame.fromJson(JSONObject(offlineStore.read().orEmpty())) }.getOrNull()
        if (engine == null) {
            offlineStore.clear()
            mutableState.update { it.copy(savedOffline = null, errorMessage = "The saved game could not be loaded.") }
            return
        }
        enterOffline(engine)
        runBots(engine)
    }

    /** Starts the guided practice round: a fixed deal against one easy computer player. It is never saved. */
    private fun startTutorial(current: UiState) {
        if (!current.isReady || current.isBusy || current.isConnecting || current.searching) return
        val engine = OfflineGame(
            humanName = current.name,
            botCount = 1,
            difficulty = Difficulty.EASY,
            random = Random(TUTORIAL_SEED),
            scriptedDeck = TutorialDeck.cards(),
        )
        tutorialDraws = 0
        enterOffline(engine, TutorialStep.INTRO)
    }

    /** The coach box's button: start the lesson from the intro, or leave once the tutorial is finished. */
    private fun tutorialNext() {
        when (state.value.tutorialStep) {
            TutorialStep.INTRO -> setTutorialStep(TutorialStep.PLAY_PAIR)
            TutorialStep.RESULT -> leaveTable()
            else -> Unit
        }
    }

    private fun setTutorialStep(step: TutorialStep) = mutableState.update { it.copy(tutorialStep = step) }

    /**
     * In the tutorial, holds back moves that would skip a lesson. Returns false if the move must not go ahead.
     * Starting another round ends the tutorial.
     */
    private fun allowedInTutorial(type: String): Boolean {
        val current = state.value
        val step = current.tutorialStep ?: return true
        if (type == ActionType.NEXT) {
            leaveTable()
            return false
        }
        if (step == TutorialStep.INTRO) {
            showError("Tap Start in the coach box first.")
            return false
        }
        if (step == TutorialStep.PLAY_PAIR && type == ActionType.PLAY && current.selectedCardIds != TutorialDeck.PAIR_IDS) {
            showError("For this lesson, select both 7s, then tap Play.")
            return false
        }
        return true
    }

    /** Moves the tutorial on after one of the player's moves went through. */
    private fun advanceTutorialAfterHuman(type: String) {
        when (state.value.tutorialStep) {
            TutorialStep.PLAY_PAIR -> if (type == ActionType.PLAY) setTutorialStep(TutorialStep.DRAW)
            TutorialStep.DRAW, TutorialStep.FREE, TutorialStep.DECLARE_HINT -> if (type == ActionType.DRAW) {
                tutorialDraws += 1
                setTutorialStep(TutorialStep.WAIT)
            }
            else -> Unit
        }
    }

    /** Moves the tutorial on after the table changed: a finished round, or the computer handing the turn back. */
    private fun syncTutorial(engine: OfflineGame) {
        val step = state.value.tutorialStep ?: return
        val phase = engine.snapshot().phase
        val next = when {
            phase == Game.PHASE_RESULTS || phase == Game.PHASE_FINISHED -> TutorialStep.RESULT
            step == TutorialStep.WAIT && !engine.isBotTurn ->
                if (tutorialDraws <= 1) TutorialStep.FREE else TutorialStep.DECLARE_HINT
            else -> step
        }
        if (next != step) setTutorialStep(next)
    }

    /** Switches the screen to an offline game: stops anything online and shows the engine's table. */
    private fun enterOffline(engine: OfflineGame, tutorial: TutorialStep? = null) {
        entryJob?.cancel()
        botJob?.cancel()
        pendingCreate = null
        pendingMatch = false
        isInRoom = false
        offline = engine
        repository.close()
        mutableState.update {
            reduceSnapshot(it, engine.snapshot()).copy(
                code = it.code,
                offlineDifficulty = engine.difficulty,
                tutorialStep = tutorial,
                isConnected = true,
                isConnecting = false,
                isBusy = false,
                errorMessage = null,
            )
        }
    }

    /** Saves the offline game after every move, or deletes the save once the game is over. The tutorial is never saved. */
    private fun persistOffline(engine: OfflineGame) {
        if (state.value.isTutorial) return
        if (engine.snapshot().phase == Game.PHASE_FINISHED) {
            offlineStore.clear()
            mutableState.update { it.copy(savedOffline = null) }
        } else {
            runCatching { offlineStore.save(engine.toJson().toString()) }
            mutableState.update { it.copy(savedOffline = engine.summary()) }
        }
    }

    /** Reads the saved offline game's summary so the offline page can offer to resume it. */
    private fun refreshSavedOffline() {
        val summary = runCatching { OfflineGame.summaryOf(JSONObject(offlineStore.read().orEmpty())) }.getOrNull()
        mutableState.update { it.copy(savedOffline = summary) }
    }

    private fun toggleCard(cardId: String, current: UiState) {
        val game = current.game ?: return
        if (!game.isMyTurn || game.stage != Game.STAGE_DISCARD || current.isBusy || !current.isConnected) return
        mutableState.update {
            val updated = if (cardId in it.selectedCardIds) it.selectedCardIds - cardId else it.selectedCardIds + cardId
            it.copy(selectedCardIds = updated)
        }
    }

    /** Creates or joins the room, then starts listening to this player's private view. */
    private suspend fun submitEntry(create: Boolean, code: String) {
        mutableState.update { it.copy(isBusy = true) }
        try {
            val current = state.value
            val payload = JSONObject().put("type", if (create) "create" else "join").put("name", current.name)
            if (create) {
                payload.put("scoreOthers", current.scoreOthers)
                payload.put("declareTiming", if (current.declareAfterDraw) "after" else "before")
            } else {
                payload.put("code", code)
            }
            val reply = repository.sendAction(payload)
            check(reply.optBoolean("ok")) { reply.optString("error", "Unable to enter the room.") }
            val roomCode = reply.getString("code")
            isInRoom = true
            session = Session(code = roomCode, name = current.name)
            repository.observeRoom(roomCode)
            runCatching { sessionStore.save(session) }
                .onFailure { showError("Joined, but the room code could not be saved for later.") }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showError(error.message ?: "Unable to join.")
        } finally {
            mutableState.update { it.copy(isBusy = false, isConnecting = false) }
        }
    }

    /** Sends a gameplay action. [targetId] is a card id when drawing from the previous play. */
    private fun sendAction(type: String, targetId: String = "") {
        offline?.let { engine ->
            offlineAction(engine, type, targetId)
            return
        }
        val current = state.value
        if (current.isBusy || !current.isConnected || !isInRoom) return
        mutableState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val payload = JSONObject().put("type", type)
                when (type) {
                    ActionType.PLAY -> payload.put("ids", JSONArray(state.value.selectedCardIds.toList()))
                    ActionType.DRAW -> {
                        payload.put("source", if (targetId.isEmpty()) "deck" else "previous")
                        if (targetId.isNotEmpty()) payload.put("id", targetId)
                    }
                }
                val reply = repository.sendAction(payload)
                check(reply.optBoolean("ok")) { reply.optString("error", "The server rejected that move.") }
            } catch (timeout: TimeoutCancellationException) {
                showError("No reply from the game service. The move may have applied, so check the table before retrying.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showError(error.message ?: "Something went wrong.")
            } finally {
                mutableState.update { it.copy(isBusy = false) }
            }
        }
    }

    /** Applies the player's move to the offline game, then lets the computer players take their turns. */
    private fun offlineAction(engine: OfflineGame, type: String, targetId: String) {
        if (!allowedInTutorial(type)) return
        try {
            when (type) {
                ActionType.PLAY -> engine.humanPlay(state.value.selectedCardIds.toList())
                ActionType.DRAW -> engine.humanDraw(if (targetId.isEmpty()) "deck" else "previous", targetId)
                ActionType.DECLARE -> engine.humanDeclare()
                ActionType.NEXT -> engine.humanNextRound()
                else -> throw RuleException("That action is not available offline.")
            }
        } catch (error: RuleException) {
            showError(error.message ?: "That move is not allowed.")
            return
        }
        advanceTutorialAfterHuman(type)
        publishOffline(engine)
        runBots(engine)
    }

    private fun publishOffline(engine: OfflineGame) {
        mutableState.update { reduceSnapshot(it, engine.snapshot()).copy(code = it.code) }
        syncTutorial(engine)
        persistOffline(engine)
    }

    /** Plays the computer turns one step at a time, with a short pause before each, until it is the player's turn. */
    private fun runBots(engine: OfflineGame) {
        botJob?.cancel()
        botJob = viewModelScope.launch {
            while (isActive && offline === engine && engine.isBotTurn) {
                delay(BOT_THINK_MS)
                try {
                    engine.botAct()
                } catch (error: RuleException) {
                    showError(error.message ?: "The computer could not move.")
                    break
                }
                publishOffline(engine)
            }
        }
    }

    /**
     * Leaves the table. Online, the seat stays in the room; join again with the same code to resume.
     * Offline, the game stays saved and can be resumed from the offline page. Leaving the tutorial marks it as seen.
     */
    private fun leaveTable() {
        val wasTutorial = state.value.isTutorial
        if (wasTutorial) offlineStore.markTutorialSeen()
        entryJob?.cancel()
        botJob?.cancel()
        searchJob?.cancel()
        searchJob = null
        offline = null
        repository.close()
        pendingCreate = null
        pendingMatch = false
        isInRoom = false
        mutableState.update {
            it.copy(
                game = null, isConnected = false, isConnecting = false, isBusy = false,
                selectedCardIds = emptySet(), showDeclareDialog = false, errorMessage = null,
                offlineDifficulty = null, tutorialStep = null, tutorialSeen = it.tutorialSeen || wasTutorial,
                searching = false, searchSeconds = 0,
            )
        }
    }

    private fun showError(message: String) = mutableState.update { it.copy(errorMessage = message) }

    override fun onCleared() {
        botJob?.cancel()
        searchJob?.cancel()
        repository.close()
        super.onCleared()
    }
}
