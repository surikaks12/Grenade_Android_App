package com.surikaks.grenade.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.surikaks.grenade.domain.Game
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val ACTION_FUNCTION = "action"
private const val CONNECTED_PATH = ".info/connected"
private const val ACK_TIMEOUT_MS = 15_000L

/** Things the backend connection can tell the rest of the app. */
sealed interface NetworkEvent {
    data object Connected : NetworkEvent
    data object Disconnected : NetworkEvent
    data class Snapshot(val game: Game) : NetworkEvent
    data class Failure(val message: String) : NetworkEvent
}

/**
 * Talks to Firebase. Moves go to the `action` Cloud Function, which acts as the referee.
 * The app only ever reads its own private view of the table from the Realtime Database,
 * so other players' hands never reach this device.
 */
class GameRepository(private val context: Context) {
    /** Incremented on every connect/close so events from an old connection are ignored. */
    private var generation = 0
    private val channel = Channel<NetworkEvent>(Channel.UNLIMITED)
    val events: Flow<NetworkEvent> = channel.receiveAsFlow()

    private var connectionRef: DatabaseReference? = null
    private var connectionListener: ValueEventListener? = null
    private var viewRef: DatabaseReference? = null
    private var viewListener: ValueEventListener? = null

    private fun publish(forGeneration: Int, event: NetworkEvent) {
        if (forGeneration == generation) channel.trySend(event)
    }

    /** Signs in anonymously (once per install) and starts reporting connection state. */
    fun connect() {
        close()
        val current = generation
        if (FirebaseApp.getApps(context).isEmpty()) {
            publish(current, NetworkEvent.Failure("Firebase is not configured. Add google-services.json to the app module."))
            return
        }
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) {
            watchConnection(current)
        } else {
            auth.signInAnonymously()
                .addOnSuccessListener { watchConnection(current) }
                .addOnFailureListener { publish(current, NetworkEvent.Failure("Sign-in failed. Check your connection and that Anonymous sign-in is enabled.")) }
        }
    }

    private fun watchConnection(forGeneration: Int) {
        if (forGeneration != generation) return
        val ref = FirebaseDatabase.getInstance().getReference(CONNECTED_PATH)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val online = snapshot.getValue(Boolean::class.java) == true
                publish(forGeneration, if (online) NetworkEvent.Connected else NetworkEvent.Disconnected)
            }

            override fun onCancelled(error: DatabaseError) {
                publish(forGeneration, NetworkEvent.Failure("Cannot reach the game service."))
            }
        }
        ref.addValueEventListener(listener)
        connectionRef = ref
        connectionListener = listener
    }

    /** Starts listening to this player's private view of room [code]. */
    fun observeRoom(code: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        stopObservingRoom()
        val current = generation
        val ref = FirebaseDatabase.getInstance().getReference("views/$code/$uid")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val text = snapshot.getValue(String::class.java) ?: return
                runCatching { parseGame(JSONObject(text)) }
                    .onSuccess { publish(current, NetworkEvent.Snapshot(it)) }
                    .onFailure { publish(current, NetworkEvent.Failure("Unexpected data from the game service.")) }
            }

            override fun onCancelled(error: DatabaseError) {
                publish(current, NetworkEvent.Failure("Lost access to the table."))
            }
        }
        ref.addValueEventListener(listener)
        viewRef = ref
        viewListener = listener
    }

    /** Sends one action to the referee function and returns its JSON reply (`{ok, code?, token?}`). */
    suspend fun sendAction(payload: JSONObject): JSONObject = withTimeout(ACK_TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation ->
            FirebaseFunctions.getInstance().getHttpsCallable(ACTION_FUNCTION).call(payload.toPlainMap())
                .addOnSuccessListener { result ->
                    val data = result.data as? Map<*, *>
                    val reply = if (data != null) JSONObject(data) else JSONObject().put("ok", false).put("error", "Invalid server reply.")
                    if (continuation.isActive) continuation.resume(reply)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(IllegalStateException(friendlyMessage(error)))
                }
        }
    }

    /** Detaches every listener and invalidates callbacks from the current connection. */
    fun close() {
        generation++
        connectionListener?.let { connectionRef?.removeEventListener(it) }
        connectionRef = null
        connectionListener = null
        stopObservingRoom()
    }

    private fun stopObservingRoom() {
        viewListener?.let { viewRef?.removeEventListener(it) }
        viewRef = null
        viewListener = null
    }

    /** Rule violations carry a player-friendly message; everything else gets a generic one. */
    private fun friendlyMessage(error: Exception): String {
        if (error is FirebaseFunctionsException) {
            when (error.code) {
                FirebaseFunctionsException.Code.FAILED_PRECONDITION -> return error.message ?: "The server rejected that move."
                FirebaseFunctionsException.Code.UNAUTHENTICATED -> return "Sign-in expired. Reopen the app."
                else -> Unit
            }
        }
        return "Could not reach the game service. Check your connection."
    }
}

private fun JSONObject.toPlainMap(): Map<String, Any?> = keys().asSequence().associateWith { toPlainValue(get(it)) }

private fun toPlainValue(value: Any?): Any? = when (value) {
    is JSONObject -> value.toPlainMap()
    is JSONArray -> (0 until value.length()).map { toPlainValue(value.get(it)) }
    JSONObject.NULL -> null
    else -> value
}
