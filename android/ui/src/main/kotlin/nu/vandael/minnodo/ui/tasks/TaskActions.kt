package nu.vandael.minnodo.ui.tasks

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Stable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.addToMyDay
import nu.vandael.minnodo.data.copyTask
import nu.vandael.minnodo.data.createListFromTask
import nu.vandael.minnodo.data.deleteTaskLater
import nu.vandael.minnodo.data.moveTaskToList
import nu.vandael.minnodo.data.removeFromMyDay
import nu.vandael.minnodo.data.setCompleted
import nu.vandael.minnodo.data.setDueDate
import nu.vandael.minnodo.data.setImportant
import nu.vandael.minnodo.model.Settings
import nu.vandael.minnodo.model.Task

/**
 * What the user does with a task in a list, a smart list, search or its own screen: the session's
 * actions, with what the screen adds to them, the completion sound and the message to undo a deletion
 * (docs/spec.md#working-with-tasks). One for all the screens, so that a message outlives the
 * screen it came from.
 */
@Stable
internal class TaskActions(
    private val session: Session,
    private val scope: CoroutineScope,
    private val messages: SnackbarHostState,
    private val deletedMessage: String,
    private val undoLabel: String,
    /** Opens a list, as the start screen does. */
    val openList: (String) -> Unit,
    /** Opens a task's screen. */
    val openTask: (String) -> Unit,
) {
    /** Shows a message below the screen that is open, where the message to undo a deletion shows. */
    fun show(message: String) {
        scope.launch { messages.showSnackbar(message) }
    }

    /**
     * Makes a change that needs nothing of the screen. It is made also when the screen that asked
     * for it closes meanwhile, as a title being typed when the task's screen closes.
     */
    fun change(action: suspend Session.() -> Unit) {
        scope.launch { session.action() }
    }

    /** Completes a task or makes it active again; completing it plays the completion sound if set. */
    fun setCompleted(
        task: Task,
        completed: Boolean,
        settings: Settings,
    ) {
        if (completed && task.completedAt == null && settings.completionSound) {
            scope.launch(Dispatchers.Default) { CompletionSound.play() }
        }
        scope.launch { session.setCompleted(task.id, completed) }
    }

    fun setImportant(
        taskId: String,
        important: Boolean,
    ) {
        scope.launch { session.setImportant(taskId, important) }
    }

    fun setMyDay(
        taskId: String,
        inMyDay: Boolean,
    ) {
        scope.launch { if (inMyDay) session.addToMyDay(taskId) else session.removeFromMyDay(taskId) }
    }

    /** @param dueDate YYYY-MM-DD, or null to remove it */
    fun setDueDate(
        taskId: String,
        dueDate: String?,
    ) {
        scope.launch { session.setDueDate(taskId, dueDate) }
    }

    fun moveToList(
        taskId: String,
        listId: String,
    ) {
        scope.launch { session.moveTaskToList(taskId, listId) }
    }

    fun copyToList(
        taskId: String,
        listId: String,
    ) {
        scope.launch { session.copyTask(taskId, listId) }
    }

    /** Makes a list named after the task, moves the task to it, and opens it. */
    fun createListFrom(taskId: String) {
        scope.launch { session.createListFromTask(taskId)?.let(openList) }
    }

    /**
     * Deletes a task, with a message that offers to undo it. The deletion is sent once the message
     * is gone: when it times out, when the next deletion replaces it, or when the screen closes.
     */
    fun delete(taskId: String) {
        messages.currentSnackbarData?.dismiss()
        scope.launch {
            val held = session.deleteTaskLater(taskId)
            var undone = false
            try {
                undone = messages.showSnackbar(deletedMessage, undoLabel, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed
            } finally {
                withContext(NonCancellable) { if (undone) held.undo() else held.send() }
            }
        }
    }
}
