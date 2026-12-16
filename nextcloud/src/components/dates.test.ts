import { describe, expect, it, vi } from 'vitest'
import { dateLabel, isOverdue, reminderLabel } from './dates.ts'

vi.mock('@nextcloud/l10n', () => ({
	t: (_app: string, text: string) => text,
	getCanonicalLocale: () => 'en-GB',
}))

describe('dateLabel', () => {
	it('names today, tomorrow and yesterday', () => {
		expect(dateLabel('2026-12-14', '2026-12-14')).toBe('Today')
		expect(dateLabel('2026-12-15', '2026-12-14')).toBe('Tomorrow')
		expect(dateLabel('2026-12-13', '2026-12-14')).toBe('Yesterday')
	})

	it('shows other dates this year with the weekday, and other years with the year', () => {
		expect(dateLabel('2026-12-21', '2026-12-14')).toBe('Mon 21 Dec')
		expect(dateLabel('2027-01-04', '2026-12-14')).toBe('4 Jan 2027')
	})
})

describe('reminderLabel', () => {
	it('shows the day and the time in the browser\'s time zone', () => {
		expect(reminderLabel(new Date(2026, 11, 15, 9, 0).toISOString(), '2026-12-14')).toBe('Tomorrow 09:00')
		expect(reminderLabel(new Date(2026, 11, 21, 17, 30).toISOString(), '2026-12-14')).toBe('Mon 21 Dec 17:30')
	})
})

describe('isOverdue', () => {
	it('is overdue from the day after the due date', () => {
		expect(isOverdue('2026-12-13', '2026-12-14')).toBe(true)
		expect(isOverdue('2026-12-14', '2026-12-14')).toBe(false)
		expect(isOverdue('2026-12-15', '2026-12-14')).toBe(false)
	})
})
