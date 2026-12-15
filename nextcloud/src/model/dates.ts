/**
 * Calendar dates as the API has them: `YYYY-MM-DD`, without a time or a time zone. "Today" is the
 * date in the browser's time zone (docs/data-model.md#time).
 */

/**
 * The date of a moment in the browser's time zone.
 *
 * @param moment the moment
 */
export function dateOf(moment: Date): string {
	const year = String(moment.getFullYear()).padStart(4, '0')
	const month = String(moment.getMonth() + 1).padStart(2, '0')
	const day = String(moment.getDate()).padStart(2, '0')
	return `${year}-${month}-${day}`
}

/**
 * Today's date.
 *
 * @param now the current moment; a parameter for the tests
 */
export function today(now: Date = new Date()): string {
	return dateOf(now)
}

/**
 * Midnight of a date in the browser's time zone, for showing it.
 *
 * @param date the date
 */
export function toLocalDate(date: string): Date {
	const [year, month, day] = date.split('-').map(Number)
	return new Date(year, month - 1, day)
}

/**
 * The date a number of days later, or earlier for a negative number.
 *
 * @param date the date
 * @param days the number of days
 */
export function addDays(date: string, days: number): string {
	const moment = toLocalDate(date)
	moment.setDate(moment.getDate() + days)
	return dateOf(moment)
}

/**
 * The number of days from one date to another: 1 for tomorrow, -1 for yesterday.
 *
 * @param from the first date
 * @param to the second date
 */
export function daysBetween(from: string, to: string): number {
	// Counted in UTC, where every day has 24 hours.
	return Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000)
}

/**
 * The Monday after a date: To Do's "Next week". From a Monday, that is a week later.
 *
 * @param date the date
 */
export function nextMonday(date: string): string {
	const weekday = toLocalDate(date).getDay()
	return addDays(date, weekday === 0 ? 1 : 8 - weekday)
}
