package nu.vandael.minnodo.model

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * Reminders: To Do's choices for one, the date one falls on, and moving one along with a
 * repeating task. A reminder is a moment, with the time zone it was set in (docs/data-model.md).
 * The cases, shared with the server and the web client, are in testdata/reminders.json.
 */
object Reminders {
    /** To Do's choices for a reminder, as moments in ISO 8601. */
    data class Choices(
        /** Four hours from now, rounded up to the hour; null when that is no longer today. */
        val laterToday: String?,
        /** 09:00 tomorrow. */
        val tomorrow: String,
        /** 09:00 on the Monday after today: To Do's "Next week". */
        val nextWeek: String,
    )

    /** To Do's choices for a reminder at [now], set in [timeZone] (docs/spec.md#adding-a-task). */
    fun choices(
        now: Instant,
        timeZone: String,
    ): Choices {
        val zone = knownZone(timeZone)
        val wall = LocalDateTime.ofInstant(now, zone)
        val today = wall.truncatedTo(ChronoUnit.DAYS)
        val inFour = wall.plusHours(4)
        val later = inFour.truncatedTo(ChronoUnit.HOURS).let { if (it == inFour) it else it.plusHours(1) }
        val weekday = today.dayOfWeek
        val toMonday = if (weekday == DayOfWeek.SUNDAY) 1L else 8L - weekday.value
        return Choices(
            laterToday = if (later < today.plusDays(1)) iso(momentOf(later, zone)) else null,
            tomorrow = iso(momentOf(today.plusDays(1).plusHours(9), zone)),
            nextWeek = iso(momentOf(today.plusDays(toMonday).plusHours(9), zone)),
        )
    }

    /**
     * A reminder moved by whole days in the time zone it was set in, keeping its time of day. A
     * time that does not exist on the new day, in the hour skipped in spring, moves on by that
     * hour; a time that exists twice, in autumn, is the first of the two.
     *
     * @param timeZone the zone it was set in; UTC when it has none
     */
    fun move(
        reminderAt: String,
        timeZone: String?,
        days: Int,
    ): String {
        val zone = knownZone(timeZone ?: "UTC")
        return iso(momentOf(LocalDateTime.ofInstant(Instant.parse(reminderAt), zone).plusDays(days.toLong()), zone))
    }

    /** The date a reminder falls on in a time zone, as YYYY-MM-DD. */
    fun date(
        reminderAt: String,
        timeZone: String,
    ): String = Instant.parse(reminderAt).atZone(knownZone(timeZone)).toLocalDate().toString()

    /**
     * The moment a wall clock in a time zone shows a time. A time that exists twice, in autumn, is
     * the first of the two; a time that does not exist, in spring, moves on by the hour skipped.
     */
    private fun momentOf(
        wall: LocalDateTime,
        zone: ZoneId,
    ): Instant = ZonedDateTime.ofLocal(wall, zone, null).toInstant()

    /** The time zone, or UTC for one that is not known. */
    private fun knownZone(zone: String): ZoneId = try {
        ZoneId.of(zone)
    } catch (_: DateTimeException) {
        ZoneOffset.UTC
    }

    private fun iso(moment: Instant): String = isoMillis(moment.toEpochMilli())
}
