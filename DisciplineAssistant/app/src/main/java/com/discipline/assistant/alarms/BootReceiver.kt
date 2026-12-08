package com.discipline.assistant.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Re-arms alarms after reboot/update. It deliberately does NOT restart the microphone service:
 * Android 14+ forbids starting a microphone foreground service from BOOT_COMPLETED.
 * The user reopens the app once after a reboot to resume wake-word listening.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        AlarmScheduler.rearmAll(ctx)
        CalendarSyncWorker.schedule(ctx)
    }
}
