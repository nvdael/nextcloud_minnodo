package nu.vandael.minnodo.ui.tasks

import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import nu.vandael.minnodo.model.Dates
import nu.vandael.minnodo.model.Reminders
import nu.vandael.minnodo.model.Repeat
import nu.vandael.minnodo.model.Repeats
import nu.vandael.minnodo.model.isoMillis
import nu.vandael.minnodo.ui.R
import nu.vandael.minnodo.ui.common.WORKDAYS
import nu.vandael.minnodo.ui.common.dayAndTimeLabel
import nu.vandael.minnodo.ui.common.timeLabel
import nu.vandael.minnodo.ui.common.weekdayName
import nu.vandael.minnodo.ui.common.weekdaysFrom
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.IllformedLocaleException
import java.util.Locale

/*
 * The menus that set a task's due date, reminder and repeat, each with the button that opens it.
 * Used in the bar to add a task, and in the task's screen. As the web client's
 * components/DueDateMenu.vue, ReminderMenu.vue, RepeatMenu.vue and RepeatDialog.vue.
 *
 * Each takes what its button says, or its accessible name when it shows only its icon; whether it
 * shows that label next to its icon; whether its menu also offers to remove what is set; and is
 * told, through onActive, while its menu or dialog is open. A screen can give a button of its own,
 * which gets the function that opens the menu.
 */

private const val MILLIS_PER_DAY = 86_400_000L

/** The days of the week as the Unicode extension `fw` names them, from Sunday, as Nextcloud counts. */
private val WEEK_STARTS = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")

/**
 * [locale] with its weeks starting on [firstDayOfWeek], 0 for Sunday, through the Unicode
 * extension `fw`. Android follows it from Android 14; before that the weeks start as in [locale].
 */
internal fun weekLocale(
    locale: Locale,
    firstDayOfWeek: Int,
): Locale = try {
    Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("fw", WEEK_STARTS[firstDayOfWeek.mod(WEEK_STARTS.size)]).build()
} catch (_: IllformedLocaleException) {
    locale
}

/** The periods of a custom repeat, as To Do names them. */
private val PERIODS =
    listOf(
        "daily" to R.string.minnodo_days,
        "weekly" to R.string.minnodo_weeks,
        "monthly" to R.string.minnodo_months,
        "yearly" to R.string.minnodo_years,
    )

/**
 * The menu that sets a due date: To Do's choices Today, Tomorrow, Next week and Pick a date (docs/spec.md#adding-a-task).
 *
 * @param firstDayOfWeek the user's first day of the week in Nextcloud, 0 for Sunday, for the calendar
 */
@Composable
internal fun DueDateMenu(
    dueDate: String?,
    today: String,
    firstDayOfWeek: Int,
    label: String,
    onChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = false,
    removable: Boolean = false,
    onActive: (Boolean) -> Unit = {},
    button: @Composable (open: () -> Unit) -> Unit = { FieldButton(R.drawable.minnodo_ic_due, label, showLabel, it) },
) {
    var open by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    ReportActive(open || picking, onActive)

    fun choose(value: String?): () -> Unit = {
        open = false
        onChange(value)
    }

    Box(modifier) {
        button { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem(R.string.minnodo_today, R.drawable.minnodo_ic_due, onClick = choose(today))
            MenuItem(R.string.minnodo_tomorrow, R.drawable.minnodo_ic_due_tomorrow, onClick = choose(Dates.addDays(today, 1)))
            MenuItem(R.string.minnodo_next_week, R.drawable.minnodo_ic_next_week, onClick = choose(Dates.nextMonday(today)))
            MenuItem(R.string.minnodo_pick_date, R.drawable.minnodo_ic_pick_date) {
                open = false
                picking = true
            }
            if (removable && dueDate != null) MenuItem(R.string.minnodo_remove_due_date, R.drawable.minnodo_ic_remove_due, onClick = choose(null))
        }
    }
    if (picking) DueDateDialog(dueDate, today, firstDayOfWeek, onPick = onChange, onDismiss = { picking = false })
}

/**
 * The menu that sets a reminder: To Do's choices Later today, Tomorrow, Next week and Pick a date
 * & time (docs/spec.md#adding-a-task). The choices depend on the time, so they are worked out each
 * time the menu opens.
 *
 * @param timeZone the phone's time zone, which the choices and the times shown are in
 */
