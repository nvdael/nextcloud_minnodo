package nu.vandael.minnodo.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class RepeatsTest {
    private val testdata = testdata("repeat.json")
    private val weekly = Repeat(frequency = "weekly", interval = 1)

    @Test
    fun `finds the next due dates of the shared cases`() {
        for (case in testdata.cases("nextDueDate")) {
            val rule = MinnodoJson.decodeFromJsonElement(Repeat.serializer(), case.getValue("rule"))
            assertEquals(case.toString(), case.getValue("next").jsonPrimitive.content, Repeats.nextDueDate(rule, case.getValue("from").jsonPrimitive.content))
        }
    }

    @Test
    fun `makes the IDs of the shared cases`() {
        for (case in testdata.cases("nextTaskId")) {
            assertEquals(case.getValue("nextId").jsonPrimitive.content, Repeats.nextTaskId(case.getValue("taskId").jsonPrimitive.content))
        }
        for (case in testdata.cases("nextStepId")) {
            val id = Repeats.nextStepId(case.getValue("nextTaskId").jsonPrimitive.content, case.getValue("stepId").jsonPrimitive.content)
            assertEquals(case.getValue("nextId").jsonPrimitive.content, id)
        }
    }

    @Test
    fun `names the day a week starts on as rules do`() {
        assertEquals("su", Repeats.weekStartOf(0))
        assertEquals("mo", Repeats.weekStartOf(1))
        assertEquals("sa", Repeats.weekStartOf(6))
    }

    @Test
    fun `copies the task to the same place, due on the next date`() {
        val task =
            aTask("t1", "l1", title = "Bins", note = "Green one", important = true, completedAt = "2026-12-15T08:00:00.000Z")
                .copy(position = "a3", dueDate = "2026-12-15", repeat = weekly)
        val expected =
            buildJsonObject {
                put("listId", "l1")
                put("title", "Bins")
                put("note", "Green one")
                put("important", true)
                put("categories", JsonArray(emptyList()))
                put("assigneeId", JsonNull)
                putJsonObject("repeat") {
                    put("frequency", "weekly")
                    put("interval", 1)
                }
                put("position", "a3")
                put("dueDate", "2026-12-22")
                put("previousId", "t1")
            }
        assertEquals(expected, Repeats.nextTaskFields(task, "2026-12-01"))
    }

    @Test
    fun `counts from today when the task has no due date`() {
        val task = aTask("t1", "l1").copy(repeat = weekly)
        assertEquals(JsonPrimitive("2026-12-22"), Repeats.nextTaskFields(task, "2026-12-15")["dueDate"])
    }
}
