package nu.vandael.minnodo.ui.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.data.NewTask
import nu.vandael.minnodo.model.Lists
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Repeat
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.dateLabel
import nu.vandael.minnodo.ui.common.reminderLabel
import nu.vandael.minnodo.ui.common.repeatLabel

/** Keeps a repeat rule over a configuration change, such as turning the phone. */
private val RepeatSaver =
    Saver<Repeat?, ArrayList<String>>(
        save = { rule -> rule?.let { arrayListOf(it.frequency, it.interval.toString(), it.weekdays.orEmpty().joinToString(",")) } },
        restore = { (frequency, interval, weekdays) -> Repeat(frequency, interval.toInt(), weekdays.takeIf { it.isNotEmpty() }?.split(",")) },
    )

/**
 * The bar to add a task, at the bottom of a list: type a title and press Enter. The keyboard stays
 * open for the next task. Above the title, buttons set a due date, a reminder and a repeat before
 * the task is added; they start empty again for the next task (docs/spec.md#adding-a-task). They
 * show while the title has the focus or something is typed or set. As the web client's
 * components/AddTaskBar.vue.
 *
 * @param onAdd adds a task with the title typed and what the buttons set
 * @param focus gives the title the focus and opens the keyboard, as for the widget's "+"; then
 *   [onFocused] follows
 */
@Composable
internal fun AddTaskBar(
    overview: Overview,
    onAdd: (String, NewTask) -> Unit,
    modifier: Modifier = Modifier,
    focus: Boolean = false,
    onFocused: () -> Unit = {},
) {
    var title by rememberSaveable { mutableStateOf("") }
    var dueDate by rememberSaveable { mutableStateOf<String?>(null) }
    var reminderAt by rememberSaveable { mutableStateOf<String?>(null) }
    var repeat by rememberSaveable(stateSaver = RepeatSaver) { mutableStateOf(null) }
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focus) {
        if (focus) {
            focusRequester.requestFocus()
            keyboard?.show()
            onFocused()
        }
    }
    // The menus that are open, so that their buttons stay while the title has lost the focus.
    var active by remember { mutableStateOf(setOf<String>()) }
    val showButtons = focused || title.isNotEmpty() || dueDate != null || reminderAt != null || repeat != null || active.isNotEmpty()

    fun activeOf(menu: String): (Boolean) -> Unit = { open -> active = if (open) active + menu else active - menu }

    val add = {
        val trimmed = title.trim()
        if (trimmed.isNotEmpty()) {
            onAdd(trimmed, NewTask(dueDate = dueDate, reminderAt = reminderAt, repeat = repeat))
            title = ""
            dueDate = null
            reminderAt = null
            repeat = null
        }
    }
    // Transparent, so the list's theme shows behind it.
    Surface(modifier = modifier.fillMaxWidth(), color = Color.Transparent) {
        Column(
            modifier =
            Modifier
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AnimatedVisibility(showButtons) {
                // A container colour of its own, so that it also stands out on a list without a theme.
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val due = dueDate
                        DueDateMenu(
                            dueDate = due,
                            today = overview.today,
                            firstDayOfWeek = overview.firstDayOfWeek,
                            label = if (due == null) stringResource(R.string.minnodo_add_due_date) else stringResource(R.string.minnodo_due_on, dateLabel(due, overview.today)),
                            onChange = { dueDate = it },
                            showLabel = due != null,
                            removable = true,
                            onActive = activeOf("due"),
                        )
                        val reminder = reminderAt
                        ReminderMenu(
                            reminderAt = reminder,
                            timeZone = overview.timeZone,
                            firstDayOfWeek = overview.firstDayOfWeek,
                            label =
                            if (reminder == null) {
                                stringResource(R.string.minnodo_remind_me)
                            } else {
                                stringResource(R.string.minnodo_remind_me_at, reminderLabel(reminder, overview.today, overview.timeZone))
                            },
                            onChange = { reminderAt = it },
                            showLabel = reminder != null,
                            removable = true,
                            onActive = activeOf("reminder"),
                        )
                        val rule = repeat
                        RepeatMenu(
                            repeat = rule,
                            dueDate = due,
                            today = overview.today,
                            firstDayOfWeek = overview.firstDayOfWeek,
                            label = if (rule == null) stringResource(R.string.minnodo_repeat) else repeatLabel(rule, overview.firstDayOfWeek),
                            onChange = { repeat = it },
                            showLabel = rule != null,
                            removable = true,
                            onActive = activeOf("repeat"),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(Lists.TASK_TITLE_LENGTH) },
                    modifier = Modifier.weight(1f).focusRequester(focusRequester).onFocusChanged { focused = it.isFocused },
                    placeholder = { Text(stringResource(R.string.minnodo_add_task)) },
                    leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_add), contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surface, focusedContainerColor = MaterialTheme.colorScheme.surface),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                )
                if (title.isNotBlank()) {
                    FilledIconButton(onClick = add, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(painterResource(R.drawable.minnodo_ic_send), contentDescription = stringResource(R.string.minnodo_add_task))
                    }
                }
            }
        }
    }
}
