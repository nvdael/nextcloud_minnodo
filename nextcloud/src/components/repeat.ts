import type { Repeat } from '../api/types.ts'
import type { Weekday } from '../model/repeat.ts'

import { getCanonicalLocale, getFirstDay, n, t } from '@nextcloud/l10n'
import { WEEKDAYS, weekStartOf } from '../model/repeat.ts'

/**
 * How repeat rules are shown: To Do's names where it has one, otherwise "Every 2 weeks on Mon, Wed".
 */

/** The days of the choice *Weekdays*. */
export const WORKDAYS: readonly Weekday[] = ['mo', 'tu', 'we', 'th', 'fr']

/**
 * Whether a rule is To Do's *Weekdays*: every week, Monday to Friday.
 *
 * @param rule the rule
 */
export function isWorkdays(rule: Repeat): boolean {
	const days = rule.weekdays ?? []
	return rule.frequency === 'weekly' && rule.interval === 1
		&& days.length === WORKDAYS.length && WORKDAYS.every((day) => days.includes(day))
}

/**
 * The days of the week in the order of the user's week, from the first day of the week they chose
 * in Nextcloud, or else the one of their Nextcloud locale. Minnodo has no setting of its own for it.
 *
 * @param firstDay the first day of the week, 0 for Sunday to 6 for Saturday
 */
export function weekdaysFrom(firstDay: number = getFirstDay()): Weekday[] {
	const start = WEEKDAYS.indexOf(weekStartOf(firstDay))
	return [...WEEKDAYS.slice(start), ...WEEKDAYS.slice(0, start)]
}

/**
 * The short name of a day of the week in the user's language.
 *
 * @param weekday the day
 * @param locale the language; a parameter for the tests
 */
export function weekdayName(weekday: Weekday, locale: string = getCanonicalLocale()): string {
	// 1 January 2024 was a Monday.
	return new Date(Date.UTC(2024, 0, 1 + WEEKDAYS.indexOf(weekday)))
		.toLocaleDateString(locale, { weekday: 'short', timeZone: 'UTC' })
}

/**
 * A repeat rule in words, its days in the order of the user's week.
 *
 * @param rule the rule
 * @param locale the language of the names of the days; a parameter for the tests
 * @param firstDay the first day of the week; a parameter for the tests
 */
export function repeatLabel(rule: Repeat, locale: string = getCanonicalLocale(), firstDay: number = getFirstDay()): string {
	if (isWorkdays(rule)) {
		return t('minnodo', 'Weekdays')
	}
	const every = everyLabel(rule)
	const days = rule.frequency === 'weekly' ? weekdaysFrom(firstDay).filter((day) => rule.weekdays?.includes(day)) : []
	if (days.length === 0) {
		return every
	}
	const weekdays = days.map((day) => weekdayName(day, locale)).join(', ')
	return t('minnodo', '{frequency} on {weekdays}', { frequency: every, weekdays }, undefined, { escape: false, sanitize: false })
}

/**
 * How often a rule repeats, without its days.
 *
 * @param rule the rule
 */
function everyLabel(rule: Repeat): string {
	const once = rule.interval === 1
	switch (rule.frequency) {
		case 'daily':
			return once ? t('minnodo', 'Daily') : n('minnodo', 'Every day', 'Every %n days', rule.interval)
		case 'weekly':
			return once ? t('minnodo', 'Weekly') : n('minnodo', 'Every week', 'Every %n weeks', rule.interval)
		case 'monthly':
			return once ? t('minnodo', 'Monthly') : n('minnodo', 'Every month', 'Every %n months', rule.interval)
		case 'yearly':
			return once ? t('minnodo', 'Yearly') : n('minnodo', 'Every year', 'Every %n years', rule.interval)
	}
}
