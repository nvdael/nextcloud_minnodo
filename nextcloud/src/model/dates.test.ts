import { describe, expect, it } from 'vitest'
import { addDays, dateOf, daysBetween, nextMonday, today, toLocalDate } from './dates.ts'

describe('dates', () => {
	it('takes the date in the browser\'s time zone', () => {
		expect(dateOf(new Date(2026, 11, 14, 23, 59))).toBe('2026-12-14')
		expect(today(new Date(2026, 0, 2, 0, 1))).toBe('2026-01-02')
	})

	it('turns a date into midnight in the browser\'s time zone', () => {
		const midnight = toLocalDate('2026-12-14')
		expect([midnight.getFullYear(), midnight.getMonth(), midnight.getDate(), midnight.getHours()]).toEqual([2026, 11, 14, 0])
	})

	it.each([
		['2026-12-14', 1, '2026-12-15'],
		['2026-12-31', 1, '2027-01-01'],
		['2028-02-28', 1, '2028-02-29'],
		['2026-03-01', -1, '2026-02-28'],
		['2026-03-28', 2, '2026-03-30'],
	])('adds days: %s + %i is %s', (date, days, expected) => {
		expect(addDays(date, days)).toBe(expected)
	})

	it('counts the days between two dates, across a change to summer time', () => {
		expect(daysBetween('2026-12-14', '2026-12-15')).toBe(1)
		expect(daysBetween('2026-12-14', '2026-12-13')).toBe(-1)
		expect(daysBetween('2026-03-28', '2026-03-30')).toBe(2)
		expect(daysBetween('2026-12-31', '2027-01-01')).toBe(1)
	})

	it.each([
		['2026-12-14', '2026-12-21'], // Monday: a week later
		['2026-12-15', '2026-12-21'], // Tuesday
		['2026-12-19', '2026-12-21'], // Saturday
		['2026-12-20', '2026-12-21'], // Sunday
		['2026-12-31', '2027-01-04'], // Thursday, into the next year
	])('finds the Monday after %s: %s', (date, expected) => {
		expect(nextMonday(date)).toBe(expected)
	})
})
