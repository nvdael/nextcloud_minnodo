import { describe, expect, it } from 'vitest'
import { uuidV4, uuidV5, uuidV7 } from './uuid.ts'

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

describe('uuidV5', () => {
	it('matches the example of RFC 9562', () => {
		expect(uuidV5('6ba7b810-9dad-11d1-80b4-00c04fd430c8', 'www.example.com')).toBe('2ed6657d-e927-568b-95e1-2665a8aea6a2')
	})

	it('hashes names over more than one block, in UTF-8', () => {
		expect(uuidV5('79e4825a-290e-491e-b125-5d3824de561b', 'x'.repeat(47))).toBe('3891d5ab-e17f-59ef-b491-01be98104a00')
		expect(uuidV5('79e4825a-290e-491e-b125-5d3824de561b', 'x'.repeat(48))).toBe('a8e864b9-533c-5f39-a148-2ba5b2481f74')
		expect(uuidV5('79e4825a-290e-491e-b125-5d3824de561b', `${'é'.repeat(40)}/next`)).toBe('df76a350-8abd-50eb-bec2-0ad6d36f34f3')
	})
})
