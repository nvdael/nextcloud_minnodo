package nu.vandael.minnodo.ui.tasks

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.temporal.WeekFields
import java.util.Locale

class WeekLocaleTest {
    private fun firstDay(
        locale: Locale,
        firstDayOfWeek: Int,
    ) = WeekFields.of(weekLocale(locale, firstDayOfWeek)).firstDayOfWeek

    @Test
    fun `starts the weeks on the day Nextcloud has, counted from Sunday`() {
        assertEquals(DayOfWeek.SUNDAY, firstDay(Locale.forLanguageTag("nl-NL"), 0))
        assertEquals(DayOfWeek.MONDAY, firstDay(Locale.US, 1))
        assertEquals(DayOfWeek.SATURDAY, firstDay(Locale.GERMANY, 6))
    }

    @Test
    fun `keeps the language and the region`() {
        assertEquals("nl-NL-u-fw-sun", weekLocale(Locale.forLanguageTag("nl-NL"), 0).toLanguageTag())
        assertEquals("de-DE-u-fw-mon", weekLocale(Locale.GERMANY, 1).toLanguageTag())
    }

    @Test
    fun `replaces a first day the locale already has`() {
        assertEquals(DayOfWeek.SUNDAY, firstDay(Locale.forLanguageTag("en-GB-u-fw-mon"), 0))
    }

    @Test
    @Suppress("DEPRECATION")
    fun `keeps a locale it cannot add to as it is`() {
        // A variant that a language tag cannot have.
        val odd = Locale("en", "US", "WIN")
        assertEquals(odd, weekLocale(odd, 0))
    }
}
