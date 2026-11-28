package com.surikaks.grenade.feature

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.surikaks.grenade.data.GameRepository
import com.surikaks.grenade.data.NetworkEvent
import com.surikaks.grenade.data.Session
import com.surikaks.grenade.data.SessionStore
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
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** The server rejects actions closer together than 80 ms, so we leave a little more. */
private const val MIN_ACTION_GAP_MS = 100L
private const val ROOM_CODE_LENGTH = 6
private const val MAX_NAME_LENGTH = 24

/** Holds the screen state, turns user intents into server actions and applies server snapshots. */
class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = GameRepository()
    private val sessionStore = SessionStore(application)

    private val mutableState = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = mutableState.asStateFlow()

    private val effectChannel = Channel<GameEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()

    private var session = Session()

    /** Set after the user taps create (true) or join (false); consumed when the socket connects. */
    private var pendingCreate: Boolean? = null
    private var entryJob: Job? = null
    private var isInRoom = false
    private var lastActionAt = 0L

    init {
        viewModelScope.launch {
            runCatching { sessionStore.read() }
                .onSuccess { saved ->
                    session = saved
                    mutableState.update { it.copy(server = saved.server, name = saved.name, code = saved.code) }
                }
                .onFailure { mutableState.update { it.copy(errorMessage = "Could not load the saved session.") } }
            mutableState.update { it.copy(isReady = true) }
        }
        viewModelScope.launch { repository.events.collect(::onNetworkEvent) }
    }

    /** Single entry point for everything the UI can do. */
    fun dispatch(intent: GameIntent) {
        val current = state.value
        when (intent) {
            is GameIntent.ChangeServer -> mutableState.update { it.copy(server = intent.value) }
            is GameIntent.ChangeName -> mutableState.update { it.copy(name = intent.value.take(MAX_NAME_LENGTH)) }
            is GameIntent.ChangeCode -> mutableState.update { it.copy(code = intent.value.trim().uppercase().take(ROOM_CODE_LENGTH)) }
            is GameIntent.ToggleScoreOthers -> mutableState.update { it.copy(scoreOthers = intent.value) }
            is GameIntent.ToggleDeclareAfterDraw -> mutableState.update { it.copy(declareAfterDraw = intent.value) }
            is GameIntent.EnterRoom -> enterRoom(intent.create, current)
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
            GameIntent.ShareInvite -> current.game?.let { game ->
                viewModelScope.launch { effectChannel.send(GameEffect.ShareInvite("${current.server}/?room=${game.code}")) }
            }
            GameIntent.LeaveTable -> leaveTable()
        }
    }

    private fun onNetworkEvent(event: NetworkEvent) {
        when (event) {
            NetworkEvent.Connected -> onConnected()
            NetworkEvent.Disconnected -> mutableState.update { it.copy(isConnected = false, isBusy = false) }
            is NetworkEvent.Failure -> mutableState.update { it.copy(errorMessage = event.message, isConnecting = false) }
            is NetworkEvent.Snapshot -> mutableState.update { reduceSnapshot(it, event.game) }
        }
    }

    /** After (re)connecting, either rejoin the active seat or finish the create/join the user asked for. */
    private fun onConnected() {
        mutableState.update { it.copy(isConnected = true, errorMessage = null) }
        if (entryJob?.isActive == true) return
        entryJob = viewModelScope.launch {
            val current = state.value
            val create = pendingCreate
            if (isInRoom && session.token.isNotEmpty()) {
                submitEntry(create = false, code = session.code, token = session.token)
            } else if (create != null) {
                pendingCreate = null
                val sameRoom = session.server == current.server && session.code == current.code
                submitEntry(create, current.code, if (!create && sameRoom) session.token else "")
            }
        }
    }

    private fun enterRoom(create: Boolean, current: UiState) {
        if (!current.isReady || current.isBusy || current.isConnecting) return
        val origin = normalizeServerOrigin(current.server)
        if (origin == null) {
            showError("Enter a server address like https://your-host.example (no path or query).")
            return
        }
        if (!create && current.code.length != ROOM_CODE_LENGTH) {
            showError("Enter the six-character room code.")
            return
        }
        isInRoom = false
        pendingCreate = create
        mutableState.update { it.copy(server = origin, isConnecting = true, errorMessage = null) }
        runCatching { repository.connect(origin) }
            .onFailure { error -> mutableState.update { it.copy(isConnecting = false, errorMessage = error.message) } }
    }

    private fun toggleCard(cardId: String, current: UiState) {
        val game = current.game ?: return
        if (!game.isMyTurn || game.stage != com.surikaks.grenade.domain.Game.STAGE_DISCARD || current.isBusy || !current.isConnected) return
        mutableState.update {
            val updated = if (cardId in it.selectedCardIds) it.selectedCardIds - cardId else it.selectedCardIds + cardId
            it.copy(selectedCardIds = updated)
        }
    }

    /** Creates or joins the room, then stores the reconnection token from the server's reply. */
    private suspend fun submitEntry(create: Boolean, code: String, token: String) {
        mutableState.update { it.copy(isBusy = true) }
        try {
            val current = state.value
            val payload = JSONObject().put("type", if (create) "create" else "join").put("name", current.name)
            if (create) {
                payload.put("scoreOthers", current.scoreOthers)
                payload.put("declareTiming", if (current.declareAfterDraw) "after" else "before")
            } else {
                payload.put("code", code)
                if (token.isNotEmpty()) payload.put("token", token)
            }
            val reply = repository.sendAction(payload)
            check(reply.optBoolean("ok")) { reply.optString("error", "Unable to enter the room.") }
            isInRoom = true
            session = Session(current.server, reply.getString("code"), current.name, reply.getString("token"))
            runCatching { sessionStore.save(session) }
                .onFailure { showError("Joined, but the seat could not be saved for later.") }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showError(error.message ?: "Unable to join.")
        } finally {
            mutableState.update { it.copy(isBusy = false, isConnecting = false) }
        }
    }

    /** Sends a gameplay action. [targetId] is a card id (draw) or player id (remove). */
    private fun sendAction(type: String, targetId: String = "") {
        val current = state.value
        if (current.isBusy || !current.isConnected || !isInRoom) return
        mutableState.update { it.copy(isBusy = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val wait = MIN_ACTION_GAP_MS - (SystemClock.elapsedRealtime() - lastActionAt)
                if (wait > 0) delay(wait)
                val payload = JSONObject().put("type", type)
                when (type) {
                    ActionType.PLAY -> payload.put("ids", JSONArray(state.value.selectedCardIds.toList()))
                    ActionType.DRAW -> {
                        payload.put("source", if (targetId.isEmpty()) "deck" else "previous")
                        if (targetId.isNotEmpty()) payload.put("id", targetId)
                    }
                    ActionType.REMOVE -> payload.put("id", targetId)
                }
                lastActionAt = SystemClock.elapsedRealtime()
                val reply = repository.sendAction(payload)
                check(reply.optBoolean("ok")) { reply.optString("error", "The server rejected that move.") }
            } catch (timeout: TimeoutCancellationException) {
                showError("No reply from the server. The move may have applied, so check the table before retrying.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showError(error.message ?: "Something went wrong.")
            } finally {
                mutableState.update { it.copy(isBusy = false) }
            }
        }
    }

    /** Disconnects locally. The seat stays on the server and can be reclaimed with the saved token. */
    private fun leaveTable() {
        entryJob?.cancel()
        repository.close()
        pendingCreate = null
        isInRoom = false
        mutableState.update {
            it.copy(
                game = null, isConnected = false, isConnecting = false, isBusy = false,
                selectedCardIds = emptySet(), showDeclareDialog = false, errorMessage = null,
            )
        }
    }

    private fun showError(message: String) = mutableState.update { it.copy(errorMessage = message) }

    override fun onCleared() {
        repository.close()
        super.onCleared()
    }
}
