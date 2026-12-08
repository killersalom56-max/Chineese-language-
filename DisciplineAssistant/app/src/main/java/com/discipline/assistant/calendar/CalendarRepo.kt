package com.discipline.assistant.calendar

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import com.discipline.assistant.data.Perms
import java.util.TimeZone

data class CalEvent(
    val id: Long,
    val title: String,
    val start: Long,
    val end: Long,
    val location: String?,
    val allDay: Boolean
)

object CalendarRepo {

    /** Events (including recurring instances) starting within the next [hours]. */
    fun upcoming(ctx: Context, hours: Int): List<CalEvent> {
        if (!Perms.calendar(ctx)) return emptyList()
        val now = System.currentTimeMillis()
        val end = now + hours * 3_600_000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now)
            ContentUris.appendId(it, end)
        }.build()
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.ALL_DAY
        )
        val out = mutableListOf<CalEvent>()
        try {
            ctx.contentResolver.query(uri, proj, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    out += CalEvent(
                        id = c.getLong(0),
                        title = c.getString(1)?.ifBlank { null } ?: "(no title)",
                        start = c.getLong(2),
                        end = c.getLong(3),
                        location = c.getString(4),
                        allDay = c.getInt(5) == 1
                    )
                }
            }
        } catch (_: SecurityException) {
        }
        return out
    }

    /** Inserts into the first visible, writable calendar. Returns an error string or null on success. */
    fun insert(ctx: Context, title: String, start: Long, end: Long): String? {
        if (!Perms.calendarWrite(ctx)) return "Calendar write permission is not granted."
        val calId = try {
            ctx.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                "${CalendarContract.Calendars.VISIBLE}=1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=?",
                arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
                "${CalendarContract.Calendars.IS_PRIMARY} DESC"
            )?.use { if (it.moveToFirst()) it.getLong(0) else null }
        } catch (_: SecurityException) {
            null
        } ?: return "No writable calendar found."

        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, end)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }
        return if (ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) != null) null
        else "Calendar insert failed."
    }
}
