package nu.vandael.minnodo.model

import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SearchTest {
    @Serializable
    private data class Case(
        val query: String,
        val title: String,
        val note: String,
        val steps: List<String>,
        val found: Boolean,
    )

    @Serializable
    private data class Cases(
        val cases: List<Case>,
    )

    @Test
    fun `finds the tasks of the shared cases`() {
        val file = File(System.getProperty("minnodo.testdata"), "search.json")
        val cases = MinnodoJson.decodeFromString(Cases.serializer(), file.readText()).cases
        for (case in cases) {
            val task = Task(id = "t1", listId = "l1", title = case.title, note = case.note)
            assertEquals(case.toString(), case.found, Search.isFound(task, case.steps, Search.words(case.query)))
        }
    }

    @Test
    fun `groups what it finds by list, in the order of the view`() {
        val view =
            ServerState()
                .withChanges(
                    changes(
                        tasks =
                        listOf(
                            aTask("t1", "l1", title = "Buy milk"),
                            aTask("t2", "l2", title = "Tea"),
                            aTask("t3", "l1", title = "Bread"),
                            aTask("t4", "l2", title = "Oat milk"),
                        ),
                        steps = listOf(aStep("s1", "t3", title = "Milk")),
                    ),
                ).applyMutations(emptyList(), "anna")
        val found = Search.find(view, "MILK")
        assertEquals(listOf("l1", "l2"), found.keys.toList())
        assertEquals(listOf("t1", "t3"), found.getValue("l1").map { it.id })
        assertEquals(listOf("t4"), found.getValue("l2").map { it.id })
        assertEquals(emptyMap<String, List<Task>>(), Search.find(view, "  "))
    }
}
