import type { Mutation, Repeat, Task, TaskList } from '../api/types.ts'
import type { ServerState } from '../model/state.ts'

import { getCurrentUser } from '@nextcloud/auth'
import { defineStore } from 'pinia'
import { computed, ref, shallowRef } from 'vue'
import { fetchChanges, sendMutations } from '../api/sync.ts'
import { Clock } from '../model/clock.ts'
import { today } from '../model/dates.ts'
import { completedTasks, openTasks, positionAtEnd, sortLists } from '../model/lists.ts'
import { nextTaskFields, nextTaskId } from '../model/repeat.ts'
import { applyMutations, emptyState, withChanges } from '../model/state.ts'
import { uuidV4, uuidV7 } from '../model/uuid.ts'

/**
 * All data from /sync, and this tab's changes on their way to the server. See
 * docs/nextcloud-app.md#how-it-works and docs/sync.md.
 *
 * Every change is shown at once and sent right away. A mutation stays on top of the server's data
 * until a sync after the server answered it, so the screen never flips back while it is on its
 * way. A rejected mutation is dropped, which puts the server's data back.
 */

/** The most mutations in one POST /sync. */
const BATCH_SIZE = 500

interface Entry {
	mutation: Mutation
	/** queued: to send; sending: in a request; sent: answered, waiting for a sync after it. */
	state: 'queued' | 'sending' | 'sent'
	/** For sent entries: how many syncs had started when the server answered. */
	answeredAfter?: number
}

export type Problem = 'rejected' | 'offline'

