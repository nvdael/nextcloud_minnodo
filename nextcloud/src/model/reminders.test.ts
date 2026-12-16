import { describe, expect, it } from 'vitest'
import testdata from '../../../testdata/reminders.json'
import { moveReminder, reminderChoices, reminderDate } from './reminders.ts'

describe('reminders', () => {
	it.each(testdata.move)('moves $at in $timeZone by $days days', (c) => {
		expect(moveReminder(c.at, c.timeZone, c.days)).toBe(c.moved)
	})

	it.each(testdata.choices)('offers the choices at $now in $timeZone', (c) => {
		expect(reminderChoices(new Date(c.now), c.timeZone)).toEqual({ laterToday: c.laterToday, tomorrow: c.tomorrow, nextWeek: c.nextWeek })
	})

	it('gives the date a reminder falls on in a time zone', () => {
		expect(reminderDate('2026-12-16T23:30:00.000Z', 'Europe/Amsterdam')).toBe('2026-12-17')
		expect(reminderDate('2026-12-16T23:30:00.000Z', 'America/New_York')).toBe('2026-12-16')
		expect(reminderDate('2026-12-16T23:30:00.000Z', 'Not/AZone')).toBe('2026-12-16')
	})
})
