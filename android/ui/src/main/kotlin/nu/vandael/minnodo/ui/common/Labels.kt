package nu.vandael.minnodo.ui.common

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import nu.vandael.minnodo.model.Dates
import nu.vandael.minnodo.model.SmartLists.PlannedGroup
import nu.vandael.minnodo.model.SmartLists.SmartList
import nu.vandael.minnodo.ui.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * How dates and the smart lists are named, in the user's language, as in the web client's
 * components/dates.ts and components/smartLists.ts.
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
    val skeleton = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
    val locale = locale()
    val time = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(moment)
    return "${dateLabel(moment.toLocalDate().toString(), today)} $time"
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
