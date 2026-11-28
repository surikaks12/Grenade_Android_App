package com.surikaks.grenade.data

import com.surikaks.grenade.domain.Game
import io.socket.client.Ack
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.coroutines.resume

private const val ACTION_EVENT = "action"
private const val STATE_EVENT = "state"
private const val ACK_TIMEOUT_MS = 10_000L

/** Things the socket can tell the rest of the app. */
sealed interface NetworkEvent {
    data object Connected : NetworkEvent
    data object Disconnected : NetworkEvent
    data class Snapshot(val game: Game) : NetworkEvent
    data class Failure(val message: String) : NetworkEvent
}

/** Thin wrapper over the Socket.IO connection to the existing Grenade server. */
class GameRepository {
    private var socket: Socket? = null

    /** Incremented on every connect/close so events from an old socket are ignored. */
    private var generation = 0
    private val channel = Channel<NetworkEvent>(Channel.UNLIMITED)

    val events: Flow<NetworkEvent> = channel.receiveAsFlow()

    /** Opens a fresh connection to [serverOrigin], closing any previous one. */
    fun connect(serverOrigin: String) {
        close()
        val current = generation
        fun publish(event: NetworkEvent) {
            if (current == generation) channel.trySend(event)
        }

        val options = IO.Options.builder().setReconnection(true).setForceNew(true).build()
        val newSocket = IO.socket(serverOrigin, options)
        socket = newSocket

        newSocket.on(Socket.EVENT_CONNECT) { publish(NetworkEvent.Connected) }
        newSocket.on(Socket.EVENT_DISCONNECT) { publish(NetworkEvent.Disconnected) }
        newSocket.on(Socket.EVENT_CONNECT_ERROR) {
            publish(NetworkEvent.Failure("Cannot reach the server. Check the address, your network and WebSocket support."))
        }
        newSocket.on(STATE_EVENT) { args ->
            runCatching { parseGame(args[0] as JSONObject) }
                .onSuccess { publish(NetworkEvent.Snapshot(it)) }
                .onFailure { publish(NetworkEvent.Failure("Unexpected data from the server.")) }
        }
        newSocket.connect()
    }

    /** Sends one action and waits for the server's acknowledgement (`{ok, error?}`). */
    suspend fun sendAction(payload: JSONObject): JSONObject {
        val active = checkNotNull(socket) { "Not connected." }
        check(active.connected()) { "Connection lost. Waiting to reconnect." }
        return withTimeout(ACK_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                active.emit(ACTION_EVENT, payload, Ack { args ->
                    val reply = args.firstOrNull() as? JSONObject
                        ?: JSONObject().put("ok", false).put("error", "Invalid server reply.")
                    if (continuation.isActive) continuation.resume(reply)
                })
            }
        }
    }

    /** Disconnects and invalidates all callbacks from the current socket. */
    fun close() {
        generation++
        socket?.off()
        socket?.disconnect()
        socket = null
    }
}
