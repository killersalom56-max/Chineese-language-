package com.discipline.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.discipline.assistant.alarms.AlarmItem
import com.discipline.assistant.alarms.AlarmStore
import com.discipline.assistant.calendar.CalendarRepo
import com.discipline.assistant.calendar.CalEvent
import com.discipline.assistant.data.Perms
import com.discipline.assistant.data.Prefs
import com.discipline.assistant.notifications.NotificationHub
import com.discipline.assistant.voice.AssistantState
import com.discipline.assistant.voice.ListeningService
import com.discipline.assistant.voice.Phase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun Dashboard(onSettings: () -> Unit, onVault: () -> Unit) {
    val ctx = LocalContext.current
    val phase by AssistantState.phase.collectAsStateWithLifecycle()
    val level by AssistantState.level.collectAsStateWithLifecycle()
    val transcript by AssistantState.transcript.collectAsStateWithLifecycle()
    val reply by AssistantState.reply.collectAsStateWithLifecycle()
    val feed by NotificationHub.feed.collectAsStateWithLifecycle()

    var events by remember { mutableStateOf(emptyList<CalEvent>()) }
    var alarms by remember { mutableStateOf(emptyList<AlarmItem>()) }
    LaunchedEffect(Unit) {
        while (true) {
            withContext(Dispatchers.IO) {
                events = CalendarRepo.upcoming(ctx, 24)
                alarms = AlarmStore.all(ctx).filter { it.kind == "alarm" }
            }
            delay(30_000)
        }
    }

    val needsSetup = !Perms.mic(ctx) || Prefs.get(ctx).apiKey.isBlank()
    val tf = DateFormat.getTimeInstance(DateFormat.SHORT)

    Column(
        Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("JARVIS", style = MaterialTheme.typography.labelMedium, color = TextLo)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings", tint = TextLo) }
        }

        Spacer(Modifier.weight(1f))

        VoiceWave(
            phase = phase, level = level,
            modifier = Modifier.fillMaxWidth().height(220.dp).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null
            ) {
                if (Perms.mic(ctx)) ListeningService.start(ctx, listenNow = true) else onSettings()
            }
        )

        Spacer(Modifier.height(16.dp))
        Text(
            when (phase) {
                Phase.IDLE -> "Tap the wave to start"
                Phase.WAKE -> "Say \"Jarvis\""
                Phase.LISTENING -> "Listening"
                Phase.THINKING -> "Thinking"
                Phase.SPEAKING -> "Speaking"
            },
            style = MaterialTheme.typography.labelMedium, color = Accent, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = when {
                phase == Phase.LISTENING || phase == Phase.THINKING -> transcript
                reply.isNotBlank() -> reply
                else -> ""
            },
            style = MaterialTheme.typography.bodyLarge, color = TextHi, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().height(110.dp)
        )

        Spacer(Modifier.weight(1f))

        if (needsSetup) {
            TextButton(onClick = onSettings, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Finish setup: microphone and API key  →", color = Warn)
            }
        }

        val next = events.firstOrNull { !it.allDay }
        InfoLine("NEXT", next?.let { "${tf.format(Date(it.start))}  ${it.title}" } ?: "Nothing in the next 24 h")
        HorizontalDivider(color = Line)
        InfoLine("ALARMS", alarms.firstOrNull()?.let { "${tf.format(Date(it.triggerAt))}  ${it.label}" } ?: "None set")
        HorizontalDivider(color = Line)
        InfoLine("MESSAGES", if (feed.isEmpty()) "None from allowed apps" else "${feed.size} (${feed.count { it.canReply }} replyable)")
        HorizontalDivider(color = Line)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = onVault) { Text("Vault", color = TextLo) }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextLo, modifier = Modifier.padding(end = 20.dp).weight(0.3f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = TextHi, maxLines = 1, modifier = Modifier.weight(0.7f))
    }
}