export const useSyncStore = defineStore('minnodo-sync', () => {
	const userId = getCurrentUser()?.uid ?? ''
	const deviceId = uuidV4()
	const clock = new Clock()

	const server = shallowRef<ServerState>(emptyState())
	const cursor = ref('')
	/** Whether the first sync has finished. */
	const loaded = ref(false)
	/** Whether the server could not be reached at the last attempt. */
	const offline = ref(false)
	const entries = ref<Entry[]>([])
	/** Told about problems the user should hear about. */
	const listeners: ((problem: Problem) => void)[] = []

	const view = computed(() => applyMutations(server.value, entries.value.map((entry) => entry.mutation), userId))
	const lists = computed(() => sortLists(view.value.lists.values()))
	const defaultList = computed(() => lists.value.find((list) => list.isDefault) ?? null)
	const openCounts = computed(() => {
		const counts = new Map<string, number>()
		for (const task of view.value.tasks.values()) {
			if (task.completedAt === null) {
				counts.set(task.listId, (counts.get(task.listId) ?? 0) + 1)
			}
		}
		return counts
	})

	/**
	 * A list, if the user has it.
	 *
	 * @param listId the list
	 */
	function list(listId: string): TaskList | null {
		return view.value.lists.get(listId) ?? null
	}

	/**
	 * A task, if the user has it.
	 *
	 * @param taskId the task
	 */
	function task(taskId: string): Task | null {
		return view.value.tasks.get(taskId) ?? null
	}

	/**
	 * Whether the user owns a list: only the owner renames or deletes it.
	 *
	 * @param listId the list
	 */
	function isOwner(listId: string): boolean {
		return list(listId)?.ownerId === userId
	}

	/**
	 * The tasks of a list, all of them.
	 *
	 * @param listId the list
	 */
	function tasksOf(listId: string): Task[] {
		return [...view.value.tasks.values()].filter((task) => task.listId === listId)
	}

	/**
	 * How many tasks of a list are not completed.
	 *
	 * @param listId the list
	 */
	function openCount(listId: string): number {
		return openCounts.value.get(listId) ?? 0
	}

	/**
	 * The open tasks of a list, in order.
	 *
	 * @param listId the list
	 */
	function openTasksOf(listId: string): Task[] {
		return openTasks(tasksOf(listId))
	}

	/**
	 * The completed tasks of a list, in order.
	 *
	 * @param listId the list
	 */
	function completedTasksOf(listId: string): Task[] {
		return completedTasks(tasksOf(listId))
	}

	/**
	 * Calls a function on each problem the user should hear about.
	 *
	 * @param listener the function
	 */
	function onProblem(listener: (problem: Problem) => void): void {
		listeners.push(listener)
	}

	/**
	 * Reports a problem to the listeners.
	 *
	 * @param problem the problem
	 */
	function report(problem: Problem): void {
		for (const listener of listeners) {
			listener(problem)
		}
	}

	let running: Promise<void> | null = null
	let following: Promise<void> | null = null
	let pullsStarted = 0

	/**
	 * Gets the changes from the server. The promise is kept when a sync that started after the
	 * call has finished, also when one was running already. It never fails: a sync that does not
	 * reach the server sets offline.
	 */
	function pull(): Promise<void> {
		if (running === null) {
			running = pullAll().finally(() => {
				running = null
			})
			return running
		}
		following ??= running.then(() => {
			following = null
			return pull()
		})
		return following
	}

	/**
	 * Gets pages of changes until there are no more.
	 */
	async function pullAll(): Promise<void> {
		const generation = ++pullsStarted
		try {
			let more = true
			while (more) {
				const sentAt = Date.now()
				const changes = await fetchChanges(cursor.value)
				clock.adjust(changes.serverTime, sentAt, Date.now())
				if (changes.resyncRequired) {
					// The cursor is older than the server's clean-up: start over (docs/sync.md#tombstones-and-full-resync).
					server.value = emptyState()
					cursor.value = ''
					continue
				}
				server.value = withChanges(server.value, changes)
				cursor.value = changes.cursor
				more = changes.hasMore
			}
			// The server's data now has every mutation it answered before this sync started.
			entries.value = entries.value.filter((entry) => entry.state !== 'sent' || (entry.answeredAfter ?? 0) >= generation)
			loaded.value = true
			offline.value = false
		} catch {
			setOffline()
		}
	}

	let sending = false

	/**
	 * Sends the queued mutations, a batch at a time. Mutations that do not reach the server stay
	 * queued, for the next try.
	 */
	async function flush(): Promise<void> {
		if (sending) {
			return
		}
		const batch = entries.value.filter((entry) => entry.state === 'queued').slice(0, BATCH_SIZE)
		if (batch.length === 0) {
			return
		}
		sending = true
		for (const entry of batch) {
			entry.state = 'sending'
		}
		try {
			const sentAt = Date.now()
			const { serverTime, results } = await sendMutations(deviceId, batch.map((entry) => entry.mutation))
			clock.adjust(serverTime, sentAt, Date.now())
			offline.value = false
			let rejected = false
			batch.forEach((entry, index) => {
				if (results[index]?.status === 'rejected') {
					rejected = true
					drop(entry)
				} else {
					entry.state = 'sent'
					entry.answeredAfter = pullsStarted
				}
			})
			if (rejected) {
				report('rejected')
			}
			void pull()
		} catch {
			for (const entry of batch) {
				entry.state = 'queued'
			}
			setOffline()
			return
		} finally {
			sending = false
		}
		void flush()
	}

	/**
	 * Removes an entry.
	 *
	 * @param entry the entry
	 */
	function drop(entry: Entry): void {
		entries.value = entries.value.filter((other) => other !== entry)
	}

	/**
	 * Marks the server as unreachable, and tells the user once.
	 */
	function setOffline(): void {
		if (!offline.value) {
			offline.value = true
			report('offline')
		}
	}

	/**
	 * Syncs: sends what is queued, then gets the changes. For polling and when the tab becomes
	 * visible again.
	 */
	async function sync(): Promise<void> {
		await flush()
		await pull()
	}

	/**
	 * Queues a mutation and sends it.
	 *
	 * @param mutation the mutation, without its clock
	 */
	function mutate(mutation: Omit<Mutation, 'clock'>): void {
		entries.value = [...entries.value, { mutation: { ...mutation, clock: clock.next() }, state: 'queued' }]
		void flush()
	}

	/**
	 * Creates a list.
	 *
	 * @param name its name
	 * @return the new list's ID
	 */
	function createList(name: string): string {
		const id = uuidV7()
		mutate({ type: 'list', op: 'upsert', id, fields: { name } })
		return id
	}

	/**
	 * Renames a list.
	 *
	 * @param listId the list
	 * @param name the new name
	 */
	function renameList(listId: string, name: string): void {
		mutate({ type: 'list', op: 'upsert', id: listId, fields: { name } })
	}

	/**
	 * Deletes a list and its tasks.
	 *
	 * @param listId the list
	 */
	function deleteList(listId: string): void {
		mutate({ type: 'list', op: 'delete', id: listId })
	}

	/**
	 * Adds a task at the bottom of a list.
	 *
	 * @param listId the list
	 * @param title its title
	 */
	function addTask(listId: string, title: string): void {
		const position = positionAtEnd(tasksOf(listId))
		mutate({ type: 'task', op: 'upsert', id: uuidV7(), fields: { listId, title, position } })
	}

	/**
	 * Completes a task, or makes it active again. Completing a repeating task creates the next one,
	 * unless it is there already (docs/sync.md#repeating-tasks).
	 *
	 * @param taskId the task
	 * @param completed whether it is completed
	 */
	function setCompleted(taskId: string, completed: boolean): void {
		const current = task(taskId)
		const completedAt = completed ? new Date(clock.next()).toISOString() : null
		mutate({ type: 'task', op: 'upsert', id: taskId, fields: { completedAt } })
		if (completed && current !== null && current.completedAt === null && current.repeat !== null) {
			const nextId = nextTaskId(taskId)
			if (task(nextId) === null) {
				mutate({ type: 'task', op: 'upsert', id: nextId, fields: nextTaskFields({ ...current, repeat: current.repeat }) })
			}
		}
	}

	/**
	 * Marks a task as important, or not.
	 *
	 * @param taskId the task
	 * @param important whether it is important
	 */
	function setImportant(taskId: string, important: boolean): void {
		mutate({ type: 'task', op: 'upsert', id: taskId, fields: { important } })
	}

	/**
	 * Changes the title of a task.
	 *
	 * @param taskId the task
	 * @param title the new title, not empty
	 */
	function renameTask(taskId: string, title: string): void {
		mutate({ type: 'task', op: 'upsert', id: taskId, fields: { title } })
	}

	/**
	 * Changes the note of a task.
	 *
	 * @param taskId the task
	 * @param note the new note, possibly empty
	 */
	function setNote(taskId: string, note: string): void {
		mutate({ type: 'task', op: 'upsert', id: taskId, fields: { note } })
	}

	/**
	 * Sets or removes the due date of a task. Without a due date a task does not repeat, as in To Do.
	 *
	 * @param taskId the task
	 * @param dueDate the date as YYYY-MM-DD, or null
	 */
	function setDueDate(taskId: string, dueDate: string | null): void {
		const fields: Partial<Task> = dueDate === null && task(taskId)?.repeat ? { dueDate, repeat: null } : { dueDate }
		mutate({ type: 'task', op: 'upsert', id: taskId, fields })
	}

	/**
	 * Sets or removes the repeat of a task. A task that gets a repeat without a due date is due
	 * today (docs/spec.md#repeating-tasks).
	 *
	 * @param taskId the task
	 * @param repeat the repeat rule, or null
	 */
	function setRepeat(taskId: string, repeat: Repeat | null): void {
		const fields: Partial<Task> = repeat !== null && task(taskId)?.dueDate === null ? { repeat, dueDate: today() } : { repeat }
		mutate({ type: 'task', op: 'upsert', id: taskId, fields })
	}

	/**
	 * Deletes a task.
	 *
	 * @param taskId the task
	 */
	function deleteTask(taskId: string): void {
		mutate({ type: 'task', op: 'delete', id: taskId })
	}

	return {
		loaded,
		offline,
		lists,
		defaultList,
		list,
		task,
		isOwner,
		openCount,
		openTasksOf,
		completedTasksOf,
		onProblem,
		pull,
		sync,
		createList,
		renameList,
		deleteList,
		addTask,
		setCompleted,
		setImportant,
		renameTask,
		setNote,
		setDueDate,
		setRepeat,
		deleteTask,
	}
})
