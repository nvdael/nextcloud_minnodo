package nu.vandael.minnodo.ui.quickadd

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.AccountState
import nu.vandael.minnodo.data.Minnodo
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.addTask
import nu.vandael.minnodo.data.setNote
import nu.vandael.minnodo.model.Lists
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.ui.MinnodoActivity
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.background.Background
import nu.vandael.minnodo.ui.background.SyncWorker
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.theme.MinnodoTheme

/**
 * A task made from text shared from another app (docs/android.md#widget-sharing-and-shortcuts):
 * the first line is its title, the rest its note. Text with a subject, as a shared web page has,
 * gets the subject as title and the whole text as note.
 */
internal data class SharedTask(
    val title: String,
    val note: String,
) {
    companion object {
        fun of(
            text: String?,
            subject: String?,
        ): SharedTask {
            val body = text.orEmpty().replace("\r\n", "\n").trim()
            val heading = subject.orEmpty().lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            val (title, note) =
                if (heading != null) {
                    heading to (if (body == heading) "" else body)
                } else {
                    val first = body.substringBefore('\n').trim()
                    first to body.substringAfter('\n', "").trim()
                }
            // A title too long for one keeps all the text in the note.
            return if (title.length > Lists.TASK_TITLE_LENGTH) {
                SharedTask(title.take(Lists.TASK_TITLE_LENGTH).trim(), body.take(Lists.NOTE_LENGTH))
            } else {
                SharedTask(title, note.take(Lists.NOTE_LENGTH))
            }
        }
    }
}

/**
 * The sheet to add a task over another app: for text shared to the app, and for the shortcut
 * *Add a task*. It has the title, the note and the list, the default list to begin with.
 */
class QuickAddActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Background.start(this)
        val shared =
            if (intent?.action == Intent.ACTION_SEND) {
                SharedTask.of(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(), intent.getStringExtra(Intent.EXTRA_SUBJECT))
            } else {
                SharedTask("", "")
            }
        val minnodo = Minnodo.get(this)
        setContent {
            MinnodoTheme(minnodo) {
                val state by minnodo.state.collectAsStateWithLifecycle()
                QuickAddSheet(
                    state = state,
                    shared = shared,
                    onClose = { finish() },
                    onLogIn = {
                        startActivity(Intent(this, MinnodoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickAddSheet(
    state: AccountState,
    shared: SharedTask,
    onClose: () -> Unit,
    onLogIn: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.minnodo_add_task), style = MaterialTheme.typography.titleLarge)
            when (val session = (state as? AccountState.LoggedIn)?.session) {
                null -> {
                    Text(stringResource(R.string.minnodo_quick_add_log_in))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onClose) { Text(stringResource(R.string.minnodo_cancel)) }
                        Button(onClick = onLogIn) { Text(stringResource(R.string.minnodo_login_button)) }
                    }
                }

                else -> TaskForm(session, shared, onClose)
            }
        }
    }
}

@Composable
private fun TaskForm(
    session: Session,
    shared: SharedTask,
    onClose: () -> Unit,
) {
    val overview by session.overview.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(shared.title) }
    var note by rememberSaveable { mutableStateOf(shared.note) }
    var listId by rememberSaveable { mutableStateOf<String?>(null) }
    val list = listId?.let(overview::list) ?: overview.defaultList ?: overview.lists.firstOrNull()
    val focus = remember { FocusRequester() }
    // Without a title from the text, the title gets the focus.
    LaunchedEffect(Unit) { if (shared.title.isEmpty()) focus.requestFocus() }

    OutlinedTextField(
        value = title,
        onValueChange = { title = it.take(Lists.TASK_TITLE_LENGTH) },
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        label = { Text(stringResource(R.string.minnodo_title)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
    OutlinedTextField(
        value = note,
        onValueChange = { note = it.take(Lists.NOTE_LENGTH) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.minnodo_note)) },
        minLines = 2,
        maxLines = 6,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
    ListChoice(overview.lists, list) { listId = it.id }
    val added = list?.let { listName(it) }?.let { listOfNotNull(it.emoji, it.text).joinToString(" ") }
    val addedText = added?.let { stringResource(R.string.minnodo_quick_add_added, it) }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onClose) { Text(stringResource(R.string.minnodo_cancel)) }
        Button(
            enabled = title.isNotBlank() && list != null,
            onClick = {
                val target = list ?: return@Button
                scope.launch {
                    val taskId = session.addTask(target.id, title.trim())
                    if (note.isNotBlank()) session.setNote(taskId, note.trim())
                    // The sheet closes at once; the task goes as soon as there is a network.
                    SyncWorker.sendSoon(context)
                    Toast.makeText(context, addedText, Toast.LENGTH_SHORT).show()
                    onClose()
                }
            },
        ) { Text(stringResource(R.string.minnodo_add)) }
    }
}

/** The list the task goes to, chosen from the lists in their order. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListChoice(
    lists: List<TaskList>,
    chosen: TaskList?,
    onChoose: (TaskList) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        val name = chosen?.let { listName(it) }
        OutlinedTextField(
            value = name?.let { listOfNotNull(it.emoji, it.text).joinToString(" ") }.orEmpty(),
            onValueChange = {},
            readOnly = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            label = { Text(stringResource(R.string.minnodo_list)) },
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (list in lists) {
                val itsName = listName(list)
                DropdownMenuItem(
                    text = { Text(listOfNotNull(itsName.emoji, itsName.text).joinToString(" ")) },
                    onClick = {
                        open = false
                        onChoose(list)
                    },
                )
            }
        }
    }
}
