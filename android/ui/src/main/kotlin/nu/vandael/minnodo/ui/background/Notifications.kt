package nu.vandael.minnodo.ui.background

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.View
import nu.vandael.minnodo.ui.Destination
import nu.vandael.minnodo.ui.R

/**
 * The app's notifications (docs/android.md#notifications): reminders, with a button that completes
 * the task, and the activity in shared lists. Tapping one opens its task or list.
 */
internal object Notifications {
    const val REMINDERS = "minnodo_reminders"
    const val ACTIVITY = "minnodo_activity"

    private const val REMINDER = "reminder:"
    private const val ID = 1

    /** The channels, which the user can turn off one by one in Android's settings. */
    fun createChannels(context: Context) {
        NotificationManagerCompat.from(context).createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat
                    .Builder(REMINDERS, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName(context.getString(R.string.minnodo_setting_reminders))
                    .build(),
                NotificationChannelCompat
                    .Builder(ACTIVITY, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(R.string.minnodo_setting_activity))
                    .build(),
            ),
        )
    }

    /** Whether the app may post notifications: from Android 13 on the user must allow it, and can turn them off. */
    fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Shows a task's reminder, with its list below its title. */
    @SuppressLint("MissingPermission")
    fun showReminder(
        context: Context,
        task: Task,
        listName: String?,
    ) {
        if (!allowed(context)) return
        val notification =
            NotificationCompat
                .Builder(context, REMINDERS)
                .setSmallIcon(R.drawable.minnodo_ic_reminder)
                .setContentTitle(task.title)
                .setContentText(listName)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(Destination.OfTask(task.id).pendingIntent(context))
                .addAction(R.drawable.minnodo_ic_check, context.getString(R.string.minnodo_mark_completed), completeIntent(context, task.id))
                .build()
        NotificationManagerCompat.from(context).notify(REMINDER + task.id, ID, notification)
    }

    fun cancelReminder(
        context: Context,
        taskId: String,
    ) {
        NotificationManagerCompat.from(context).cancel(REMINDER + taskId, ID)
    }

    /** Takes away the reminders of tasks that were completed or deleted, here or elsewhere. */
    fun removeStale(
        context: Context,
        view: View,
    ) {
        val shown = context.getSystemService(NotificationManager::class.java).activeNotifications
        for (notification in shown) {
            val taskId = notification.tag?.takeIf { it.startsWith(REMINDER) }?.removePrefix(REMINDER) ?: continue
            val task = view.tasks[taskId]
            if (task == null || task.completedAt != null || task.deletedAt != null) cancelReminder(context, taskId)
        }
    }

    /** Takes away every notification, as when the user logs out. */
    fun cancelAll(context: Context) {
        NotificationManagerCompat.from(context).cancelAll()
    }

    private fun completeIntent(
        context: Context,
        taskId: String,
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, CompleteReceiver::class.java).setData(Uri.Builder().scheme("minnodo").authority("complete").appendPath(taskId).build()),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
