package nu.vandael.minnodo.model

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class SortingTest {
    private val testdata = testdata("sorting.json")
    private val rows = testdata.cases("tasks")
    private val tasks =
        rows.map {
            Task(
                id = it.getValue("id").jsonPrimitive.content,
                listId = "l",
                title = it.getValue("title").jsonPrimitive.content,
                important = it.getValue("important").jsonPrimitive.boolean,
                dueDate = it.stringOrNull("dueDate"),
                position = "a0",
                createdAt = it.getValue("createdAt").jsonPrimitive.content,
                createdBy = "anna",
            )
        }
    private val inMyDay = rows.filter { it.getValue("inMyDay").jsonPrimitive.boolean }.map { it.getValue("id").jsonPrimitive.content }.toSet()

    // English, ignoring case, as the test data says.
    private val compareTitles = Sorting.titleOrder(Locale.ENGLISH)

    @Test
    fun `sorts the tasks of the shared cases`() {
        for (case in testdata.cases("cases")) {
            val sortBy = SortBy.of(case.getValue("sortBy").jsonPrimitive.content)!!
            val reversed = case.getValue("reversed").jsonPrimitive.boolean
            val sorted = Sorting.sortTasks(tasks, sortBy, reversed, { it.id in inMyDay }, compareTitles)
            assertEquals(case.toString(), case.getValue("order").strings(), sorted.map { it.id })
        }
    }
}
