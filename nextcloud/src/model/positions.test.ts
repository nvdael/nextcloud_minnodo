import { describe, expect, it } from 'vitest'
import shared from '../../../testdata/positions.json'
import { comparePositions, keyBetween } from './positions.ts'

describe('keyBetween', () => {
	describe('the shared cases in testdata/positions.json', () => {
		for (const { before, after, key, error } of shared.cases as { before: string | null, after: string | null, key?: string, error?: boolean }[]) {
			if (error) {
				it(`refuses ${before} and ${after}`, () => {
					expect(() => keyBetween(before, after)).toThrow()
				})
			} else {
				it(`makes ${key} between ${before} and ${after}`, () => {
					expect(keyBetween(before, after)).toBe(key)
				})
			}
		}
	})

	it('keeps keys short when adding at the end, and in order', () => {
		let last: string | null = null
		for (let i = 0; i < 10000; i++) {
			const next = keyBetween(last, null)
			if (last !== null) {
				expect(next > last).toBe(true)
			}
			last = next
		}
		expect(last!.length).toBeLessThanOrEqual(4)
	})

	it('keeps keys short when adding at the start', () => {
		let first: string | null = null
		for (let i = 0; i < 10000; i++) {
			const next = keyBetween(null, first)
			if (first !== null) {
				expect(next < first).toBe(true)
			}
			first = next
		}
		expect(first!.length).toBeLessThanOrEqual(4)
	})

	it('finds room between two keys again and again', () => {
		let low = 'a0'
		const high = 'a1'
		for (let i = 0; i < 200; i++) {
			const middle = keyBetween(low, high)
			expect(middle > low && middle < high).toBe(true)
			expect(middle).toMatch(/^[0-9A-Za-z]+$/)
			low = middle
		}
	})
})

describe('comparePositions', () => {
	it('orders by position, then by ID', () => {
		const items = [
			{ position: 'a1', id: 'b' },
			{ position: 'a0', id: 'z' },
			{ position: 'a1', id: 'a' },
			{ position: 'Zz', id: 'c' },
		]
		expect(items.sort(comparePositions).map((item) => item.id)).toEqual(['c', 'z', 'a', 'b'])
	})

	it('compares bytes, so upper case comes before lower case', () => {
		expect(comparePositions({ position: 'aZ', id: '1' }, { position: 'aa', id: '1' })).toBe(-1)
	})
})
