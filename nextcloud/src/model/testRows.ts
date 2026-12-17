import type { Attachment, Category, ListGroup, ListPref, Member, Step, Task, TaskList } from '../api/types.ts'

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
 * A member of a list: a user, unless it says otherwise.
 *
 * @param fields the fields that differ from a plain member
 */
export function aMember(fields: Partial<Member> & { id: string, listId: string }): Member {
	return {
		type: 'user',
		principal: 'bram',
		displayName: 'Bram',
		state: 'member',
		addedBy: 'anna',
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

/**
 * A file of a task.
 *
 * @param fields the fields that differ from a plain file
 */
export function anAttachment(fields: Partial<Attachment> & { id: string, taskId: string }): Attachment {
	return {
		name: 'receipt.pdf',
		mimeType: 'application/pdf',
		size: 2048,
		uploadedBy: 'anna',
		createdAt: '2026-12-01T09:00:00.000Z',
		seq: 1,
		deletedAt: null,
		...fields,
	}
}

/**
 * The user's preferences for a list.
 *
 * @param fields the fields that differ from the defaults
 */
export function aListPref(fields: Partial<ListPref> & { listId: string }): ListPref {
	return { groupId: null, position: null, sortBy: 'manual', sortReversed: false, showCompleted: true, seq: 1, ...fields }
}

/**
 * A group of lists.
 *
 * @param fields the fields that differ from a plain group
 */
export function aListGroup(fields: Partial<ListGroup> & { id: string, position: string }): ListGroup {
	return { name: 'Home', seq: 1, deletedAt: null, ...fields }
}

/**
 * A category of the user.
 *
 * @param fields the fields that differ from a plain category
 */
export function aCategory(fields: Partial<Category> & { id: string, name: string }): Category {
	return { color: 'blue', seq: 1, deletedAt: null, ...fields }
}
