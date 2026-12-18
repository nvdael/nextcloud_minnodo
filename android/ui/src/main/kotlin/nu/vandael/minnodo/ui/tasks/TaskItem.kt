package nu.vandael.minnodo.ui.tasks

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.setCompleted
import nu.vandael.minnodo.data.setImportant
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Task

/** A task in a list or smart list, with what the user can do with it there. */
@Composable
internal fun TaskItem(
    task: Task,
    session: Session,
    overview: Overview,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    showList: Boolean = false,
    hideMyDay: Boolean = false,
) {
    TaskRow(
        task = task,
        overview = overview,
        onCompleted = { scope.launch { session.setCompleted(task.id, it) } },
        onImportant = { scope.launch { session.setImportant(task.id, it) } },
        modifier = modifier,
        color = color,
        showList = showList,
        hideMyDay = hideMyDay,
    )
}
