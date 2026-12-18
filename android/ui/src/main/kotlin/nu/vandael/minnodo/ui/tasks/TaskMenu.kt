package nu.vandael.minnodo.ui.tasks

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.model.Dates
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.listName
import java.time.LocalDate

/** The lists shown instead of the menu, for Move task to… and Copy task to…. */
private enum class Submenu { MOVE, COPY }

private const val MILLIS_PER_DAY = 86_400_000L

/**
 * The menu of a task, opened by a long press, with what To Do's offers
 * (docs/spec.md#working-with-tasks). As the web client's components/TaskMenu.vue.
 */
@Composable
internal fun TaskMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    task: Task,
    overview: Overview,
    actions: TaskActions,
    onPickDate: () -> Unit,
    onDelete: () -> Unit,
) {
    var submenu by remember { mutableStateOf<Submenu?>(null) }
    LaunchedEffect(expanded) { if (!expanded) submenu = null }
    val inMyDay = overview.isInMyDay(task.id)
    val completed = task.completedAt != null

    // Each item but those that open a submenu closes the menu before it acts.
    fun close(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }

    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        when (val shown = submenu) {
            null -> {
                if (inMyDay) {
                    MenuItem(R.string.minnodo_remove_from_my_day, R.drawable.minnodo_ic_my_day, close { actions.setMyDay(task.id, false) })
                } else {
                    MenuItem(R.string.minnodo_add_to_my_day, R.drawable.minnodo_ic_my_day, close { actions.setMyDay(task.id, true) })
                }
                if (task.important) {
                    MenuItem(R.string.minnodo_remove_importance, R.drawable.minnodo_ic_star, close { actions.setImportant(task.id, false) })
                } else {
                    MenuItem(R.string.minnodo_mark_important, R.drawable.minnodo_ic_star_outline, close { actions.setImportant(task.id, true) })
                }
                if (completed) {
                    MenuItem(R.string.minnodo_mark_not_completed, R.drawable.minnodo_ic_not_completed, close { actions.setCompleted(task, false, overview.settings) })
                } else {
                    MenuItem(R.string.minnodo_mark_completed, R.drawable.minnodo_ic_completed, close { actions.setCompleted(task, true, overview.settings) })
                }
                HorizontalDivider()
                MenuItem(R.string.minnodo_due_today, R.drawable.minnodo_ic_due, close { actions.setDueDate(task.id, overview.today) })
                MenuItem(R.string.minnodo_due_tomorrow, R.drawable.minnodo_ic_due_tomorrow, close { actions.setDueDate(task.id, Dates.addDays(overview.today, 1)) })
                MenuItem(R.string.minnodo_pick_date, R.drawable.minnodo_ic_pick_date, close(onPickDate))
                if (task.dueDate != null) {
                    MenuItem(R.string.minnodo_remove_due_date, R.drawable.minnodo_ic_remove_due, close { actions.setDueDate(task.id, null) })
                }
                HorizontalDivider()
                MenuItem(R.string.minnodo_move_task_to, R.drawable.minnodo_ic_move) { submenu = Submenu.MOVE }
                MenuItem(R.string.minnodo_copy_task_to, R.drawable.minnodo_ic_copy) { submenu = Submenu.COPY }
                MenuItem(R.string.minnodo_list_from_task, R.drawable.minnodo_ic_list_from_task, close { actions.createListFrom(task.id) })
                HorizontalDivider()
                MenuItem(R.string.minnodo_delete_task, R.drawable.minnodo_ic_delete, close(onDelete))
            }

            else -> {
                DropdownMenuItem(
                    text = { Text(stringResource(if (shown == Submenu.MOVE) R.string.minnodo_move_task_to else R.string.minnodo_copy_task_to)) },
                    leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_back), contentDescription = stringResource(R.string.minnodo_back)) },
                    onClick = { submenu = null },
                )
                HorizontalDivider()
                // Move to the other lists, copy to any, in the order of the navigation.
                for (list in overview.lists.filter { shown == Submenu.COPY || it.id != task.listId }) {
                    DropdownMenuItem(
                        text = { Text(listName(list).text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { ListIcon(list) },
                        onClick = {
                            onDismiss()
                            if (shown == Submenu.MOVE) actions.moveToList(task.id, list.id) else actions.copyToList(task.id, list.id)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuItem(
    @StringRes text: Int,
    @DrawableRes icon: Int,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(text)) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = onClick,
    )
}

@Composable
private fun ListIcon(list: TaskList) {
    val emoji = listName(list).emoji
    when {
        emoji != null -> Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) { Text(emoji) }
        list.isDefault -> Icon(painterResource(R.drawable.minnodo_ic_home), contentDescription = null)
        else -> Icon(painterResource(R.drawable.minnodo_ic_list), contentDescription = null)
    }
}

/**
 * Asks for a due date in a calendar, starting at the task's or today.
 *
 * @param onPick called with the date as YYYY-MM-DD
 */
@Composable
internal fun DueDateDialog(
    dueDate: String?,
    today: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberDatePickerState(initialSelectedDateMillis = LocalDate.parse(dueDate ?: today).toEpochDay() * MILLIS_PER_DAY)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    // The picker counts in milliseconds since 1970 at midnight UTC.
                    state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)).toString()) }
                    onDismiss()
                },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.minnodo_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.minnodo_cancel)) } },
    ) {
        DatePicker(state)
    }
}
