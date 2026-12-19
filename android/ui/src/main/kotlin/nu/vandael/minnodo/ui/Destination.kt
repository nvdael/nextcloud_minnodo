package nu.vandael.minnodo.ui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import nu.vandael.minnodo.model.SmartLists.SmartList

/** Where the app opens from outside it: a notification, the widget or a shortcut. */
internal sealed interface Destination {
    /** A task, over its list. */
    data class OfTask(
        val taskId: String,
    ) : Destination

    /**
     * A list.
     *
     * @param adding whether its bar to add a task gets the focus, as for the widget's "+"
     */
    data class OfList(
        val listId: String,
        val adding: Boolean = false,
    ) : Destination

    /** A smart list; [adding] as for [OfList]. */
    data class OfSmartList(
        val smartList: SmartList,
        val adding: Boolean = false,
    ) : Destination

    /** The intent that opens the app there; its address tells it apart from those of other destinations. */
    fun intent(context: Context): Intent {
        val (kind, id, adding) =
            when (this) {
                is OfTask -> Triple(TASK, taskId, false)
                is OfList -> Triple(LIST, listId, adding)
                is OfSmartList -> Triple(SMART_LIST, smartList.name.lowercase(), adding)
            }
        val data = Uri.Builder().scheme(SCHEME).authority(kind).appendPath(id)
        if (adding) data.appendQueryParameter(ADD, "1")
        return Intent(context, MinnodoActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(data.build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    fun pendingIntent(context: Context): PendingIntent = PendingIntent.getActivity(context, 0, intent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    companion object {
        private const val SCHEME = "minnodo"
        private const val TASK = "task"
        private const val LIST = "list"
        private const val SMART_LIST = "smart"
        private const val ADD = "add"

        /** Where an intent of [intent] opens the app; null for any other intent. */
        fun of(intent: Intent?): Destination? {
            val data = intent?.data?.takeIf { it.scheme == SCHEME } ?: return null
            val id = data.lastPathSegment ?: return null
            val adding = data.getQueryParameter(ADD) != null
            return when (data.host) {
                TASK -> OfTask(id)
                LIST -> OfList(id, adding)
                SMART_LIST -> SmartList.entries.firstOrNull { it.name.lowercase() == id }?.let { OfSmartList(it, adding) }
                else -> null
            }
        }
    }
}
