package nu.vandael.minnodo.ui.lists

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.deleteList
import nu.vandael.minnodo.data.duplicateList
import nu.vandael.minnodo.data.leaveList
import nu.vandael.minnodo.data.renameGroup
import nu.vandael.minnodo.data.renameList
import nu.vandael.minnodo.data.setListGroup
import nu.vandael.minnodo.data.setShowCompleted
import nu.vandael.minnodo.data.setTheme
import nu.vandael.minnodo.data.ungroup
import nu.vandael.minnodo.model.ListGroup
import nu.vandael.minnodo.model.Navigation
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.sharing.rememberShareErrors
import nu.vandael.minnodo.ui.tasks.MenuItem
import java.io.IOException

/** What a list's menu opens. */
internal enum class ListDialog { RENAME, THEME, DELETE, LEAVE, PRINT }

/**
 * The items of a list's menu, on its screen and on the start screen (docs/spec.md#your-own-lists):
 * sharing it, what the user can do with the list, its group, and deleting or leaving it. Only the
 * owner renames and deletes a list and changes its theme; a member leaves it instead
 * (docs/spec.md#what-members-can-do). The default list cannot be shared, renamed, deleted or put
 * in a group. As the menus of the web client's views/ListView.vue and
 * components/NavigationListItem.vue.
 *
 * @param scope where the changes run: not the menu's own, which goes when the menu closes
 * @param close closes the menu, before an item acts
 * @param onOpen opens a dialog for the list
 * @param onShare opens the list's share screen
 * @param onDuplicated opens the copy of the list
 * @param onScreen whether the list is open: then the menu also has its theme, printing, and
 *   showing its completed tasks
 */
@Composable
internal fun ListMenuItems(
    session: Session,
    scope: CoroutineScope,
    overview: Overview,
    list: TaskList,
    close: () -> Unit,
    onOpen: (ListDialog) -> Unit,
    onShare: () -> Unit,
    onDuplicated: (String) -> Unit,
    onScreen: Boolean = false,
    showCompleted: Boolean = false,
) {
    val owner = overview.isOwner(list.id)
    val copyName = stringResource(R.string.minnodo_list_copy, if (list.isDefault) stringResource(R.string.minnodo_list_default) else list.name)

    fun item(action: () -> Unit): () -> Unit = {
        close()
        action()
    }

    if (!list.isDefault) MenuItem(R.string.minnodo_share_list, R.drawable.minnodo_ic_add_people, onClick = item(onShare))
    if (owner && !list.isDefault) MenuItem(R.string.minnodo_rename_list, R.drawable.minnodo_ic_rename, onClick = item { onOpen(ListDialog.RENAME) })
    if (onScreen && owner) MenuItem(R.string.minnodo_change_theme, R.drawable.minnodo_ic_theme, onClick = item { onOpen(ListDialog.THEME) })
    MenuItem(
        R.string.minnodo_duplicate_list,
        R.drawable.minnodo_ic_copy,
        onClick = item { scope.launch { session.duplicateList(list.id, copyName)?.let(onDuplicated) } },
    )
    if (onScreen) {
        MenuItem(R.string.minnodo_print_list, R.drawable.minnodo_ic_print, onClick = item { onOpen(ListDialog.PRINT) })
        MenuItem(
            if (showCompleted) R.string.minnodo_hide_completed else R.string.minnodo_show_completed,
            R.drawable.minnodo_ic_completed,
            onClick = item { scope.launch { session.setShowCompleted(list.id, !showCompleted) } },
        )
    }
    val groups = groupsOf(overview)
    if (groups.isNotEmpty() && !list.isDefault) {
        HorizontalDivider()
        Text(
            stringResource(R.string.minnodo_group),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { heading() },
        )
        val current = overview.groupOf(list.id)?.id
        val choose = { groupId: String? -> item { if (groupId != current) scope.launch { session.setListGroup(list.id, groupId) } } }
        GroupChoice(stringResource(R.string.minnodo_no_group), current == null, choose(null))
        for (group in groups) GroupChoice(group.name, current == group.id, choose(group.id))
    }
    if (owner && !list.isDefault) {
        HorizontalDivider()
        MenuItem(
            R.string.minnodo_delete_list,
            R.drawable.minnodo_ic_delete,
            onClick = item { if (overview.settings.confirmDelete) onOpen(ListDialog.DELETE) else scope.launch { session.deleteList(list.id) } },
        )
    } else if (!list.isDefault) {
        HorizontalDivider()
        MenuItem(R.string.minnodo_leave_list, R.drawable.minnodo_ic_leave, onClick = item { onOpen(ListDialog.LEAVE) })
    }
}

