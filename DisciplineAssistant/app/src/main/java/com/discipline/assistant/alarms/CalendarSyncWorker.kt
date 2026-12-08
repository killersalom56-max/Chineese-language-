package com.discipline.assistant.alarms

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.discipline.assistant.calendar.CalendarRepo
import com.discipline.assistant.data.Perms
import com.discipline.assistant.data.Prefs
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

/** Proactive nudges: schedules a heads-up N minutes before each upcoming calendar event. */
class CalendarSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val prefs = Prefs.get(ctx)
        if (!prefs.nudgesEnabled || !Perms.calendar(ctx)) return Result.success()

        val lead = prefs.nudgeLeadMin
        val now = System.currentTimeMillis()
        val tf = DateFormat.getTimeInstance(DateFormat.SHORT)
        CalendarRepo.upcoming(ctx, 26).filter { !it.allDay }.forEach { e ->
            val at = e.start - lead * 60_000L
            if (at > now) {
                val id = ("evt${e.id}:${e.start}").hashCode() and 0x3fffffff
                AlarmScheduler.schedule(
                    ctx, AlarmItem(id, at, "${e.title} at ${tf.format(Date(e.start))}", KIND_EVENT)
                )
            }
        }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "calendar_sync",
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<CalendarSyncWorker>(30, TimeUnit.MINUTES).build()
            )
        }
    }
}