@Composable
internal fun ReminderMenu(
    reminderAt: String?,
    timeZone: String,
    firstDayOfWeek: Int,
    label: String,
    onChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = false,
    removable: Boolean = false,
    onActive: (Boolean) -> Unit = {},
    button: @Composable (open: () -> Unit) -> Unit = { FieldButton(R.drawable.minnodo_ic_reminder, label, showLabel, it) },
) {
    var open by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    ReportActive(open || picking, onActive)
    val choices = remember(open, timeZone) { Reminders.choices(Instant.now(), timeZone) }

    fun choose(value: String?): () -> Unit = {
        open = false
        onChange(value)
    }

    Box(modifier) {
        button { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.laterToday?.let {
                MenuItem(R.string.minnodo_later_today, R.drawable.minnodo_ic_later_today, trailing = timeLabel(it, timeZone), onClick = choose(it))
            }
            MenuItem(R.string.minnodo_tomorrow, R.drawable.minnodo_ic_reminder_tomorrow, trailing = dayAndTimeLabel(choices.tomorrow, timeZone), onClick = choose(choices.tomorrow))
            MenuItem(R.string.minnodo_next_week, R.drawable.minnodo_ic_next_week, trailing = dayAndTimeLabel(choices.nextWeek, timeZone), onClick = choose(choices.nextWeek))
            MenuItem(R.string.minnodo_pick_date_time, R.drawable.minnodo_ic_pick_time) {
                open = false
                picking = true
            }
            if (removable && reminderAt != null) MenuItem(R.string.minnodo_remove_reminder, R.drawable.minnodo_ic_reminder_off, onClick = choose(null))
        }
    }
    if (picking) {
        // Starts at the reminder there is, or else at the first of To Do's choices.
        ReminderDialog(reminderAt ?: choices.laterToday ?: choices.tomorrow, timeZone, firstDayOfWeek, onPick = onChange, onDismiss = { picking = false })
    }
}

/**
 * The menu that sets a repeat: To Do's choices Daily, Weekdays, Weekly, Monthly, Yearly and
 * Custom (docs/spec.md#repeating-tasks).
 *
 * @param dueDate the due date, whose weekday a new custom weekly rule starts with; today when there is none
 * @param firstDayOfWeek the user's first day of the week in Nextcloud, 0 for Sunday
 */
@Composable
internal fun RepeatMenu(
    repeat: Repeat?,
    dueDate: String?,
    today: String,
    firstDayOfWeek: Int,
    label: String,
    onChange: (Repeat?) -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = false,
    removable: Boolean = false,
    onActive: (Boolean) -> Unit = {},
    button: @Composable (open: () -> Unit) -> Unit = { FieldButton(R.drawable.minnodo_ic_repeat, label, showLabel, it) },
) {
    var open by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    ReportActive(open || custom, onActive)

    fun choose(value: Repeat?): () -> Unit = {
        open = false
        onChange(value)
    }

    Box(modifier) {
        button { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuItem(R.string.minnodo_daily, R.drawable.minnodo_ic_repeat_daily, onClick = choose(Repeat("daily")))
            MenuItem(R.string.minnodo_weekdays, R.drawable.minnodo_ic_repeat_weekdays, onClick = choose(Repeat("weekly", weekdays = WORKDAYS)))
            MenuItem(R.string.minnodo_weekly, R.drawable.minnodo_ic_repeat_weekly, onClick = choose(Repeat("weekly")))
            MenuItem(R.string.minnodo_monthly, R.drawable.minnodo_ic_repeat_monthly, onClick = choose(Repeat("monthly")))
            MenuItem(R.string.minnodo_yearly, R.drawable.minnodo_ic_repeat_yearly, onClick = choose(Repeat("yearly")))
            MenuItem(R.string.minnodo_custom, R.drawable.minnodo_ic_repeat_custom) {
                open = false
                custom = true
            }
            if (removable && repeat != null) MenuItem(R.string.minnodo_stop_repeating, R.drawable.minnodo_ic_repeat_off, onClick = choose(null))
        }
    }
    if (custom) RepeatDialog(repeat, dueDate ?: today, firstDayOfWeek, onSave = onChange, onDismiss = { custom = false })
}

/** Tells [onActive] whether a menu or its dialog is open, and that it is not once it leaves the screen. */
@Composable
private fun ReportActive(
    active: Boolean,
    onActive: (Boolean) -> Unit,
) {
    val current by rememberUpdatedState(onActive)
    LaunchedEffect(active) { current(active) }
    DisposableEffect(Unit) { onDispose { current(false) } }
}

/** The button of a menu: its icon, or its icon and label as a chip. */
@Composable
private fun FieldButton(
    @DrawableRes icon: Int,
    label: String,
    showLabel: Boolean,
    onClick: () -> Unit,
) {
    if (showLabel) {
        AssistChip(
            onClick = onClick,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
        )
    } else {
        IconButton(onClick = onClick) { Icon(painterResource(icon), contentDescription = label) }
    }
}

/**
 * An item of a menu, with its icon in front and, when given, a hint at the end such as a time.
 */
@Composable
internal fun MenuItem(
    @StringRes text: Int,
    @DrawableRes icon: Int,
    trailing: String? = null,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(text)) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        trailingIcon = trailing?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        onClick = onClick,
    )
}

/**
 * Asks for a due date in a calendar, starting at the task's or today.
 *
 * @param firstDayOfWeek the user's first day of the week in Nextcloud, 0 for Sunday
 * @param onPick called with the date as YYYY-MM-DD
 */
