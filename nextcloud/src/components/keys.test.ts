import { describe, expect, it } from 'vitest'
import { isKey } from './keys.ts'

describe('isKey', () => {
	it('takes a letter in either case', () => {
		expect(isKey({ key: 'n', code: 'KeyN' }, 'n')).toBe(true)
		expect(isKey({ key: 'N', code: 'KeyN' }, 'n')).toBe(true)
		expect(isKey({ key: 'm', code: 'KeyM' }, 'n')).toBe(false)
	})

	it('follows the letter on the key, not its place', () => {
		// On a French keyboard the A is where the Q is elsewhere.
		expect(isKey({ key: 'a', code: 'KeyQ' }, 'a')).toBe(true)
		expect(isKey({ key: 'a', code: 'KeyQ' }, 'q')).toBe(false)
	})

	it('takes the place of the key when its letter is not Latin', () => {
		expect(isKey({ key: 'т', code: 'KeyN' }, 'n')).toBe(true)
		expect(isKey({ key: 'т', code: 'KeyN' }, 't')).toBe(false)
	})

	it('takes other keys by name', () => {
		expect(isKey({ key: 'ArrowDown', code: 'ArrowDown' }, 'ArrowDown')).toBe(true)
		expect(isKey({ key: 'Escape', code: 'Escape' }, 'Escape')).toBe(true)
		expect(isKey({ key: 'ArrowUp', code: 'ArrowUp' }, 'ArrowDown')).toBe(false)
	})
})
