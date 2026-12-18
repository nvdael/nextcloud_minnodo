package nu.vandael.minnodo.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.tasks.EmptyState
import nu.vandael.minnodo.ui.tasks.TaskActions
import nu.vandael.minnodo.ui.tasks.TaskItem

/**
 * Search: the results show while the user types, grouped by list in the order of the navigation,
 * each list in its own order (docs/spec.md#search). Completed tasks show only when the user asks
 * for them. It works without a connection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchScreen(
    overview: Overview,
    actions: TaskActions,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var showCompleted by rememberSaveable { mutableStateOf(false) }
    val results = remember(overview, query) { overview.search(query) }
    val completedCount = results.sumOf { it.completed.size }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val direction = LocalLayoutDirection.current

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.minnodo_ic_back), contentDescription = stringResource(R.string.minnodo_back))
                    }
                },
                title = {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        placeholder = { Text(stringResource(R.string.minnodo_search)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                },
                actions = {
                    if (completedCount > 0) {
                        IconToggleButton(checked = showCompleted, onCheckedChange = { showCompleted = it }) {
                            Icon(painterResource(R.drawable.minnodo_ic_completed), contentDescription = stringResource(R.string.minnodo_show_completed))
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
            PaddingValues(
                start = padding.calculateStartPadding(direction) + 12.dp,
                end = padding.calculateEndPadding(direction) + 12.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            var shown = 0
            for (result in results) {
                val tasks = if (showCompleted) result.open + result.completed else result.open
                if (tasks.isEmpty()) continue
                shown++
                item(key = "heading:${result.list.id}") {
                    val name = listName(result.list)
                    Heading(listOfNotNull(name.emoji, name.text).joinToString(" "), tasks.size)
                }
                items(tasks, key = { it.id }) { task ->
                    TaskItem(task, overview, actions, color = MaterialTheme.colorScheme.surfaceContainerLow)
                }
            }
            if (shown == 0) {
                item(key = "empty") {
                    when {
                        query.isBlank() -> EmptyState(R.drawable.minnodo_ic_search, R.string.minnodo_search_empty, R.string.minnodo_search_empty_text)
                        completedCount > 0 -> EmptyState(R.drawable.minnodo_ic_search, R.string.minnodo_search_nothing, R.string.minnodo_search_only_completed)
                        else -> EmptyState(R.drawable.minnodo_ic_search, R.string.minnodo_search_nothing, R.string.minnodo_search_other_words)
                    }
                }
            }
        }
    }
}

/** The name of a list over its tasks, and how many were found in it. */
@Composable
private fun Heading(
    name: String,
    count: Int,
) {
    Row(
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(count.toString(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
