package nu.vandael.minnodo.ui.start

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.LocalNetwork
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.SyncStatus
import nu.vandael.minnodo.data.createGroup
import nu.vandael.minnodo.data.createList
import nu.vandael.minnodo.data.moveGroup
import nu.vandael.minnodo.data.moveList
import nu.vandael.minnodo.model.ListGroup
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.SmartLists
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.model.Themes
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.PressTravel
import nu.vandael.minnodo.ui.common.iconRes
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.common.longPressDragHandle
import nu.vandael.minnodo.ui.common.longPressMenu
import nu.vandael.minnodo.ui.common.nameRes
import nu.vandael.minnodo.ui.lists.GroupMenuItems
import nu.vandael.minnodo.ui.lists.ListDialog
import nu.vandael.minnodo.ui.lists.ListDialogs
import nu.vandael.minnodo.ui.lists.ListMenuItems
import nu.vandael.minnodo.ui.lists.NameDialog
import nu.vandael.minnodo.ui.lists.RenameGroupDialog
import nu.vandael.minnodo.ui.openAppSettings
import nu.vandael.minnodo.ui.sharing.JoinDialog
import nu.vandael.minnodo.ui.theme.accent
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem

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
 * The start screen: the account with search and the settings, the state of the sync, the smart lists,
 * the default list, the user's lists and groups in their own order with a people icon by those
 * that are shared, and New list, New group and Join a list at the bottom
 * (docs/spec.md#android-app). A long press on a list or group picks it up to drag it
 * (docs/spec.md#list-groups), and opens its menu when it is let go without moving. As the web
 * client's components/ListNavigation.vue.
 *
 * @param onShare opens a list's share screen
 * @param onMessage shows a message, as when leaving a list failed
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
    onSettings: () -> Unit,
    onShare: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var collapsed by remember { mutableStateOf(CollapsedGroups.read(context)) }
    var creating by rememberSaveable { mutableStateOf<Creating?>(null) }
    var joining by rememberSaveable { mutableStateOf(false) }
    val entries = overview.navigation.entries
    val rows = remember(entries, collapsed) { NavRows.of(entries, collapsed) }
    val listState = rememberLazyListState()
    val reorder =
        rememberNavReorder(listState, rows) { row, place ->
            scope.launch {
                when (row) {
                    is NavRow.OfList -> session.moveList(row.key, place.groupId, place.index)
                    is NavRow.OfGroup -> session.moveGroup(row.key, place.index)
                }
            }
        }
    val lists = ListContext(session, scope, overview, selected, onOpen, onShare, onMessage)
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
                    IconButton(onClick = onSettings) {
                        Icon(painterResource(R.drawable.minnodo_ic_settings), contentDescription = stringResource(R.string.minnodo_settings))
                    }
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
                    IconButton(onClick = { joining = true }) {
                        Icon(painterResource(R.drawable.minnodo_ic_link), contentDescription = stringResource(R.string.minnodo_join_a_list))
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 8.dp),
        ) {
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
                item(key = list.id) { ListItem(list, lists) }
            }
            if (entries.isNotEmpty()) item(key = "divider") { HorizontalDivider(modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp)) }
            items(reorder.order(rows), key = { it.key }) { row ->
                ReorderableItem(reorder.state, key = row.key) { dragging ->
                    val drag = RowDrag(this, reorder, dragging)
                    when (row) {
                        is NavRow.OfList -> ListItem(row.list, lists, indent = row.groupId != null, drag = drag)

                        is NavRow.OfGroup ->
                            GroupItem(row.group, row.open, lists, drag) { groupId ->
                                val groupIds = overview.view.listGroups.keys
                                collapsed = (if (groupId in collapsed) collapsed - groupId else collapsed + groupId).filterTo(HashSet()) { it in groupIds }
                                CollapsedGroups.write(context, collapsed)
                            }
                    }
                }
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
    if (joining) {
        JoinDialog(
            session,
            onJoined = { listId ->
                joining = false
                onOpen(Place.OfList(listId))
            },
            onDismiss = { joining = false },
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

/** What the rows of lists need from the start screen. */
private class ListContext(
    val session: Session,
    /** Where changes run: the screen's, which outlives a row and its menu. */
    val scope: CoroutineScope,
    val overview: Overview,
    val selected: Place?,
    val onOpen: (Place) -> Unit,
    val onShare: (String) -> Unit,
    val onMessage: (String) -> Unit,
)

/** What a row needs to be dragged: the item it is in, and the screen's reordering. */
private class RowDrag(
    val scope: ReorderableCollectionItemScope,
    val reorder: NavReorder,
    val dragging: Boolean,
)

/**
 * A list: tapping opens it, and a long press opens its menu. One of the user's own lists is picked
 * up by the long press too, to drag it; let go without moving, its menu opens.
 */
@Composable
private fun ListItem(
    list: TaskList,
    lists: ListContext,
    indent: Boolean = false,
    drag: RowDrag? = null,
) {
    val overview = lists.overview
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    var dialog by rememberSaveable(list.id) { mutableStateOf<ListDialog?>(null) }
    val travel = remember { PressTravel() }
    val name = listName(list)
    val color = if (list.isDefault) Color.Unspecified else accent(Themes.of(list.theme).accent)
    val press =
        if (drag != null) {
            Modifier.longPressDragHandle(
                drag.scope,
                travel,
                onStarted = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    drag.reorder.start(list.id)
                },
                onStopped = { drag.reorder.stop(list.id) },
                onLongPress = { menuOpen = true },
            )
        } else {
            Modifier.longPressMenu(travel) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menuOpen = true
            }
        }
    val optionsLabel = stringResource(R.string.minnodo_list_options)
    Box {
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
            shared = overview.isShared(list.id),
            selected = (lists.selected as? Place.OfList)?.listId == list.id,
            // Not when a long press picked it up or opened its menu.
            onClick = { if (!travel.pickedUp) lists.onOpen(Place.OfList(list.id)) },
            indent = indent,
            lifted = drag?.dragging == true,
            modifier =
            press.semantics {
                onLongClick(optionsLabel) {
                    menuOpen = true
                    true
                }
            },
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            ListMenuItems(
                session = lists.session,
                scope = lists.scope,
                overview = overview,
                list = list,
                close = { menuOpen = false },
                onOpen = { dialog = it },
                onShare = { lists.onShare(list.id) },
                onDuplicated = { lists.onOpen(Place.OfList(it)) },
            )
        }
    }
    ListDialogs(lists.session, lists.scope, overview, list, dialog, onClose = { dialog = null }, onMessage = lists.onMessage)
}

