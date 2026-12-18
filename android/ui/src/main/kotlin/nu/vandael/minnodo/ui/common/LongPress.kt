package nu.vandael.minnodo.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import sh.calvin.reorderable.ReorderableCollectionItemScope

/**
 * What happened during the last press on an item: whether the finger moved, and whether the press
 * picked the item up. It is measured apart from the item, which follows the finger once it is
 * picked up.
 */
internal class PressTravel {
    /** Whether the finger moved further than a tap may. */
    var far = false

    /** Whether a long press picked the item up or opened its menu: letting go is then no tap. */
    var pickedUp = false
}

/** Follows each press on the item in [travel], before the item itself sees it. */
private fun Modifier.followPresses(travel: PressTravel): Modifier = pointerInput(travel) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var total = Offset.Zero
        travel.far = false
        travel.pickedUp = false
        do {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            total += change.positionChangeIgnoreConsumed()
            if (total.getDistance() > viewConfiguration.touchSlop) travel.far = true
        } while (change.pressed)
    }
}

/**
 * Makes an item of a reorderable list the handle to drag it with a long press. A long press that is
 * let go without moving calls [onLongPress] instead, to open the item's menu.
 *
 * The handle keeps the functions it is first given, so they must read what is current themselves.
 *
 * @param onStarted when the item is picked up
 * @param onStopped when it is let go; whether it went to another place
 */
internal fun Modifier.longPressDragHandle(
    scope: ReorderableCollectionItemScope,
    travel: PressTravel,
    onStarted: () -> Unit,
    onStopped: () -> Boolean,
    onLongPress: () -> Unit,
): Modifier = then(
    with(scope) {
        Modifier.followPresses(travel).longPressDraggableHandle(
            onDragStarted = {
                travel.pickedUp = true
                onStarted()
            },
            onDragStopped = { if (!onStopped() && !travel.far) onLongPress() },
        )
    },
)

/**
 * Opens an item's menu with a long press, for an item that cannot be dragged.
 *
 * It keeps the function it is first given, so that must read what is current itself.
 */
internal fun Modifier.longPressMenu(
    travel: PressTravel,
    onLongPress: () -> Unit,
): Modifier = followPresses(travel).pointerInput(travel) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (awaitLongPressOrCancellation(down.id) != null) {
            travel.pickedUp = true
            onLongPress()
        }
    }
}
