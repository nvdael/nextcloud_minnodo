/**
 * How the files of tasks are shown (docs/spec.md#attachments).
 */

const UNITS = ['B', 'KB', 'MB', 'GB', 'TB']

/**
 * A file's size as Nextcloud shows sizes: in B, KB, MB, GB or TB of 1024 each, with at most one
 * decimal and without a thousands separator.
 *
 * @param bytes the size
 * @param locale the user's locale, for the decimal sign
 */
export function formatSize(bytes: number, locale: string): string {
	let value = bytes
	let unit = 0
	while (value >= 1024 && unit < UNITS.length - 1) {
		value /= 1024
		unit++
	}
	const number = new Intl.NumberFormat(locale, { maximumFractionDigits: unit === 0 ? 0 : 1, useGrouping: false }).format(value)
	return `${number} ${UNITS[unit]}`
}
