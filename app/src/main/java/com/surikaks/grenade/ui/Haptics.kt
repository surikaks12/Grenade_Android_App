package com.surikaks.grenade.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Phone vibration and the saved on/off choice for it. */
object Haptics {
    private const val PREFS = "grenade_settings"
    private const val KEY_VIBRATION = "vibration_enabled"

    // Wait 0 ms, buzz 70 ms, pause 90 ms, buzz 70 ms: two short bursts.
    private val DoubleBuzz = longArrayOf(0, 70, 90, 70)

    /** Vibration is on unless the player has turned it off. */
    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_VIBRATION, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_VIBRATION, enabled).apply()
    }

    /** Two short bursts, used when the game rejects a move. Does nothing on phones without a vibrator. */
    fun doubleBuzz(context: Context) {
        val vibrator = vibrator(context) ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createWaveform(DoubleBuzz, -1))
    }

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
}
