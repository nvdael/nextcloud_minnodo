package nu.vandael.minnodo.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import nu.vandael.minnodo.data.Problem
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.ui.Destination
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.background.Alarms
import nu.vandael.minnodo.ui.background.AskForReminders
import nu.vandael.minnodo.ui.search.SearchScreen
import nu.vandael.minnodo.ui.settings.LicensesScreen
import nu.vandael.minnodo.ui.settings.SettingsScreen
import nu.vandael.minnodo.ui.settings.licensesResource
import nu.vandael.minnodo.ui.sharing.ShareScreen
import nu.vandael.minnodo.ui.start.Place
import nu.vandael.minnodo.ui.start.StartScreen
import nu.vandael.minnodo.ui.tasks.ListScreen
import nu.vandael.minnodo.ui.tasks.SmartListScreen
import nu.vandael.minnodo.ui.tasks.TaskActions
import nu.vandael.minnodo.ui.tasks.TaskScreen
import nu.vandael.minnodo.ui.tasks.fileProblemMessage

/** The screens, as entries of the back stack. */
@Serializable
internal data object StartKey : NavKey

@Serializable
internal data class ListKey(
    val listId: String,
) : NavKey

@Serializable
internal data class SmartListKey(
    val smartList: SmartList,
) : NavKey

@Serializable
internal data object SearchKey : NavKey

@Serializable
internal data class TaskKey(
    val taskId: String,
) : NavKey

@Serializable
internal data object SettingsKey : NavKey

@Serializable
internal data object LicensesKey : NavKey

@Serializable
internal data class ShareKey(
    val listId: String,
) : NavKey

/** Room above the bar at the bottom of a screen, for a message. */
private val BOTTOM_BAR_HEIGHT = 72.dp

