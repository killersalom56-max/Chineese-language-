package com.discipline.assistant.alarms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.discipline.assistant.MainActivity
import com.discipline.assistant.data.Prefs
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

const val KIND_ALARM = "alarm"
const val KIND_EVENT = "event"

data class AlarmItem(val id: Int, val triggerAt: Long, val label: String, val kind: String)

object AlarmStore {
    @Synchronized
    fun all(ctx: Context): List<AlarmItem> {
        val arr = JSONArray(Prefs.get(ctx).alarmsJson)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            AlarmItem(o.getInt("id"), o.getLong("at"), o.getString("label"), o.getString("kind"))
        }.sortedBy { it.triggerAt }
    }

    @Synchronized
    fun save(ctx: Context, items: List<AlarmItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().put("id", it.id).put("at", it.triggerAt).put("label", it.label).put("kind", it.kind))
        }
        Prefs.get(ctx).alarmsJson = arr.toString()
    }

    fun upsert(ctx: Context, item: AlarmItem) = save(ctx, all(ctx).filter { it.id != item.id } + item)
    fun remove(ctx: Context, id: Int) = save(ctx, all(ctx).filter { it.id != id })
}

object AlarmScheduler {

    fun newId(at: Long, label: String) = abs((at / 1000).toInt() xor label.hashCode()) and 0x3fffffff

    fun schedule(ctx: Context, item: AlarmItem) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = firePendingIntent(ctx, item)
        when {
            // setAlarmClock is exempt from Doze and does not need the exact-alarm permission.
            item.kind == KIND_ALARM -> {
                val show = PendingIntent.getActivity(
                    ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(item.triggerAt, show), pi)
            }
            am.canScheduleExactAlarms() ->
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.triggerAt, pi)
            else ->
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.triggerAt, pi)
        }
        AlarmStore.upsert(ctx, item)
    }

    fun cancel(ctx: Context, item: AlarmItem) {
        ctx.getSystemService(AlarmManager::class.java).cancel(firePendingIntent(ctx, item))
        AlarmStore.remove(ctx, item.id)
    }

    fun cancelKind(ctx: Context, kind: String) =
        AlarmStore.all(ctx).filter { it.kind == kind }.forEach { cancel(ctx, it) }

    /** Called after reboot / app update: AlarmManager forgets everything on reboot. */
    fun rearmAll(ctx: Context) {
        val now = System.currentTimeMillis()
        val (future, past) = AlarmStore.all(ctx).partition { it.triggerAt > now }
        past.forEach { AlarmStore.remove(ctx, it.id) }
        future.forEach { schedule(ctx, it) }
    }

    private fun firePendingIntent(ctx: Context, item: AlarmItem): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java)
            .putExtra("id", item.id).putExtra("label", item.label).putExtra("kind", item.kind)
            .putExtra("at", item.triggerAt)
        return PendingIntent.getBroadcast(
            ctx, item.id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
