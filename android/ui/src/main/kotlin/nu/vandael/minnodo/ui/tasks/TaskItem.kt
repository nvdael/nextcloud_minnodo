package nu.vandael.minnodo.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.ui.R

/** How far a task must be swiped, as a part of its width, to act when let go. */
private const val SWIPE_THRESHOLD = 0.35f

/**
 * A task in a list, a smart list or search, with what the user can do with it there: tick and star
 * it, swipe it to the right to add it to My Day or remove it, to the left to delete it, and press
 * it long for its menu (docs/spec.md#working-with-tasks). Deleting asks first when the setting
 * Confirm before deleting is on. Where it can be dragged, a long press picks it up, and opens the
 * menu when it is let go without moving.
 */
@Composable
internal fun TaskItem(
    task: Task,
    overview: Overview,
    actions: TaskActions,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    showList: Boolean = false,
    hideMyDay: Boolean = false,
    /** Where the task can be dragged to another place. */
    drag: TaskDrag? = null,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val inMyDay = overview.isInMyDay(task.id)
    var menuOpen by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    // Not saved: a task that comes back, after an undo, comes back in its place.
    val swipe = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold = { it * SWIPE_THRESHOLD }) }
    val delete = { if (overview.settings.confirmDelete) confirming = true else actions.delete(task.id) }
    // SwipeToDismissBox calls this again whenever it changes while the task is swiped away, so it
    // stays the same and reads what is current.
    val currentInMyDay by rememberUpdatedState(inMyDay)
    val currentDelete by rememberUpdatedState(delete)
    val onSwiped: (SwipeToDismissBoxValue) -> Unit =
        remember(task.id, actions) {
            { direction ->
                when (direction) {
                    SwipeToDismissBoxValue.StartToEnd -> {
                        actions.setMyDay(task.id, !currentInMyDay)
                        scope.launch { swipe.reset() }
                    }

                    SwipeToDismissBoxValue.EndToStart -> currentDelete()

                    SwipeToDismissBoxValue.Settled -> Unit
                }
            }
        }

    LaunchedEffect(swipe.targetValue) {
        if (swipe.targetValue != SwipeToDismissBoxValue.Settled) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }

    val currentTask by rememberUpdatedState(task)
    val travel = remember { DragTravel() }
    val dragHandle =
        drag?.let {
            Modifier.taskDragHandle(
                it,
                travel,
                task = { currentTask },
                onStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                onLongPress = { menuOpen = true },
            )
        }

    SwipeToDismissBox(
        state = swipe,
        backgroundContent = { SwipeBackground(swipe.dismissDirection, inMyDay) },
        modifier = modifier,
        gesturesEnabled = drag?.dragging != true,
        onDismiss = onSwiped,
    ) {
        Box {
            TaskRow(
                task = task,
                overview = overview,
                onCompleted = { actions.setCompleted(task, it, overview.settings) },
                onImportant = { actions.setImportant(task.id, it) },
                onLongClick = { menuOpen = true },
                dragHandle = dragHandle,
                lifted = drag?.dragging == true,
                color = color,
                showList = showList,
                hideMyDay = hideMyDay,
            )
            TaskMenu(
                expanded = menuOpen,
                onDismiss = { menuOpen = false },
                task = task,
                overview = overview,
                actions = actions,
                onPickDate = { pickingDate = true },
                onDelete = delete,
            )
        }
    }

    if (pickingDate) {
        DueDateDialog(task.dueDate, overview.today, onPick = { actions.setDueDate(task.id, it) }, onDismiss = { pickingDate = false })
    }
    if (confirming) {
        DeleteTaskDialog(
            title = task.title,
            onConfirm = {
                confirming = false
                actions.delete(task.id)
            },
            onDismiss = {
                confirming = false
                scope.launch { swipe.reset() }
            },
        )
    }
}

/** What a swipe uncovers: My Day on the left, deleting on the right. */
@Composable
private fun SwipeBackground(
    direction: SwipeToDismissBoxValue,
    inMyDay: Boolean,
) {
    if (direction == SwipeToDismissBoxValue.Settled) return
    val toMyDay = direction == SwipeToDismissBoxValue.StartToEnd
    val colors = MaterialTheme.colorScheme
    val background = if (toMyDay) colors.primaryContainer else colors.errorContainer
    val content = if (toMyDay) colors.onPrimaryContainer else colors.onErrorContainer
    val text =
        when {
            !toMyDay -> R.string.minnodo_delete_task
            inMyDay -> R.string.minnodo_remove_from_my_day
            else -> R.string.minnodo_add_to_my_day
        }
    Row(
        modifier =
        Modifier
            .fillMaxSize()
            .clip(MaterialTheme.shapes.medium)
            .background(background)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (toMyDay) Alignment.Start else Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The icon at the edge the task moves away from.
        if (toMyDay) Icon(painterResource(R.drawable.minnodo_ic_my_day), contentDescription = null, tint = content)
        Text(stringResource(text), style = MaterialTheme.typography.labelLarge, color = content)
        if (!toMyDay) Icon(painterResource(R.drawable.minnodo_ic_delete), contentDescription = null, tint = content)
    }
}

/** Asks whether to delete a task, for the setting Confirm before deleting. */
@Composable
private fun DeleteTaskDialog(
    title: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.minnodo_delete_task)) },
        text = { Text(stringResource(R.string.minnodo_delete_task_message, title)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.minnodo_delete_task)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.minnodo_cancel)) } },
    )
}
