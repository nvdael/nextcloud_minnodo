import type { Step, Task, TaskList } from '../api/types.ts'

/**
 * Rows for the tests, as the server sends them.
 */

/**
 * A list.
 *
 * @param fields the fields that differ from a plain list
 */
export function aList(fields: Partial<TaskList> & { id: string }): TaskList {
	return {
		ownerId: 'anna',
		name: 'Groceries',
		theme: 'color:blue',
		isDefault: false,
		inviteToken: null,
		createdAt: '2026-12-14T09:00:00.000Z',
		seq: 1,
		deletedAt: null,
		...fields,
	}
}

/**
 * A task.
 *
 * @param fields the fields that differ from a plain task
 */
export function aTask(fields: Partial<Task> & { id: string, listId: string }): Task {
	return {
		title: 'Milk',
		note: '',
		important: false,
		dueDate: null,
		repeat: null,
		categories: [],
		assigneeId: null,
		position: 'a0',
		completedAt: null,
		completedBy: null,
		previousId: null,
		createdAt: '2026-12-14T09:00:00.000Z',
		createdBy: 'anna',
		seq: 1,
		deletedAt: null,
		...fields,
	}
}

/**
 * A step.
 *
 * @param fields the fields that differ from a plain step
 */
export function aStep(fields: Partial<Step> & { id: string, taskId: string }): Step {
	return {
		title: 'Oat',
		done: false,
		position: 'a0',
		seq: 1,
		deletedAt: null,
		...fields,
	}
}
