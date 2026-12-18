package nu.vandael.minnodo.ui.tasks

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Task
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Dragging tasks to reorder them, in a list or in My Day in its own order
 * (docs/spec.md#working-with-tasks). A long press picks a task up. While it is dragged the page
 * shows the order of the drag; once it is let go, that order stays until the view has the move.
 */
@Stable
internal class TaskReorder(
    private val onMoved: (taskId: String, index: Int) -> Unit,
) {
    lateinit var state: ReorderableLazyListState
        internal set

    /** The tasks as the view has them. */
    internal var tasks: List<Task> = emptyList()

    /** Whether starred tasks stay above the others, as the setting Move starred tasks to top does. */
    internal var starredToTop: Boolean = false

    /** The order of a drag, while it lasts and until the view has it; null otherwise. */
    private var dragged by mutableStateOf<List<Task>?>(null)

    /** The task being dragged. */
    private var draggedTask by mutableStateOf<Task?>(null)

    /** The tasks in the order to show. */
    fun order(tasks: List<Task>): List<Task> = dragged ?: tasks

    /**
     * Whether the task being dragged can go to the place of [task]: with Move starred tasks to top,
     * a task stays among those that are starred as it is, or not.
     */
    fun accepts(task: Task): Boolean {
        val moving = draggedTask ?: return true
        return !starredToTop || moving.important == task.important
    }

    internal fun start(task: Task) {
        draggedTask = task
        dragged = tasks
    }

    internal fun move(
        fromKey: Any,
        toKey: Any,
    ) {
        val current = dragged ?: return
        val from = current.indexOfFirst { it.id == fromKey }
        val to = current.indexOfFirst { it.id == toKey }
        if (from < 0 || to < 0) return
        dragged = current.toMutableList().apply { add(to, removeAt(from)) }
    }

    /**
     * Lets go of a task, and moves it there.
     *
     * @return whether it is in another place than before
     */
    internal fun stop(taskId: String): Boolean {
        draggedTask = null
        val order = dragged
        if (order == null || order.map { it.id } == tasks.map { it.id }) {
            dragged = null
            return false
        }
        // Its place among the others is its place in the new order.
        onMoved(taskId, order.indexOfFirst { it.id == taskId })
        return true
    }

    /** The view changed: it has the move, or something else changed the tasks. */
    internal fun settle() {
        if (draggedTask == null) dragged = null
    }
}

/**
 * Reordering for the tasks of a page, which are shown in [TaskReorder.order].
 *
 * @param tasks the tasks that can be dragged, in the order the view has them
 * @param onMoved moves a task to its place among the others
 */
@Composable
internal fun rememberTaskReorder(
    listState: LazyListState,
    tasks: List<Task>,
    starredToTop: Boolean,
    onMoved: (taskId: String, index: Int) -> Unit,
): TaskReorder {
    val currentOnMoved by rememberUpdatedState(onMoved)
    val reorder = remember { TaskReorder { taskId, index -> currentOnMoved(taskId, index) } }
    // Scrolls once the task comes near the bars at the top and bottom, not the edges of the screen.
    val bars = WindowInsets.systemBars.asPaddingValues()
    val state =
        rememberReorderableLazyListState(
            listState,
            scrollThresholdPadding = PaddingValues(top = bars.calculateTopPadding() + 64.dp, bottom = bars.calculateBottomPadding() + 72.dp),
        ) { from, to -> reorder.move(from.key, to.key) }
    // Before the items, which use it in this composition already.
    reorder.state = state
    SideEffect {
        reorder.tasks = tasks
        reorder.starredToTop = starredToTop
    }
    LaunchedEffect(tasks) { reorder.settle() }
    return reorder
}

/** What a task needs to be dragged: the item it is in, and the page's reordering. */
internal class TaskDrag(
    val scope: ReorderableCollectionItemScope,
    val reorder: TaskReorder,
    val dragging: Boolean,
)

/**
 * Whether the finger moved during a press on a task. It is measured apart from the task, which
 * follows the finger once it is picked up.
 */
internal class DragTravel {
    var far = false
}

/**
 * Makes a task the handle to drag it with a long press. A long press that is let go without
 * moving calls [onLongPress] instead.
 *
 * The handle keeps the functions it is first given, so [task] gives the task as it is now.
 *
 * @param onStarted when the task is picked up
 */
internal fun Modifier.taskDragHandle(
    drag: TaskDrag,
    travel: DragTravel,
    task: () -> Task,
    onStarted: () -> Unit,
    onLongPress: () -> Unit,
): Modifier = then(
    with(drag.scope) {
        Modifier
            .pointerInput(travel) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var total = Offset.Zero
                    travel.far = false
                    do {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        total += change.positionChangeIgnoreConsumed()
                        if (total.getDistance() > viewConfiguration.touchSlop) travel.far = true
                    } while (change.pressed)
                }
            }.longPressDraggableHandle(
                onDragStarted = {
                    onStarted()
                    drag.reorder.start(task())
                },
                onDragStopped = {
                    if (!drag.reorder.stop(task().id) && !travel.far) onLongPress()
                },
            )
    },
)

/** A task that can be dragged to another place, as an item of a page of tasks. */
@Composable
internal fun LazyItemScope.ReorderableTaskItem(
    task: Task,
    overview: Overview,
    actions: TaskActions,
    reorder: TaskReorder,
    color: Color = MaterialTheme.colorScheme.surface,
    showList: Boolean = false,
    hideMyDay: Boolean = false,
) {
    ReorderableItem(reorder.state, key = task.id, enabled = reorder.accepts(task)) { dragging ->
        TaskItem(
            task = task,
            overview = overview,
            actions = actions,
            color = color,
            showList = showList,
            hideMyDay = hideMyDay,
            drag = TaskDrag(this, reorder, dragging),
        )
    }
}
