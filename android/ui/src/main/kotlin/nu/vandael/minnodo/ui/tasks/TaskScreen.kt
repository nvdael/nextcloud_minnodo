package nu.vandael.minnodo.ui.tasks

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.moveStep
import nu.vandael.minnodo.data.renameTask
import nu.vandael.minnodo.model.Lists
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.common.momentLabel
import nu.vandael.minnodo.ui.lists.ConfirmDialog

/**
 * A task with all its fields (docs/spec.md#what-a-task-has): tick it, change its title and star
 * it; its steps; My Day, the reminder, the due date and the repeat; whom it is assigned to, in a
 * shared list; its categories, its files and its note. At the bottom it says when it was created
 * and completed, and deletes it. Every change is saved at once, what is typed once the field loses
 * the focus. As the web client's components/TaskSidebar.vue.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskScreen(
    session: Session,
    overview: Overview,
    actions: TaskActions,
    taskId: String,
    onClose: () -> Unit,
) {
    // Outside the list, so that the picker's answer finds it however far the screen was scrolled.
    val addFiles = rememberAddFiles(session, taskId, actions)
    val task = overview.task(taskId)
    if (task == null) {
        // Deleted, here or elsewhere, or moved to a list the user does not have.
        if (overview.view.lists.isNotEmpty()) LaunchedEffect(taskId) { onClose() }
        return
    }
    var confirming by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val steps = overview.stepsOf(taskId)
    val reorder = rememberStepReorder(listState, steps) { stepId, index -> actions.change { moveStep(stepId, index) } }
    val list = overview.list(task.listId)?.let { listName(it) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (list != null) {
                        Text(if (list.emoji == null) list.text else "${list.emoji} ${list.text}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.minnodo_ic_back), contentDescription = stringResource(R.string.minnodo_back))
                    }
                },
            )
        },
        bottomBar = {
            Footer(task, overview, onDelete = { if (overview.settings.confirmDelete) confirming = true else actions.delete(task.id) })
        },
    ) { padding ->
        // Between the bars rather than behind them, so that the field being typed in is scrolled
        // above the keyboard, and not behind the footer under it.
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            state = listState,
        ) {
            item(key = TITLE) { TitleRow(task, overview, actions) }
            items(reorder.order(steps), key = { it.id }) { step -> StepItem(step, overview, actions, reorder) }
            item(key = ADD_STEP) { AddStep(task.id, steps.size, actions) }
            item(key = FIELDS) { TaskFields(session, task, overview, actions, addFiles) }
        }
    }

    if (confirming) {
        ConfirmDialog(
            title = stringResource(R.string.minnodo_delete_task),
            message = stringResource(R.string.minnodo_delete_task_message, task.title),
            confirm = stringResource(R.string.minnodo_delete_task),
            onConfirm = {
                confirming = false
                // The screen closes once the task is gone.
                actions.delete(task.id)
            },
            onDismiss = { confirming = false },
        )
    }
}

/** The checkbox, the title to change in place, and the star. */
@Composable
private fun TitleRow(
    task: Task,
    overview: Overview,
    actions: TaskActions,
) {
    val completed = task.completedAt != null
    val markLabel = stringResource(if (completed) R.string.minnodo_mark_not_completed else R.string.minnodo_mark_completed)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = completed,
            onCheckedChange = { actions.setCompleted(task, it, overview.settings) },
            modifier = Modifier.semantics { contentDescription = markLabel },
        )
        EditableText(
            value = task.title,
            onSave = { title -> actions.change { renameTask(task.id, title) } },
            maxLength = Lists.TASK_TITLE_LENGTH,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
            struck = completed,
        )
        IconToggleButton(checked = task.important, onCheckedChange = { actions.setImportant(task.id, it) }) {
            Icon(
                painterResource(if (task.important) R.drawable.minnodo_ic_star else R.drawable.minnodo_ic_star_outline),
                contentDescription = stringResource(if (task.important) R.string.minnodo_remove_importance else R.string.minnodo_mark_important),
                tint = if (task.important) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * When the task was created and completed, and the button to delete it. Who did it is said in a
 * shared list, or when someone else did it, as in a list that is no longer shared.
 */
@Composable
private fun Footer(
    task: Task,
    overview: Overview,
    onDelete: () -> Unit,
) {
    val shared = overview.isShared(task.listId)

    fun byWhom(userId: String?): Boolean = !userId.isNullOrEmpty() && (shared || userId != overview.userId)

    BottomAppBar(
        actions = {
            Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
                if (task.createdAt.isNotEmpty()) {
                    val date = momentLabel(task.createdAt, overview.timeZone)
                    FooterLine(
                        if (byWhom(task.createdBy)) {
                            stringResource(R.string.minnodo_created_by, overview.personName(task.createdBy), date)
                        } else {
                            stringResource(R.string.minnodo_created_on, date)
                        },
                    )
                }
                task.completedAt?.let { completedAt ->
                    val date = momentLabel(completedAt, overview.timeZone)
                    val by = task.completedBy
                    FooterLine(
                        if (by != null && byWhom(by)) {
                            stringResource(R.string.minnodo_completed_by, overview.personName(by), date)
                        } else {
                            stringResource(R.string.minnodo_completed_on, date)
                        },
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(painterResource(R.drawable.minnodo_ic_delete), contentDescription = stringResource(R.string.minnodo_delete_task))
            }
        },
    )
}

@Composable
private fun FooterLine(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Text changed in place, such as a title. What is typed is saved when the field loses the focus,
 * as Done makes it, or when it leaves the screen; an empty field gets the text back as it was.
 * While it does not have the focus, it follows changes made elsewhere. It has no line breaks.
 *
 * @param struck whether it shows struck through, as done, while it does not have the focus
 */
@Composable
internal fun EditableText(
    value: String,
    onSave: (String) -> Unit,
    maxLength: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
    struck: Boolean = false,
) {
    var text by remember { mutableStateOf(TextFieldValue(value)) }
    var focused by remember { mutableStateOf(false) }
    val currentValue by rememberUpdatedState(value)
    val currentOnSave by rememberUpdatedState(onSave)
    val focusManager = LocalFocusManager.current
    // Only when the text changes elsewhere: once saved, what was typed stays until the view has it.
    LaunchedEffect(value) { if (!focused) text = TextFieldValue(value) }

    fun save() {
        val trimmed = text.text.trim()
        when {
            trimmed.isEmpty() -> text = TextFieldValue(currentValue)

            trimmed != currentValue -> {
                text = TextFieldValue(trimmed)
                currentOnSave(trimmed)
            }
        }
    }
    DisposableEffect(Unit) { onDispose { if (focused) save() } }

    val muted = struck && !focused
    BasicTextField(
        value = text,
        onValueChange = { typed -> text = typed.copy(text = typed.text.replace('\n', ' ').take(maxLength)) },
        modifier =
        modifier
            .onFocusChanged { state ->
                if (focused && !state.isFocused) save()
                focused = state.isFocused
            }.padding(vertical = 8.dp),
        textStyle =
        style.copy(
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            textDecoration = if (muted) TextDecoration.LineThrough else null,
        ),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    )
}

private const val TITLE = "title"
private const val ADD_STEP = "addStep"
private const val FIELDS = "fields"
