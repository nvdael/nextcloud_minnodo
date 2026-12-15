import { describe, expect, it } from 'vitest'
import { uuidV4, uuidV7 } from './uuid.ts'

const FORMAT = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/

describe('uuidV7', () => {
	it('is a version 7 UUID in lower case', () => {
		const uuid = uuidV7()
		expect(uuid).toMatch(FORMAT)
		expect(uuid.charAt(14)).toBe('7')
	})

	it('starts with the time in milliseconds', () => {
		// 2026-12-14T09:30:00.123Z
		expect(uuidV7(1797240600123).slice(0, 13)).toBe('01a273e3-363b')
	})

	it('sorts by time', () => {
		expect(uuidV7(1797240600123) < uuidV7(1797240600124)).toBe(true)
	})
})

describe('uuidV4', () => {
	it('is a random version 4 UUID in lower case', () => {
		const uuid = uuidV4()
		expect(uuid).toMatch(FORMAT)
		expect(uuid.charAt(14)).toBe('4')
		expect(uuidV4()).not.toBe(uuid)
	})
})
