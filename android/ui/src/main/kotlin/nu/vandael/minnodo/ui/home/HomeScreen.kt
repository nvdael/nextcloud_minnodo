package nu.vandael.minnodo.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import nu.vandael.minnodo.data.LocalNetwork
import nu.vandael.minnodo.data.Problem
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.model.Mutation
import nu.vandael.minnodo.model.Search
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.model.View
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.openAppSettings
import java.text.Collator

/**
 * A temporary start screen, until the real screens come: the account, the lists with their open
 * tasks, and search, where a task can be starred. See docs/android.md#screens.
 */
@Composable
internal fun HomeScreen(
    session: Session,
    onLogOut: () -> Unit,
) {
    val view by session.view.collectAsStateWithLifecycle()
    val status by session.status.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    val rejected = stringResource(R.string.minnodo_rejected)
    LaunchedEffect(session) {
        session.problems.collect { if (it == Problem.REJECTED) snackbar.showSnackbar(rejected) }
    }
    val defaultName = stringResource(R.string.minnodo_list_default)
    val lists = remember(view) { sortedLists(view) }
    val found = remember(view, query) { Search.find(view, query) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // After the user said no once, Android may not ask again: then the settings are the way.
    var refused by rememberSaveable { mutableStateOf(false) }
    val localNetwork =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (allowed) scope.launch { session.sync() } else refused = true
        }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(session.account.displayName, style = MaterialTheme.typography.titleLarge)
                        Text(
                            session.account.server.substringAfter("://"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onLogOut) { Text(stringResource(R.string.minnodo_log_out)) }
                }
            }
            item {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!status.complete) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.minnodo_first_sync))
                    }
                    if (status.localNetwork) {
                        Text(stringResource(R.string.minnodo_local_network), color = MaterialTheme.colorScheme.error)
                        if (refused) {
                            TextButton(onClick = { openAppSettings(context) }) { Text(stringResource(R.string.minnodo_open_settings)) }
                        } else {
                            TextButton(onClick = { localNetwork.launch(LocalNetwork.PERMISSION) }) { Text(stringResource(R.string.minnodo_allow)) }
                        }
                    } else if (status.offline) {
                        Text(stringResource(R.string.minnodo_offline), color = MaterialTheme.colorScheme.error)
                    }
                    if (status.unsent > 0) {
                        Text(
                            pluralStringResource(R.plurals.minnodo_unsent, status.unsent, status.unsent),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.minnodo_search)) },
                        leadingIcon = { Icon(painterResource(R.drawable.minnodo_ic_search), contentDescription = null) },
                        singleLine = true,
                    )
                }
            }
            if (query.isBlank()) {
                item { Heading(stringResource(R.string.minnodo_lists)) }
                items(lists, key = { it.id }) { list ->
                    ListItem(trailingContent = { Text(view.openCount(list.id).toString()) }) {
                        Text(list.displayName(defaultName), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else if (found.isEmpty()) {
                item { Heading(stringResource(R.string.minnodo_search_nothing)) }
            } else {
                for (list in lists) {
                    val tasks = found[list.id] ?: continue
                    item(key = "heading-${list.id}") {
                        HorizontalDivider()
                        Heading(list.displayName(defaultName))
                    }
                    items(tasks, key = { it.id }) { task -> TaskRow(task, onStar = { session.star(task) }) }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun TaskRow(
    task: Task,
    onStar: () -> Unit,
) {
    ListItem(
        trailingContent = {
            IconToggleButton(checked = task.important, onCheckedChange = { onStar() }) {
                Icon(
                    painterResource(if (task.important) R.drawable.minnodo_ic_star else R.drawable.minnodo_ic_star_outline),
                    contentDescription = stringResource(R.string.minnodo_important),
                )
            }
        },
    ) {
        Text(task.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Stars a task, or takes its star away. */
private fun Session.star(task: Task) {
    mutate("task", Mutation.UPSERT, task.id, buildJsonObject { put("important", !task.important) })
}

/** The lists: the default list first, then by name. */
private fun sortedLists(view: View): List<TaskList> {
    val collator = Collator.getInstance()
    return view.lists.values.sortedWith(compareBy<TaskList> { !it.isDefault }.then { a, b -> collator.compare(a.name, b.name) })
}

private fun TaskList.displayName(defaultName: String) = if (isDefault) defaultName else name

private fun View.openCount(listId: String) = tasks.values.count { it.listId == listId && it.completedAt == null }
