package nu.vandael.minnodo.ui.common

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import nu.vandael.minnodo.model.Dates
import nu.vandael.minnodo.model.Repeat
import nu.vandael.minnodo.model.Repeats
import nu.vandael.minnodo.model.SmartLists.PlannedFilter
import nu.vandael.minnodo.model.SmartLists.PlannedGroup
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.model.SmartLists.SuggestionGroup
import nu.vandael.minnodo.ui.R
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/*
 * How dates, repeat rules and the smart lists are named, in the user's language, as in the web
 * client's components/dates.ts, components/repeat.ts and components/smartLists.ts.
 */

@Composable
private fun locale(): Locale = LocalConfiguration.current.locales[0]

/** A date as Today, Tomorrow or Yesterday, or else with the day of the week, and the year when it is another year. */
@Composable
internal fun dateLabel(
    date: String,
    today: String,
): String = when (Dates.daysBetween(today, date)) {
    0 -> stringResource(R.string.minnodo_today)
    1 -> stringResource(R.string.minnodo_tomorrow)
    -1 -> stringResource(R.string.minnodo_yesterday)
    else -> formatDate(LocalDate.parse(date), if (date.take(4) == today.take(4)) "EEEdMMM" else "dMMMy")
}

/** A reminder as its date, as [dateLabel] shows it, and its time, in the phone's time zone and clock. */
@Composable
internal fun reminderLabel(
    reminderAt: String,
    today: String,
    timeZone: String,
): String {
    val moment = Instant.parse(reminderAt).atZone(ZoneId.of(timeZone))
    return "${dateLabel(moment.toLocalDate().toString(), today)} ${timeLabel(reminderAt, timeZone)}"
}

/** The time of a moment in a time zone, on the phone's clock. */
@Composable
internal fun timeLabel(
    moment: String,
    timeZone: String,
): String {
    val skeleton = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
    val locale = locale()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Instant.parse(moment).atZone(ZoneId.of(timeZone)))
}

/** A moment as its date and time, such as 14 Dec 2026, 09:00, in the phone's time zone and on its clock. */
@Composable
internal fun momentLabel(
    moment: String,
    timeZone: String,
): String {
    val skeleton = if (DateFormat.is24HourFormat(LocalContext.current)) "yMMMdHm" else "yMMMdhm"
    val locale = locale()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Instant.parse(moment).atZone(ZoneId.of(timeZone)))
}

/** The short day of the week and the time of a moment, such as Mon 09:00. */
@Composable
internal fun dayAndTimeLabel(
    moment: String,
    timeZone: String,
): String {
    val day = Instant.parse(moment).atZone(ZoneId.of(timeZone)).dayOfWeek
    return "${day.getDisplayName(TextStyle.SHORT, locale())} ${timeLabel(moment, timeZone)}"
}

/** The days of the choice Weekdays. */
internal val WORKDAYS = listOf("mo", "tu", "we", "th", "fr")

/** Whether a rule is To Do's Weekdays: every week, Monday to Friday. */
internal fun isWorkdays(rule: Repeat): Boolean = rule.frequency == "weekly" && rule.interval == 1 && rule.weekdays.orEmpty().toSet() == WORKDAYS.toSet()

/**
 * The days of the week in the order of the user's week, from their first day of the week in
 * Nextcloud (0 for Sunday).
 */
internal fun weekdaysFrom(firstDayOfWeek: Int): List<String> {
    val start = Repeats.WEEKDAYS.indexOf(Repeats.weekStartOf(firstDayOfWeek))
    return Repeats.WEEKDAYS.drop(start) + Repeats.WEEKDAYS.take(start)
}

/** The short name of a day of the week, `mo` to `su`, in the user's language. */
@Composable
internal fun weekdayName(weekday: String): String = DayOfWeek.of(Repeats.WEEKDAYS.indexOf(weekday) + 1).getDisplayName(TextStyle.SHORT, locale())

/**
 * A repeat rule in words: To Do's names where it has one, otherwise such as "Every 2 weeks on
 * Mon, Wed", its days in the order of the user's week.
 */
