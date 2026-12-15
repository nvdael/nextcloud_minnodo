import type { Task, TaskList } from '../api/types.ts'

import { comparePositions, keyBetween } from './positions.ts'

/**
 * How lists and their tasks are shown. See docs/spec.md#lists and docs/spec.md#tasks.
 */

/** The longest list name (docs/data-model.md#limits). */
export const LIST_NAME_LENGTH = 255

/** The longest task title (docs/data-model.md#limits). */
export const TASK_TITLE_LENGTH = 1000

/** The longest note (docs/data-model.md#limits). */
export const NOTE_LENGTH = 50000

/**
 * A list's name split into the emoji it starts with, shown as its icon, and the rest
 * (docs/spec.md#your-own-lists): "🛒 Groceries" is 🛒 and "Groceries".
 *
 * @param name the list's name
 */
export function splitEmoji(name: string): { emoji: string | null, text: string } {
	const first = new Intl.Segmenter(undefined, { granularity: 'grapheme' }).segment(name)[Symbol.iterator]().next()
	if (first.done) {
		return { emoji: null, text: name }
	}
	const grapheme = first.value.segment
	if (!/\p{Extended_Pictographic}|\p{Regional_Indicator}/u.test(grapheme)) {
		return { emoji: null, text: name }
	}
	const text = name.slice(grapheme.length).trim()
	return text === '' ? { emoji: null, text: name } : { emoji: grapheme, text }
}

/**
 * The lists in the order of the navigation: the default list first, then the others in the order
 * they were made. The user's own order comes with list preferences.
 *
 * @param lists the lists
 */
export function sortLists(lists: Iterable<TaskList>): TaskList[] {
	return [...lists].sort((a, b) => {
		if (a.isDefault !== b.isDefault) {
			return a.isDefault ? -1 : 1
		}
		if (a.createdAt !== b.createdAt) {
			return a.createdAt < b.createdAt ? -1 : 1
		}
		return a.id < b.id ? -1 : a.id > b.id ? 1 : 0
	})
}

/**
 * The tasks that are not completed, in the list's own order, with important tasks on top (the
 * setting Move starred tasks to top, on by default).
 *
 * @param tasks the tasks of one list
 */
export function openTasks(tasks: Iterable<Task>): Task[] {
	return [...tasks]
		.filter((task) => task.completedAt === null)
		.sort((a, b) => a.important !== b.important ? (a.important ? -1 : 1) : comparePositions(a, b))
}

/**
 * The completed tasks, the most recently completed first.
 *
 * @param tasks the tasks of one list
 */
export function completedTasks(tasks: Iterable<Task>): Task[] {
	return [...tasks]
		.filter((task) => task.completedAt !== null)
		.sort((a, b) => {
			if (a.completedAt !== b.completedAt) {
				return (a.completedAt ?? '') > (b.completedAt ?? '') ? -1 : 1
			}
			return a.id < b.id ? -1 : a.id > b.id ? 1 : 0
		})
}

/**
 * A position after every task of a list, for a task added at the bottom.
 *
 * @param tasks the tasks of the list, completed ones included
 */
export function positionAtEnd(tasks: Iterable<Task>): string {
	let last: string | null = null
	for (const task of tasks) {
		if (last === null || task.position > last) {
			last = task.position
		}
	}
	return keyBetween(last, null)
}
