import { describe, expect, it } from 'vitest'
import { formatSize } from './files.ts'

describe('files', () => {
	it.each([
		[0, '0 B'],
		[1023, '1023 B'],
		[1024, '1 KB'],
		[1536, '1.5 KB'],
		[25 * 1024 * 1024, '25 MB'],
		[1.25 * 1024 * 1024 * 1024, '1.3 GB'],
	])('shows %d bytes as %s', (bytes, expected) => {
		expect(formatSize(bytes, 'en')).toBe(expected)
	})

	it('writes the decimal sign of the locale', () => {
		expect(formatSize(1536, 'nl')).toBe('1,5 KB')
	})
})
