package com.discipline.assistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.discipline.assistant.alarms.CalendarSyncWorker

class DisciplineApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_LISTENING, "Assistant status", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shown while the assistant is listening for its wake word" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALARMS, "Alarms and nudges", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Alarms and calendar heads-ups" }
        )
        CalendarSyncWorker.schedule(this)
    }

    companion object {
        const val CH_LISTENING = "listening"
        const val CH_ALARMS = "alarms"
    }
}
