import type { Access, Attachment, Category, Changes, ListGroup, ListPref, Member, Mutation, Setting, Snapshot, Step, Task, TaskList, TaskPref } from '../api/types.ts'

/**
 * The data as the server last sent it, and the same data with this tab's own changes on top.
 * See docs/sync.md#reading-changes and docs/nextcloud-app.md#how-it-works.
 */

export interface ServerState {
	lists: Map<string, TaskList>
	/** The members of the lists, by member ID. Only the server changes them. */
	members: Map<string, Member>
	/** The user's access, by list ID. */
	access: Map<string, Access>
	/** The user's own settings for lists, by list ID. */
	listPrefs: Map<string, ListPref>
	/** The user's groups of lists. */
	listGroups: Map<string, ListGroup>
	tasks: Map<string, Task>
	steps: Map<string, Step>
	attachments: Map<string, Attachment>
	/** The user's own settings for tasks, by task ID. */
	taskPrefs: Map<string, TaskPref>
	/** The user's own categories. */
	categories: Map<string, Category>
	/** The user's settings, by key. */
	settings: Map<string, Setting>
	/** Display names, by user ID. */
	people: Map<string, string>
}

/**
 * What the user sees: the server's data with the mutations not yet in it.
 */
export interface View {
	lists: Map<string, TaskList>
	listPrefs: Map<string, ListPref>
	listGroups: Map<string, ListGroup>
	tasks: Map<string, Task>
	steps: Map<string, Step>
	attachments: Map<string, Attachment>
	taskPrefs: Map<string, TaskPref>
	categories: Map<string, Category>
	settings: Map<string, Setting>
}

/**
 * State without any data, before the first sync.
 */
export function emptyState(): ServerState {
	return {
		lists: new Map(),
		members: new Map(),
		access: new Map(),
		listPrefs: new Map(),
		listGroups: new Map(),
		tasks: new Map(),
		steps: new Map(),
		attachments: new Map(),
		taskPrefs: new Map(),
		categories: new Map(),
		settings: new Map(),
		people: new Map(),
	}
}

/**
 * The state with a response of GET /sync merged in. A row replaces the copy only if its change
 * number is higher. Deleted rows, and lists the user lost access to, are removed with what is in
 * them, and so are tasks that moved to a list the user does not have. A step or an attachment may
 * come before its task, in an earlier page; once there are no more pages, those without a task are
 * removed.
 *
 * @param state the current state, which is left unchanged
 * @param changes the response
 */