/** The groups a list can be put in, in the order of the navigation. */
private fun groupsOf(overview: Overview): List<ListGroup> = overview.navigation.entries.filterIsInstance<Navigation.Entry.OfGroup>().map { it.group }

@Composable
private fun GroupChoice(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_group), contentDescription = null) },
        trailingIcon = if (selected) {
            { Icon(painterResource(R.drawable.minnodo_ic_check), contentDescription = null) }
        } else {
            null
        },
        onClick = onClick,
    )
}

/**
 * The dialog that a list's menu opened, if any: a new name, the theme, whether to delete or leave
 * it, or printing.
 *
 * @param scope where the changes run
 * @param onMessage shows a message, as when leaving the list failed
 */
@Composable
internal fun ListDialogs(
    session: Session,
    scope: CoroutineScope,
    overview: Overview,
    list: TaskList,
    dialog: ListDialog?,
    onClose: () -> Unit,
    onMessage: (String) -> Unit,
) {
    when (dialog) {
        ListDialog.RENAME ->
            NameDialog(
                title = R.string.minnodo_rename_list,
                initial = list.name,
                confirm = R.string.minnodo_save,
                onDismiss = onClose,
                onConfirm = { name ->
                    onClose()
                    scope.launch { session.renameList(list.id, name) }
                },
            )

        ListDialog.THEME -> ThemeSheet(list.theme, onPick = { theme -> scope.launch { session.setTheme(list.id, theme) } }, onDismiss = onClose)

        ListDialog.DELETE ->
            ConfirmDialog(
                title = stringResource(R.string.minnodo_delete_list),
                message = stringResource(R.string.minnodo_delete_list_message, list.name),
                confirm = stringResource(R.string.minnodo_delete_list),
                onConfirm = {
                    onClose()
                    scope.launch { session.deleteList(list.id) }
                },
                onDismiss = onClose,
            )

        ListDialog.LEAVE -> {
            val errors = rememberShareErrors()
            ConfirmDialog(
                title = stringResource(R.string.minnodo_leave_list),
                message = stringResource(R.string.minnodo_leave_list_message, list.name),
                confirm = stringResource(R.string.minnodo_leave_list),
                onConfirm = {
                    onClose()
                    scope.launch {
                        try {
                            session.leaveList(list.id)
                        } catch (e: IOException) {
                            onMessage(errors.of(e))
                        }
                    }
                },
                onDismiss = onClose,
            )
        }

        ListDialog.PRINT -> PrintList(overview, list.id, onStarted = onClose)

        null -> Unit
    }
}

/**
 * The items of a group's menu on the start screen: a new name, and *Ungroup lists*, which keeps
 * its lists where the group was (docs/spec.md#list-groups). As the group menu of the web client's
 * components/ListNavigation.vue.
 */
@Composable
internal fun GroupMenuItems(
    session: Session,
    scope: CoroutineScope,
    group: ListGroup,
    close: () -> Unit,
    onRename: () -> Unit,
) {
    MenuItem(R.string.minnodo_rename_group, R.drawable.minnodo_ic_rename) {
        close()
        onRename()
    }
    MenuItem(R.string.minnodo_ungroup, R.drawable.minnodo_ic_ungroup) {
        close()
        scope.launch { session.ungroup(group.id) }
    }
}

/** Asks for a group's new name. */
@Composable
internal fun RenameGroupDialog(
    session: Session,
    scope: CoroutineScope,
    group: ListGroup,
    onClose: () -> Unit,
) {
    NameDialog(
        title = R.string.minnodo_rename_group,
        initial = group.name,
        confirm = R.string.minnodo_save,
        onDismiss = onClose,
        onConfirm = { name ->
            onClose()
            scope.launch { session.renameGroup(group.id, name) }
        },
    )
}
