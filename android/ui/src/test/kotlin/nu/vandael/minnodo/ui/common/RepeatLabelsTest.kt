package nu.vandael.minnodo.ui.common

import nu.vandael.minnodo.model.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The plain rules behind how repeat rules are shown; as the web client's components/repeat.test.ts. */
class RepeatLabelsTest {
    @Test
    fun `the week starts on the user's first day of the week`() {
        assertEquals(listOf("mo", "tu", "we", "th", "fr", "sa", "su"), weekdaysFrom(1))
        assertEquals(listOf("su", "mo", "tu", "we", "th", "fr", "sa"), weekdaysFrom(0))
        assertEquals(listOf("sa", "su", "mo", "tu", "we", "th", "fr"), weekdaysFrom(6))
    }

    @Test
    fun `weekdays is every week from Monday to Friday, in any order`() {
        assertTrue(isWorkdays(Repeat("weekly", weekdays = listOf("fr", "mo", "tu", "we", "th"))))
        assertFalse(isWorkdays(Repeat("weekly", interval = 2, weekdays = WORKDAYS)))
        assertFalse(isWorkdays(Repeat("weekly", weekdays = WORKDAYS + "sa")))
        assertFalse(isWorkdays(Repeat("weekly")))
        assertFalse(isWorkdays(Repeat("daily", weekdays = WORKDAYS)))
    }
}
