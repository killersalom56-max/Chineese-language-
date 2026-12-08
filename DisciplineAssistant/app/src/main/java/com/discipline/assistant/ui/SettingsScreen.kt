package com.discipline.assistant.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.discipline.assistant.alarms.AlarmScheduler
import com.discipline.assistant.alarms.CalendarSyncWorker
import com.discipline.assistant.alarms.KIND_EVENT
import com.discipline.assistant.data.Perms
import com.discipline.assistant.data.Prefs
import com.discipline.assistant.notifications.NotificationHub
import com.discipline.assistant.vault.Vault
import com.discipline.assistant.voice.ListeningService

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs.get(ctx) }

    // Re-evaluate permission state whenever we come back from a system settings page.
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    @Suppress("UNUSED_EXPRESSION") tick

    val runtimeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }

    var apiKey by remember { mutableStateOf(prefs.apiKey) }
    var model by remember { mutableStateOf(prefs.model) }
    var listening by remember(tick) { mutableStateOf(prefs.alwaysListening) }
    var nudges by remember { mutableStateOf(prefs.nudgesEnabled) }
    var lead by remember { mutableFloatStateOf(prefs.nudgeLeadMin.toFloat()) }
    var confirmWipe by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
    ) {
        TextButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) { Text("←  Back", color = TextLo) }
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        // ---------------- Assistant ----------------
        Section("ASSISTANT")
        OutlinedTextField(
            value = apiKey, onValueChange = { apiKey = it; prefs.apiKey = it },
            label = { Text("Claude API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = model, onValueChange = { model = it; prefs.model = it },
            label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        SwitchRow(
            "Always listening for \"Jarvis\"",
            "Runs a foreground service. The wake word is detected on-device; audio is only transcribed after it triggers.",
            listening
        ) {
            listening = it
            if (it) {
                if (Perms.mic(ctx)) ListeningService.start(ctx) else { listening = false; runtimeLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) }
            } else ListeningService.stop(ctx)
        }

        // ---------------- Permissions ----------------
        Section("PERMISSIONS")
        PermRow("Microphone", "Wake word and voice commands", Perms.mic(ctx)) {
            runtimeLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        }
        PermRow("Calendar", "Read your schedule and add events", Perms.calendar(ctx) && Perms.calendarWrite(ctx)) {
            runtimeLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
        }
        PermRow("Show notifications", "Alarms, nudges and the listening indicator", Perms.postNotifications(ctx)) {
            if (Build.VERSION.SDK_INT >= 33) runtimeLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
        PermRow("Notification access", "Read and reply to messages from apps you pick below", Perms.notificationAccess(ctx)) {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        PermRow("Exact alarms", "Calendar heads-ups at the precise minute", Perms.exactAlarms(ctx)) {
            if (Build.VERSION.SDK_INT >= 31) ctx.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))
            )
        }
        PermRow("Full-screen alarms", "Show the alarm over the lock screen", Perms.fullScreenIntent(ctx)) {
            if (Build.VERSION.SDK_INT >= 34) ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))
            )
        }
        PermRow("Unrestricted battery", "Stops the system killing the listener", Perms.batteryUnrestricted(ctx)) {
            @Suppress("BatteryLife")
            ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
        }

        // ---------------- Notification control ----------------
        Section("MESSAGES")
        Text(
            "Nothing is read until you switch an app on. Read lets Jarvis see that app's notification text (it is sent to Claude " +
                "when relevant). Reply lets Jarvis answer, and every reply is read back and needs your spoken confirmation.",
            style = MaterialTheme.typography.bodyMedium, color = TextLo
        )
        Spacer(Modifier.height(8.dp))
        if (!Perms.notificationAccess(ctx)) {
            Text("Grant Notification access above to see apps here.", color = Warn, style = MaterialTheme.typography.bodyMedium)
        } else {
            var rev by remember { mutableIntStateOf(0) }
            @Suppress("UNUSED_EXPRESSION") rev
            val apps = (prefs.seenPackages + prefs.readPackages).sortedBy { NotificationHub.labelFor(ctx, it).lowercase() }
            if (apps.isEmpty()) Text("No apps have posted notifications yet.", color = TextLo, style = MaterialTheme.typography.bodyMedium)
            apps.forEach { pkg ->
                val read = pkg in prefs.readPackages
                val rep = pkg in prefs.replyPackages
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(NotificationHub.labelFor(ctx, pkg), Modifier.weight(1f), maxLines = 1)
                    Text("Read", color = TextLo, style = MaterialTheme.typography.labelMedium)
                    Switch(read, { prefs.setRead(pkg, it); NotificationHub.refresh(); rev++ }, colors = switchColors())
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text("Reply", color = TextLo, style = MaterialTheme.typography.labelMedium)
                    Switch(rep, { prefs.setReply(pkg, it); rev++ }, enabled = read, colors = switchColors())
                }
            }
        }

        // ---------------- Proactive ----------------
        Section("PROACTIVE")
        SwitchRow("Calendar nudges", "A heads-up before each event", nudges) {
            nudges = it; prefs.nudgesEnabled = it
            if (it) CalendarSyncWorker.schedule(ctx) else AlarmScheduler.cancelKind(ctx, KIND_EVENT)
        }
        Text("Lead time: ${lead.toInt()} min", style = MaterialTheme.typography.bodyMedium, color = TextLo)
        Slider(
            value = lead, onValueChange = { lead = it }, onValueChangeFinished = { prefs.nudgeLeadMin = lead.toInt() },
            valueRange = 5f..60f, steps = 10, enabled = nudges
        )

        // ---------------- Data ----------------
        Section("DATA")
        OutlinedButton(onClick = { confirmWipe = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Erase vault, alarms and settings", color = Warn)
        }
        Spacer(Modifier.height(40.dp))
    }

    if (confirmWipe) AlertDialog(
        onDismissRequest = { confirmWipe = false },
        title = { Text("Erase everything?") },
        text = { Text("Deletes all vault documents, alarms, the API key and your notification choices. This cannot be undone.") },
        confirmButton = {
            TextButton(onClick = {
                ListeningService.stop(ctx)
                Vault(ctx).wipe()
                AlarmScheduler.cancelKind(ctx, KIND_EVENT)
                prefs.wipe()
                apiKey = ""; model = prefs.model; nudges = prefs.nudgesEnabled
                NotificationHub.refresh()
                confirmWipe = false
            }) { Text("Erase", color = Warn) }
        },
        dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel") } }
    )
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(32.dp))
    Text(title, style = MaterialTheme.typography.labelMedium, color = Accent)
    HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 10.dp))
}

@Composable
private fun switchColors() = SwitchDefaults.colors(
    checkedTrackColor = Accent, checkedThumbColor = Ink,
    uncheckedTrackColor = Panel, uncheckedThumbColor = TextLo, uncheckedBorderColor = Line
)

@Composable
private fun SwitchRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(desc, style = MaterialTheme.typography.bodyMedium, color = TextLo)
        }
        Switch(checked, onChange, colors = switchColors())
    }
}

@Composable
private fun PermRow(title: String, desc: String, granted: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(desc, style = MaterialTheme.typography.bodyMedium, color = TextLo)
        }
        if (granted) Text("Granted", color = Accent, style = MaterialTheme.typography.labelMedium)
        else OutlinedButton(onClick = onClick, shape = MaterialTheme.shapes.small) { Text("Grant") }
    }
}
