package com.surikaks.grenade.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.sessionDataStore by preferencesDataStore(name = "session")

private val KEY_CODE = stringPreferencesKey("code")
private val KEY_NAME = stringPreferencesKey("name")

/** The last room this device joined and the name used there. */
data class Session(
    val code: String = "",
    val name: String = "",
)

/** Persists the most recent [Session] in app-private storage. */
class SessionStore(context: Context) {
    private val dataStore = context.applicationContext.sessionDataStore

    suspend fun read(): Session {
        val prefs = dataStore.data.first()
        return Session(code = prefs[KEY_CODE].orEmpty(), name = prefs[KEY_NAME].orEmpty())
    }

    suspend fun save(session: Session) {
        dataStore.edit {
            it[KEY_CODE] = session.code
            it[KEY_NAME] = session.name
        }
    }
}
