package nu.vandael.minnodo.ui.tasks

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.api.ListUser
import nu.vandael.minnodo.data.createCategory
import nu.vandael.minnodo.data.setAssignee
import nu.vandael.minnodo.data.setNote
import nu.vandael.minnodo.data.setReminder
import nu.vandael.minnodo.data.setRepeat
import nu.vandael.minnodo.data.setTaskCategory
import nu.vandael.minnodo.model.Categories
import nu.vandael.minnodo.model.Lists
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.dateLabel
import nu.vandael.minnodo.ui.common.reminderLabel
import nu.vandael.minnodo.ui.common.repeatLabel
import nu.vandael.minnodo.ui.theme.labelColors
import nu.vandael.minnodo.ui.theme.paletteColor
import java.io.IOException

/** A link in a note: an address on the web, up to the first space. */
private val LINK = Regex("""https?://[^\s<>"]+""")

/**
 * The task's fields below its steps, as To Do shows them: My Day; the reminder, the due date and
 * the repeat; whom it is assigned to, in a shared list or while it is assigned; its categories;
 * its files; and its note. A field that is set shows a cross that removes it.
 *
 * @param onAddFile opens the system's file picker ([rememberAddFiles])
 */
@Composable
internal fun TaskFields(
    session: Session,
    task: Task,
    overview: Overview,
    actions: TaskActions,
    onAddFile: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        HorizontalDivider()
        MyDayRow(task, overview, actions)
        HorizontalDivider()
        ReminderRow(task, overview, actions)
        DueDateRow(task, overview, actions)
        RepeatRow(task, overview, actions)
        if (overview.isShared(task.listId) || task.assigneeId != null) AssignRow(session, task, overview, actions)
        HorizontalDivider()
        CategoryRow(task, overview, actions)
        HorizontalDivider()
        TaskFiles(session, task.id, overview, actions, onAddFile)
        HorizontalDivider()
        NoteField(task, actions, Modifier.padding(16.dp))
    }
}

@Composable
private fun MyDayRow(
    task: Task,
    overview: Overview,
    actions: TaskActions,
) {
    if (overview.isInMyDay(task.id)) {
        FieldRow(
            R.drawable.minnodo_ic_my_day,
            stringResource(R.string.minnodo_added_to_my_day),
            onClick = null,
            active = true,
            onRemove = { actions.setMyDay(task.id, false) },
            removeLabel = stringResource(R.string.minnodo_remove_from_my_day),
        )
    } else {
        FieldRow(R.drawable.minnodo_ic_my_day, stringResource(R.string.minnodo_add_to_my_day), onClick = { actions.setMyDay(task.id, true) })
    }
}

@Composable
private fun ReminderRow(
    task: Task,
    overview: Overview,
    actions: TaskActions,
) {
    val reminderAt = overview.reminderAt(task.id)
    val label =
        if (reminderAt == null) {
            stringResource(R.string.minnodo_remind_me)
        } else {
            stringResource(R.string.minnodo_remind_me_at, reminderLabel(reminderAt, overview.today, overview.timeZone))
        }
    val removeLabel = stringResource(R.string.minnodo_remove_reminder)
    ReminderMenu(
        reminderAt = reminderAt,
        timeZone = overview.timeZone,
        firstDayOfWeek = overview.firstDayOfWeek,
        label = label,
        onChange = { actions.change { setReminder(task.id, it) } },
        modifier = Modifier.fillMaxWidth(),
        button = { open ->
            FieldRow(
                R.drawable.minnodo_ic_reminder,
                label,
                onClick = open,
                active = reminderAt != null,
                onRemove = { actions.change { setReminder(task.id, null) } }.takeIf { reminderAt != null },
                removeLabel = removeLabel,
            )
        },
    )
}

@Composable
private fun DueDateRow(
    task: Task,
    overview: Overview,
    actions: TaskActions,
) {
    val due = task.dueDate
    val label = if (due == null) stringResource(R.string.minnodo_add_due_date) else stringResource(R.string.minnodo_due_on, dateLabel(due, overview.today))
    val overdue = due != null && task.completedAt == null && due < overview.today
    val removeLabel = stringResource(R.string.minnodo_remove_due_date)
    val colors = MaterialTheme.colorScheme
    DueDateMenu(
        dueDate = due,
        today = overview.today,
        firstDayOfWeek = overview.firstDayOfWeek,
        label = label,
        onChange = { actions.setDueDate(task.id, it) },
        modifier = Modifier.fillMaxWidth(),
        button = { open ->
            FieldRow(
                R.drawable.minnodo_ic_due,
                label,
                onClick = open,
                active = due != null,
                color = if (overdue) {
                    colors.error
                } else if (due != null) {
                    colors.primary
                } else {
                    colors.onSurfaceVariant
                },
                onRemove = { actions.setDueDate(task.id, null) }.takeIf { due != null },
                removeLabel = removeLabel,
            )
        },
    )
}

