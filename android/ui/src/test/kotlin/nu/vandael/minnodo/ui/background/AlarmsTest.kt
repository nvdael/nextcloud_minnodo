package nu.vandael.minnodo.ui.background

import nu.vandael.minnodo.model.Task
import nu.vandael.minnodo.model.TaskPref
import nu.vandael.minnodo.model.View
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class AlarmsTest {
    private val now = Instant.parse("2026-12-19T09:00:00Z").toEpochMilli()
    private val hour = 60L * 60 * 1000

    private fun task(
        id: String,
        completed: Boolean = false,
    ) = Task(id = id, listId = "l1", title = id, position = "a0", createdAt = "2026-12-01T09:00:00Z", completedAt = if (completed) "2026-12-18T09:00:00Z" else null)

    private fun at(millis: Long) = Instant.ofEpochMilli(millis).toString()

    private val view =
        View(
            tasks = listOf(task("soon"), task("done", completed = true), task("far"), task("missed"), task("old"), task("past")).associateBy { it.id },
            taskPrefs =
            listOf(
                TaskPref("soon", reminderAt = at(now + hour)),
                TaskPref("done", reminderAt = at(now + hour)),
                TaskPref("far", reminderAt = at(now + Alarms.HORIZON_MILLIS + hour)),
                TaskPref("missed", reminderAt = at(now - hour)),
                TaskPref("old", reminderAt = at(now - Alarms.LATE_MILLIS - hour)),
                TaskPref("past", reminderAt = at(now - hour)),
                // Its task is gone.
                TaskPref("gone", reminderAt = at(now + hour)),
            ).associateBy { it.taskId },
        )

    @Test
    fun `sets an alarm for each reminder to come in the next 30 days, of a task not completed`() {
        assertEquals(mapOf("soon" to now + hour), Alarms.wanted(view, enabled = true, scheduled = emptyMap(), now = now))
    }

    @Test
    fun `rings a reminder missed while the phone was off, up to a day late`() {
        val scheduled = mapOf("missed" to now - hour, "old" to now - Alarms.LATE_MILLIS - hour)
        assertEquals(mapOf("soon" to now + hour, "missed" to now - hour), Alarms.wanted(view, enabled = true, scheduled = scheduled, now = now))
    }

    @Test
    fun `sets no alarms with reminders turned off`() {
        assertEquals(emptyMap<String, Long>(), Alarms.wanted(view, enabled = false, scheduled = emptyMap(), now = now))
    }
}
