/**
 * Whether a key event is for a key: a letter in either case, also on a keyboard whose letters are
 * not Latin.
 *
 * @param event the key event
 * @param key the key, as `KeyboardEvent.key`
 */
export function isKey(event: Pick<KeyboardEvent, 'key' | 'code'>, key: string): boolean {
	if (event.key.toLowerCase() === key.toLowerCase()) {
		return true
	}
	return /^[a-z]$/i.test(key) && /^[^\x20-\x7F]$/.test(event.key) && event.code === `Key${key.toUpperCase()}`
}
