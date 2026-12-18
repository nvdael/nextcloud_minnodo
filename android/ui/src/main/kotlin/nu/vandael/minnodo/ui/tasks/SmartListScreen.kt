package nu.vandael.minnodo.ui.tasks

import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import nu.vandael.minnodo.data.Session
import nu.vandael.minnodo.data.addTaskInSmartList
import nu.vandael.minnodo.data.moveInMyDay
import nu.vandael.minnodo.data.setSort
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Settings
import nu.vandael.minnodo.model.SmartLists
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.model.SortBy
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.emptyRes
import nu.vandael.minnodo.ui.common.iconRes
import nu.vandael.minnodo.ui.common.listName
import nu.vandael.minnodo.ui.common.longDateLabel
import nu.vandael.minnodo.ui.common.nameRes

/** A part of a smart list, under its own heading if it has one. */
private class Section(
    val key: String,
    val name: String?,
    val tasks: List<Task>,
    /** Whether the tasks show the name of their list. */
    val showList: Boolean,
)

/**
 * A smart list: My Day with its date, Planned in groups, All and Completed by list, the others as
 * one list (docs/spec.md#smart-lists). My Day, Important, Assigned to me and All can be sorted, and
 * in its own order the tasks of My Day can be dragged to another place. As the web client's
 * views/SmartListView.vue.
 */
@Composable
internal fun SmartListScreen(
    session: Session,
    overview: Overview,
    actions: TaskActions,
    smartList: SmartList,
    showBack: Boolean,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // The headings folded shut, and whether My Day's completed tasks are folded open; on this device only.
    var collapsed by rememberSaveable(smartList) { mutableStateOf(listOf<String>()) }
    var completedOpen by rememberSaveable(smartList) { mutableStateOf(true) }
    val sections = sections(overview, smartList)
    val completed = if (smartList == SmartList.MY_DAY) overview.myDay.completed else emptyList()
    val color = MaterialTheme.colorScheme.surfaceContainerLow
    val toggle = { key: String -> collapsed = if (key in collapsed) collapsed - key else collapsed + key }
    val orders = SmartLists.sortSettings(smartList)?.let { Settings.SORT_ORDERS.getValue(it.first) }
    val (sortBy, reversed) = overview.sortOf(smartList)
    val listState = rememberLazyListState()
    val reorder =
        rememberTaskReorder(listState, overview.myDay.open, overview.settings.starredToTop) { taskId, index ->
            scope.launch { session.moveInMyDay(taskId, index) }
        }
    val canReorder = smartList == SmartList.MY_DAY && sortBy == SortBy.MANUAL

    TaskPage(
        title = stringResource(smartList.nameRes()),
        showBack = showBack,
        onBack = onBack,
        barColor = MaterialTheme.colorScheme.surfaceContainer,
        actions = {
            if (orders != null) SortMenu(orders, sortBy) { scope.launch { session.setSort(smartList, it) } }
        },
        onAdd = if (smartList == SmartList.COMPLETED) null else { title -> scope.launch { session.addTaskInSmartList(smartList, title) } },
        listState = listState,
    ) {
        if (smartList == SmartList.MY_DAY) item(key = DATE) { Subtitle(longDateLabel(overview.today)) }
        if (sortBy != SortBy.MANUAL) {
            item(key = SORT) {
                SortBar(
                    sortBy,
                    onReverse = { scope.launch { session.setSort(smartList, sortBy, !reversed) } },
                    onClear = { scope.launch { session.setSort(smartList, SortBy.MANUAL) } },
                    Modifier.animateItem(),
                    color,
                )
            }
        }
        for (section in sections) {
            if (section.name != null) {
                item(key = "heading:${section.key}") {
                    SectionHeading(section.name, section.tasks.size, section.key !in collapsed, { toggle(section.key) }, Modifier.animateItem())
                }
            }
            if (section.key !in collapsed && canReorder) {
                items(reorder.order(section.tasks), key = { it.id }) { task ->
                    ReorderableTaskItem(task, overview, actions, reorder, color, section.showList, hideMyDay = true)
                }
            } else if (section.key !in collapsed) {
                items(section.tasks, key = { it.id }) { task ->
                    TaskItem(task, overview, actions, Modifier.animateItem(), color, section.showList, hideMyDay = smartList == SmartList.MY_DAY)
                }
            }
        }
        if (completed.isNotEmpty()) {
            item(key = COMPLETED) {
                SectionHeading(stringResource(R.string.minnodo_completed), completed.size, completedOpen, { completedOpen = !completedOpen }, Modifier.animateItem())
            }
            if (completedOpen) {
                items(completed, key = { it.id }) { task ->
                    TaskItem(task, overview, actions, Modifier.animateItem(), color, showList = true, hideMyDay = true)
                }
            }
        }
        if (sections.all { it.tasks.isEmpty() } && completed.isEmpty()) {
            val (title, text) = smartList.emptyRes()
            item(key = EMPTY) { EmptyState(smartList.iconRes(), title, text) }
        }
    }
}

@Composable
private fun sections(
    overview: Overview,
    smartList: SmartList,
): List<Section> = when (smartList) {
    SmartList.MY_DAY -> listOf(Section(smartList.name, null, overview.myDay.open, showList = true))
    SmartList.IMPORTANT -> listOf(Section(smartList.name, null, overview.important, showList = true))
    SmartList.ASSIGNED -> listOf(Section(smartList.name, null, overview.assignedToMe, showList = true))
    SmartList.PLANNED -> overview.planned.map { Section(it.group.name, stringResource(it.group.nameRes()), it.tasks, showList = true) }
    SmartList.ALL -> overview.all.map { Section(it.group.id, listName(it.group).let { name -> listOfNotNull(name.emoji, name.text).joinToString(" ") }, it.tasks, showList = false) }
    SmartList.COMPLETED -> overview.completed.map { Section(it.group.id, listName(it.group).let { name -> listOfNotNull(name.emoji, name.text).joinToString(" ") }, it.tasks, showList = false) }
}

private const val DATE = "date"
private const val SORT = "sort"
private const val COMPLETED = "completed"
private const val EMPTY = "empty"
