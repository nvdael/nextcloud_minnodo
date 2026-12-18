package nu.vandael.minnodo.ui.tasks

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.data.addStep
import nu.vandael.minnodo.data.deleteStep
import nu.vandael.minnodo.data.promoteStep
import nu.vandael.minnodo.data.renameStep
import nu.vandael.minnodo.data.setStepDone
import nu.vandael.minnodo.model.Lists
import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.Step
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.lists.ConfirmDialog
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

/*
 * The steps of a task on its screen, with the field to add the next one below them
 * (docs/spec.md#steps). As the web client's components/StepList.vue and StepItem.vue.
 */

/** Where the steps start, so that the field to add one lines up with their checkboxes. */
private val STEP_INDENT = 52.dp

/**
 * Dragging steps by their handles to reorder them. While a step is dragged the screen shows the
 * order of the drag; once it is let go, that order stays until the view has the move.
 */
@Stable
internal class StepReorder(
    private val onMoved: (stepId: String, index: Int) -> Unit,
) {
    lateinit var state: ReorderableLazyListState
        internal set

    /** The steps as the view has them. */
    internal var steps: List<Step> = emptyList()

    /** The order of a drag, while it lasts and until the view has it; null otherwise. */
    private var dragged by mutableStateOf<List<Step>?>(null)
    private var dragging = false

    /** The steps in the order to show. */
    fun order(steps: List<Step>): List<Step> = dragged ?: steps

    internal fun start() {
        dragging = true
        dragged = steps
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

    /** Lets go of a step, and moves it to its place among the others, if that changed. */
    internal fun stop(stepId: String) {
        dragging = false
        val order = dragged ?: return
        if (order.map { it.id } == steps.map { it.id }) {
            dragged = null
            return
        }
        onMoved(stepId, order.indexOfFirst { it.id == stepId })
    }

    /** The view changed: it has the move, or something else changed the steps. */
    internal fun settle() {
        if (!dragging) dragged = null
    }
}

/**
 * Reordering for the steps of a task, which are shown in [StepReorder.order].
 *
 * @param steps the steps in the order the view has them
 * @param onMoved moves a step to its place among the others
 */
@Composable
internal fun rememberStepReorder(
    listState: LazyListState,
    steps: List<Step>,
    onMoved: (stepId: String, index: Int) -> Unit,
): StepReorder {
    val currentOnMoved by rememberUpdatedState(onMoved)
    val reorder = remember { StepReorder { stepId, index -> currentOnMoved(stepId, index) } }
    // The list lies between the bars, so its own edges are where scrolling starts.
    reorder.state = rememberReorderableLazyListState(listState) { from, to -> reorder.move(from.key, to.key) }
    SideEffect { reorder.steps = steps }
    LaunchedEffect(steps) { reorder.settle() }
    return reorder
}

/**
 * One step: drag it by its handle, tick it, change its title in place, or use its menu to promote
 * it to a task or delete it. Only the handle drags, so that the title can still be edited and
 * selected. Deleting asks first when the setting Confirm before deleting is on.
 */
@Composable
internal fun LazyItemScope.StepItem(
    step: Step,
    overview: Overview,
    actions: TaskActions,
    reorder: StepReorder,
) {
    ReorderableItem(reorder.state, key = step.id) { dragging ->
        val haptics = LocalHapticFeedback.current
        val elevation by animateDpAsState(if (dragging) 6.dp else 0.dp, label = "lift")
        var menuOpen by remember { mutableStateOf(false) }
        var confirming by remember { mutableStateOf(false) }
        val markLabel = stringResource(if (step.done) R.string.minnodo_mark_not_completed else R.string.minnodo_mark_completed)
        val colors = MaterialTheme.colorScheme
        Surface(shadowElevation = elevation, color = if (dragging) colors.surfaceContainerHigh else colors.surface) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.minnodo_ic_drag),
                    contentDescription = stringResource(R.string.minnodo_drag_to_move),
                    modifier =
                    Modifier
                        .draggableHandle(
                            onDragStarted = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                reorder.start()
                            },
                            onDragStopped = { reorder.stop(step.id) },
                        ).size(48.dp)
                        .padding(12.dp),
                    tint = colors.onSurfaceVariant,
                )
                Checkbox(
                    checked = step.done,
                    onCheckedChange = { done -> actions.change { setStepDone(step.id, done) } },
                    modifier = Modifier.semantics { contentDescription = markLabel },
                )
                EditableText(
                    value = step.title,
                    onSave = { title -> actions.change { renameStep(step.id, title) } },
                    maxLength = Lists.STEP_TITLE_LENGTH,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                    struck = step.done,
                )
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(painterResource(R.drawable.minnodo_ic_more), contentDescription = stringResource(R.string.minnodo_step_options))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        MenuItem(R.string.minnodo_promote_to_task, R.drawable.minnodo_ic_promote) {
                            menuOpen = false
                            actions.change { promoteStep(step.id) }
                        }
                        MenuItem(R.string.minnodo_delete_step, R.drawable.minnodo_ic_delete) {
                            menuOpen = false
                            if (overview.settings.confirmDelete) confirming = true else actions.change { deleteStep(step.id) }
                        }
                    }
                }
            }
        }
        if (confirming) {
            ConfirmDialog(
                title = stringResource(R.string.minnodo_delete_step),
                message = stringResource(R.string.minnodo_delete_task_message, step.title),
                confirm = stringResource(R.string.minnodo_delete_step),
                onConfirm = {
                    confirming = false
                    actions.change { deleteStep(step.id) }
                },
                onDismiss = { confirming = false },
            )
        }
    }
}

/**
 * The field to add a step at the bottom. Done adds it and leaves the field ready for the next one.
 * A task with the most steps says so instead.
 *
 * @param count how many steps the task has
 */
@Composable
internal fun AddStep(
    taskId: String,
    count: Int,
    actions: TaskActions,
) {
    if (count >= Lists.STEPS_PER_TASK) {
        Text(
            pluralStringResource(R.plurals.minnodo_steps_full, Lists.STEPS_PER_TASK, Lists.STEPS_PER_TASK),
            modifier = Modifier.padding(start = STEP_INDENT + 48.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    var text by rememberSaveable(taskId) { mutableStateOf("") }
    val placeholder = stringResource(if (count == 0) R.string.minnodo_add_step else R.string.minnodo_next_step)
    val add = {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) actions.change { addStep(taskId, trimmed) }
        text = ""
    }
    val colors = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth().padding(start = STEP_INDENT, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.minnodo_ic_add), contentDescription = null, modifier = Modifier.size(48.dp).padding(12.dp), tint = colors.primary)
        BasicTextField(
            value = text,
            onValueChange = { typed -> text = typed.replace('\n', ' ').take(Lists.STEP_TITLE_LENGTH) },
            modifier = Modifier.weight(1f).padding(vertical = 12.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            // Keeps the keyboard open for the next step.
            keyboardActions = KeyboardActions(onDone = { add() }),
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { field ->
                Box {
                    if (text.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.primary)
                    field()
                }
            },
        )
    }
}
