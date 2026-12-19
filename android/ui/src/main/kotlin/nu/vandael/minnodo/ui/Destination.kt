package nu.vandael.minnodo.ui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Where the app opens from outside it: a notification, the widget or a shortcut. */
internal sealed interface Destination {
    /** A task, over its list. */
    data class OfTask(
        val taskId: String,
    ) : Destination

    /** A list. */
    data class OfList(
        val listId: String,
    ) : Destination

    /** The intent that opens the app there; its address tells it apart from those of other destinations. */
    fun intent(context: Context): Intent {
        val (kind, id) =
            when (this) {
                is OfTask -> TASK to taskId
                is OfList -> LIST to listId
            }
        return Intent(context, MinnodoActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.Builder().scheme(SCHEME).authority(kind).appendPath(id).build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    fun pendingIntent(context: Context): PendingIntent = PendingIntent.getActivity(context, 0, intent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    companion object {
        private const val SCHEME = "minnodo"
        private const val TASK = "task"
        private const val LIST = "list"

        /** Where an intent of [intent] opens the app; null for any other intent. */
        fun of(intent: Intent?): Destination? {
            val data = intent?.data?.takeIf { it.scheme == SCHEME } ?: return null
            val id = data.lastPathSegment ?: return null
            return when (data.host) {
                TASK -> OfTask(id)
                LIST -> OfList(id)
                else -> null
            }
        }
    }
}