@Composable
private fun RepeatRow(
    task: Task,
    overview: Overview,
    actions: TaskActions,
) {
    val rule = task.repeat
    val label = if (rule == null) stringResource(R.string.minnodo_repeat) else repeatLabel(rule, overview.firstDayOfWeek)
    val removeLabel = stringResource(R.string.minnodo_stop_repeating)
    RepeatMenu(
        repeat = rule,
        dueDate = task.dueDate,
        today = overview.today,
        firstDayOfWeek = overview.firstDayOfWeek,
        label = label,
        onChange = { actions.change { setRepeat(task.id, it) } },
        modifier = Modifier.fillMaxWidth(),
        button = { open ->
            FieldRow(
                R.drawable.minnodo_ic_repeat,
                label,
                onClick = open,
                active = rule != null,
                onRemove = { actions.change { setRepeat(task.id, null) } }.takeIf { rule != null },
                removeLabel = removeLabel,
            )
        },
    )
}

/**
 * Assign to: everyone who has the task's list, asked from the server each time the menu opens,
 * since the members of a group are the server's to know (docs/spec.md#assigning).
 */
@Composable
private fun AssignRow(
    session: Session,
    task: Task,
    overview: Overview,
    actions: TaskActions,
) {
    var open by remember { mutableStateOf(false) }
    var users by remember { mutableStateOf<List<ListUser>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (!open) return@LaunchedEffect
        users = null
        failed = false
        try {
            users = session.listUsers(task.listId)
        } catch (_: IOException) {
            failed = true
        }
    }
    val assignee = task.assigneeId
    Box(modifier = Modifier.fillMaxWidth()) {
        FieldRow(
            R.drawable.minnodo_ic_assigned,
            when (assignee) {
                null -> stringResource(R.string.minnodo_assign_to)
                overview.userId -> stringResource(R.string.minnodo_assigned_to_you)
                else -> stringResource(R.string.minnodo_assigned_to, overview.personName(assignee))
            },
            onClick = { open = true },
            active = assignee != null,
            onRemove = { actions.change { setAssignee(task.id, null) } }.takeIf { assignee != null },
            removeLabel = stringResource(R.string.minnodo_remove_assignment),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val found = users
            when {
                failed -> DropdownMenuItem(text = { Text(stringResource(R.string.minnodo_no_connection)) }, onClick = {}, enabled = false)

                found == null -> DropdownMenuItem(text = { Text(stringResource(R.string.minnodo_loading)) }, onClick = {}, enabled = false)

                else ->
                    for (user in found) {
                        val name = user.displayName.ifEmpty { user.id }
                        DropdownMenuItem(
                            text = { Text(if (user.id == overview.userId) stringResource(R.string.minnodo_name_you, name) else name) },
                            leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_assigned), contentDescription = null) },
                            trailingIcon = if (user.id == assignee) {
                                { Icon(painterResource(R.drawable.minnodo_ic_check), contentDescription = null) }
                            } else {
                                null
                            },
                            onClick = {
                                open = false
                                if (user.id != assignee) actions.change { setAssignee(task.id, user.id) }
                            },
                        )
                    }
            }
        }
    }
}

/**
 * The task's categories, each in its colour with a cross to take it off, and Pick a category,
 * which opens the sheet to choose them (docs/spec.md#categories).
 */
@Composable
private fun CategoryRow(
    task: Task,
    overview: Overview,
    actions: TaskActions,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val pickLabel = stringResource(R.string.minnodo_pick_category)
    val has = task.categories.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClickLabel = pickLabel) { picking = true }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.minnodo_ic_category), contentDescription = if (has) pickLabel else null, tint = if (has) colors.primary else colors.onSurfaceVariant)
        if (has) {
            FlowRow(modifier = Modifier.weight(1f).padding(start = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (name in task.categories) {
                    CategoryChip(name, overview.categoryColor(name)) { actions.change { setTaskCategory(task.id, name, false) } }
                }
            }
        } else {
            Text(pickLabel, modifier = Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        }
    }
    if (picking) CategorySheet(task, overview, actions, onDismiss = { picking = false })
}

/** A category of the task in its colour; tapping it takes it off. */
@Composable
private fun CategoryChip(
    name: String,
    color: String,
    onRemove: () -> Unit,
) {
    val (background, text) = labelColors(color)
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(name) },
        trailingIcon = {
            Icon(
                painterResource(R.drawable.minnodo_ic_close),
                contentDescription = stringResource(R.string.minnodo_remove_category, name),
                modifier = Modifier.size(InputChipDefaults.IconSize),
            )
        },
        colors = InputChipDefaults.inputChipColors(selectedContainerColor = background, selectedLabelColor = text, selectedTrailingIconColor = text),
    )
}

