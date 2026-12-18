package nu.vandael.minnodo.ui.start

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Dragging the user's lists and groups on the start screen (docs/spec.md#list-groups). A long press
 * picks one up. While it is dragged the screen shows the rows of the drag (see [NavRows]); once it
 * is let go, they stay until the navigation has the move.
 */
@Stable
internal class NavReorder(
    private val onMoved: (row: NavRow, place: NavPlace) -> Unit,
) {
    lateinit var state: ReorderableLazyListState
        internal set

    /** The rows as the navigation has them. */
    internal var rows: List<NavRow> = emptyList()

    /** The rows of a drag, while it lasts and until the navigation has it; null otherwise. */
    private var dragged by mutableStateOf<List<NavRow>?>(null)

    /** The key of the row being dragged. */
    private var draggedKey by mutableStateOf<String?>(null)

    /** Where the row being dragged was. */
    private var origin: NavPlace? = null

    /** The rows to show. */
    fun order(rows: List<NavRow>): List<NavRow> = dragged ?: rows

    internal fun start(key: String) {
        val row = rows.firstOrNull { it.key == key } ?: return
        draggedKey = key
        origin = NavRows.placeOf(rows, key)
        dragged = if (row is NavRow.OfGroup) NavRows.topLevel(rows) else rows
    }

    internal fun move(
        fromKey: Any,
        toKey: Any,
    ) {
        val current = dragged ?: return
        dragged = NavRows.move(current, fromKey.toString(), toKey.toString()) ?: return
    }

    /**
     * Lets go of a row, and moves it there.
     *
     * @return whether it is in another place than before
     */
    internal fun stop(key: String): Boolean {
        draggedKey = null
        val order = dragged
        val place = order?.let { NavRows.placeOf(it, key) }
        val row = order?.firstOrNull { it.key == key }
        if (place == null || row == null || place == origin) {
            dragged = null
            return false
        }
        onMoved(row, place)
        return true
    }

    /** The navigation changed: it has the move, or something else changed it. */
    internal fun settle() {
        if (draggedKey == null) dragged = null
    }
}

/**
 * Reordering for the start screen's lists and groups, which are shown in [NavReorder.order].
 *
 * @param rows the rows as the navigation has them
 * @param onMoved moves a list or group to its place
 */
@Composable
internal fun rememberNavReorder(
    listState: LazyListState,
    rows: List<NavRow>,
    onMoved: (row: NavRow, place: NavPlace) -> Unit,
): NavReorder {
    val currentOnMoved by rememberUpdatedState(onMoved)
    val reorder = remember { NavReorder { row, place -> currentOnMoved(row, place) } }
    // Scrolls once the row comes near the bars at the top and bottom, not the edges of the screen.
    val bars = WindowInsets.systemBars.asPaddingValues()
    val state =
        rememberReorderableLazyListState(
            listState,
            scrollThresholdPadding = PaddingValues(top = bars.calculateTopPadding() + 64.dp, bottom = bars.calculateBottomPadding() + 56.dp),
        ) { from, to -> reorder.move(from.key, to.key) }
    // Before the items, which use it in this composition already.
    reorder.state = state
    SideEffect { reorder.rows = rows }
    LaunchedEffect(rows) { reorder.settle() }
    return reorder
}