export function withChanges(state: ServerState, changes: Changes): ServerState {
	const lists = changes.lists ?? []
	const members = changes.members ?? []
	const access = changes.access ?? []
	const listPrefs = changes.listPrefs ?? []
	const listGroups = changes.listGroups ?? []
	const tasks = changes.tasks ?? []
	const steps = changes.steps ?? []
	const attachments = changes.attachments ?? []
	const taskPrefs = changes.taskPrefs ?? []
	const categories = changes.categories ?? []
	const settings = changes.settings ?? []
	const taskMoves = changes.taskMoves ?? []
	const people = changes.people ?? []
	if ([lists, members, access, listPrefs, listGroups, tasks, steps, attachments, taskPrefs, categories, settings, taskMoves, people].every((rows) => rows.length === 0)) {
		return state
	}
	const next: ServerState = {
		lists: new Map(state.lists),
		members: new Map(state.members),
		access: new Map(state.access),
		listPrefs: new Map(state.listPrefs),
		listGroups: new Map(state.listGroups),
		tasks: new Map(state.tasks),
		steps: new Map(state.steps),
		attachments: new Map(state.attachments),
		taskPrefs: new Map(state.taskPrefs),
		categories: new Map(state.categories),
		settings: new Map(state.settings),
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
	for (const member of members) {
		if (isNewer(member, next.members.get(member.id))) {
			if (member.deletedAt === null) {
				next.members.set(member.id, member)
			} else {
				next.members.delete(member.id)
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
	for (const pref of listPrefs) {
		if (isNewer(pref, next.listPrefs.get(pref.listId))) {
			next.listPrefs.set(pref.listId, pref)
		}
	}
	for (const group of listGroups) {
		if (isNewer(group, next.listGroups.get(group.id))) {
			if (group.deletedAt === null) {
				next.listGroups.set(group.id, group)
			} else {
				next.listGroups.delete(group.id)
			}
		}
	}
	for (const task of tasks) {
		if (isNewer(task, next.tasks.get(task.id))) {
			if (task.deletedAt === null) {
				next.tasks.set(task.id, task)
			} else {
				removeTask(next, task.id)
			}
		}
	}
	for (const step of steps) {
		if (isNewer(step, next.steps.get(step.id))) {
			if (step.deletedAt === null) {
				next.steps.set(step.id, step)
			} else {
				next.steps.delete(step.id)
			}
		}
	}
	for (const attachment of attachments) {
		if (isNewer(attachment, next.attachments.get(attachment.id))) {
			if (attachment.deletedAt === null) {
				next.attachments.set(attachment.id, attachment)
			} else {
				next.attachments.delete(attachment.id)
			}
		}
	}
	// The server sends a task move only when the task's list is one the user does not have.
	for (const move of taskMoves) {
		removeTask(next, move.taskId)
	}
	if (!changes.hasMore) {
		for (const children of [next.steps, next.attachments]) {
			for (const child of [...children.values()]) {
				if (!next.tasks.has(child.taskId)) {
					children.delete(child.id)
				}
			}
		}
	}
	for (const pref of taskPrefs) {
		if (isNewer(pref, next.taskPrefs.get(pref.taskId))) {
			next.taskPrefs.set(pref.taskId, pref)
		}
	}
	for (const category of categories) {
		if (isNewer(category, next.categories.get(category.id))) {
			if (category.deletedAt === null) {
				next.categories.set(category.id, category)
			} else {
				next.categories.delete(category.id)
			}
		}
	}
	for (const setting of settings) {
		if (isNewer(setting, next.settings.get(setting.key))) {
			next.settings.set(setting.key, setting)
		}
	}
	for (const person of people) {
		next.people.set(person.id, person.displayName)
	}
	return next
}

/**
 * The state with the snapshot of a list merged in, as a response of GET /sync would be: for a list
 * the user was just given (docs/sync.md#access-that-changes). A snapshot of a list the user no
 * longer has is left out.
 *
 * @param state the current state, which is left unchanged
 * @param snapshot the snapshot
 */
export function withSnapshot(state: ServerState, snapshot: Snapshot): ServerState {
	const listId = snapshot.lists[0]?.id
	if (listId === undefined || state.access.get(listId)?.granted !== true) {
		return state
	}
	return withChanges(state, { ...snapshot, cursor: '', hasMore: false, resyncRequired: false, firstDayOfWeek: 1 })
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
		return {
			lists: state.lists,
			listPrefs: state.listPrefs,
			listGroups: state.listGroups,
			tasks: state.tasks,
			steps: state.steps,
			attachments: state.attachments,
			taskPrefs: state.taskPrefs,
			categories: state.categories,
			settings: state.settings,
		}
	}
	const view: View = {
		lists: new Map(state.lists),
		listPrefs: new Map(state.listPrefs),
		listGroups: new Map(state.listGroups),
		tasks: new Map(state.tasks),
		steps: new Map(state.steps),
		attachments: new Map(state.attachments),
		taskPrefs: new Map(state.taskPrefs),
		categories: new Map(state.categories),
		settings: new Map(state.settings),
	}
	for (const mutation of mutations) {
		const fields = mutation.fields ?? {}
		const at = new Date(mutation.clock).toISOString()
		if (mutation.type === 'taskPref') {
			const pref = view.taskPrefs.get(mutation.id) ?? newTaskPref(mutation.id)
			view.taskPrefs.set(mutation.id, { ...pref, ...fields })
		} else if (mutation.type === 'listPref') {
			view.listPrefs.set(mutation.id, { ...(view.listPrefs.get(mutation.id) ?? newListPref(mutation.id)), ...fields })
		} else if (mutation.type === 'listGroup') {
			if (mutation.op === 'delete') {
				view.listGroups.delete(mutation.id)
				continue
			}
			const group = view.listGroups.get(mutation.id) ?? { id: mutation.id, name: '', position: '', seq: 0, deletedAt: null }
			view.listGroups.set(mutation.id, { ...group, ...fields })
		} else if (mutation.type === 'category') {
			if (mutation.op === 'delete') {
				view.categories.delete(mutation.id)
				continue
			}
			const category = view.categories.get(mutation.id) ?? { id: mutation.id, name: '', color: 'blue', seq: 0, deletedAt: null }
			view.categories.set(mutation.id, { ...category, ...fields })
		} else if (mutation.type === 'setting') {
			const setting = view.settings.get(mutation.id) ?? { key: mutation.id, value: false, seq: 0 }
			view.settings.set(mutation.id, { ...setting, ...fields })
		} else if (mutation.type === 'step') {
			if (mutation.op === 'delete') {
				view.steps.delete(mutation.id)
				continue
			}
			const step = view.steps.get(mutation.id) ?? newStep(mutation.id)
			view.steps.set(mutation.id, { ...step, ...fields })
		} else if (mutation.type === 'attachment') {
			// Attachments are only deleted by mutations; uploading adds them.
			view.attachments.delete(mutation.id)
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
 * Removes a list with its members and tasks.
 *
 * @param state the state to change
 * @param listId the list
 */
function removeList(state: ServerState, listId: string): void {
	state.lists.delete(listId)
	for (const member of [...state.members.values()]) {
		if (member.listId === listId) {
			state.members.delete(member.id)
		}
	}
	for (const task of [...state.tasks.values()]) {
		if (task.listId === listId) {
			removeTask(state, task.id)
		}
	}
}

/**
 * Removes a task with its steps and attachments.
 *
 * @param state the state to change
 * @param taskId the task
 */
function removeTask(state: ServerState, taskId: string): void {
	state.tasks.delete(taskId)
	for (const children of [state.steps, state.attachments]) {
		for (const child of [...children.values()]) {
			if (child.taskId === taskId) {
				children.delete(child.id)
			}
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
 * A user's settings for a task before they set any.
 *
 * @param taskId the task
 */
export function newTaskPref(taskId: string): TaskPref {
	return { taskId, myDayDate: null, myDayPosition: null, reminderAt: null, reminderTimeZone: null, seq: 0 }
}

/**
 * The preferences of a list the user has not set any of: its defaults.
 *
 * @param listId the list
 */
export function newListPref(listId: string): ListPref {
	return { listId, groupId: null, position: null, sortBy: 'manual', sortReversed: false, showCompleted: true, seq: 0 }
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

/**
 * A step as the server makes it when a mutation creates one.
 *
 * @param id its ID
 */
function newStep(id: string): Step {
	return { id, taskId: '', title: '', done: false, position: '', seq: 0, deletedAt: null }
}
