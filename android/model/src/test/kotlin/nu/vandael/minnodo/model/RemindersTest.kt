package nu.vandael.minnodo.model

import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class RemindersTest {
    private val testdata = testdata("reminders.json")

    @Test
    fun `moves the reminders of the shared cases`() {
        for (case in testdata.cases("move")) {
            val moved = Reminders.move(case.getValue("at").jsonPrimitive.content, case.stringOrNull("timeZone"), case.getValue("days").jsonPrimitive.int)
            assertEquals(case.toString(), case.getValue("moved").jsonPrimitive.content, moved)
        }
    }

    @Test
    fun `offers the choices of the shared cases`() {
        for (case in testdata.cases("choices")) {
            val choices = Reminders.choices(Instant.parse(case.getValue("now").jsonPrimitive.content), case.getValue("timeZone").jsonPrimitive.content)
            val expected =
                Reminders.Choices(
                    laterToday = case.stringOrNull("laterToday"),
                    tomorrow = case.getValue("tomorrow").jsonPrimitive.content,
                    nextWeek = case.getValue("nextWeek").jsonPrimitive.content,
                )
            assertEquals(case.toString(), expected, choices)
        }
    }

    @Test
    fun `gives the date a reminder falls on in a time zone`() {
        assertEquals("2026-12-17", Reminders.date("2026-12-16T23:30:00.000Z", "Europe/Amsterdam"))
        assertEquals("2026-12-16", Reminders.date("2026-12-16T23:30:00.000Z", "America/New_York"))
        assertEquals("2026-12-16", Reminders.date("2026-12-16T23:30:00.000Z", "Not/AZone"))
    }
}
