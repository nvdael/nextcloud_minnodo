/**
 * Which tasks search finds (docs/spec.md#search): those that have every word of the query in their
 * title, their note or the title of one of their steps, compared without case and without
 * accents. The cases are in testdata/search.json, which Android follows too.
 */

/**
 * Text in the form search compares it: without accents, in lower case.
 *
 * @param text the text
 */
export function fold(text: string): string {
	return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()
}

/**
 * The words of a query, folded.
 *
 * @param query what the user typed
 */
export function searchWords(query: string): string[] {
	return fold(query).split(/\s+/u).filter((word) => word !== '')
}

/**
 * Whether search finds a task.
 *
 * @param task the task
 * @param task.title its title
 * @param task.note its note
 * @param stepTitles the titles of its steps
 * @param words the words of the query, from searchWords
 */
export function isFound(task: { title: string, note: string }, stepTitles: readonly string[], words: readonly string[]): boolean {
	if (words.length === 0) {
		return false
	}
	const texts = [task.title, task.note, ...stepTitles].map(fold)
	return words.every((word) => texts.some((text) => text.includes(word)))
}