/**
 * The app once logged in: the start screen, the list, smart list, search or settings it opens, and
 * the task, share screen or licences opened there. On a large screen they show side by side, the
 * start screen on the left, or the list on the left of its task (docs/android.md#screens).
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun MainScreen(
    session: Session,
    onLogOut: () -> Unit,
    destination: MutableStateFlow<Destination?> = MutableStateFlow(null),
) {
    val overview by session.overview.collectAsStateWithLifecycle()
    val status by session.status.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(StartKey)
    val directive = withoutAutoFocus(calculatePaneScaffoldDirective(currentWindowAdaptiveInfo()))
    val twoPanes = directive.maxHorizontalPartitions > 1
    val strategy = rememberListDetailSceneStrategy<NavKey>(directive = directive)
    val snackbar = remember { SnackbarHostState() }
    val rejected = stringResource(R.string.minnodo_rejected)
    LaunchedEffect(session) {
        session.problems.collect { if (it == Problem.REJECTED) snackbar.showSnackbar(rejected) }
    }
    val context = LocalContext.current
    LaunchedEffect(session, context) {
        session.refusedFiles.collect { snackbar.showSnackbar(fileProblemMessage(context, it.name, it.problem, session.maxAttachmentSize)) }
    }

    // What the start screen opens replaces what it opened before.
    val open = { key: NavKey ->
        backStack.retainAll { it == StartKey }
        backStack.add(key)
    }
    // A task opens on top of what it was opened from, in place of another task.
    val openTask: (String) -> Unit = { taskId ->
        backStack.removeAll { it is TaskKey }
        backStack.add(TaskKey(taskId))
    }
    // A list's share screen opens on top of the list, which the start screen's menu opens first.
    val openShare: (String) -> Unit = { listId ->
        if (ListKey(listId) !in backStack) open(ListKey(listId))
        backStack.removeAll { it is TaskKey || it is ShareKey }
        backStack.add(ShareKey(listId))
    }
    // Closes a screen and what it opened, if it is still open: a list that is gone closes with its task.
    val close = { key: NavKey ->
        val index = backStack.indexOf(key)
        if (index >= 0) while (backStack.size > index) backStack.removeAt(backStack.lastIndex)
    }
    val scope = rememberCoroutineScope()
    val licenses = remember(context) { licensesResource(context) }
    val deleted = stringResource(R.string.minnodo_task_deleted)
    val undo = stringResource(R.string.minnodo_undo)
    val actions =
        remember(session, deleted, undo) {
            TaskActions(session, scope, snackbar, deleted, undo, openList = { open(ListKey(it)) }, openTask = openTask)
        }
    val selected =
        when (val key = backStack.lastOrNull { it !is TaskKey }) {
            is ListKey -> Place.OfList(key.listId)
            is SmartListKey -> Place.OfSmartList(key.smartList)
            else -> null
        }

    // What a notification, the widget or a shortcut opened the app for, once the data is read.
    val pending by destination.collectAsStateWithLifecycle()
    // The list whose bar to add a task is to get the focus, as for the widget's "+".
    var adding by remember { mutableStateOf<NavKey?>(null) }
    LaunchedEffect(pending, status, overview) {
        val target = pending ?: return@LaunchedEffect
        if (!status.loaded) return@LaunchedEffect
        val found =
            when (target) {
                is Destination.OfTask -> {
                    val task = overview.task(target.taskId)
                    if (task != null) {
                        open(ListKey(task.listId))
                        openTask(task.id)
                    }
                    task != null
                }

                is Destination.OfList -> {
                    val found = overview.list(target.listId) != null
                    if (found) {
                        open(ListKey(target.listId))
                        if (target.adding) adding = ListKey(target.listId)
                    }
                    found
                }

                is Destination.OfSmartList -> {
                    open(SmartListKey(target.smartList))
                    if (target.adding) adding = SmartListKey(target.smartList)
                    true
                }
            }
        // What is not there yet may come with the first sync, as after logging in. Once that has gone
        // through and the overview shows what it brought, or without a connection, it is not coming.
        val settled = (status.complete && overview.view === session.view.value) || status.offline
        if (found || settled) destination.value = null
    }
    val now = System.currentTimeMillis()
    val hasReminder =
        overview.view.taskPrefs.values.any { pref ->
            val at = pref.reminderAt?.let(Alarms::millisOf)
            at != null && at > now && overview.view.tasks[pref.taskId]?.completedAt == null
        }
    val inSharedList = selected is Place.OfList && overview.isShared(selected.listId)
    AskForReminders(wanted = hasReminder || inSharedList, hasReminder = hasReminder)

    Box(modifier = Modifier.fillMaxSize()) {
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.removeLastOrNull() },
            sceneStrategies = listOf(strategy),
            entryProvider =
            entryProvider {
                entry<StartKey>(metadata = ListDetailSceneStrategy.listPane(detailPlaceholder = { Placeholder() })) {
                    StartScreen(
                        session = session,
                        overview = overview,
                        status = status,
                        selected = if (twoPanes) selected else null,
                        onOpen = { place ->
                            open(
                                when (place) {
                                    is Place.OfList -> ListKey(place.listId)
                                    is Place.OfSmartList -> SmartListKey(place.smartList)
                                },
                            )
                        },
                        onSearch = { open(SearchKey) },
                        onSettings = { open(SettingsKey) },
                        onShare = openShare,
                        onMessage = actions::show,
                    )
                }
                entry<ListKey>(metadata = ListDetailSceneStrategy.detailPane()) { key ->
                    ListScreen(
                        session,
                        overview,
                        actions,
                        key.listId,
                        showBack = !twoPanes,
                        onBack = { close(key) },
                        onShare = { openShare(key.listId) },
                        focusAddBar = adding == key,
                        onAddBarFocused = { adding = null },
                    )
                }
                entry<SmartListKey>(metadata = ListDetailSceneStrategy.detailPane()) { key ->
                    SmartListScreen(
                        session,
                        overview,
                        actions,
                        key.smartList,
                        showBack = !twoPanes,
                        onBack = { close(key) },
                        focusAddBar = adding == key,
                        onAddBarFocused = { adding = null },
                    )
                }
                entry<SearchKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                    SearchScreen(overview, actions, onBack = { close(SearchKey) })
                }
                entry<SettingsKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                    SettingsScreen(
                        session,
                        overview,
                        actions,
                        onBack = { close(SettingsKey) },
                        onLicenses = if (licenses != 0) ({ backStack.add(LicensesKey) }) else null,
                        onLogOut = onLogOut,
                    )
                }
                entry<TaskKey>(metadata = ListDetailSceneStrategy.extraPane()) { key ->
                    TaskScreen(session, overview, actions, key.taskId, onClose = { close(key) })
                }
                entry<ShareKey>(metadata = ListDetailSceneStrategy.extraPane()) { key ->
                    ShareScreen(session, overview, key.listId, onBack = { close(key) }, onMessage = actions::show)
                }
                entry<LicensesKey>(metadata = ListDetailSceneStrategy.extraPane()) {
                    LicensesScreen(licenses, onBack = { close(LicensesKey) })
                }
            },
        )
        SnackbarHost(
            snackbar,
            modifier =
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(bottom = BOTTOM_BAR_HEIGHT),
        )
    }
}

/**
 * The panes as [directive] lays them out, without moving the focus to a pane that comes into view,
 * as on a phone. By touch Material 3 Adaptive would put it in the pane's first text field, which
 * opens the keyboard as if the user meant to type there: in the bar to add a task, or in a task's
 * title. Not for a keyboard only either, since the directive's equals() leaves the focus out: a
 * remembered strategy would keep the input mode it started with.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private fun withoutAutoFocus(directive: PaneScaffoldDirective) = // Built anew, since copy() turns the focus back on.
    PaneScaffoldDirective(
        maxHorizontalPartitions = directive.maxHorizontalPartitions,
        horizontalPartitionSpacerSize = directive.horizontalPartitionSpacerSize,
        maxVerticalPartitions = directive.maxVerticalPartitions,
        verticalPartitionSpacerSize = directive.verticalPartitionSpacerSize,
        defaultPanePreferredWidth = directive.defaultPanePreferredWidth,
        defaultPanePreferredHeight = directive.defaultPanePreferredHeight,
        excludedBounds = directive.excludedBounds,
        shouldAutoFocusCurrentDestination = false,
    )

/** The right side of a large screen, while nothing is open there. */
@Composable
private fun Placeholder() {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Icon(painterResource(R.drawable.minnodo_ic_list), contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.minnodo_choose_list), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
