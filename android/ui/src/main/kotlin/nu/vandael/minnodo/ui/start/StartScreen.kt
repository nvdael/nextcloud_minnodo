package nu.vandael.minnodo.ui.start

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.LocalNetwork
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.SyncStatus
import nu.vandael.minnodo.data.createGroup
import nu.vandael.minnodo.data.createList
import nu.vandael.minnodo.model.Lists
import nu.vandael.minnodo.model.Navigation
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.SmartLists
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.model.Themes
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.iconRes
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.common.nameRes
import nu.vandael.minnodo.ui.openAppSettings
import nu.vandael.minnodo.ui.theme.accent

/** What the start screen can open. */
internal sealed interface Place {
    data class OfSmartList(
        val smartList: SmartList,
    ) : Place

    data class OfList(
        val listId: String,
    ) : Place
}

/**
 * The start screen: the account with search and its menu, the state of the sync, the smart lists,
 * the default list, the user's lists and groups in their own order, and New list and New group at
 * the bottom (docs/spec.md#android-app). As the web client's components/ListNavigation.vue.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StartScreen(
    session: Session,
    overview: Overview,
    status: SyncStatus,
    /** What is open next to it, on a large screen. */
    selected: Place?,
    onOpen: (Place) -> Unit,
    onSearch: () -> Unit,
    onLogOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var collapsed by remember { mutableStateOf(CollapsedGroups.read(context)) }
    var creating by rememberSaveable { mutableStateOf<Creating?>(null) }
    val openSmartList = (selected as? Place.OfSmartList)?.smartList
    val shown =
        SmartLists.shown(
            overview.settings,
            { smartList -> if (smartList == SmartList.COMPLETED) overview.completed.isEmpty() else count(overview, smartList) == 0 },
            openSmartList,
        )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Account(session) },
                actions = {
                    IconButton(onClick = onSearch) {
                        Icon(painterResource(R.drawable.minnodo_ic_search), contentDescription = stringResource(R.string.minnodo_search))
                    }
                    AccountMenu(onLogOut)
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { creating = Creating.LIST }, modifier = Modifier.weight(1f)) {
                        Icon(painterResource(R.drawable.minnodo_ic_add), contentDescription = null)
                        Text(stringResource(R.string.minnodo_new_list), modifier = Modifier.padding(start = 8.dp).weight(1f))
                    }
                    IconButton(onClick = { creating = Creating.GROUP }) {
                        Icon(painterResource(R.drawable.minnodo_ic_new_group), contentDescription = stringResource(R.string.minnodo_new_group))
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 8.dp)) {
            item(key = "status") { SyncState(session, status) }
            for (smartList in shown) {
                item(key = smartList.name) {
                    Item(
                        label = stringResource(smartList.nameRes()),
                        icon = { Icon(painterResource(smartList.iconRes()), contentDescription = null) },
                        count = if (smartList == SmartList.COMPLETED) 0 else count(overview, smartList),
                        selected = openSmartList == smartList,
                        onClick = { onOpen(Place.OfSmartList(smartList)) },
                    )
                }
            }
            overview.defaultList?.let { list ->
                item(key = list.id) { ListItem(list, overview, selected, onOpen) }
            }
            if (overview.navigation.entries.isNotEmpty()) item(key = "divider") { HorizontalDivider(modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp)) }
            entries(overview, selected, collapsed, onOpen) { groupId ->
                val groupIds = overview.view.listGroups.keys
                collapsed = (if (groupId in collapsed) collapsed - groupId else collapsed + groupId).filterTo(HashSet()) { it in groupIds }
                CollapsedGroups.write(context, collapsed)
            }
        }
    }

    creating?.let { kind ->
        NameDialog(
            title = if (kind == Creating.LIST) R.string.minnodo_new_list else R.string.minnodo_new_group,
            onDismiss = { creating = null },
            onConfirm = { name ->
                creating = null
                scope.launch {
                    if (kind == Creating.LIST) {
                        onOpen(Place.OfList(session.createList(name)))
                    } else {
                        session.createGroup(name)
                    }
                }
            },
        )
    }
}

private enum class Creating { LIST, GROUP }

/** How many open tasks a smart list has, as the navigation shows it. */
private fun count(
    overview: Overview,
    smartList: SmartList,
): Int = when (smartList) {
    SmartList.MY_DAY -> overview.myDay.open.size
    SmartList.IMPORTANT -> overview.important.size
    SmartList.PLANNED -> overview.planned.sumOf { it.tasks.size }
    SmartList.ASSIGNED -> overview.assignedToMe.size
    SmartList.ALL -> overview.all.sumOf { it.tasks.size }
    SmartList.COMPLETED -> 0
}

