package nu.vandael.minnodo.ui.tasks

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shows a task just added: once it is on the page, the page scrolls as little as it takes to show
 * it whole. A new task goes at the bottom of a list, which can be below what the screen shows, or
 * at the top with the setting Add new tasks on top.
 *
 * @param indexOf the index of a task among the page's items, or null where the page does not show
 *   it, such as in a part folded shut
 * @return the function to call with the new task's ID
 */
@Composable
internal fun rememberRevealTask(
    listState: LazyListState,
    indexOf: (String) -> Int?,
): suspend (String) -> Unit {
    val latest by rememberUpdatedState(indexOf)
    return remember(listState) {
        { taskId ->
            val index = withTimeoutOrNull(REVEAL_WAIT_MILLIS) { snapshotFlow { latest(taskId) }.filterNotNull().first() }
            if (index != null) {
                // Lets the page lay out the task before it measures where it is.
                withFrameNanos {}
                listState.reveal(index)
            }
        }
    }
}

/**
 * Scrolls as little as it takes to show the item at [index] whole between the bars: to the top of
 * the page when it is above what the page shows, to the bottom when it is below.
 */
internal suspend fun LazyListState.reveal(index: Int) {
    val shown = layoutInfo.visibleItemsInfo
    if (shown.none { it.index == index }) {
        val first = shown.firstOrNull()?.index ?: 0
        if (index < first) {
            animateScrollToItem(index)
        } else {
            // Its height is not known before it is laid out: the last item's is a first guess.
            val end = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
            animateScrollToItem(index, -(end - (shown.lastOrNull()?.size ?: 0)).coerceAtLeast(0))
        }
    }
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val end = info.viewportEndOffset - info.afterContentPadding
    val by =
        when {
            item.offset < 0 -> item.offset
            item.offset + item.size > end -> minOf(item.offset, item.offset + item.size - end)
            else -> 0
        }
    if (by != 0) animateScrollBy(by.toFloat())
}

/** How long a page waits for a task just added to show, before it leaves the scrolling be. */
private const val REVEAL_WAIT_MILLIS = 2_000L
