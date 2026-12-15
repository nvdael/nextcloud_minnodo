import { describe, expect, it, vi } from 'vitest'
import { isWorkdays, repeatLabel, weekdayName } from './repeat.ts'

vi.mock('@nextcloud/l10n', () => ({
	getCanonicalLocale: () => 'en-GB',
	t: (_app: string, text: string, vars: Record<string, string> = {}) => text.replace(/\{(\w+)\}/g, (_, key: string) => vars[key]),
	n: (_app: string, singular: string, plural: string, count: number) => (count === 1 ? singular : plural).replace('%n', String(count)),
}))

describe('repeat labels', () => {
	it('uses To Do\'s names for the simple choices', () => {
		expect(repeatLabel({ frequency: 'daily', interval: 1 })).toBe('Daily')
		expect(repeatLabel({ frequency: 'weekly', interval: 1 })).toBe('Weekly')
		expect(repeatLabel({ frequency: 'weekly', interval: 1, weekdays: ['mo', 'tu', 'we', 'th', 'fr'] })).toBe('Weekdays')
		expect(repeatLabel({ frequency: 'monthly', interval: 1 })).toBe('Monthly')
		expect(repeatLabel({ frequency: 'yearly', interval: 1 })).toBe('Yearly')
	})

	it('names the interval and the days of a custom rule, Monday first', () => {
		expect(repeatLabel({ frequency: 'daily', interval: 3 })).toBe('Every 3 days')
		expect(repeatLabel({ frequency: 'monthly', interval: 6 })).toBe('Every 6 months')
		expect(repeatLabel({ frequency: 'weekly', interval: 2, weekdays: ['we', 'mo'] })).toBe('Every 2 weeks on Mon, Wed')
		expect(repeatLabel({ frequency: 'weekly', interval: 1, weekdays: ['sa', 'su'] })).toBe('Weekly on Sat, Sun')
	})

	it('knows Weekdays only as every week, Monday to Friday', () => {
		expect(isWorkdays({ frequency: 'weekly', interval: 1, weekdays: ['fr', 'th', 'we', 'tu', 'mo'] })).toBe(true)
		expect(isWorkdays({ frequency: 'weekly', interval: 2, weekdays: ['mo', 'tu', 'we', 'th', 'fr'] })).toBe(false)
		expect(isWorkdays({ frequency: 'weekly', interval: 1, weekdays: ['mo', 'tu', 'we', 'th'] })).toBe(false)
	})

	it('names the days in the user\'s language', () => {
		expect(weekdayName('mo', 'nl-NL')).toBe('ma')
		expect(weekdayName('su', 'de-DE')).toBe('So')
	})
})
