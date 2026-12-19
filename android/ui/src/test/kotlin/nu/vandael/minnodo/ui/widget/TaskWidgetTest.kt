package nu.vandael.minnodo.ui.widget

import nu.vandael.minnodo.model.Overview
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskList
import nu.vandael.minnodo.model.TaskPref
import nu.vandael.minnodo.model.View
import nu.vandael.minnodo.ui.start.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskWidgetTest {
    private val today = "2026-12-19"

    private fun task(
        id: String,
        listId: String,
        position: String,
        completed: Boolean = false,
    ) = Task(id = id, listId = listId, title = id, position = position, createdAt = "2026-12-01T09:00:00Z", completedAt = if (completed) "2026-12-18T09:00:00Z" else null)

    private val overview =
        Overview(
            view =
            View(
                lists = listOf(TaskList("work", ownerId = "anna", name = "Work", createdAt = "2026-12-01T09:00:00Z")).associateBy { it.id },
                tasks =
                listOf(
                    task("report", "work", "a1"),
                    task("slides", "work", "a0"),
                    task("done", "work", "a2", completed = true),
                ).associateBy { it.id },
                taskPrefs = listOf(TaskPref("report", myDayDate = today, myDayPosition = "a0")).associateBy { it.taskId },
            ),
            userId = "anna",
            today = today,
            timeZone = "Europe/Amsterdam",
            firstDayOfWeek = 1,
            compareTitles = naturalOrder(),
        )

    @Test
    fun `keeps the list or smart list it shows`() {
        for (place in listOf(Place.OfList("work"), Place.OfSmartList(SmartList.PLANNED), Place.OfSmartList(SmartList.MY_DAY))) {
            assertEquals(place, placeOf(keyOf(place)))
        }
    }

    @Test
    fun `shows My Day when nothing or nothing it can show was chosen`() {
        for (key in listOf(null, "", "list:", "smart:SOMEDAY", "smart:COMPLETED", "work")) {
            assertEquals(key, Place.OfSmartList(SmartList.MY_DAY), placeOf(key))
        }
    }

    @Test
    fun `shows the open tasks in the order of their screen`() {
        assertEquals(listOf("slides", "report"), tasksOf(overview, Place.OfList("work"))?.map { it.id })
        assertEquals(listOf("report"), tasksOf(overview, Place.OfSmartList(SmartList.MY_DAY))?.map { it.id })
    }

    @Test
    fun `knows when its list is gone`() {
        assertNull(tasksOf(overview, Place.OfList("gone")))
    }
}
