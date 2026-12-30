/**
 * The administrator's settings as the administration page shows them
 * (docs/nextcloud-app.md#administration-settings): the server keeps bytes, the page shows MB and GB
 * of 1024 each, as Nextcloud shows sizes.
 */

export const MIN_POLL_INTERVAL = 2
export const MAX_POLL_INTERVAL = 60

const MB = 1024 * 1024
const GB = 1024 * MB

/**
 * A number the administrator typed, with a point or a comma as decimal sign; NaN when it is not one.
 *
 * @param value what the field holds
 */
export function parseNumber(value: string | number): number {
	if (typeof value === 'number') {
		return value
	}
	const text = value.trim().replace(',', '.')
	return text === '' || !/^\d*\.?\d*$/.test(text) ? Number.NaN : Number(text)
}

/**
 * Whether a sync interval may be saved: whole seconds from 2 to 60.
 *
 * @param seconds the interval
 */
export function isValidPollInterval(seconds: number): boolean {
	return Number.isInteger(seconds) && seconds >= MIN_POLL_INTERVAL && seconds <= MAX_POLL_INTERVAL
}

/**
 * Whether a largest attachment may be saved: whole MB, at least 1.
 *
 * @param megabytes the size
 */
export function isValidMaxAttachmentSize(megabytes: number): boolean {
	return Number.isInteger(megabytes) && megabytes >= 1
}

/**
 * Whether a space per user may be saved: GB with at most one decimal, more than 0.
 *
 * @param gigabytes the space
 */
export function isValidAttachmentQuota(gigabytes: number): boolean {
	return Number.isFinite(gigabytes) && gigabytes > 0 && Math.abs(Math.round(gigabytes * 10) - gigabytes * 10) < 1e-9
}

/**
 * Whether a client ID of Microsoft may be saved: a UUID, as Microsoft shows it.
 *
 * @param id the client ID
 */
export function isValidClientId(id: string): boolean {
	return /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(id)
}

/**
 * Bytes as MB, rounded to whole MB.
 *
 * @param bytes the size
 */
export function toMegabytes(bytes: number): number {
	return Math.round(bytes / MB)
}

/**
 * @param megabytes the size
 */
export function fromMegabytes(megabytes: number): number {
	return megabytes * MB
}

/**
 * Bytes as GB, rounded to one decimal.
 *
 * @param bytes the size
 */
export function toGigabytes(bytes: number): number {
	return Math.round(bytes / GB * 10) / 10
}

/**
 * @param gigabytes the size
 */
export function fromGigabytes(gigabytes: number): number {
	return Math.round(gigabytes * GB)
}
