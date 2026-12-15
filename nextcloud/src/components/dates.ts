import { getCanonicalLocale, t } from '@nextcloud/l10n'
import { daysBetween, today, toLocalDate } from '../model/dates.ts'

/**
 * How dates are shown: Today, Tomorrow and Yesterday by name, other dates short, with the year
 * only when it is not this year.
 *
 * @param date the date as YYYY-MM-DD
 * @param now today's date; a parameter for the tests
 */
export function dateLabel(date: string, now: string = today()): string {
	const days = daysBetween(now, date)
	if (days === 0) {
		return t('minnodo', 'Today')
	}
	if (days === 1) {
		return t('minnodo', 'Tomorrow')
	}
	if (days === -1) {
		return t('minnodo', 'Yesterday')
	}
	const options: Intl.DateTimeFormatOptions = date.slice(0, 4) === now.slice(0, 4)
		? { weekday: 'short', day: 'numeric', month: 'short' }
		: { day: 'numeric', month: 'short', year: 'numeric' }
	return toLocalDate(date).toLocaleDateString(getCanonicalLocale(), options)
}

/**
 * A moment as a date and a time, in the user's language.
 *
 * @param moment the moment in ISO 8601
 */
export function momentLabel(moment: string): string {
	return new Date(moment).toLocaleString(getCanonicalLocale(), { dateStyle: 'medium', timeStyle: 'short' })
}

/**
 * Whether a due date has passed.
 *
 * @param date the date as YYYY-MM-DD
 * @param now today's date; a parameter for the tests
 */
export function isOverdue(date: string, now: string = today()): boolean {
	return date < now
}
