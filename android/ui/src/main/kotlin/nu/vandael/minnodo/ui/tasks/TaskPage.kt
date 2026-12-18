package nu.vandael.minnodo.ui.tasks

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.ui.R

/**
 * A page of tasks: a list or a smart list. Its name in a large bar that shrinks as the tasks
 * scroll, a backdrop behind it all, the tasks, and the bar to add a task at the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskPage(
    title: String,
    showBack: Boolean,
    onBack: () -> Unit,
    barColor: Color,
    modifier: Modifier = Modifier,
    emoji: String? = null,
    titleColor: Color = Color.Unspecified,
    backdrop: @Composable (Modifier) -> Unit = { Box(it.background(MaterialTheme.colorScheme.surface)) },
    actions: @Composable RowScope.() -> Unit = {},
    /** Adds a task with the title typed; null where no task can be added. */
    onAdd: ((String) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val direction = LocalLayoutDirection.current
    Box(modifier = modifier.fillMaxSize()) {
        backdrop(Modifier.matchParentSize())
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = Color.Transparent,
            topBar = {
                LargeTopAppBar(
                    title = {
                        Text(
                            if (emoji == null) title else "$emoji $title",
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (showBack) {
                            IconButton(onClick = onBack) {
                                Icon(painterResource(R.drawable.minnodo_ic_back), contentDescription = stringResource(R.string.minnodo_back))
                            }
                        }
                    },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = barColor),
                    scrollBehavior = scrollBehavior,
                )
            },
            bottomBar = { if (onAdd != null) AddTaskBar(onAdd) },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding =
                PaddingValues(
                    start = padding.calculateStartPadding(direction) + 12.dp,
                    end = padding.calculateEndPadding(direction) + 12.dp,
                    top = padding.calculateTopPadding() + 4.dp,
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = content,
            )
        }
    }
}

/** The heading of a part of a page that folds open and shut, with how many tasks it has. */
@Composable
internal fun SectionHeading(
    text: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(onClick = onToggle, modifier = modifier.semantics { heading() }) {
        Icon(
            painterResource(if (expanded) R.drawable.minnodo_ic_expand else R.drawable.minnodo_ic_collapsed),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Text("$text $count", modifier = Modifier.padding(start = 8.dp))
    }
}

/** What a page shows while it has no tasks. */
@Composable
internal fun EmptyState(
    @DrawableRes icon: Int,
    @StringRes title: Int,
    @StringRes text: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** A line of text under the name of a page, such as the date in My Day. */
@Composable
internal fun Subtitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.padding(start = 4.dp, bottom = 8.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
