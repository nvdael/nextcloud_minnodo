package nu.vandael.minnodo.ui.tasks

import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.addTask
import nu.vandael.minnodo.data.setShowCompleted
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Themes
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.theme.ThemeBackdrop
import nu.vandael.minnodo.ui.theme.accent
import nu.vandael.minnodo.ui.theme.tint

/**
 * A list on its theme: its name, the bar to add a task, its open tasks, and its completed tasks
 * under their own heading (docs/spec.md#showing-a-list). As the web client's views/ListView.vue.
 */
@Composable
internal fun ListScreen(
    session: Session,
    overview: Overview,
    actions: TaskActions,
    listId: String,
    showBack: Boolean,
    onBack: () -> Unit,
) {
    val list = overview.list(listId)
    if (list == null) {
        // The list is gone, or this account never had it.
        if (overview.view.lists.isNotEmpty()) LaunchedEffect(listId) { onBack() }
        return
    }
    val scope = rememberCoroutineScope()
    val name = listName(list)
    val theme = remember(list.theme) { Themes.of(list.theme) }
    val pref = overview.listPref(listId)
    val open = overview.openTasksOf(listId)
    val completed = overview.completedTasksOf(listId)
    // Whether the completed tasks are folded open; on this device only.
    var completedOpen by rememberSaveable(listId) { mutableStateOf(true) }

    TaskPage(
        title = name.text,
        emoji = name.emoji,
        titleColor = accent(theme.accent),
        showBack = showBack,
        onBack = onBack,
        barColor = tint(theme.accent),
        backdrop = { ThemeBackdrop(theme, it) },
        actions = {
            ListMenu(showCompleted = pref.showCompleted, onShowCompleted = { scope.launch { session.setShowCompleted(listId, it) } })
        },
        onAdd = { title -> scope.launch { session.addTask(listId, title) } },
    ) {
        items(open, key = { it.id }) { task -> TaskItem(task, overview, actions, Modifier.animateItem()) }
        if (pref.showCompleted && completed.isNotEmpty()) {
            item(key = COMPLETED) {
                SectionHeading(stringResource(R.string.minnodo_completed), completed.size, completedOpen, { completedOpen = !completedOpen }, Modifier.animateItem())
            }
            if (completedOpen) items(completed, key = { it.id }) { task -> TaskItem(task, overview, actions, Modifier.animateItem()) }
        }
        if (open.isEmpty() && completed.isEmpty()) {
            item(key = EMPTY) { EmptyState(R.drawable.minnodo_ic_list, R.string.minnodo_empty_list, R.string.minnodo_empty_list_text) }
        }
    }
}

/** The list's menu. More comes with the list's other actions. */
@Composable
private fun ListMenu(
    showCompleted: Boolean,
    onShowCompleted: (Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(painterResource(R.drawable.minnodo_ic_more), contentDescription = stringResource(R.string.minnodo_list_options))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(if (showCompleted) R.string.minnodo_hide_completed else R.string.minnodo_show_completed)) },
            leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_completed), contentDescription = null) },
            onClick = {
                open = false
                onShowCompleted(!showCompleted)
            },
        )
    }
}

private const val COMPLETED = "completed"
private const val EMPTY = "empty"
