package nu.vandael.minnodo.model

import java.text.Normalizer

/**
 * Which tasks search finds (docs/spec.md#search): those that have every word of the query in their
 * title, their note or the title of one of their steps, compared without case and without accents.
 * The cases are in testdata/search.json, which the web client follows too.
 */
object Search {
    /** What search finds in one list: its open tasks in the list's order, and its completed tasks. */
    data class Result(
        val list: TaskList,
        val open: List<Task>,
        val completed: List<Task>,
    )

    private val marks = Regex("\\p{M}")

    // White space in Unicode, written so that both Java and Android read it: Android's regular
    // expressions have no (?U).
    private val spaces = Regex("[\\s\\p{Z}]+")

    /** Text in the form search compares it: without accents, in lower case. */
    fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase()

    /** The words of a query, folded. */
    fun words(query: String): List<String> = fold(query).split(spaces).filter { it.isNotEmpty() }

    /**
     * Whether search finds a task.
     *
     * @param words the words of the query, from [words]
     */
    fun isFound(
        task: Task,
        stepTitles: List<String>,
        words: List<String>,
    ): Boolean {
        if (words.isEmpty()) return false
        val texts = (listOf(task.title, task.note) + stepTitles).map(::fold)
        return words.all { word -> texts.any { it.contains(word) } }
    }

    /** The tasks of the view that search finds, by list ID, in the order of the view. */
    fun find(
        view: View,
        query: String,
    ): Map<String, List<Task>> {
        val words = words(query)
        if (words.isEmpty()) return emptyMap()
        val stepTitles = view.steps.values.groupBy({ it.taskId }, { it.title })
        return view.tasks.values
            .filter { isFound(it, stepTitles[it.id].orEmpty(), words) }
            .groupBy { it.listId }
    }
}