@Composable
internal fun DueDateDialog(
    dueDate: String?,
    today: String,
    firstDayOfWeek: Int,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    DateDialog(
        LocalDate.parse(dueDate ?: today),
        firstDayOfWeek,
        onPick = {
            onPick(it.toString())
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

/**
 * Asks for a date in a calendar, starting at [start]. The weeks start on the user's first day of
 * the week in Nextcloud, as on the web, not on the phone's.
 */
@Composable
private fun DateDialog(
    start: LocalDate,
    firstDayOfWeek: Int,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = weekLocale(LocalLocale.current.platformLocale, firstDayOfWeek)
    // The picker counts in milliseconds since 1970 at midnight UTC.
    val state = remember(locale) { DatePickerState(locale, initialSelectedDateMillis = start.toEpochDay() * MILLIS_PER_DAY) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY))) } },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.minnodo_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.minnodo_cancel)) } },
    ) {
        DatePicker(state)
    }
}

/**
 * Asks for the date and then the time of a reminder, on the phone's clock.
 *
 * @param start the moment to start at, in ISO 8601
 * @param onPick called with the moment in ISO 8601
 */
@Composable
private fun ReminderDialog(
    start: String,
    timeZone: String,
    firstDayOfWeek: Int,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val zone = ZoneId.of(timeZone)
    val initial = remember(start, timeZone) { Instant.parse(start).atZone(zone) }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    val picked = date
    if (picked == null) {
        DateDialog(initial.toLocalDate(), firstDayOfWeek, onPick = { date = it }, onDismiss = onDismiss)
        return
    }
    val time = rememberTimePickerState(initial.hour, initial.minute, DateFormat.is24HourFormat(LocalContext.current))
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.minnodo_pick_date_time)) },
        confirmButton = {
            TextButton(
                onClick = {
                    onPick(isoMillis(ZonedDateTime.of(picked, LocalTime.of(time.hour, time.minute), zone).toInstant().toEpochMilli()))
                    onDismiss()
                },
            ) { Text(stringResource(R.string.minnodo_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.minnodo_cancel)) } },
    ) {
        TimePicker(time)
    }
}

/**
 * To Do's Custom repeat: every so many days, weeks (on chosen days), months or years.
 *
 * @param value the current rule, if there is one
 * @param startDate the date whose weekday a new weekly rule starts with
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RepeatDialog(
    value: Repeat?,
    startDate: String,
    firstDayOfWeek: Int,
    onSave: (Repeat) -> Unit,
    onDismiss: () -> Unit,
) {
    var frequency by remember { mutableStateOf(value?.frequency?.takeIf { f -> PERIODS.any { it.first == f } } ?: "weekly") }
    var interval by remember { mutableStateOf((value?.interval ?: 1).toString()) }
    var days by remember {
        mutableStateOf(value?.weekdays?.takeIf { it.isNotEmpty() } ?: listOf(Repeats.WEEKDAYS[LocalDate.parse(startDate).dayOfWeek.value - 1]))
    }
    var choosingPeriod by remember { mutableStateOf(false) }
    val count = interval.toIntOrNull()?.takeIf { it in 1..Repeats.INTERVAL_MAX }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.minnodo_repeat)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // Aligned at the bottom: only the interval has a label above its box.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    OutlinedTextField(
                        value = interval,
                        onValueChange = { typed -> interval = typed.filter(Char::isDigit).take(Repeats.INTERVAL_MAX.toString().length) },
                        modifier = Modifier.width(96.dp),
                        label = { Text(stringResource(R.string.minnodo_every)) },
                        isError = count == null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    ExposedDropdownMenuBox(expanded = choosingPeriod, onExpandedChange = { choosingPeriod = it }, modifier = Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = stringResource(PERIODS.first { it.first == frequency }.second),
                            onValueChange = {},
                            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                            readOnly = true,
                            singleLine = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = choosingPeriod) },
                        )
                        ExposedDropdownMenu(expanded = choosingPeriod, onDismissRequest = { choosingPeriod = false }) {
                            for ((period, name) in PERIODS) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(name)) },
                                    onClick = {
                                        frequency = period
                                        choosingPeriod = false
                                    },
                                )
                            }
                        }
                    }
                }
                if (frequency == "weekly") {
                    Text(stringResource(R.string.minnodo_on_these_days), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (day in weekdaysFrom(firstDayOfWeek)) {
                            val selected = day in days
                            FilterChip(
                                selected = selected,
                                onClick = { days = Repeats.WEEKDAYS.filter { other -> if (other == day) other !in days else other in days } },
                                label = { Text(weekdayName(day)) },
                                leadingIcon =
                                if (selected) {
                                    { Icon(painterResource(R.drawable.minnodo_ic_check), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (count != null) {
                        onSave(Repeat(frequency, count, days.takeIf { frequency == "weekly" && it.isNotEmpty() }))
                        onDismiss()
                    }
                },
                enabled = count != null,
            ) { Text(stringResource(R.string.minnodo_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.minnodo_cancel)) } },
    )
}
