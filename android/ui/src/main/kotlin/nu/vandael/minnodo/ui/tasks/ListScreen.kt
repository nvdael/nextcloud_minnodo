package nu.vandael.minnodo.ui.tasks

import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import nu.vandael.minnodo.data.moveTask
import nu.vandael.minnodo.data.setSort
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.SortBy
import nu.vandael.minnodo.model.Themes
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.lists.ListDialog
import nu.vandael.minnodo.ui.lists.ListDialogs
import nu.vandael.minnodo.ui.lists.ListMenuItems
import nu.vandael.minnodo.ui.theme.ThemeBackdrop
import nu.vandael.minnodo.ui.theme.accent
import nu.vandael.minnodo.ui.theme.tint

/**
 * A list on its theme: its name, the button to share it, the bar to add a task, its open tasks,
 * and its completed tasks under their own heading (docs/spec.md#showing-a-list). In its own order
 * its open tasks can be dragged to another place. Its menu has what the user can do with the list
 * (docs/spec.md#your-own-lists). As the web client's views/ListView.vue.
 *
 * @param onShare opens the list's share screen
 */
@Composable
internal fun ListScreen(
    session: Session,
    overview: Overview,
    actions: TaskActions,
    listId: String,
    showBack: Boolean,
    onBack: () -> Unit,
    onShare: () -> Unit,
    focusAddBar: Boolean = false,
    onAddBarFocused: () -> Unit = {},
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
    val sortBy = SortBy.of(pref.sortBy) ?: SortBy.MANUAL
    // Whether the completed tasks are folded open; on this device only.
    var completedOpen by rememberSaveable(listId) { mutableStateOf(true) }
    var dialog by rememberSaveable(listId) { mutableStateOf<ListDialog?>(null) }
    val listState = rememberLazyListState()
    val reorder = rememberTaskReorder(listState, open, overview.settings.starredToTop) { taskId, index -> scope.launch { session.moveTask(taskId, index) } }
    // Where a task is among the items below; keep it in step with them.
    val reveal =
        rememberRevealTask(listState) { taskId ->
            val index = (if (sortBy == SortBy.MANUAL) reorder.order(open) else open).indexOfFirst { it.id == taskId }
            if (index < 0) null else index + if (sortBy == SortBy.MANUAL) 0 else 1
        }

    TaskPage(
        title = name.text,
        emoji = name.emoji,
        titleColor = accent(theme.accent),
        showBack = showBack,
        onBack = onBack,
        barColor = tint(theme.accent),
        backdrop = { ThemeBackdrop(theme, it) },
        actions = {
            // A shared list shows the people icon, as in the navigation.
            if (!list.isDefault) {
                IconButton(onClick = onShare) {
                    Icon(
                        painterResource(if (overview.isShared(listId)) R.drawable.minnodo_ic_people else R.drawable.minnodo_ic_add_people),
                        contentDescription = stringResource(R.string.minnodo_share_list),
                    )
                }
            }
            SortMenu(LIST_SORT_ORDERS, sortBy) { scope.launch { session.setSort(listId, it) } }
            ListMenu { close ->
                ListMenuItems(
                    session = session,
                    scope = scope,
                    overview = overview,
                    list = list,
                    close = close,
                    onOpen = { dialog = it },
                    onShare = onShare,
                    onDuplicated = actions.openList,
                    onScreen = true,
                    showCompleted = pref.showCompleted,
                )
            }
        },
        addBar = {
            AddTaskBar(
                overview,
                onAdd = { title, extras -> scope.launch { reveal(session.addTask(listId, title, extras)) } },
                focus = focusAddBar,
                onFocused = onAddBarFocused,
            )
        },
        listState = listState,
    ) {
        if (sortBy == SortBy.MANUAL) {
            items(reorder.order(open), key = { it.id }) { task -> ReorderableTaskItem(task, overview, actions, reorder) }
        } else {
            item(key = SORT) {
                SortBar(
                    sortBy,
                    onReverse = { scope.launch { session.setSort(listId, sortBy, !pref.sortReversed) } },
                    onClear = { scope.launch { session.setSort(listId, SortBy.MANUAL) } },
                    Modifier.animateItem(),
                )
            }
            items(open, key = { it.id }) { task -> TaskItem(task, overview, actions, Modifier.animateItem()) }
        }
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
    ListDialogs(session, scope, overview, list, dialog, onClose = { dialog = null }, onMessage = actions::show)
}

/** The button with the list's menu. The items get the function that closes it. */
@Composable
private fun ListMenu(items: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(painterResource(R.drawable.minnodo_ic_more), contentDescription = stringResource(R.string.minnodo_list_options))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) { items { open = false } }
}

private const val SORT = "sort"
private const val COMPLETED = "completed"
private const val EMPTY = "empty"
