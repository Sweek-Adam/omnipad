package com.omnipad

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Battery notifications outside the low-battery alert: "controller charged" and the evening reminder (option,
 * off by default). The reminder is an inexact alarm (no exact-alarm permission), set again at every launch of the
 * app and of OmniPad, and after it rings; Android clears alarms at a reboot (no boot permission either).
 */
object BatteryReminder {
    /** Preference (file "settings", backed up): the evening reminder is on. */
    const val PREF = "batteryReminder"
    private const val CHANNEL = "battery_info"
    private const val LEVELS_KEY = "lastLevels"
    private const val REMINDER_ID = 400

    fun enabled(context: Context): Boolean =
        prefBool(context.getSharedPreferences("settings", Context.MODE_PRIVATE).all, PREF, false)

    /** Sets the next reminder alarm when the option is on, cancels it otherwise. */
    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, 0, Intent(context, BatteryReminderReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (!enabled(context)) { am.cancel(pi); return }
        val at = nextReminderAt(java.time.ZonedDateTime.now()).toInstant().toEpochMilli()
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    /**
     * Remembers the battery levels just read (local file "stats", not backed up), merged per source with the ones
     * saved before, for the reminder (OmniPad is usually stopped at 9 pm, and a controller that ran out has left).
     */
    fun saveLevels(context: Context, levels: Map<String, Int>) {
        val stats = context.getSharedPreferences(PLAY_STATS_PREFS, Context.MODE_PRIVATE)
        val merged = mergeLevels(decodeLevels(stats.getString(LEVELS_KEY, "") ?: ""), levels, System.currentTimeMillis())
        stats.edit().putString(LEVELS_KEY, encodeLevels(merged)).apply()
    }

    private fun channel(context: Context): NotificationManager {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.notif_channel_battery_info), NotificationManager.IMPORTANCE_DEFAULT),
        )
        return nm
    }

    /** "Controller charged" for source [key]. */
    fun notifyCharged(context: Context, key: String) {
        channel(context).notify(
            300 + (key.hashCode() and 0xFFFF),
            Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_gamepad)
                .setContentTitle(context.getString(R.string.notif_charged_title))
                .setContentText(context.getString(R.string.notif_charged_text, com.omnipad.ui.sourceLabel(context, key)))
                .setAutoCancel(true).build(),
        )
    }

    /**
     * Alarm rang: the controllers under 30 % get a reminder, from the last levels saved (OmniPad saves every change
     * while it runs, so they include the live ones).
     */
    fun remind(context: Context) {
        if (!enabled(context)) return
        val stats = context.getSharedPreferences(PLAY_STATS_PREFS, Context.MODE_PRIVATE)
        val levels = decodeLevels(stats.getString(LEVELS_KEY, "") ?: "")
        val low = lowForReminder(levels, System.currentTimeMillis())
        if (low.isEmpty()) return
        val text = low.joinToString(", ") {
            context.getString(R.string.notif_reminder_entry, com.omnipad.ui.sourceLabel(context, it), levels.getValue(it).percent)
        }
        channel(context).notify(
            REMINDER_ID,
            Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_gamepad)
                .setContentTitle(context.getString(R.string.notif_reminder_title)).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(Widgets.openApp(context))
                .setAutoCancel(true).build(),
        )
    }
}

/** The evening reminder alarm (not exported: only OmniPad's own alarm reaches it). */
class BatteryReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        BatteryReminder.remind(context)
        BatteryReminder.schedule(context)
    }
}
