package com.surikaks.grenade.data

import android.content.Context

/**
 * Keeps the one saved offline game on the phone, as the JSON text produced by OfflineGame.toJson().
 * It is replaced after every move and cleared when the game ends or when the saved game cannot be loaded.
 * It also remembers whether the player has finished or skipped the tutorial.
 */
class OfflineSaveStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun read(): String? = prefs.getString(KEY, null)

    fun save(json: String) {
        prefs.edit().putString(KEY, json).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    fun isTutorialSeen(): Boolean = prefs.getBoolean(TUTORIAL_KEY, false)

    fun markTutorialSeen() {
        prefs.edit().putBoolean(TUTORIAL_KEY, true).apply()
    }

    private companion object {
        const val FILE = "grenade_offline_game"
        const val KEY = "saved_game"
        const val TUTORIAL_KEY = "tutorial_seen"
    }
}
