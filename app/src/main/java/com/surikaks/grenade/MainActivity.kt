package com.surikaks.grenade

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.surikaks.grenade.feature.GameEffect
import com.surikaks.grenade.feature.GameViewModel
import com.surikaks.grenade.ui.GrenadeScreen
import com.surikaks.grenade.ui.SplashScreen

/** Single activity that hosts the Compose UI and performs one-time Android effects. */
class MainActivity : ComponentActivity() {
    private val viewModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val state by viewModel.state.collectAsStateWithLifecycle()
                // Saved so the splash does not replay after rotation.
                var showSplash by rememberSaveable { mutableStateOf(true) }
                LaunchedEffect(viewModel) {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            is GameEffect.ShareInvite -> shareText(effect.text)
                        }
                    }
                }
                Box {
                    GrenadeScreen(state = state, onIntent = viewModel::dispatch)
                    // No exit fade: the splash fades itself out during the end of the explosion, so the main
                    // screen is already showing when the splash is removed.
                    AnimatedVisibility(visible = showSplash, exit = ExitTransition.None) {
                        SplashScreen(onFinished = { showSplash = false })
                    }
                }
            }
        }
    }

    private fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, getString(R.string.app_name)))
    }
}
