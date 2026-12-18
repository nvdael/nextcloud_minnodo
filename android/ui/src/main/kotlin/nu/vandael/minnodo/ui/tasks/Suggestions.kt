package nu.vandael.minnodo.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.dateLabel
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.common.nameRes
import java.time.Instant

/**
 * The button in My Day that opens the suggestions: tasks to add to it, in groups
 * (docs/spec.md#my-day). As the web client's components/SuggestionsPanel.vue, here in a sheet
 * from the bottom.
 */
@Composable
internal fun SuggestionsButton(
    overview: Overview,
    actions: TaskActions,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(painterResource(R.drawable.minnodo_ic_suggestions), contentDescription = stringResource(R.string.minnodo_suggestions))
    }
    if (open) SuggestionsSheet(overview, actions, onDismiss = { open = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SuggestionsSheet(
    overview: Overview,
    actions: TaskActions,
    onDismiss: () -> Unit,
) {
    // Recently added counts from now; worked out again as the tasks change.
    val groups = remember(overview) { overview.suggestions(Instant.now()) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = HEADER) {
                Column(modifier = Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.minnodo_suggestions), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    Text(stringResource(R.string.minnodo_suggestions_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            for (group in groups) {
                item(key = "heading:${group.group}") {
                    Text(
                        stringResource(group.group.nameRes()),
                        modifier = Modifier.animateItem().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(group.tasks, key = { it.id }) { task -> Suggestion(task, overview, actions, Modifier.animateItem()) }
            }
            if (groups.isEmpty()) {
                item(key = EMPTY) { EmptyState(R.drawable.minnodo_ic_suggestions, R.string.minnodo_no_suggestions, R.string.minnodo_no_suggestions_text) }
            }
        }
    }
}

/** A suggested task: its title, its list and due date, and a button that adds it to My Day. */
@Composable
private fun Suggestion(
    task: Task,
    overview: Overview,
    actions: TaskActions,
    modifier: Modifier = Modifier,
) {
    val list = overview.list(task.listId)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    ListItem(
        headlineContent = { Text(task.title) },
        modifier = modifier.padding(horizontal = 8.dp),
        supportingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (list != null) Text(listName(list).text, color = muted)
                task.dueDate?.let { due ->
                    Text(dateLabel(due, overview.today), color = if (due < overview.today) MaterialTheme.colorScheme.error else muted)
                }
            }
        },
        trailingContent = {
            IconButton(onClick = { actions.setMyDay(task.id, true) }) {
                Icon(painterResource(R.drawable.minnodo_ic_add), contentDescription = stringResource(R.string.minnodo_add_title_to_my_day, task.title))
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

private const val HEADER = "header"
private const val EMPTY = "empty"
