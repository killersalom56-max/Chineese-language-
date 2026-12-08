package com.discipline.assistant

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.discipline.assistant.data.Perms
import com.discipline.assistant.data.Prefs
import com.discipline.assistant.ui.AppTheme
import com.discipline.assistant.ui.Dashboard
import com.discipline.assistant.ui.SettingsScreen
import com.discipline.assistant.ui.VaultScreen
import com.discipline.assistant.voice.AssistantState
import com.discipline.assistant.voice.ListeningService
import com.discipline.assistant.voice.Phase

private enum class Screen { DASH, VAULT, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keeps vault contents and assistant replies out of screenshots and the recents thumbnail.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent { AppTheme { Root() } }
    }

    override fun onStart() {
        super.onStart()
        // Resume wake-word listening after a reboot or process death (allowed: we're in the foreground).
        if (Prefs.get(this).alwaysListening && Perms.mic(this) && AssistantState.phase.value == Phase.IDLE) {
            ListeningService.start(this)
        }
    }
}

@Composable
private fun Root() {
    var screen by remember { mutableStateOf(Screen.DASH) }
    BackHandler(enabled = screen != Screen.DASH) { screen = Screen.DASH }
    when (screen) {
        Screen.DASH -> Dashboard(onSettings = { screen = Screen.SETTINGS }, onVault = { screen = Screen.VAULT })
        Screen.VAULT -> VaultScreen(onBack = { screen = Screen.DASH })
        Screen.SETTINGS -> SettingsScreen(onBack = { screen = Screen.DASH })
    }
}
