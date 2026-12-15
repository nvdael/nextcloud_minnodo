/**
 * Position keys: strings that sort in the intended order by plain comparison, so an item can be
 * placed between two others without changing any other item. See docs/data-model.md#positions.
 *
 * This is the algorithm of David Greenspan's "Implementing Fractional Indexing", with the digits
 * 0-9, A-Z and a-z. A key is an integer part followed by a fraction:
 *
 * - the integer part's first character gives its length: `a` to `z` for 2 to 27 characters,
 *   `A` to `Z` for 27 down to 2, for integers below zero; `a0` is zero;
 * - the fraction never ends in `0`, so there is always room before a key.
 *
 * Adding at the end increments the integer part, so a long list keeps short keys. The Kotlin
 * version follows this one step by step; both pass the cases in testdata/positions.json.
 */

const DIGITS = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz'
const ZERO = 'a0'
const SMALLEST_INTEGER = 'A' + '0'.repeat(26)

/**
 * A key between `a` and `b`. Null for `a` means the start, null for `b` the end.
 *
 * @param a the key before, or null
 * @param b the key after, or null
 * @throws {Error} when a key is not valid, or `a` is not before `b`
 */
export function keyBetween(a: string | null, b: string | null): string {
	if (a !== null) {
		validateKey(a)
	}
	if (b !== null) {
		validateKey(b)
	}
	if (a !== null && b !== null && a >= b) {
		throw new Error(`${a} >= ${b}`)
	}
	if (a === null) {
		if (b === null) {
			return ZERO
		}
		const intB = integerPart(b)
		if (intB === SMALLEST_INTEGER) {
			return intB + midpoint('', b.slice(intB.length))
		}
		if (intB < b) {
			return intB
		}
		const decremented = decrementInteger(intB)
		if (decremented === null) {
			throw new Error('cannot decrement any more')
		}
		return decremented
	}
	const intA = integerPart(a)
	const fracA = a.slice(intA.length)
	if (b === null) {
		const incremented = incrementInteger(intA)
		return incremented === null ? intA + midpoint(fracA, null) : incremented
	}
	const intB = integerPart(b)
	if (intA === intB) {
		return intA + midpoint(fracA, b.slice(intB.length))
	}
	const incremented = incrementInteger(intA)
	if (incremented === null) {
		throw new Error('cannot increment any more')
	}
	return incremented < b ? incremented : intA + midpoint(fracA, null)
}

/**
 * Orders items by position, and items with the same position by ID (docs/data-model.md#positions).
 *
 * @param a an item
 * @param a.position its position key
 * @param a.id its ID
 * @param b another item
 * @param b.position its position key
 * @param b.id its ID
 */
export function comparePositions(a: { position: string, id: string }, b: { position: string, id: string }): number {
	if (a.position !== b.position) {
		return a.position < b.position ? -1 : 1
	}
	if (a.id !== b.id) {
		return a.id < b.id ? -1 : 1
	}
	return 0
}

/**
 * A fraction between two fractions; null for `b` means the end.
 *
 * @param a the fraction before, possibly empty
 * @param b the fraction after, or null
 */
function midpoint(a: string, b: string | null): string {
	if (b !== null && a >= b) {
		throw new Error(`${a} >= ${b}`)
	}
	if (a.endsWith('0') || (b !== null && b.endsWith('0'))) {
		throw new Error('trailing zero')
	}
	if (b !== null) {
		// The common prefix stays; the rest is a midpoint of what follows it.
		let n = 0
		while ((a[n] ?? '0') === b[n]) {
			n++
		}
		if (n > 0) {
			return b.slice(0, n) + midpoint(a.slice(n), b.slice(n))
		}
	}
	const digitA = a === '' ? 0 : DIGITS.indexOf(a[0])
	const digitB = b === null ? DIGITS.length : DIGITS.indexOf(b[0])
	if (digitB - digitA > 1) {
		return DIGITS[Math.round((digitA + digitB) / 2)]
	}
	// The first digits are next to each other.
	if (b !== null && b.length > 1) {
		return b.slice(0, 1)
	}
	return DIGITS[digitA] + midpoint(a.slice(1), null)
}

/**
 * The length of an integer part, from its first character.
 *
 * @param head the first character
 */
function integerLength(head: string): number {
	if (head >= 'a' && head <= 'z') {
		return head.charCodeAt(0) - 'a'.charCodeAt(0) + 2
	}
	if (head >= 'A' && head <= 'Z') {
		return 'Z'.charCodeAt(0) - head.charCodeAt(0) + 2
	}
	throw new Error(`invalid order key head: ${head}`)
}

/**
 * The integer part of a key.
 *
 * @param key the key
 */
function integerPart(key: string): string {
	const length = integerLength(key.charAt(0))
	if (length > key.length) {
		throw new Error(`invalid order key: ${key}`)
	}
	return key.slice(0, length)
}

/**
 * Throws when a key is not one this algorithm makes.
 *
 * @param key the key
 */
function validateKey(key: string): void {
	if (key === SMALLEST_INTEGER || !/^[0-9A-Za-z]+$/.test(key)) {
		throw new Error(`invalid order key: ${key}`)
	}
	if (key.slice(integerPart(key).length).endsWith('0')) {
		throw new Error(`invalid order key: ${key}`)
	}
}

/**
 * The next integer, or null after the largest.
 *
 * @param integer an integer part
 */
function incrementInteger(integer: string): string | null {
	const head = integer.charAt(0)
	const digits = integer.slice(1).split('')
	let carry = true
	for (let i = digits.length - 1; carry && i >= 0; i--) {
		const digit = DIGITS.indexOf(digits[i]) + 1
		if (digit === DIGITS.length) {
			digits[i] = '0'
		} else {
			digits[i] = DIGITS[digit]
			carry = false
		}
	}
	if (!carry) {
		return head + digits.join('')
	}
	if (head === 'Z') {
		return ZERO
	}
	if (head === 'z') {
		return null
	}
	const nextHead = String.fromCharCode(head.charCodeAt(0) + 1)
	if (nextHead > 'a') {
		digits.push('0')
	} else {
		digits.pop()
	}
	return nextHead + digits.join('')
}

/**
 * The integer before, or null before the smallest.
 *
 * @param integer an integer part
 */
function decrementInteger(integer: string): string | null {
	const head = integer.charAt(0)
	const digits = integer.slice(1).split('')
	const largest = DIGITS.charAt(DIGITS.length - 1)
	let borrow = true
	for (let i = digits.length - 1; borrow && i >= 0; i--) {
		const digit = DIGITS.indexOf(digits[i]) - 1
		if (digit === -1) {
			digits[i] = largest
		} else {
			digits[i] = DIGITS[digit]
			borrow = false
		}
	}
	if (!borrow) {
		return head + digits.join('')
	}
	if (head === 'a') {
		return 'Z' + largest
	}
	if (head === 'A') {
		return null
	}
	const nextHead = String.fromCharCode(head.charCodeAt(0) - 1)
	if (nextHead < 'Z') {
		digits.push(largest)
	} else {
		digits.pop()
	}
	return nextHead + digits.join('')
}
