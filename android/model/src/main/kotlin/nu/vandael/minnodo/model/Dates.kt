package nu.vandael.minnodo.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Calendar dates as the API has them: `YYYY-MM-DD`, without a time or a time zone. "Today" is the
 * date in the phone's time zone (docs/data-model.md#time).
 *
 * Like all of this module, it runs on Android 12 too, so it uses only the parts of java.time that
 * Android 12 has (no LocalDate.ofInstant, for one).
 */
object Dates {
    /** Today's date in [zone]. */
    fun today(
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = now.atZone(zone).toLocalDate().toString()

    /** The date [days] later, or earlier for a negative number. */
    fun addDays(
        date: String,
        days: Int,
    ): String = LocalDate.parse(date).plusDays(days.toLong()).toString()

    /** The number of days from one date to another: 1 for tomorrow, -1 for yesterday. */
    fun daysBetween(
        from: String,
        to: String,
    ): Int = ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to)).toInt()

    /** The Monday after a date: To Do's "Next week". From a Monday, that is a week later. */
    fun nextMonday(date: String): String {
        val weekday = LocalDate.parse(date).dayOfWeek
        return addDays(date, if (weekday == DayOfWeek.SUNDAY) 1 else 8 - weekday.value)
    }

    /** The day of the week of a date, as Nextcloud counts: 0 for Sunday to 6 for Saturday. */
    fun dayOfWeek(date: String): Int = LocalDate.parse(date).dayOfWeek.value % 7
}
