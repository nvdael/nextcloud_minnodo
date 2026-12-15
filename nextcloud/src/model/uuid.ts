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
 * A version 5 UUID: derived from a name, so that two devices arrive at the same ID on their own.
 *
 * @param namespace the namespace, a UUID
 * @param name the name
 */
export function uuidV5(namespace: string, name: string): string {
	const space = namespace.replaceAll('-', '')
	const nameBytes = new TextEncoder().encode(name)
	const input = new Uint8Array(16 + nameBytes.length)
	for (let i = 0; i < 16; i++) {
		input[i] = Number.parseInt(space.slice(i * 2, i * 2 + 2), 16)
	}
	input.set(nameBytes, 16)
	const bytes = sha1(input).slice(0, 16)
	bytes[6] = (bytes[6] & 0x0f) | 0x50
	bytes[8] = (bytes[8] & 0x3f) | 0x80
	return format(bytes)
}

/**
 * The SHA-1 hash of some bytes, for version 5 UUIDs only. Written out because crypto.subtle is
 * missing on a Nextcloud served over plain HTTP, and is asynchronous.
 *
 * @param input the bytes
 */
function sha1(input: Uint8Array): Uint8Array {
	// Padding: a 1 bit, zeros, and the length in bits as a 64-bit number, to a multiple of 64 bytes.
	const length = Math.ceil((input.length + 9) / 64) * 64
	const message = new Uint8Array(length)
	message.set(input)
	message[input.length] = 0x80
	const view = new DataView(message.buffer)
	view.setUint32(length - 8, Math.floor(input.length / 0x20000000))
	view.setUint32(length - 4, (input.length * 8) >>> 0)

	const h = [0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476, 0xc3d2e1f0]
	const w = new Uint32Array(80)
	for (let block = 0; block < length; block += 64) {
		for (let i = 0; i < 16; i++) {
			w[i] = view.getUint32(block + i * 4)
		}
		for (let i = 16; i < 80; i++) {
			w[i] = rotate(w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16], 1)
		}
		let [a, b, c, d, e] = h
		for (let i = 0; i < 80; i++) {
			let f: number
			let k: number
			if (i < 20) {
				f = (b & c) | (~b & d)
				k = 0x5a827999
			} else if (i < 40) {
				f = b ^ c ^ d
				k = 0x6ed9eba1
			} else if (i < 60) {
				f = (b & c) | (b & d) | (c & d)
				k = 0x8f1bbcdc
			} else {
				f = b ^ c ^ d
				k = 0xca62c1d6
			}
			const next = (rotate(a, 5) + f + e + k + w[i]) >>> 0
			e = d
			d = c
			c = rotate(b, 30)
			b = a
			a = next
		}
		h[0] = (h[0] + a) >>> 0
		h[1] = (h[1] + b) >>> 0
		h[2] = (h[2] + c) >>> 0
		h[3] = (h[3] + d) >>> 0
		h[4] = (h[4] + e) >>> 0
	}
	const digest = new Uint8Array(20)
	const out = new DataView(digest.buffer)
	h.forEach((value, i) => out.setUint32(i * 4, value))
	return digest
}

/**
 * A 32-bit number rotated to the left.
 *
 * @param value the number
 * @param bits by how many bits
 */
function rotate(value: number, bits: number): number {
	return ((value << bits) | (value >>> (32 - bits))) >>> 0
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
