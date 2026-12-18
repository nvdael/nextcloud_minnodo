package nu.vandael.minnodo.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class DatesTest {
    @Test
    fun `takes today's date in the time zone`() {
        val amsterdam = ZoneId.of("Europe/Amsterdam")
        assertEquals("2026-12-14", Dates.today(Instant.parse("2026-12-14T22:59:00Z"), amsterdam))
        assertEquals("2026-12-15", Dates.today(Instant.parse("2026-12-14T23:01:00Z"), amsterdam))
        assertEquals("2026-12-14", Dates.today(Instant.parse("2026-12-15T04:59:00Z"), ZoneId.of("America/New_York")))
    }

    @Test
    fun `adds days`() {
        assertEquals("2026-12-15", Dates.addDays("2026-12-14", 1))
        assertEquals("2027-01-01", Dates.addDays("2026-12-31", 1))
        assertEquals("2028-02-29", Dates.addDays("2028-02-28", 1))
        assertEquals("2026-02-28", Dates.addDays("2026-03-01", -1))
        assertEquals("2026-03-30", Dates.addDays("2026-03-28", 2))
    }

    @Test
    fun `counts the days between two dates`() {
        assertEquals(1, Dates.daysBetween("2026-12-14", "2026-12-15"))
        assertEquals(-1, Dates.daysBetween("2026-12-14", "2026-12-13"))
        assertEquals(2, Dates.daysBetween("2026-03-28", "2026-03-30"))
        assertEquals(1, Dates.daysBetween("2026-12-31", "2027-01-01"))
    }

    @Test
    fun `finds the Monday after a date`() {
        // From a Monday: a week later.
        assertEquals("2026-12-21", Dates.nextMonday("2026-12-14"))
        assertEquals("2026-12-21", Dates.nextMonday("2026-12-15"))
        assertEquals("2026-12-21", Dates.nextMonday("2026-12-19"))
        assertEquals("2026-12-21", Dates.nextMonday("2026-12-20"))
        assertEquals("2027-01-04", Dates.nextMonday("2026-12-31"))
    }

    @Test
    fun `counts the days of the week as Nextcloud does`() {
        assertEquals(0, Dates.dayOfWeek("2026-12-20"))
        assertEquals(1, Dates.dayOfWeek("2026-12-14"))
        assertEquals(6, Dates.dayOfWeek("2026-12-19"))
    }
}
