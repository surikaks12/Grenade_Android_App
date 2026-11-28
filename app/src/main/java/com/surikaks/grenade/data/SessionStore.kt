package com.surikaks.grenade.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.sessionDataStore by preferencesDataStore(name = "session")

private val KEY_SERVER = stringPreferencesKey("server")
private val KEY_CODE = stringPreferencesKey("code")
private val KEY_NAME = stringPreferencesKey("name")
private val KEY_TOKEN = stringPreferencesKey("token")

/** The last room this device joined. [token] is the secret that reclaims the seat. */
data class Session(
    val server: String = "",
    val code: String = "",
    val name: String = "",
    val token: String = "",
)

/** Persists the most recent [Session] in app-private storage. The token is a bearer secret; never log it. */
class SessionStore(context: Context) {
    private val dataStore = context.applicationContext.sessionDataStore

    suspend fun read(): Session {
        val prefs = dataStore.data.first()
        return Session(
            server = prefs[KEY_SERVER].orEmpty(),
            code = prefs[KEY_CODE].orEmpty(),
            name = prefs[KEY_NAME].orEmpty(),
            token = prefs[KEY_TOKEN].orEmpty(),
        )
    }

    suspend fun save(session: Session) {
        dataStore.edit {
            it[KEY_SERVER] = session.server
            it[KEY_CODE] = session.code
            it[KEY_NAME] = session.name
            it[KEY_TOKEN] = session.token
        }
    }
}
