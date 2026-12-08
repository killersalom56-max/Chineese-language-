package com.discipline.assistant.alarms

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.discipline.assistant.DisciplineApp
import com.discipline.assistant.MainActivity
import com.discipline.assistant.R

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val label = intent.getStringExtra("label") ?: "Alarm"
        val kind = intent.getStringExtra("kind") ?: KIND_ALARM
        AlarmStore.remove(ctx, id)

        val nm = ctx.getSystemService(NotificationManager::class.java)
        val builder = Notification.Builder(ctx, DisciplineApp.CH_ALARMS)
            .setSmallIcon(R.drawable.ic_wave)
            .setContentTitle(if (kind == KIND_ALARM) "Alarm" else "Coming up")
            .setContentText(label)
            .setAutoCancel(true)
            .setCategory(if (kind == KIND_ALARM) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)

        if (kind == KIND_ALARM) {
            val full = PendingIntent.getActivity(
                ctx, id,
                Intent(ctx, AlarmActivity::class.java)
                    .putExtra("id", id).putExtra("label", label)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.setFullScreenIntent(full, true).setContentIntent(full)
        } else {
            builder.setContentIntent(
                PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            )
        }
        nm.notify(id, builder.build())
    }
}