@Composable
internal fun repeatLabel(
    rule: Repeat,
    firstDayOfWeek: Int,
): String {
    if (isWorkdays(rule)) return stringResource(R.string.minnodo_weekdays)
    val once = rule.interval == 1
    val every =
        when (rule.frequency) {
            "daily" -> if (once) stringResource(R.string.minnodo_daily) else pluralStringResource(R.plurals.minnodo_every_days, rule.interval, rule.interval)
            "weekly" -> if (once) stringResource(R.string.minnodo_weekly) else pluralStringResource(R.plurals.minnodo_every_weeks, rule.interval, rule.interval)
            "monthly" -> if (once) stringResource(R.string.minnodo_monthly) else pluralStringResource(R.plurals.minnodo_every_months, rule.interval, rule.interval)
            "yearly" -> if (once) stringResource(R.string.minnodo_yearly) else pluralStringResource(R.plurals.minnodo_every_years, rule.interval, rule.interval)
            else -> stringResource(R.string.minnodo_repeats)
        }
    val days = if (rule.frequency == "weekly") weekdaysFrom(firstDayOfWeek).filter { it in rule.weekdays.orEmpty() } else emptyList()
    if (days.isEmpty()) return every
    return stringResource(R.string.minnodo_repeat_on, every, days.map { weekdayName(it) }.joinToString(", "))
}

/** Today as My Day shows it: the day of the week, the day and the month. */
@Composable
internal fun longDateLabel(date: String): String = formatDate(LocalDate.parse(date), "EEEEdMMMM")

@Composable
private fun formatDate(
    date: LocalDate,
    skeleton: String,
): String {
    val locale = locale()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)
}

@StringRes
internal fun SmartList.nameRes(): Int = when (this) {
    SmartList.MY_DAY -> R.string.minnodo_my_day
    SmartList.IMPORTANT -> R.string.minnodo_important
    SmartList.PLANNED -> R.string.minnodo_planned
    SmartList.ASSIGNED -> R.string.minnodo_assigned
    SmartList.ALL -> R.string.minnodo_all
    SmartList.COMPLETED -> R.string.minnodo_completed
}

@DrawableRes
internal fun SmartList.iconRes(): Int = when (this) {
    SmartList.MY_DAY -> R.drawable.minnodo_ic_my_day
    SmartList.IMPORTANT -> R.drawable.minnodo_ic_star_outline
    SmartList.PLANNED -> R.drawable.minnodo_ic_planned
    SmartList.ASSIGNED -> R.drawable.minnodo_ic_assigned
    SmartList.ALL -> R.drawable.minnodo_ic_all
    SmartList.COMPLETED -> R.drawable.minnodo_ic_completed
}

/** What a smart list says while it has no tasks: a heading and an explanation. */
internal fun SmartList.emptyRes(): Pair<Int, Int> = when (this) {
    SmartList.MY_DAY -> R.string.minnodo_empty_my_day to R.string.minnodo_empty_my_day_text
    SmartList.IMPORTANT -> R.string.minnodo_empty_important to R.string.minnodo_empty_important_text
    SmartList.PLANNED -> R.string.minnodo_empty_planned to R.string.minnodo_empty_planned_text
    SmartList.ASSIGNED -> R.string.minnodo_empty_assigned to R.string.minnodo_empty_assigned_text
    SmartList.ALL -> R.string.minnodo_empty_list to R.string.minnodo_empty_all_text
    SmartList.COMPLETED -> R.string.minnodo_empty_completed to R.string.minnodo_empty_completed_text
}

@StringRes
internal fun PlannedGroup.nameRes(): Int = when (this) {
    PlannedGroup.EARLIER -> R.string.minnodo_planned_earlier
    PlannedGroup.TODAY -> R.string.minnodo_today
    PlannedGroup.TOMORROW -> R.string.minnodo_tomorrow
    PlannedGroup.LATER_THIS_WEEK -> R.string.minnodo_planned_later_this_week
    PlannedGroup.NEXT_WEEK -> R.string.minnodo_planned_next_week
    PlannedGroup.LATER -> R.string.minnodo_planned_later
}

@StringRes
internal fun PlannedFilter.nameRes(): Int = when (this) {
    PlannedFilter.ALL -> R.string.minnodo_all_planned
    PlannedFilter.OVERDUE -> R.string.minnodo_overdue
    PlannedFilter.TODAY -> R.string.minnodo_today
    PlannedFilter.TOMORROW -> R.string.minnodo_tomorrow
    PlannedFilter.THIS_WEEK -> R.string.minnodo_this_week
}

@StringRes
internal fun SuggestionGroup.nameRes(): Int = when (this) {
    SuggestionGroup.OVERDUE -> R.string.minnodo_overdue
    SuggestionGroup.DUE_SOON -> R.string.minnodo_due_soon
    SuggestionGroup.EARLIER_IN_MY_DAY -> R.string.minnodo_earlier_in_my_day
    SuggestionGroup.RECENTLY_ADDED -> R.string.minnodo_recently_added
}
