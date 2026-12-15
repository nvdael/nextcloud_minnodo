import { describe, expect, it } from 'vitest'
import { Clock } from './clock.ts'

describe('Clock', () => {
	it('uses the browser time until it knows the server time', () => {
		expect(new Clock(() => 1000).next()).toBe(1000)
	})

	it('corrects the browser time to the server time', () => {
		const clock = new Clock(() => 10_000)
		// Sent at 9,000 and answered at 10,000 by a server that said 60,500: an hour behind, give or take.
		clock.adjust(new Date(60_500).toISOString(), 9_000, 10_000)
		expect(clock.next()).toBe(61_000)
	})

	it('never goes backwards', () => {
		let now = 5000
		const clock = new Clock(() => now)
		expect(clock.next()).toBe(5000)
		expect(clock.next()).toBe(5001)
		now = 4000
		expect(clock.next()).toBe(5002)
	})

	it('ignores a server time it cannot read', () => {
		const clock = new Clock(() => 1000)
		clock.adjust('not a time', 0, 0)
		expect(clock.next()).toBe(1000)
	})
})
