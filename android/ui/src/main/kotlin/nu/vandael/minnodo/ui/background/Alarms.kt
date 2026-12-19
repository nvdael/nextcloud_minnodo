package nu.vandael.minnodo.ui.background

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.core.content.edit
import nu.vandael.minnodo.model.View
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * The alarms for the user's reminders (docs/android.md#reminders): one for each reminder on a task
 * that is not completed, for the coming 30 days. With the permission for exact alarms a reminder
 * rings on time, without it Android may ring it some minutes late. The alarms that are set are
 * kept, so that one missed while the phone was off still rings after a reboot, up to a day late.
 */
internal object Alarms {
    private const val PREFERENCES = "minnodo_alarms"
    private const val SCHEME = "minnodo"
    private const val HOST = "reminder"

    /** How far ahead alarms are set. */
    const val HORIZON_MILLIS = 30L * 24 * 60 * 60 * 1000

    /** How late a missed reminder still rings. */
    const val LATE_MILLIS = 24L * 60 * 60 * 1000

    /** The moment of the reminder an alarm was set for, in its intent. */
    const val EXTRA_AT = "nu.vandael.minnodo.AT"

    /** Sets the alarms for the reminders in the data, and cancels those no longer wanted. */
    fun schedule(
        context: Context,
        view: View,
        enabled: Boolean,
        now: Long = System.currentTimeMillis(),
    ) {
        val preferences = preferences(context)
        val set = scheduled(preferences)
        val wanted = wanted(view, enabled, set, now)
        val manager = context.getSystemService(AlarmManager::class.java)
        for ((taskId, at) in set) {
            if (wanted[taskId] != at) manager.cancel(intent(context, taskId, at))
        }
        for ((taskId, at) in wanted) setAlarm(manager, intent(context, taskId, at), at)
        preferences.edit {
            clear()
            for ((taskId, at) in wanted) putLong(taskId, at)
        }
    }

    /** Forgets the alarm of a reminder that rang, so that it is not rung again as missed. */
    fun rang(
        context: Context,
        taskId: String,
    ) {
        preferences(context).edit { remove(taskId) }
    }

    /** Cancels every alarm, as when the user logs out. */
    fun cancelAll(context: Context) {
        val preferences = preferences(context)
        val manager = context.getSystemService(AlarmManager::class.java)
        for ((taskId, at) in scheduled(preferences)) manager.cancel(intent(context, taskId, at))
        preferences.edit { clear() }
    }

    /**
     * The reminders that need an alarm, by task: those to come within [HORIZON_MILLIS], and those
     * whose alarm was set but did not ring, as while the phone was off, up to [LATE_MILLIS] late.
     *
     * @param scheduled the alarms that are set, by task
     */
    internal fun wanted(
        view: View,
        enabled: Boolean,
        scheduled: Map<String, Long>,
        now: Long,
    ): Map<String, Long> {
        if (!enabled) return emptyMap()
        val wanted = HashMap<String, Long>()
        for (pref in view.taskPrefs.values) {
            val at = pref.reminderAt?.let(::millisOf) ?: continue
            val task = view.tasks[pref.taskId] ?: continue
            if (task.completedAt != null || task.deletedAt != null) continue
            val coming = at > now && at <= now + HORIZON_MILLIS
            val missed = at <= now && at > now - LATE_MILLIS && scheduled[pref.taskId] == at
            if (coming || missed) wanted[pref.taskId] = at
        }
        return wanted
    }

    /** Whether reminders ring on time: Android 14 and later leave it to the user. */
    fun exact(context: Context): Boolean = context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Opens the system's page where the user allows alarms and reminders for the app. */
    fun openExactSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** The task of an alarm's intent. */
    fun taskOf(intent: Intent): String? = intent.data?.takeIf { it.scheme == SCHEME && it.host == HOST }?.lastPathSegment

    fun millisOf(iso: String): Long? = try {
        Instant.parse(iso).toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }

    private fun setAlarm(
        manager: AlarmManager,
        intent: PendingIntent,
        at: Long,
    ) {
        try {
            if (manager.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
                return
            }
        } catch (_: SecurityException) {
            // Taken back just now.
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
    }

    /** The alarm of a task's reminder; one per task, whatever its moment. */
    private fun intent(
        context: Context,
        taskId: String,
        at: Long,
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, ReminderReceiver::class.java)
            .setData(Uri.Builder().scheme(SCHEME).authority(HOST).appendPath(taskId).build())
            .putExtra(EXTRA_AT, at),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun preferences(context: Context): SharedPreferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private fun scheduled(preferences: SharedPreferences): Map<String, Long> = preferences.all.mapNotNull { (taskId, at) -> (at as? Long)?.let { taskId to it } }.toMap()
}