/**
 * A group: tapping collapses or expands it, and a long press picks it up to drag it. Let go
 * without moving, its menu opens.
 */
@Composable
private fun GroupItem(
    group: ListGroup,
    open: Boolean,
    lists: ListContext,
    drag: RowDrag,
    onToggle: (String) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by rememberSaveable(group.id) { mutableStateOf(false) }
    val travel = remember { PressTravel() }
    val optionsLabel = stringResource(R.string.minnodo_group_options)
    Box {
        Item(
            label = group.name,
            icon = { Icon(painterResource(R.drawable.minnodo_ic_group), contentDescription = null) },
            count = 0,
            selected = false,
            onClick = { if (!travel.pickedUp) onToggle(group.id) },
            lifted = drag.dragging,
            trailing = {
                Icon(
                    painterResource(if (open) R.drawable.minnodo_ic_expand else R.drawable.minnodo_ic_collapsed),
                    contentDescription = stringResource(if (open) R.string.minnodo_collapse else R.string.minnodo_expand),
                )
            },
            modifier =
            Modifier
                .longPressDragHandle(
                    drag.scope,
                    travel,
                    onStarted = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        drag.reorder.start(group.id)
                    },
                    onStopped = { drag.reorder.stop(group.id) },
                    onLongPress = { menuOpen = true },
                ).semantics {
                    onLongClick(optionsLabel) {
                        menuOpen = true
                        true
                    }
                },
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            GroupMenuItems(lists.session, lists.scope, group, close = { menuOpen = false }, onRename = { renaming = true })
        }
    }
    if (renaming) RenameGroupDialog(lists.session, lists.scope, group, onClose = { renaming = false })
}

@Composable
private fun Item(
    label: String,
    icon: @Composable () -> Unit,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Whether it is a list that is shared: it then shows the people icon. */
    shared: Boolean = false,
    labelColor: Color = Color.Unspecified,
    indent: Boolean = false,
    /** Whether it is being dragged. */
    lifted: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    // A list dragged into or out of a group slides along.
    val start by animateDpAsState(if (indent) 24.dp else 0.dp, label = "indent")
    val elevation by animateDpAsState(if (lifted) 6.dp else 0.dp, label = "lift")
    NavigationDrawerItem(
        label = { Text(label, color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        icon = icon,
        badge =
        trailing ?: {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shared) Icon(painterResource(R.drawable.minnodo_ic_people), contentDescription = stringResource(R.string.minnodo_shared_list), modifier = Modifier.size(20.dp))
                if (count > 0) Text(count.toString())
            }
        },
        selected = selected,
        onClick = onClick,
        modifier =
        Modifier
            .padding(NavigationDrawerItemDefaults.ItemPadding)
            .padding(start = start)
            .shadow(elevation, CircleShape)
            .then(modifier),
        // Not see-through while it is dragged over the others.
        colors =
        if (lifted) {
            NavigationDrawerItemDefaults.colors(unselectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
        } else {
            NavigationDrawerItemDefaults.colors()
        },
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
