package com.discipline.assistant.alarms

import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.discipline.assistant.ui.AppTheme
import com.discipline.assistant.ui.Ink
import com.discipline.assistant.ui.TextLo

class AlarmActivity : ComponentActivity() {
    private var ringtone: Ringtone? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val id = intent.getIntExtra("id", 0)
        val label = intent.getStringExtra("label") ?: "Alarm"

        ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            isLooping = true
            play()
        }

        fun stop() {
            ringtone?.stop()
            getSystemService(NotificationManager::class.java).cancel(id)
        }

        setContent {
            AppTheme {
                Column(
                    Modifier.fillMaxSize().background(Ink).padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("NOW", color = TextLo, fontSize = 14.sp, letterSpacing = 4.sp)
                    Spacer(Modifier.height(12.dp))
                    Text(label, fontSize = 32.sp)
                    Spacer(Modifier.height(48.dp))
                    Button(onClick = { stop(); finish() }, modifier = Modifier.fillMaxWidth()) { Text("Dismiss") }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            stop()
                            val at = System.currentTimeMillis() + 10 * 60_000L
                            AlarmScheduler.schedule(
                                this@AlarmActivity,
                                AlarmItem(AlarmScheduler.newId(at, label), at, label, KIND_ALARM)
                            )
                            finish()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Snooze 10 min") }
                }
            }
        }
    }

    override fun onDestroy() {
        ringtone?.stop()
        super.onDestroy()
    }
}
