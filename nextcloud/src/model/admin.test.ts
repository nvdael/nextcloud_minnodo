import { describe, expect, it } from 'vitest'
import {
	fromGigabytes,
	fromMegabytes,
	isValidAttachmentQuota,
	isValidMaxAttachmentSize,
	isValidPollInterval,
	parseNumber,
	toGigabytes,
	toMegabytes,
} from './admin.ts'

describe('admin settings', () => {
	it.each([
		['5', 5],
		[' 12 ', 12],
		['1.5', 1.5],
		['1,5', 1.5],
		[7, 7],
	])('reads %j as %d', (value, expected) => {
		expect(parseNumber(value)).toBe(expected)
	})

	it.each(['', ' ', 'abc', '1e3', '-2', '1.2.3'])('reads %j as no number', (value) => {
		expect(parseNumber(value)).toBeNaN()
	})

	it('allows a sync interval of whole seconds from 2 to 60', () => {
		expect([1, 2, 5, 60, 61, 2.5, Number.NaN].map(isValidPollInterval)).toEqual([false, true, true, true, false, false, false])
	})

	it('allows a largest attachment of whole MB, at least 1', () => {
		expect([0, 1, 25, 1.5, Number.NaN].map(isValidMaxAttachmentSize)).toEqual([false, true, true, false, false])
	})

	it('allows a space per user above 0 GB with one decimal at most', () => {
		expect([0, 0.3, 0.5, 1, 10, 1.25, Number.NaN, Number.POSITIVE_INFINITY].map(isValidAttachmentQuota))
			.toEqual([false, true, true, true, true, false, false, false])
	})

	it('converts MB and GB of 1024 each', () => {
		expect(fromMegabytes(25)).toBe(26214400)
		expect(toMegabytes(26214400)).toBe(25)
		expect(toMegabytes(26214400 + 1000)).toBe(25)
		expect(fromGigabytes(1.5)).toBe(1610612736)
		expect(toGigabytes(1610612736)).toBe(1.5)
		expect(toGigabytes(1073741824 * 1.04)).toBe(1)
	})
})
