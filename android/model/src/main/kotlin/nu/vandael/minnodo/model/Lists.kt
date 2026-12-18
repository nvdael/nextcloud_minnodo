package nu.vandael.minnodo.model

/** How lists and their tasks are shown. See docs/spec.md#lists and docs/spec.md#tasks. */
object Lists {
    /** The longest list name (docs/data-model.md#limits). */
    const val LIST_NAME_LENGTH = 255

    /** The longest task title (docs/data-model.md#limits). */
    const val TASK_TITLE_LENGTH = 1000

    /** The longest note (docs/data-model.md#limits). */
    const val NOTE_LENGTH = 50000

    /** The longest step title (docs/data-model.md#limits). */
    const val STEP_TITLE_LENGTH = 1000

    /** The most steps a task has (docs/data-model.md#limits). */
    const val STEPS_PER_TASK = 100

    /** How many of a task's steps are done, for "1 of 3" (docs/spec.md#steps). */
    data class StepCount(
        val done: Int,
        val total: Int,
    )

    /**
     * The tasks that are not completed, in the list's own order, with important tasks on top when
     * the setting Move starred tasks to top is on.
     */
    fun openTasks(
        tasks: Iterable<Task>,
        starredToTop: Boolean = true,
    ): List<Task> = tasks
        .filter { it.completedAt == null }
        .sortedWith { a, b ->
            if (starredToTop && a.important != b.important) {
                if (a.important) -1 else 1
            } else {
                Positions.order.compare(a, b)
            }
        }

    /** The completed tasks, the most recently completed first. */
    fun completedTasks(tasks: Iterable<Task>): List<Task> = tasks
        .filter { it.completedAt != null }
        .sortedWith(compareByDescending<Task> { it.completedAt }.thenBy { it.id })

    /** A position after every item, for one added at the bottom: a task of a list, completed ones included, or a step. */
    fun positionAtEnd(items: Iterable<Positions.Positioned>): String = Positions.keyBetween(items.maxOfOrNull { it.position }, null)

    /** A position before every item, for a task added at the top with the setting Add new tasks on top. */
    fun positionAtStart(items: Iterable<Positions.Positioned>): String = Positions.keyBetween(null, items.minOfOrNull { it.position })

    /** The steps of a task in their order. */
    fun sortSteps(steps: Iterable<Step>): List<Step> = steps.sortedWith(Positions.order)

    /** How many of each task's steps are done, by task ID. */
    fun stepCounts(steps: Iterable<Step>): Map<String, StepCount> = steps
        .groupBy { it.taskId }
        .mapValues { (_, steps) -> StepCount(done = steps.count { it.done }, total = steps.size) }
}
