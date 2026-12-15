import type { Access, Changes, Mutation, Task, TaskList, TaskPref } from '../api/types.ts'

/**
 * The data as the server last sent it, and the same data with this tab's own changes on top.
 * See docs/sync.md#reading-changes and docs/nextcloud-app.md#how-it-works.
 */

export interface ServerState {
	lists: Map<string, TaskList>
	/** The user's access, by list ID. */
	access: Map<string, Access>
	tasks: Map<string, Task>
	/** The user's own settings for tasks, by task ID. */
	taskPrefs: Map<string, TaskPref>
	/** Display names, by user ID. */
	people: Map<string, string>
}

/**
 * What the user sees: the server's data with the mutations not yet in it.
 */
export interface View {
	lists: Map<string, TaskList>
	tasks: Map<string, Task>
	taskPrefs: Map<string, TaskPref>
}

/**
 * State without any data, before the first sync.
 */
export function emptyState(): ServerState {
	return { lists: new Map(), access: new Map(), tasks: new Map(), taskPrefs: new Map(), people: new Map() }
}

/**
 * The state with a response of GET /sync merged in. A row replaces the copy only if its change
 * number is higher. Deleted rows, and lists the user lost access to, are removed with their tasks.
 *
 * @param state the current state, which is left unchanged
 * @param changes the response
 */
export function withChanges(state: ServerState, changes: Changes): ServerState {
	const lists = changes.lists ?? []
	const access = changes.access ?? []
	const tasks = changes.tasks ?? []
	const taskPrefs = changes.taskPrefs ?? []
	const people = changes.people ?? []
	if (lists.length + access.length + tasks.length + taskPrefs.length + people.length === 0) {
		return state
	}
	const next: ServerState = {
		lists: new Map(state.lists),
		access: new Map(state.access),
		tasks: new Map(state.tasks),
		taskPrefs: new Map(state.taskPrefs),
		people: new Map(state.people),
	}
	for (const list of lists) {
		if (isNewer(list, next.lists.get(list.id))) {
			if (list.deletedAt === null) {
				next.lists.set(list.id, list)
			} else {
				removeList(next, list.id)
			}
		}
	}
	for (const row of access) {
		if (isNewer(row, next.access.get(row.listId))) {
			next.access.set(row.listId, row)
			if (!row.granted) {
				removeList(next, row.listId)
			}
		}
	}
	for (const task of tasks) {
		if (isNewer(task, next.tasks.get(task.id))) {
			if (task.deletedAt === null) {
				next.tasks.set(task.id, task)
			} else {
				next.tasks.delete(task.id)
			}
		}
	}
	for (const pref of taskPrefs) {
		if (isNewer(pref, next.taskPrefs.get(pref.taskId))) {
			next.taskPrefs.set(pref.taskId, pref)
		}
	}
	for (const person of people) {
		next.people.set(person.id, person.displayName)
	}
	return next
}

/**
 * The server's data with mutations applied on top, in order. Each mutation is applied
 * as the server would apply a newer change (docs/sync.md#merging-changes), so the user sees their
 * change at once.
 *
 * @param state the server's data
 * @param mutations the mutations the server's data may not have yet
 * @param userId the current user
 */
export function applyMutations(state: ServerState, mutations: readonly Mutation[], userId: string): View {
	if (mutations.length === 0) {
		return { lists: state.lists, tasks: state.tasks, taskPrefs: state.taskPrefs }
	}
	const view: View = { lists: new Map(state.lists), tasks: new Map(state.tasks), taskPrefs: new Map(state.taskPrefs) }
	for (const mutation of mutations) {
		const fields = mutation.fields ?? {}
		const at = new Date(mutation.clock).toISOString()
		if (mutation.type === 'taskPref') {
			const pref = view.taskPrefs.get(mutation.id) ?? { taskId: mutation.id, myDayDate: null, myDayPosition: null, seq: 0 }
			view.taskPrefs.set(mutation.id, { ...pref, ...fields })
		} else if (mutation.type === 'list') {
			if (mutation.op === 'delete') {
				view.lists.delete(mutation.id)
				for (const task of [...view.tasks.values()]) {
					if (task.listId === mutation.id) {
						view.tasks.delete(task.id)
					}
				}
				continue
			}
			const list = view.lists.get(mutation.id) ?? newList(mutation.id, userId, at)
			view.lists.set(mutation.id, { ...list, ...fields })
		} else {
			if (mutation.op === 'delete') {
				view.tasks.delete(mutation.id)
				continue
			}
			const existing = view.tasks.get(mutation.id)
			const task: Task = { ...(existing ?? newTask(mutation.id, userId, at)), ...fields }
			if (existing !== undefined && task.listId !== existing.listId && !('assigneeId' in fields)) {
				task.assigneeId = null
			}
			if ('completedAt' in fields) {
				task.completedBy = task.completedAt === null ? null : userId
			}
			view.tasks.set(mutation.id, task)
		}
	}
	return view
}

/**
 * Whether a row is newer than the copy, if there is one.
 *
 * @param row the incoming row
 * @param row.seq its change number
 * @param current the copy
 */
function isNewer(row: { seq: number }, current: { seq: number } | undefined): boolean {
	return current === undefined || row.seq > current.seq
}

/**
 * Removes a list and its tasks.
 *
 * @param state the state to change
 * @param listId the list
 */
function removeList(state: ServerState, listId: string): void {
	state.lists.delete(listId)
	for (const task of [...state.tasks.values()]) {
		if (task.listId === listId) {
			state.tasks.delete(task.id)
		}
	}
}

/**
 * A list as the server makes it when a mutation creates one.
 *
 * @param id its ID
 * @param userId the current user, who owns it
 * @param createdAt the creating mutation's clock
 */
function newList(id: string, userId: string, createdAt: string): TaskList {
	return {
		id,
		ownerId: userId,
		name: '',
		theme: 'color:blue',
		isDefault: false,
		inviteToken: null,
		createdAt,
		seq: 0,
		deletedAt: null,
	}
}

/**
 * A task as the server makes it when a mutation creates one.
 *
 * @param id its ID
 * @param userId the current user, who creates it
 * @param createdAt the creating mutation's clock
 */
function newTask(id: string, userId: string, createdAt: string): Task {
	return {
		id,
		listId: '',
		title: '',
		note: '',
		important: false,
		dueDate: null,
		repeat: null,
		categories: [],
		assigneeId: null,
		position: '',
		completedAt: null,
		completedBy: null,
		previousId: null,
		createdAt,
		createdBy: userId,
		seq: 0,
		deletedAt: null,
	}
}
