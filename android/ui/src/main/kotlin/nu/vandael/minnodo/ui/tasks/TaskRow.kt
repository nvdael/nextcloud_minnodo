package nu.vandael.minnodo.ui.tasks

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.dateLabel
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.common.reminderLabel
import nu.vandael.minnodo.ui.theme.labelColors

/**
 * One task in a list: tick it, star it, tap it to open it, press it long. Under the title: whether it is in My Day,
 * its list in a smart list, whom it is assigned to, how many of its steps are done, the due date,
 * the reminder, whether it repeats, whether it has files or a note, and its categories. As the web
 * client's components/TaskItem.vue.
 */
@Composable
internal fun TaskRow(
    task: Task,
    overview: Overview,
    onCompleted: (Boolean) -> Unit,
    onImportant: (Boolean) -> Unit,
    /** Opens the task's screen. */
    onClick: () -> Unit,
    /** Opens the task's menu. */
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Where it can be dragged: the handle that picks it up with a long press, and opens the menu
     * itself when it is let go without moving.
     */
    dragHandle: Modifier? = null,
    /** Whether it is being dragged. */
    lifted: Boolean = false,
    color: Color = MaterialTheme.colorScheme.surface,
    /** Whether to show the name of its list, in a smart list. */
    showList: Boolean = false,
    /** Whether to leave out that it is in My Day, in My Day itself. */
    hideMyDay: Boolean = false,
) {
    val completed = task.completedAt != null
    val markLabel = stringResource(if (completed) R.string.minnodo_mark_not_completed else R.string.minnodo_mark_completed)
    val optionsLabel = stringResource(R.string.minnodo_task_options)
    val openLabel = stringResource(R.string.minnodo_open_task)
    val elevation by animateDpAsState(if (lifted) 6.dp else 0.dp, label = "lift")
    val press =
        if (dragHandle == null) {
            Modifier.combinedClickable(onClickLabel = openLabel, onClick = onClick, onLongClickLabel = optionsLabel, onLongClick = onLongClick)
        } else {
            dragHandle
                .combinedClickable(onClickLabel = openLabel, onClick = onClick)
                .semantics {
                    onLongClick(optionsLabel) {
                        onLongClick()
                        true
                    }
                }
        }
    Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = color, shadowElevation = elevation) {
        Row(
            modifier = press.heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = completed,
                onCheckedChange = onCompleted,
                modifier = Modifier.semantics { contentDescription = markLabel },
            )
            Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (completed) TextDecoration.LineThrough else null,
                )
                TaskMeta(task, overview, showList, hideMyDay)
            }
            IconToggleButton(checked = task.important, onCheckedChange = onImportant) {
                Icon(
                    painterResource(if (task.important) R.drawable.minnodo_ic_star else R.drawable.minnodo_ic_star_outline),
                    contentDescription = stringResource(if (task.important) R.string.minnodo_remove_importance else R.string.minnodo_mark_important),
                    tint = if (task.important) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TaskMeta(
    task: Task,
    overview: Overview,
    showList: Boolean,
    hideMyDay: Boolean,
) {
    val inMyDay = !hideMyDay && overview.isInMyDay(task.id)
    val list = if (showList) overview.list(task.listId) else null
    val steps = overview.stepCount(task.id)
    val reminderAt = overview.reminderAt(task.id)
    val hasFiles = overview.hasAttachments(task.id)
    if (!inMyDay && list == null && task.assigneeId == null && steps == null && task.dueDate == null && reminderAt == null &&
        task.repeat == null && !hasFiles && task.note.isEmpty() && task.categories.isEmpty()
    ) {
        return
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (inMyDay) Meta(R.drawable.minnodo_ic_my_day, stringResource(R.string.minnodo_my_day))
        if (list != null) Meta(null, listName(list).text)
        // As To Do: the name of whoever has it, or that it is yours.
        task.assigneeId?.let {
            Meta(R.drawable.minnodo_ic_assigned, if (it == overview.userId) stringResource(R.string.minnodo_assigned_to_you) else overview.personName(it))
        }
        steps?.let { Meta(null, stringResource(R.string.minnodo_steps_done, it.done, it.total)) }
        task.dueDate?.let { due ->
            val overdue = task.completedAt == null && due < overview.today
            Meta(R.drawable.minnodo_ic_due, dateLabel(due, overview.today), if (overdue) MaterialTheme.colorScheme.error else muted)
        }
        reminderAt?.let { Meta(R.drawable.minnodo_ic_reminder, reminderLabel(it, overview.today, overview.timeZone)) }
        if (task.repeat != null) MetaIcon(R.drawable.minnodo_ic_repeat, stringResource(R.string.minnodo_repeats))
        if (hasFiles) MetaIcon(R.drawable.minnodo_ic_attachment, stringResource(R.string.minnodo_files_attached))
        if (task.note.isNotEmpty()) MetaIcon(R.drawable.minnodo_ic_note, stringResource(R.string.minnodo_note))
        for (name in task.categories) CategoryLabel(name, overview.categoryColor(name))
    }
}

@Composable
private fun Meta(
    @DrawableRes icon: Int?,
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(16.dp), tint = color)
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
private fun MetaIcon(
    @DrawableRes icon: Int,
    description: String,
) {
    Icon(painterResource(icon), contentDescription = description, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CategoryLabel(
    name: String,
    color: String,
) {
    val (background, text) = labelColors(color)
    Surface(shape = MaterialTheme.shapes.small, color = background) {
        Text(name, modifier = Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelSmall, color = text)
    }
}
