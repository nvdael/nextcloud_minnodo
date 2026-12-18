package nu.vandael.minnodo.model

import java.text.Collator
import java.util.Locale

/**
 * The sort choices of a list or a smart list (docs/spec.md#showing-a-list). Each sorts by one
 * thing; tasks that are equal in it keep the order they had. The cases, shared with the web
 * client, are in testdata/sorting.json.
 *
 * - importance: important tasks first;
 * - due date: the earliest due date first, tasks without one last;
 * - My Day: tasks in My Day first;
 * - title: alphabetically, as the user's language sorts;
 * - created: the newest first.
 *
 * Reversed turns that around, except that tasks without a due date stay last.
 */
object Sorting {
    /**
     * Compares titles as a language sorts them, ignoring case but not accents, as the web client
     * does.
     */
    fun titleOrder(locale: Locale = Locale.getDefault()): Comparator<String> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        // A collator is not safe to share between threads.
        return Comparator { a, b -> synchronized(collator) { collator.compare(a, b) } }
    }

    /**
     * Tasks in a sort order.
     *
     * @param tasks the tasks, in the order without a sort choice
     * @param isInMyDay whether a task is in the user's My Day today
     * @param compareTitles compares two titles as the user's language sorts them
     */
    fun sortTasks(
        tasks: List<Task>,
        sortBy: SortBy,
        reversed: Boolean,
        isInMyDay: (Task) -> Boolean,
        compareTitles: Comparator<String>,
    ): List<Task> {
        val compare: Comparator<Task> =
            when (sortBy) {
                SortBy.MANUAL -> return tasks.toList()
                SortBy.IMPORTANCE -> compareBy { !it.important }
                SortBy.DUE_DATE -> compareBy { it.dueDate.orEmpty() }
                SortBy.MY_DAY -> compareBy { !isInMyDay(it) }
                SortBy.TITLE -> Comparator { a, b -> compareTitles.compare(a.title, b.title) }
                SortBy.CREATED_AT -> compareByDescending { it.createdAt }
            }
        val direction = if (reversed) compare.reversed() else compare
        return tasks.sortedWith { a, b ->
            if (sortBy == SortBy.DUE_DATE && (a.dueDate == null) != (b.dueDate == null)) {
                if (a.dueDate == null) 1 else -1
            } else {
                direction.compare(a, b)
            }
        }
    }
}