/**
 * Pick a category: the user's categories, ticked when the task has them, then the task's names the
 * user has no category for, in gray, and a field that makes a new category and gives it to the task
 * at once. A task with the most categories gets no more.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategorySheet(
    task: Task,
    overview: Overview,
    actions: TaskActions,
    onDismiss: () -> Unit,
) {
    val full = task.categories.size >= Categories.PER_TASK
    val names = overview.categories.map { it.name } + task.categories.filter { Categories.find(overview.categories, it) == null }
    var newName by rememberSaveable { mutableStateOf("") }
    val addNew = {
        val name = newName.trim()
        if (name.isNotEmpty() && !full) {
            // The user's own category with the name, or else a new one.
            val existing = Categories.find(overview.categories, name)
            actions.change {
                if (existing == null) createCategory(name)
                setTaskCategory(task.id, existing?.name ?: name, true)
            }
            newName = ""
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            stringResource(R.string.minnodo_pick_category),
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
            items(names) { name ->
                val on = task.categories.any { Categories.sameName(it, name) }
                val enabled = on || !full
                Row(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = on, enabled = enabled, role = Role.Checkbox) { actions.change { setTaskCategory(task.id, name, it) } }
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.minnodo_ic_category), contentDescription = null, tint = paletteColor(overview.categoryColor(name)))
                    Text(name, modifier = Modifier.weight(1f).padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge)
                    Checkbox(checked = on, onCheckedChange = null, enabled = enabled)
                }
            }
        }
        OutlinedTextField(
            value = newName,
            onValueChange = { typed -> typed.replace('\n', ' ').let { if (Categories.nameLength(it) <= Categories.NAME_LENGTH) newName = it } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            enabled = !full,
            label = { Text(stringResource(R.string.minnodo_new_category)) },
            leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_add), contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { addNew() }),
        )
    }
}

/**
 * The note: plain text, saved when the field loses the focus or leaves the screen. While it is not
 * being typed in, links in it can be tapped, and tapping elsewhere in it starts typing
 * (docs/spec.md#what-a-task-has).
 */
@Composable
private fun NoteField(
    task: Task,
    actions: TaskActions,
    modifier: Modifier = Modifier,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var text by remember { mutableStateOf(TextFieldValue(task.note)) }
    var focused by remember { mutableStateOf(false) }
    val currentNote by rememberUpdatedState(task.note)
    val taskId = task.id
    // Only when the note changes elsewhere: once saved, what was typed stays until the view has it.
    LaunchedEffect(task.note) { if (!focused) text = TextFieldValue(task.note) }

    fun save() {
        val typed = text.text
        if (typed != currentNote) actions.change { setNote(taskId, typed) }
    }
    DisposableEffect(Unit) { onDispose { if (focused) save() } }

    val label = stringResource(R.string.minnodo_note)
    if (!editing && text.text.isNotEmpty()) {
        Surface(
            onClick = {
                // Typing goes on at the end of the note.
                text = text.copy(selection = TextRange(text.text.length))
                editing = true
            },
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraSmall,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(linked(text.text), style = MaterialTheme.typography.bodyLarge)
            }
        }
    } else {
        val focusRequester = remember { FocusRequester() }
        OutlinedTextField(
            value = text,
            onValueChange = { typed -> text = typed.copy(text = typed.text.take(Lists.NOTE_LENGTH)) },
            modifier =
            modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { state ->
                    // An empty note is a field already: typing in it is editing too.
                    if (state.isFocused) editing = true
                    if (focused && !state.isFocused) {
                        save()
                        editing = false
                    }
                    focused = state.isFocused
                },
            label = { Text(label) },
            minLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        LaunchedEffect(editing) { if (editing) focusRequester.requestFocus() }
    }
}

/** A note with its links made into links, which open in the browser. */
@Composable
private fun linked(note: String): AnnotatedString {
    val color = MaterialTheme.colorScheme.primary
    return remember(note, color) {
        val style = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))
        buildAnnotatedString {
            var at = 0
            for (match in LINK.findAll(note)) {
                // A full stop or a bracket right after an address ends the sentence, not the address.
                val url = match.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '\'')
                append(note, at, match.range.first)
                withLink(LinkAnnotation.Url(url, style)) { append(url) }
                at = match.range.first + url.length
            }
            append(note, at, note.length)
        }
    }
}

/**
 * A field of the task: its icon and what it says, in the primary colour when it is set, and a
 * cross that removes it.
 *
 * @param onClick what tapping it does; nothing when null
 * @param color the colour of the icon, and of the text when it is set
 */
@Composable
internal fun FieldRow(
    @DrawableRes icon: Int,
    text: String,
    onClick: (() -> Unit)?,
    active: Boolean = false,
    color: Color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    onRemove: (() -> Unit)? = null,
    removeLabel: String = "",
) {
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = color)
        Text(
            text,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = if (active) color else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(painterResource(R.drawable.minnodo_ic_close), contentDescription = removeLabel)
            }
        }
    }
}
