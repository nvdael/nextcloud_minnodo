/**
 * Reminders: To Do's choices for one, the date one falls on, and moving one along with a
 * repeating task. A reminder is a moment, with the time zone it was set in (docs/data-model.md).
 * The cases, shared with the server and Android, are in testdata/reminders.json.
 */

const HOUR = 3_600_000
const DAY = 24 * HOUR

/** To Do's choices for a reminder, as moments in ISO 8601. */
export interface ReminderChoices {
	/** Four hours from now, rounded up to the hour; null when that is no longer today. */
	laterToday: string | null
	/** 09:00 tomorrow. */
	tomorrow: string
	/** 09:00 on the Monday after today: To Do's "Next week". */
	nextWeek: string
}

/**
 * The browser's time zone, which reminders are set in.
 */
export function browserTimeZone(): string {
	return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
}

/**
 * To Do's choices for a reminder (docs/spec.md#adding-a-task).
 *
 * @param now the current moment
 * @param timeZone the time zone the reminder is set in
 */
export function reminderChoices(now: Date, timeZone: string): ReminderChoices {
	const zone = knownZone(timeZone)
	const wall = wallClockOf(now.getTime(), zone)
	const today = Math.floor(wall / DAY) * DAY
	const later = Math.ceil((wall + 4 * HOUR) / HOUR) * HOUR
	const weekday = new Date(today).getUTCDay()
	const toMonday = weekday === 0 ? 1 : 8 - weekday
	return {
		laterToday: later < today + DAY ? iso(momentOf(later, zone)) : null,
		tomorrow: iso(momentOf(today + DAY + 9 * HOUR, zone)),
		nextWeek: iso(momentOf(today + toMonday * DAY + 9 * HOUR, zone)),
	}
}

/**
 * A reminder moved by whole days in the time zone it was set in, keeping its time of day. A time
 * that does not exist on the new day, in the hour skipped in spring, moves on by that hour; a
 * time that exists twice, in autumn, is the first of the two.
 *
 * @param reminderAt the reminder in ISO 8601
 * @param timeZone the zone it was set in; UTC when it has none
 * @param days how many days to move it, back for a negative number
 */
export function moveReminder(reminderAt: string, timeZone: string | null, days: number): string {
	const zone = knownZone(timeZone ?? 'UTC')
	return iso(momentOf(wallClockOf(Date.parse(reminderAt), zone) + days * DAY, zone))
}

/**
 * The date a reminder falls on in a time zone, as YYYY-MM-DD.
 *
 * @param reminderAt the reminder in ISO 8601
 * @param timeZone the time zone
 */
export function reminderDate(reminderAt: string, timeZone: string): string {
	return iso(wallClockOf(Date.parse(reminderAt), knownZone(timeZone))).slice(0, 10)
}

const formats = new Map<string, Intl.DateTimeFormat>()

/**
 * The clock on the wall in a time zone at a moment, written as if it were a moment in UTC: the
 * milliseconds since 1970 of that date and time in UTC.
 *
 * @param time the moment
 * @param zone the time zone
 */
function wallClockOf(time: number, zone: string): number {
	let format = formats.get(zone)
	if (format === undefined) {
		format = new Intl.DateTimeFormat('en-US', {
			timeZone: zone,
			hourCycle: 'h23',
			year: 'numeric',
			month: 'numeric',
			day: 'numeric',
			hour: 'numeric',
			minute: 'numeric',
			second: 'numeric',
		})
		formats.set(zone, format)
	}
	const parts = format.formatToParts(new Date(time))
	const part = (type: Intl.DateTimeFormatPartTypes) => Number(parts.find((p) => p.type === type)?.value ?? 0)
	const millis = ((time % 1000) + 1000) % 1000
	return Date.UTC(part('year'), part('month') - 1, part('day'), part('hour'), part('minute'), part('second')) + millis
}

/**
 * The moment a wall clock shows a time in a time zone: the first of two in the hour repeated in
 * autumn, and for a time skipped in spring the moment it would have been before the change.
 *
 * @param wall the time, written as by wallClockOf()
 * @param zone the time zone
 */
function momentOf(wall: number, zone: string): number {
	// The offsets on either side of a change, which never comes twice within a day.
	const before = wallClockOf(wall - 14 * HOUR, zone) - (wall - 14 * HOUR)
	const after = wallClockOf(wall + 14 * HOUR, zone) - (wall + 14 * HOUR)
	const fits = [wall - before, wall - after].filter((time) => wallClockOf(time, zone) === wall)
	return fits.length > 0 ? Math.min(...fits) : wall - before
}

/**
 * The time zone, or UTC for one this browser does not know.
 *
 * @param zone the time zone
 */
function knownZone(zone: string): string {
	try {
		return new Intl.DateTimeFormat('en-US', { timeZone: zone }).resolvedOptions().timeZone
	} catch {
		return 'UTC'
	}
}

/**
 * A moment in ISO 8601 with milliseconds, as the API has it.
 *
 * @param time the moment
 */
function iso(time: number): string {
	return new Date(time).toISOString()
}
