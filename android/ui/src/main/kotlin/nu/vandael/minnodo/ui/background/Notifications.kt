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
import nu.vandael.minnodo.model.Event
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.View
import nu.vandael.minnodo.ui.Destination
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.theme.notificationColor

/**
 * The app's notifications (docs/android.md#notifications): reminders, with a button that completes
 * the task, and the activity in shared lists. Tapping one opens its task or list.
 */
internal object Notifications {
    const val REMINDERS = "minnodo_reminders"
    const val ACTIVITY = "minnodo_activity"

    private const val REMINDER = "reminder:"
    private const val ACTIVITY_TAG = "activity:"
    private const val MAX_LINES = 20

    /** Clients ignore events older than the server keeps them. */
    private const val EVENT_AGE_MILLIS = 30L * 24 * 60 * 60 * 1000

    /** The lines of each list's activity notification, by list, while the app runs. */
    private val lines = HashMap<String, List<String>>()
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
                .colored(context)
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

    /**
     * Shows what others did, one notification per list with a line for each thing, below the
     * lines of its notification while that is still there (docs/spec.md#activity-in-shared-lists).
     */
    @SuppressLint("MissingPermission")
    fun showActivity(
        context: Context,
        view: View,
        events: List<Event>,
    ) {
        if (!allowed(context)) return
        val oldest = System.currentTimeMillis() - EVENT_AGE_MILLIS
        val shown = context.getSystemService(NotificationManager::class.java).activeNotifications.mapNotNull { it.tag }.toSet()
        for ((listId, group) in events.groupBy { it.listId }) {
            val list = view.lists[listId] ?: continue
            val texts = group.filter { (Alarms.millisOf(it.createdAt) ?: 0) >= oldest }.mapNotNull { activityText(context, view, it, list.name) }
            if (texts.isEmpty()) continue
            val tag = ACTIVITY_TAG + listId
            val all =
                synchronized(lines) {
                    ((if (tag in shown) lines[listId].orEmpty() else emptyList()) + texts).takeLast(MAX_LINES).also { lines[listId] = it }
                }
            val notification =
                NotificationCompat
                    .Builder(context, ACTIVITY)
                    .setSmallIcon(R.drawable.minnodo_ic_people)
                    .setContentTitle(list.name)
                    .setContentText(all.last())
                    .setStyle(NotificationCompat.InboxStyle().also { style -> all.forEach(style::addLine) })
                    .setNumber(all.size)
                    .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                    .colored(context)
                    .setAutoCancel(true)
                    .setContentIntent(Destination.OfList(listId).pendingIntent(context))
                    .build()
            NotificationManagerCompat.from(context).notify(tag, ID, notification)
        }
    }

    /** In the app's colour, when it has the user's colour in Nextcloud. */
    private fun NotificationCompat.Builder.colored(context: Context) = apply { notificationColor(context)?.let(::setColor) }

    /** What an event says, as Nextcloud's notification says it. */
    private fun activityText(
        context: Context,
        view: View,
        event: Event,
        listName: String,
    ): String? {
        val actor = view.people[event.actorId]?.ifEmpty { null } ?: event.actorId
        val task = event.taskTitle.orEmpty()
        return when (event.type) {
            "taskAdded" -> context.getString(R.string.minnodo_event_task_added, actor, task, listName)
            "taskCompleted" -> context.getString(R.string.minnodo_event_task_completed, actor, task, listName)
            "taskUncompleted" -> context.getString(R.string.minnodo_event_task_uncompleted, actor, task, listName)
            "taskDeleted" -> context.getString(R.string.minnodo_event_task_deleted, actor, task, listName)
            "memberJoined" -> context.getString(R.string.minnodo_event_member_joined, actor, listName)
            "taskAssigned" -> context.getString(R.string.minnodo_event_task_assigned, actor, task)
            "listShared" -> context.getString(R.string.minnodo_event_list_shared, actor, listName)
            else -> null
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
