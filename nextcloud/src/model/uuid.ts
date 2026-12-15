/**
 * UUIDs in lower case, as the server wants them. See docs/data-model.md#identifiers.
 *
 * Made with crypto.getRandomValues(), which works on every page: crypto.randomUUID() is missing
 * on a Nextcloud served over plain HTTP.
 */

/**
 * A version 7 UUID: time-ordered, for new rows.
 *
 * @param millis the time it starts with, in milliseconds since 1970
 */
export function uuidV7(millis: number = Date.now()): string {
	const bytes = randomBytes()
	let time = millis
	for (let i = 5; i >= 0; i--) {
		bytes[i] = time % 256
		time = Math.floor(time / 256)
	}
	bytes[6] = (bytes[6] & 0x0f) | 0x70
	bytes[8] = (bytes[8] & 0x3f) | 0x80
	return format(bytes)
}

/**
 * A version 4 UUID: random, for the ID of this browser tab as a device.
 */
export function uuidV4(): string {
	const bytes = randomBytes()
	bytes[6] = (bytes[6] & 0x0f) | 0x40
	bytes[8] = (bytes[8] & 0x3f) | 0x80
	return format(bytes)
}

/**
 * 16 random bytes.
 */
function randomBytes(): Uint8Array {
	return crypto.getRandomValues(new Uint8Array(16))
}

/**
 * The bytes as 8-4-4-4-12 hexadecimal digits.
 *
 * @param bytes the 16 bytes
 */
function format(bytes: Uint8Array): string {
	const hex = Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
	return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`
}