private fun LazyListScope.entries(
    overview: Overview,
    selected: Place?,
    collapsed: Set<String>,
    onOpen: (Place) -> Unit,
    onToggle: (String) -> Unit,
) {
    for (entry in overview.navigation.entries) {
        when (entry) {
            is Navigation.Entry.OfList -> item(key = entry.id) { ListItem(entry.list, overview, selected, onOpen) }

            is Navigation.Entry.OfGroup -> {
                val open = entry.id !in collapsed
                item(key = entry.id) {
                    Item(
                        label = entry.group.name,
                        icon = { Icon(painterResource(R.drawable.minnodo_ic_group), contentDescription = null) },
                        count = 0,
                        selected = false,
                        onClick = { onToggle(entry.id) },
                        trailing = {
                            Icon(
                                painterResource(if (open) R.drawable.minnodo_ic_expand else R.drawable.minnodo_ic_collapsed),
                                contentDescription = stringResource(if (open) R.string.minnodo_collapse else R.string.minnodo_expand),
                            )
                        },
                    )
                }
                if (open) {
                    for (list in entry.lists) {
                        item(key = list.id) { ListItem(list, overview, selected, onOpen, indent = true) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListItem(
    list: TaskList,
    overview: Overview,
    selected: Place?,
    onOpen: (Place) -> Unit,
    indent: Boolean = false,
) {
    val name = listName(list)
    val color = if (list.isDefault) Color.Unspecified else accent(Themes.of(list.theme).accent)
    Item(
        label = name.text,
        labelColor = color,
        icon = {
            val emoji = name.emoji
            when {
                emoji != null -> Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) { Text(emoji) }
                list.isDefault -> Icon(painterResource(R.drawable.minnodo_ic_home), contentDescription = null)
                else -> Icon(painterResource(R.drawable.minnodo_ic_list), contentDescription = null, tint = color)
            }
        },
        count = overview.openCount(list.id),
        selected = (selected as? Place.OfList)?.listId == list.id,
        onClick = { onOpen(Place.OfList(list.id)) },
        indent = indent,
    )
}

@Composable
private fun Item(
    label: String,
    icon: @Composable () -> Unit,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    labelColor: Color = Color.Unspecified,
    indent: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    NavigationDrawerItem(
        label = { Text(label, color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        icon = icon,
        badge = trailing ?: { if (count > 0) Text(count.toString()) },
        selected = selected,
        onClick = onClick,
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding).padding(start = if (indent) 24.dp else 0.dp),
    )
}

@Composable
private fun Account(session: Session) {
    Column {
        Text(session.account.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            session.account.server.substringAfter("://"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AccountMenu(onLogOut: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(painterResource(R.drawable.minnodo_ic_more), contentDescription = stringResource(R.string.minnodo_more))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.minnodo_log_out)) },
            leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_log_out), contentDescription = null) },
            onClick = {
                open = false
                onLogOut()
            },
        )
    }
}

/** How the sync goes: the first sync, no connection, a server on the local network, changes not sent yet. */
@Composable
private fun SyncState(
    session: Session,
    status: SyncStatus,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // After the user said no once, Android may not ask again: then the settings are the way.
    var refused by rememberSaveable { mutableStateOf(false) }
    val localNetwork =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (allowed) scope.launch { session.sync() } else refused = true
        }
    if (status.complete && !status.localNetwork && !status.offline && status.unsent == 0) return
    Column(modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!status.complete) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.minnodo_first_sync), style = MaterialTheme.typography.bodyMedium)
        }
        if (status.localNetwork) {
            Text(stringResource(R.string.minnodo_local_network), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            if (refused) {
                TextButton(onClick = { openAppSettings(context) }) { Text(stringResource(R.string.minnodo_open_settings)) }
            } else {
                TextButton(onClick = { localNetwork.launch(LocalNetwork.PERMISSION) }) { Text(stringResource(R.string.minnodo_allow)) }
            }
        } else if (status.offline) {
            Text(stringResource(R.string.minnodo_offline), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        if (status.unsent > 0) {
            Text(
                pluralStringResource(R.plurals.minnodo_unsent, status.unsent, status.unsent),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A dialog that asks for a name: of a new list or a new group. */
@Composable
private fun NameDialog(
    @StringRes title: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(Lists.LIST_NAME_LENGTH) },
                modifier = Modifier.focusRequester(focus),
                label = { Text(stringResource(R.string.minnodo_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.minnodo_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.minnodo_cancel)) } },
    )
}
