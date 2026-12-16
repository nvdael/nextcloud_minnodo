import type { SortBy, Task } from '../api/types.ts'

/**
 * The sort choices of a list or a smart list (docs/spec.md#showing-a-list). Each sorts by one
 * thing; tasks that are equal in it keep the order they had. The cases, shared with Android, are
 * in testdata/sorting.json.
 *
 * - importance: important tasks first;
 * - dueDate: the earliest due date first, tasks without one last;
 * - myDay: tasks in My Day first;
 * - title: alphabetically, as the user's language sorts;
 * - createdAt: the newest first.
 *
 * Reversed turns that around, except that tasks without a due date stay last.
 */

export interface SortContext {
	/** Whether a task is in the user's My Day today. */
	isInMyDay: (task: Task) => boolean
	/** Compares two titles as the user's language sorts them. */
	compareTitles: (a: string, b: string) => number
}

/**
 * Tasks in a sort order.
 *
 * @param tasks the tasks, in the order without a sort choice
 * @param sortBy the sort choice; manual keeps the order
 * @param reversed whether to reverse it
 * @param context what the sort orders need to know
 */
export function sortTasks(tasks: readonly Task[], sortBy: SortBy, reversed: boolean, context: SortContext): Task[] {
	if (sortBy === 'manual') {
		return [...tasks]
	}
	const direction = reversed ? -1 : 1
	const compare: Record<Exclude<SortBy, 'manual'>, (a: Task, b: Task) => number> = {
		importance: (a, b) => Number(b.important) - Number(a.important),
		dueDate: (a, b) => a.dueDate === b.dueDate ? 0 : (a.dueDate ?? '') < (b.dueDate ?? '') ? -1 : 1,
		myDay: (a, b) => Number(context.isInMyDay(b)) - Number(context.isInMyDay(a)),
		title: (a, b) => context.compareTitles(a.title, b.title),
		createdAt: (a, b) => a.createdAt === b.createdAt ? 0 : a.createdAt > b.createdAt ? -1 : 1,
	}
	return [...tasks].sort((a, b) => {
		if (sortBy === 'dueDate' && (a.dueDate === null) !== (b.dueDate === null)) {
			return a.dueDate === null ? 1 : -1
		}
		return direction * compare[sortBy](a, b)
	})
}
