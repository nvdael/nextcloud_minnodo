import type { Attachment, Category, ListPref, Member, Mutation, Repeat, SortBy, Step, Task, TaskList } from '../api/types.ts'
import type { NavigationEntry, Placed } from '../model/navigation.ts'
import type { SettingKey, Settings } from '../model/settings.ts'
import type { PlannedFilter, SmartListData, SmartListId } from '../model/smartLists.ts'
import type { ServerState } from '../model/state.ts'
import type { ColorName } from '../model/themes.ts'

import { getCurrentUser } from '@nextcloud/auth'
import { getCanonicalLocale, getFirstDay } from '@nextcloud/l10n'
import { defineStore } from 'pinia'
import { computed, ref, shallowRef } from 'vue'
import { maxAttachmentSize, uploadAttachment } from '../api/attachments.ts'
import * as shareApi from '../api/share.ts'
import { fetchChanges, sendMutations } from '../api/sync.ts'
import { categoryColor as colorOfCategory, findCategory, nextColor, renamed, sameName, withCategory } from '../model/categories.ts'
import { Clock } from '../model/clock.ts'
import { daysBetween, today } from '../model/dates.ts'
import { completedTasks, LIST_NAME_LENGTH, openTasks, positionAtEnd, positionAtStart, sortSteps, stepCounts } from '../model/lists.ts'
import { between, listsInOrder, navigation, placeAt, placedEntry } from '../model/navigation.ts'
import { keyBetween } from '../model/positions.ts'
import { browserTimeZone, moveReminder } from '../model/reminders.ts'
import { nextStepId, nextTaskFields, nextTaskId, weekStartOf } from '../model/repeat.ts'
import { isFound, searchWords } from '../model/search.ts'
import { settingsOf } from '../model/settings.ts'
import * as smartLists from '../model/smartLists.ts'
import { sortTasks } from '../model/sorting.ts'
import { applyMutations, emptyState, newListPref, withChanges, withSnapshot } from '../model/state.ts'
import { uuidV4, uuidV7 } from '../model/uuid.ts'
import { playCompletionSound } from '../sound.ts'

/**
 * All data from /sync, and this tab's changes on their way to the server. See
 * docs/nextcloud-app.md#how-it-works and docs/sync.md.
 *
 * Every change is shown at once and sent right away. A mutation stays on top of the server's data
 * until a sync after the server answered it, so the screen never flips back while it is on its
 * way. A rejected mutation is dropped, which puts the server's data back.
 */

/**
 * What a new task gets besides its title: what the bar to add a task set, or the property of the
 * smart list it was added in (docs/spec.md#adding-a-task).
 */
export interface NewTaskExtras {
	important?: boolean
	dueDate?: string
	repeat?: Repeat
	assigneeId?: string
	/** Whether to add it to My Day. */
	myDay?: boolean
	/** The user's reminder, in ISO 8601. */
	reminderAt?: string
}

/** A deletion held back while the user can still undo it (docs/spec.md#working-with-tasks). */
export interface HeldDeletion {
	/** Sends the deletion, unless it was undone. */
	send(): void
	/** Brings the task back, unless the deletion was sent. */
	undo(): void
}

/** What search found in one list (docs/spec.md#search). */
export interface SearchResult {
	list: TaskList
	/** Its open tasks that were found, in the order the list shows them. */
	open: Task[]
	/** Its completed tasks that were found, the last completed first. */
	completed: Task[]
}

/** The most mutations in one POST /sync. */
const BATCH_SIZE = 500

interface Entry {
	mutation: Mutation
	/**
	 * held: shown but not sent yet, while it can be undone; queued: to send; sending: in a request;
	 * sent: answered, waiting for a sync after it.
	 */
	state: 'held' | 'queued' | 'sending' | 'sent'
	/** For sent entries: how many syncs had started when the server answered. */
	answeredAfter?: number
}

export type Problem = 'rejected' | 'offline'

/** A file on its way to the server, shown with its task until the server has it. */
export interface Upload {
	id: string
	taskId: string
	name: string
	size: number
}

/**
 * Why a file could not be added: it is larger than the largest attachment, does not fit in the
 * user's attachment quota, or did not reach the server.
 */
export type UploadProblem = 'tooLarge' | 'quotaExceeded' | 'failed'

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
	/** Today's date, for My Day and the smart lists; see refreshDay. */
	const day = ref(today())
	/** Told about problems the user should hear about. */
	const listeners: ((problem: Problem) => void)[] = []

	const view = computed(() => applyMutations(server.value, entries.value.map((entry) => entry.mutation), userId))
	/** The user's settings, the defaults for those never changed. */
	const settings = computed(() => settingsOf(view.value.settings))
	/** The lists and groups in the navigation, in the user's order. */
	const navigationTree = computed(() => navigation(view.value.lists.values(), view.value.listPrefs, view.value.listGroups.values()))
	/** The lists in the order of the navigation. */
	const lists = computed(() => listsInOrder(navigationTree.value))
	const defaultList = computed(() => navigationTree.value.defaultList)
	const collator = new Intl.Collator(getCanonicalLocale(), { sensitivity: 'accent' })
	const sortContext = {
		isInMyDay: (task: Task) => isInMyDay(task.id),
		compareTitles: collator.compare,
	}
	/** The user's categories, by name (docs/spec.md#categories). */
	const categories = computed<Category[]>(() => [...view.value.categories.values()].sort((a, b) => collator.compare(a.name, b.name)))
	const openCounts = computed(() => {
		const counts = new Map<string, number>()
		for (const task of view.value.tasks.values()) {
			if (task.completedAt === null) {
				counts.set(task.listId, (counts.get(task.listId) ?? 0) + 1)
			}
		}
		return counts
	})

	/** The steps of each task, in order. */
	const stepsByTask = computed(() => {
		const byTask = new Map<string, Step[]>()
		for (const step of view.value.steps.values()) {
			const steps = byTask.get(step.taskId)
			if (steps === undefined) {
				byTask.set(step.taskId, [step])
			} else {
				steps.push(step)
			}
		}
		for (const [taskId, steps] of byTask) {
			byTask.set(taskId, sortSteps(steps))
		}
		return byTask
	})
	const stepCountsByTask = computed(() => stepCounts(view.value.steps.values()))
	/** The attachments of each task, the oldest first. */
	const attachmentsByTask = computed(() => {
		const byTask = new Map<string, Attachment[]>()
		for (const attachment of view.value.attachments.values()) {
			byTask.set(attachment.taskId, [...(byTask.get(attachment.taskId) ?? []), attachment])
		}
		for (const attachments of byTask.values()) {
			attachments.sort((a, b) => a.createdAt.localeCompare(b.createdAt) || a.id.localeCompare(b.id))
		}
		return byTask
	})
	/** Files on their way to the server. */
	const uploads = ref<Upload[]>([])
	/** The members of each list who did not leave, in the order they were added. */
	const membersByList = computed(() => {
		const byList = new Map<string, Member[]>()
		const members = [...server.value.members.values()]
			.filter((member) => member.state === 'member')
			.sort((a, b) => a.createdAt.localeCompare(b.createdAt) || a.seq - b.seq)
		for (const member of members) {
			byList.set(member.listId, [...(byList.get(member.listId) ?? []), member])
		}
		return byList
	})

	const smartData = computed<SmartListData>(() => ({
		lists: lists.value,
		tasks: [...view.value.tasks.values()],
		taskPrefs: view.value.taskPrefs,
		today: day.value,
		timeZone: browserTimeZone(),
		// Nextcloud's own setting, or else its locale's: Minnodo has none (docs/spec.md#smart-lists).
		firstDayOfWeek: getFirstDay(),
		userId,
		starredToTop: settings.value.starredToTop,
		dueTodayInMyDay: settings.value.dueTodayInMyDay,
	}))
	const myDay = computed(() => {
		const { open, completed } = smartLists.myDay(smartData.value)
		return { open: sortSmartList('myDay', open), completed }
	})
	const important = computed(() => sortSmartList('important', smartLists.important(smartData.value)))
	const assignedToMe = computed(() => sortSmartList('assigned', smartLists.assignedToMe(smartData.value)))
	const planned = computed(() => smartLists.planned(smartData.value))
	const allByList = computed(() => smartLists.all(smartData.value).map(({ list, tasks }) => ({ list, tasks: sortSmartList('all', tasks) })))
	const completedByList = computed(() => smartLists.completed(smartData.value))
	const suggestions = computed(() => smartLists.suggestions(smartData.value, Date.now()))
	/** How many tasks each smart list shows, for the navigation. Completed has no count. */
	const smartCounts = computed<Partial<Record<SmartListId, number>>>(() => ({
		myDay: myDay.value.open.length,
		important: important.value.length,
		planned: planned.value.reduce((count, group) => count + group.tasks.length, 0),
		assigned: assignedToMe.value.length,
		all: allByList.value.reduce((count, group) => count + group.tasks.length, 0),
	}))

	/**
	 * Tasks of a smart list in the sort order the user chose for it, if any.
	 *
	 * @param smartList the smart list
	 * @param tasks its tasks, in its own order
	 */
	function sortSmartList(smartList: SmartListId, tasks: Task[]): Task[] {
		const keys = smartLists.SMART_LIST_SORTS[smartList]
		return keys === undefined ? tasks : sortTasks(tasks, settings.value[keys.by], settings.value[keys.reversed], sortContext)
	}

	/**
	 * How a smart list is sorted: manual is its own order.
	 *
	 * @param smartList the smart list
	 */
	function smartListSort(smartList: SmartListId): { sortBy: SortBy, reversed: boolean } {
		const keys = smartLists.SMART_LIST_SORTS[smartList]
		return keys === undefined
			? { sortBy: 'manual', reversed: false }
			: { sortBy: settings.value[keys.by], reversed: settings.value[keys.reversed] }
	}

	/**
	 * The planned tasks in groups by due date, filtered.
	 *
	 * @param filter which tasks to show
	 */
	function plannedTasks(filter: PlannedFilter): ReturnType<typeof smartLists.planned> {
		return filter === 'all' ? planned.value : smartLists.planned(smartData.value, filter)
	}

	/**
	 * Moves to the next day when midnight has passed: My Day starts empty again. Called with every
	 * poll.
	 */
	function refreshDay(): void {
		day.value = today()
	}

	/**
	 * A list, if the user has it.
	 *
	 * @param listId the list
	 */
	function list(listId: string): TaskList | null {
		return view.value.lists.get(listId) ?? null
	}

	/**
	 * The user's preferences for a list: how it is sorted and shown, and where it is in the
	 * navigation. The defaults when they set none.
	 *
	 * @param listId the list
	 */
	function listPref(listId: string): ListPref {
		return view.value.listPrefs.get(listId) ?? newListPref(listId)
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
	 * The steps of a task, in order.
	 *
	 * @param taskId the task
	 */
	function stepsOf(taskId: string): Step[] {
		return stepsByTask.value.get(taskId) ?? []
	}

	/**
	 * The files of a task, the oldest first.
	 *
	 * @param taskId the task
	 */
	function attachmentsOf(taskId: string): Attachment[] {
		return attachmentsByTask.value.get(taskId) ?? []
	}

	/**
	 * The files being added to a task.
	 *
	 * @param taskId the task
	 */
	function uploadsOf(taskId: string): Upload[] {
		return uploads.value.filter((upload) => upload.taskId === taskId)
	}

	/**
	 * Whether a task has files.
	 *
	 * @param taskId the task
	 */
	function hasAttachments(taskId: string): boolean {
		return attachmentsByTask.value.has(taskId)
	}

	/**
	 * How many steps a task has and how many of them are done; null when it has none.
	 *
	 * @param taskId the task
	 */
	function stepCount(taskId: string): { done: number, total: number } | null {
		return stepCountsByTask.value.get(taskId) ?? null
	}

	/**
	 * The user's reminder on a task, in ISO 8601.
	 *
	 * @param taskId the task
	 */
	function reminderAt(taskId: string): string | null {
		return view.value.taskPrefs.get(taskId)?.reminderAt ?? null
	}

	/**
	 * Whether a task is in the user's My Day today.
	 *
	 * @param taskId the task
	 */
	function isInMyDay(taskId: string): boolean {
		return smartLists.isInMyDay(view.value.taskPrefs.get(taskId), day.value)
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
	 * The members of a list, users and groups, in the order they were added. Not its owner, and not
	 * the users who left it.
	 *
	 * @param listId the list
	 */
	function membersOf(listId: string): Member[] {
		return membersByList.value.get(listId) ?? []
	}

	/**
	 * Whether a list has members besides its owner.
	 *
	 * @param listId the list
	 */
	function isShared(listId: string): boolean {
		return membersOf(listId).length > 0
	}

	/**
	 * A user's display name, as the server last sent it; "Deleted user" for one that no longer
	 * exists comes from the server too.
	 *
	 * @param id the user
	 */
	function personName(id: string): string {
		return server.value.people.get(id) ?? id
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
	 * The open tasks of a list, in the order the user sorts it. Starred tasks go on top only in the
	 * list's own order.
	 *
	 * @param listId the list
	 */
	function openTasksOf(listId: string): Task[] {
		const { sortBy, sortReversed } = listPref(listId)
		return sortTasks(openTasks(tasksOf(listId), settings.value.starredToTop && sortBy === 'manual'), sortBy, sortReversed, sortContext)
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
	/** Lists the user was given since an earlier sync: their rows may be older than the cursor. */
	const snapshotsDue = new Set<string>()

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
			// A sync from the start gets everything anyway.
			let fromStart = cursor.value === ''
			let more = true
			while (more) {
				const sentAt = Date.now()
				const changes = await fetchChanges(cursor.value)
				clock.adjust(changes.serverTime, sentAt, Date.now())
				if (changes.resyncRequired) {
					// The cursor is older than the server's clean-up: start over (docs/sync.md#tombstones-and-full-resync).
					server.value = emptyState()
					cursor.value = ''
					fromStart = true
					snapshotsDue.clear()
					continue
				}
				for (const row of changes.access ?? []) {
					if (row.granted && !fromStart && !server.value.lists.has(row.listId)) {
						snapshotsDue.add(row.listId)
					} else if (!row.granted) {
						snapshotsDue.delete(row.listId)
					}
				}
				server.value = withChanges(server.value, changes)
				cursor.value = changes.cursor
				more = changes.hasMore
			}
			for (const listId of [...snapshotsDue]) {
				await pullSnapshot(listId)
				snapshotsDue.delete(listId)
			}
			// The server's data now has every mutation it answered before this sync started.
			entries.value = entries.value.filter((entry) => entry.state !== 'sent' || (entry.answeredAfter ?? 0) >= generation)
			loaded.value = true
			offline.value = false
		} catch {
			setOffline()
		}
	}

	/**
	 * Gets everything of a list the user was just given (docs/sync.md#access-that-changes). A list
	 * that is gone again by then is left out.
	 *
	 * @param listId the list
	 */
	async function pullSnapshot(listId: string): Promise<void> {
		try {
			server.value = withSnapshot(server.value, await shareApi.fetchSnapshot(listId))
		} catch (error) {
			if (shareApi.statusOf(error) !== 404) {
				throw error
			}
		}
	}

	/** The batch on its way to the server, if any. */
	let sending: Promise<void> | null = null

	/**
	 * Sends the queued mutations, a batch at a time. Mutations that do not reach the server stay
	 * queued, for the next try. While a batch is on its way, the promise is that batch's.
	 */
	function flush(): Promise<void> {
		if (sending !== null) {
			return sending
		}
		const batch = entries.value.filter((entry) => entry.state === 'queued').slice(0, BATCH_SIZE)
		if (batch.length === 0) {
			return Promise.resolve()
		}
		for (const entry of batch) {
			entry.state = 'sending'
		}
		sending = sendBatch(batch).then((sent) => {
			sending = null
			if (sent) {
				void flush()
			}
		})
		return sending
	}

	/**
	 * Sends every queued mutation, and waits until the server has answered them; it gives up when
	 * the server cannot be reached.
	 */
	async function sendAll(): Promise<void> {
		while (entries.value.some((entry) => entry.state === 'queued' || entry.state === 'sending')) {
			await flush()
			if (offline.value) {
				return
			}
		}
	}

	/**
	 * Sends one batch.
	 *
	 * @param batch the entries
	 * @param keepalive whether the request outlives the page, for when it closes
	 * @return whether it reached the server
	 */
	async function sendBatch(batch: Entry[], keepalive = false): Promise<boolean> {
		try {
			const sentAt = Date.now()
			const { serverTime, results } = await sendMutations(deviceId, batch.map((entry) => entry.mutation), keepalive)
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
			return true
		} catch {
			for (const entry of batch) {
				entry.state = 'queued'
			}
			setOffline()
			return false
		}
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
	 * @param theme its theme, or the server's default
	 * @return the new list's ID
	 */
	function createList(name: string, theme?: string): string {
		const id = uuidV7()
		mutate({ type: 'list', op: 'upsert', id, fields: theme === undefined ? { name } : { name, theme } })
		return id
	}

	/**
	 * Changes the theme of a list.
	 *
	 * @param listId the list
	 * @param theme color:<name> or background:<name>
	 */
	function setTheme(listId: string, theme: string): void {
		mutate({ type: 'list', op: 'upsert', id: listId, fields: { theme } })
	}

	/**
	 * Copies a list right after it in the navigation, in the same group: with its theme and its
	 * open tasks with their steps, but not its members, completed tasks or attachments. The copy is
	 * the user's own (docs/spec.md#your-own-lists).
	 *
	 * @param listId the list
	 * @param name the copy's name, cut to the longest name a list can have
	 * @return the copy's ID, or null when the list is gone
	 */
	function duplicateList(listId: string, name: string): string | null {
		const original = list(listId)
		if (original === null) {
			return null
		}
		const copyId = createList([...name].slice(0, LIST_NAME_LENGTH).join('').trim(), original.theme)
		if (!original.isDefault) {
			// The group the list shows in: not one that is gone.
			const group = navigationTree.value.entries.find((entry) => entry.kind === 'group' && entry.lists.some((other) => other.id === listId))
			const groupId = group?.kind === 'group' ? group.group.id : null
			const places = placesIn(groupId).filter((place) => place.id !== copyId)
			const index = places.findIndex((place) => place.id === listId)
			moveList(copyId, groupId, index === -1 ? places.length : index + 1)
		} else {
			moveList(copyId, null, 0)
		}
		for (const task of tasksOf(listId)) {
			if (task.completedAt === null) {
				copyTaskTo(task, copyId, task.position)
			}
		}
		return copyId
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
	 * Adds a user or a group as a member of a list (docs/spec.md#sharing-and-assigning). Sharing
	 * goes to the server at once, not as a mutation; the sync after it brings the result.
	 *
	 * @param listId the list
	 * @param type user or group
	 * @param principal the user's or group's ID
	 */
	async function addMember(listId: string, type: 'user' | 'group', principal: string): Promise<void> {
		await shareApi.addMember(listId, type, principal)
		await pull()
	}

	/**
	 * Removes a member of a list.
	 *
	 * @param listId the list
	 * @param memberId the member
	 */
	async function removeMember(listId: string, memberId: string): Promise<void> {
		await shareApi.removeMember(listId, memberId)
		await pull()
	}

	/**
	 * Leaves a list someone else owns: it is gone after the sync.
	 *
	 * @param listId the list
	 */
	async function leaveList(listId: string): Promise<void> {
		await shareApi.leaveList(listId)
		await pull()
	}

	/**
	 * Removes every member of a list and turns its invite link off.
	 *
	 * @param listId the list
	 */
	async function stopSharing(listId: string): Promise<void> {
		await shareApi.stopSharing(listId)
		await pull()
	}

	/**
	 * Turns a list's invite link on, or makes a new one: the old one stops working.
	 *
	 * @param listId the list
	 */
	async function createInviteLink(listId: string): Promise<void> {
		await shareApi.enableInvite(listId)
		await pull()
	}

	/**
	 * Turns a list's invite link off: Limit access to current members.
	 *
	 * @param listId the list
	 */
	async function turnOffInviteLink(listId: string): Promise<void> {
		await shareApi.disableInvite(listId)
		await pull()
	}

	/**
	 * Joins the list of an invite link, and syncs until the user has it.
	 *
	 * @param token the token of the link
	 * @return the list's ID
	 */
	async function joinList(token: string): Promise<string> {
		const listId = await shareApi.joinList(token)
		await pull()
		return listId
	}

	/**
	 * Changes one of the user's settings.
	 *
	 * @param key the setting
	 * @param value its new value
	 */
	function setSetting<K extends SettingKey>(key: K, value: Settings[K]): void {
		mutate({ type: 'setting', op: 'upsert', id: key, fields: { value } })
	}

	/**
	 * Changes some of the user's preferences for a list.
	 *
	 * @param listId the list
	 * @param fields the preferences that change
	 */
	function setListPref(listId: string, fields: Partial<Omit<ListPref, 'listId' | 'seq'>>): void {
		mutate({ type: 'listPref', op: 'upsert', id: listId, fields })
	}

	/**
	 * Sorts a list or a smart list, or puts it back in its own order with manual.
	 *
	 * @param target the list's ID, or the smart list
	 * @param target.listId the list
	 * @param target.smartList the smart list
	 * @param sortBy the sort order
	 * @param reversed whether it is reversed
	 */
	function setSort(target: { listId: string } | { smartList: SmartListId }, sortBy: SortBy, reversed = false): void {
		if ('listId' in target) {
			setListPref(target.listId, { sortBy, sortReversed: reversed })
			return
		}
		const keys = smartLists.SMART_LIST_SORTS[target.smartList]
		if (keys !== undefined) {
			setSetting(keys.by, sortBy)
			setSetting(keys.reversed, reversed)
		}
	}

	/**
	 * The places at one level of the navigation: the top level, or the lists in a group.
	 *
	 * @param groupId the group, or null for the top level
	 */
	function placesIn(groupId: string | null): Placed[] {
		const prefs = view.value.listPrefs
		if (groupId === null) {
			return navigationTree.value.entries.map((entry) => placedEntry(entry, prefs))
		}
		const group = navigationTree.value.entries.find((entry) => entry.kind === 'group' && entry.group.id === groupId)
		return group?.kind === 'group' ? group.lists.map((list) => ({ id: list.id, position: prefs.get(list.id)?.position ?? null })) : []
	}

	/**
	 * Gives lists that were never moved the positions placeAt found for them.
	 *
	 * @param positions new positions by list ID
	 */
	function fixPositions(positions: Map<string, string>): void {
		for (const [listId, position] of positions) {
			setListPref(listId, { position })
		}
	}

	/**
	 * Moves a list in the navigation: to a place at the top level or in a group.
	 *
	 * @param listId the list, not the default list
	 * @param groupId the group, or null for the top level
	 * @param index its place among the others there
	 */
	function moveList(listId: string, groupId: string | null, index: number): void {
		const { position, others } = placeAt(placesIn(groupId).filter((place) => place.id !== listId), index)
		fixPositions(others)
		setListPref(listId, { groupId, position })
	}

	/**
	 * Puts a list in a group, at the bottom, or takes it out of its group, right after it.
	 *
	 * @param listId the list
	 * @param groupId the group, or null for none
	 */
	function setListGroup(listId: string, groupId: string | null): void {
		const current = listPref(listId).groupId
		if (groupId !== null) {
			moveList(listId, groupId, placesIn(groupId).filter((place) => place.id !== listId).length)
			return
		}
		const top = placesIn(null)
		const index = top.findIndex((place) => place.id === current || place.id === listId)
		moveList(listId, null, index === -1 ? top.length : index + 1)
	}

	/**
	 * Creates a group at the bottom of the navigation.
	 *
	 * @param name its name
	 * @return the new group's ID
	 */
	function createGroup(name: string): string {
		const id = uuidV7()
		const top = placesIn(null)
		const { position, others } = placeAt(top, top.length)
		fixPositions(others)
		mutate({ type: 'listGroup', op: 'upsert', id, fields: { name, position } })
		return id
	}

	/**
	 * Renames a group.
	 *
	 * @param groupId the group
	 * @param name its new name
	 */
	function renameGroup(groupId: string, name: string): void {
		mutate({ type: 'listGroup', op: 'upsert', id: groupId, fields: { name } })
	}

	/**
	 * Moves a group to a place at the top level of the navigation.
	 *
	 * @param groupId the group
	 * @param index its place among the other lists and groups at the top level
	 */
	function moveGroup(groupId: string, index: number): void {
		const { position, others } = placeAt(placesIn(null).filter((place) => place.id !== groupId), index)
		fixPositions(others)
		mutate({ type: 'listGroup', op: 'upsert', id: groupId, fields: { position } })
	}

	/**
	 * Removes a group and keeps its lists, where the group was (docs/spec.md#list-groups).
	 *
	 * @param groupId the group
	 */
	function ungroup(groupId: string): void {
		const entries = navigationTree.value.entries
		const index = entries.findIndex((entry) => entry.kind === 'group' && entry.group.id === groupId)
		const entry: NavigationEntry | undefined = entries[index]
		if (entry?.kind !== 'group') {
			return
		}
		const following = entries[index + 1]
		const next = following === undefined ? null : placedEntry(following, view.value.listPrefs).position
		let previous = entry.group.position
		for (const list of entry.lists) {
			previous = between(previous, next)
			setListPref(list.id, { groupId: null, position: previous })
		}
		mutate({ type: 'listGroup', op: 'delete', id: groupId })
	}

	/**
	 * Moves a task to a place among the open tasks of its list, in the list's own order. With Move
	 * starred tasks to top, a task stays among those that are starred as it is, or not.
	 *
	 * @param taskId the task
	 * @param index its place among the other open tasks, as shown
	 */
	function moveTask(taskId: string, index: number): void {
		const current = task(taskId)
		if (current === null) {
			return
		}
		const [others, at] = sameStar(current, openTasksOf(current.listId).filter((other) => other.id !== taskId), index)
		const { position } = placeAt(others.map(({ id, position }) => ({ id, position })), at)
		mutate({ type: 'task', op: 'upsert', id: taskId, fields: { position } })
	}

	/**
	 * Moves a task to another list, at the bottom, or at the top with Add new tasks on top.
	 *
	 * @param taskId the task
	 * @param listId the list
	 */
	function moveTaskToList(taskId: string, listId: string): void {
		const current = task(taskId)
		if (current === null || current.listId === listId || list(listId) === null) {
			return
		}
		const position = settings.value.addToTop ? positionAtStart(tasksOf(listId)) : positionAtEnd(tasksOf(listId))
		mutate({ type: 'task', op: 'upsert', id: taskId, fields: { listId, position } })
	}

	/**
	 * Moves a task to a place in My Day, in its own order. A task that is there because it is due
	 * today is then added to it.
	 *
	 * @param taskId the task
	 * @param index its place among the other open tasks of My Day, as shown
	 */
	function moveInMyDay(taskId: string, index: number): void {
		const current = task(taskId)
		if (current === null) {
			return
		}
		const placeInMyDay = (other: Task) => isInMyDay(other.id) ? view.value.taskPrefs.get(other.id)?.myDayPosition ?? null : null
		const [shown, at] = sameStar(current, myDay.value.open.filter((other) => other.id !== taskId), index)
		// Tasks without a place in My Day come after those with one.
		const placed = shown.filter((other) => placeInMyDay(other) !== null)
		const before = shown.slice(0, at).filter((other) => placeInMyDay(other) !== null).length
		const { position } = placeAt(placed.map((other) => ({ id: other.id, position: placeInMyDay(other) })), before)
		mutate({ type: 'taskPref', op: 'upsert', id: taskId, fields: { myDayDate: day.value, myDayPosition: position } })
	}

	/**
	 * With Move starred tasks to top, the tasks a task can move among: those starred as it is, and
	 * its place among them.
	 *
	 * @param moved the task that moves
	 * @param others the other tasks, as shown
	 * @param index its place among them
	 */
	function sameStar(moved: Task, others: Task[], index: number): [Task[], number] {
		if (!settings.value.starredToTop) {
			return [others, index]
		}
		const alike = (other: Task) => other.important === moved.important
		return [others.filter(alike), others.slice(0, index).filter(alike).length]
	}

	/**
	 * Adds a task at the bottom of a list, or at the top with the setting Add new tasks on top.
	 *
	 * @param listId the list
	 * @param title its title
	 * @param extras what it gets besides its title
	 * @param atEnd whether it goes at the bottom whatever the setting
	 * @return the new task's ID
	 */
	function addTask(listId: string, title: string, extras: NewTaskExtras = {}, atEnd = false): string {
		const { myDay: toMyDay = false, repeat, reminderAt, ...fields } = extras
		const id = uuidV7()
		const onTop = settings.value.addToTop && !atEnd
		const position = onTop ? positionAtStart(tasksOf(listId)) : positionAtEnd(tasksOf(listId))
		// A repeat needs a due date, as setRepeat() gives it.
		const repeating: Partial<Task> = repeat === undefined ? {} : { repeat: withWeekStart(repeat), dueDate: fields.dueDate ?? day.value }
		mutate({ type: 'task', op: 'upsert', id, fields: { listId, title, position, ...fields, ...repeating } })
		if (toMyDay) {
			addToMyDay(id, onTop)
		}
		if (reminderAt !== undefined) {
			setReminder(id, reminderAt)
		}
		return id
	}

	/**
	 * Adds a task typed in a smart list: it goes to the default list, with the smart list's
	 * property (docs/spec.md#smart-lists).
	 *
	 * @param smartList the smart list
	 * @param title its title
	 * @param chosen what the bar to add a task set, such as a due date other than Planned's today
	 * @return the new task's ID, or null without a default list
	 */
	function addTaskInSmartList(smartList: SmartListId, title: string, chosen: NewTaskExtras = {}): string | null {
		const list = defaultList.value
		if (list === null) {
			return null
		}
		const extras: Record<SmartListId, NewTaskExtras> = {
			myDay: { myDay: true },
			important: { important: true },
			planned: { dueDate: day.value },
			assigned: { assigneeId: userId },
			all: {},
			completed: {},
		}
		return addTask(list.id, title, { ...extras[smartList], ...chosen })
	}

	/**
	 * Adds a task to the user's My Day, at the bottom.
	 *
	 * @param taskId the task
	 * @param atTop whether it goes at the top instead, for a new task with Add new tasks on top
	 */
	function addToMyDay(taskId: string, atTop = false): void {
		let first: string | null = null
		let last: string | null = null
		for (const pref of view.value.taskPrefs.values()) {
			if (pref.myDayDate === day.value && pref.myDayPosition !== null) {
				if (first === null || pref.myDayPosition < first) {
					first = pref.myDayPosition
				}
				if (last === null || pref.myDayPosition > last) {
					last = pref.myDayPosition
				}
			}
		}
		const myDayPosition = atTop ? keyBetween(null, first) : keyBetween(last, null)
		mutate({ type: 'taskPref', op: 'upsert', id: taskId, fields: { myDayDate: day.value, myDayPosition } })
	}

	/**
	 * Removes a task from the user's My Day.
	 *
	 * @param taskId the task
	 */
	function removeFromMyDay(taskId: string): void {
		mutate({ type: 'taskPref', op: 'upsert', id: taskId, fields: { myDayDate: null, myDayPosition: null } })
	}

	/**
	 * Sets or removes the user's reminder on a task. It keeps the browser's time zone, so that a
	 * repeat moves it at the same time of day (docs/sync.md#repeating-tasks).
	 *
	 * @param taskId the task
	 * @param reminderAt the moment in ISO 8601, or null
	 */
	function setReminder(taskId: string, reminderAt: string | null): void {
		const reminderTimeZone = reminderAt === null ? null : browserTimeZone()
		mutate({ type: 'taskPref', op: 'upsert', id: taskId, fields: { reminderAt, reminderTimeZone } })
	}

	/**
	 * Completes a task, or makes it active again. Completing plays the completion sound when the
	 * setting is on. Completing a repeating task creates the next one, unless it is there already,
	 * and moves the user's reminder to it (docs/sync.md#repeating-tasks).
	 *
	 * @param taskId the task
	 * @param completed whether it is completed
	 */
	function setCompleted(taskId: string, completed: boolean): void {
		const current = task(taskId)
		const completedAt = completed ? new Date(clock.next()).toISOString() : null
		mutate({ type: 'task', op: 'upsert', id: taskId, fields: { completedAt } })
		if (completed && current?.completedAt === null && settings.value.completionSound) {
			playCompletionSound()
		}
		if (completed && current !== null && current.completedAt === null && current.repeat !== null) {
			const nextId = nextTaskId(taskId)
			if (task(nextId) === null) {
				const fields = nextTaskFields({ ...current, repeat: current.repeat })
				mutate({ type: 'task', op: 'upsert', id: nextId, fields })
				for (const step of stepsOf(taskId)) {
					mutate({
						type: 'step',
						op: 'upsert',
						id: nextStepId(nextId, step.id),
						fields: { taskId: nextId, title: step.title, position: step.position },
					})
				}
				const pref = view.value.taskPrefs.get(taskId)
				if (pref?.reminderAt) {
					const days = current.dueDate && fields.dueDate ? daysBetween(current.dueDate, fields.dueDate) : 0
					mutate({
						type: 'taskPref',
						op: 'upsert',
						id: nextId,
						fields: { reminderAt: moveReminder(pref.reminderAt, pref.reminderTimeZone, days), reminderTimeZone: pref.reminderTimeZone },
					})
				}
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
	 * today. A weekly rule gets the user's first day of the week, so that every member of a shared
	 * list counts its weeks alike (docs/spec.md#repeating-tasks).
	 *
	 * @param taskId the task
	 * @param rule the repeat rule, or null
	 */
	function setRepeat(taskId: string, rule: Repeat | null): void {
		const repeat = rule === null ? null : withWeekStart(rule)
		const fields: Partial<Task> = repeat !== null && task(taskId)?.dueDate === null ? { repeat, dueDate: today() } : { repeat }
		mutate({ type: 'task', op: 'upsert', id: taskId, fields })
	}

	/**
	 * A repeat rule as it is stored: a weekly rule gets the user's first day of the week.
	 *
	 * @param rule the rule
	 */
	function withWeekStart(rule: Repeat): Repeat {
		return rule.frequency === 'weekly' ? { ...rule, weekStart: weekStartOf(getFirstDay()) } : rule
	}

	/**
	 * Assigns a task to someone who has its list, or takes the assignment away.
	 *
	 * @param taskId the task
	 * @param assigneeId the user, or null
	 */
	function setAssignee(taskId: string, assigneeId: string | null): void {
		mutate({ type: 'task', op: 'upsert', id: taskId, fields: { assigneeId } })
	}

	/**
	 * Deletes a task.
	 *
	 * @param taskId the task
	 */
	function deleteTask(taskId: string): void {
		mutate({ type: 'task', op: 'delete', id: taskId })
	}

	/**
	 * Deletes a task on screen at once, but sends the deletion only when send() is called, so that
	 * the user can still undo it (docs/spec.md#working-with-tasks). Other changes are sent
	 * meanwhile.
	 *
	 * @param taskId the task
	 */
	function deleteTaskLater(taskId: string): HeldDeletion {
		entries.value = [...entries.value, { mutation: { type: 'task', op: 'delete', id: taskId, clock: clock.next() }, state: 'held' }]
		const entry = entries.value[entries.value.length - 1]!
		// Whichever comes first wins; sendHeld() also ends the chance to undo.
		let settled = false
		return {
			send() {
				if (!settled && entry.state === 'held') {
					settled = true
					entry.state = 'queued'
					void flush()
				}
			},
			undo() {
				if (!settled && entry.state === 'held') {
					settled = true
					drop(entry)
				}
			},
		}
	}

	/**
	 * Sends every deletion that is held back, and whatever else is queued, for when the page
	 * closes. The browser cancels a normal request when the page closes, so this one outlives it.
	 */
	function sendHeld(): void {
		for (const entry of entries.value) {
			if (entry.state === 'held') {
				entry.state = 'queued'
			}
		}
		const batch = entries.value.filter((entry) => entry.state === 'queued').slice(0, BATCH_SIZE)
		if (batch.length === 0) {
			return
		}
		for (const entry of batch) {
			entry.state = 'sending'
		}
		void sendBatch(batch, true)
	}

	/**
	 * Copies a task to a list, at the bottom, or at the top with Add new tasks on top. The copy is
	 * open and has the task's title, note, importance, due date, repeat, categories and steps, but
	 * not its assignment, the user's My Day or reminder, or its attachments (docs/spec.md#working-with-tasks).
	 *
	 * @param taskId the task
	 * @param listId the list, possibly its own
	 * @return the copy's ID, or null when the task or the list is gone
	 */
	function copyTask(taskId: string, listId: string): string | null {
		const original = task(taskId)
		if (original === null || list(listId) === null) {
			return null
		}
		const position = settings.value.addToTop ? positionAtStart(tasksOf(listId)) : positionAtEnd(tasksOf(listId))
		return copyTaskTo(original, listId, position)
	}

	/**
	 * The tasks search finds, by list, in the order of the navigation (docs/spec.md#search).
	 *
	 * @param query what the user typed
	 */
	function search(query: string): SearchResult[] {
		const words = searchWords(query)
		if (words.length === 0) {
			return []
		}
		const byList = new Map<string, Task[]>()
		for (const current of view.value.tasks.values()) {
			if (isFound(current, stepsOf(current.id).map((step) => step.title), words)) {
				byList.set(current.listId, [...(byList.get(current.listId) ?? []), current])
			}
		}
		return lists.value.flatMap((current) => {
			const found = byList.get(current.id)
			if (found === undefined) {
				return []
			}
			const { sortBy, sortReversed } = listPref(current.id)
			const open = sortTasks(openTasks(found, settings.value.starredToTop && sortBy === 'manual'), sortBy, sortReversed, sortContext)
			return [{ list: current, open, completed: completedTasks(found) }]
		})
	}

	/**
	 * The colour a category name shows in: that of the user's own category with the name, or gray.
	 *
	 * @param name the name on a task
	 */
	function categoryColor(name: string): ColorName {
		return colorOfCategory(view.value.categories.values(), name)
	}

	/**
	 * Whether no other category of the user has this name, ignoring case.
	 *
	 * @param name the name
	 * @param categoryId the category that would get it, if it exists already
	 */
	function isCategoryNameFree(name: string, categoryId?: string): boolean {
		const found = findCategory(view.value.categories.values(), name)
		return found === null || found.id === categoryId
	}

	/**
	 * Creates a category. It gets the first colour of the palette not in use.
	 *
	 * @param name its name, not empty and not another category's
	 * @return the new category's ID, or null when another category has the name
	 */
	function createCategory(name: string): string | null {
		if (!isCategoryNameFree(name)) {
			return null
		}
		const id = uuidV7()
		mutate({ type: 'category', op: 'upsert', id, fields: { name, color: nextColor(categories.value.map((category) => category.color)) } })
		return id
	}

	/**
	 * Renames a category, and the name on every task in the user's lists that has it, shared lists
	 * included (docs/spec.md#categories).
	 *
	 * @param categoryId the category
	 * @param name the new name, not empty
	 * @return false when another category has the name
	 */
	function renameCategory(categoryId: string, name: string): boolean {
		const category = view.value.categories.get(categoryId)
		if (category === undefined || !isCategoryNameFree(name, categoryId)) {
			return false
		}
		if (category.name === name) {
			return true
		}
		mutate({ type: 'category', op: 'upsert', id: categoryId, fields: { name } })
		for (const current of view.value.tasks.values()) {
			if (current.categories.some((other) => sameName(other, category.name))) {
				mutate({ type: 'task', op: 'upsert', id: current.id, fields: { categories: renamed(current.categories, category.name, name) } })
			}
		}
		return true
	}

	/**
	 * Changes the colour of a category.
	 *
	 * @param categoryId the category
	 * @param color a colour of the palette
	 */
	function setCategoryColor(categoryId: string, color: ColorName): void {
		mutate({ type: 'category', op: 'upsert', id: categoryId, fields: { color } })
	}

	/**
	 * Deletes a category. Tasks keep the name, which then shows in gray (docs/spec.md#categories).
	 *
	 * @param categoryId the category
	 */
	function deleteCategory(categoryId: string): void {
		mutate({ type: 'category', op: 'delete', id: categoryId })
	}

	/**
	 * Gives a task a category, or takes it away. A task that has the most categories gets no more.
	 *
	 * @param taskId the task
	 * @param name the category's name
	 * @param on whether the task gets it
	 */
	function setTaskCategory(taskId: string, name: string, on: boolean): void {
		const current = task(taskId)
		if (current === null) {
			return
		}
		const next = withCategory(current.categories, name, on)
		if (next.length !== current.categories.length || next.some((other, index) => other !== current.categories[index])) {
			mutate({ type: 'task', op: 'upsert', id: taskId, fields: { categories: next } })
		}
	}

	/**
	 * Makes an open copy of a task with its steps, as Copy task to… and Duplicate list do.
	 *
	 * @param original the task
	 * @param listId the list of the copy
	 * @param position the copy's place in that list
	 * @return the copy's ID
	 */
	function copyTaskTo(original: Task, listId: string, position: string): string {
		const { title, note, important, dueDate, repeat, categories } = original
		const id = uuidV7()
		mutate({ type: 'task', op: 'upsert', id, fields: { listId, title, note, important, dueDate, repeat, categories, position } })
		for (const step of stepsOf(original.id)) {
			mutate({ type: 'step', op: 'upsert', id: uuidV7(), fields: { taskId: id, title: step.title, done: step.done, position: step.position } })
		}
		return id
	}

	/**
	 * Creates a list named after a task, and moves the task to it (docs/spec.md#working-with-tasks).
	 *
	 * @param taskId the task
	 * @return the new list's ID, or null when the task is gone
	 */
	function createListFromTask(taskId: string): string | null {
		const current = task(taskId)
		if (current === null) {
			return null
		}
		const listId = createList([...current.title].slice(0, LIST_NAME_LENGTH).join('').trim())
		moveTaskToList(taskId, listId)
		return listId
	}

	/**
	 * Adds a step at the bottom of a task.
	 *
	 * @param taskId the task
	 * @param title its title, not empty
	 * @return the new step's ID
	 */
	function addStep(taskId: string, title: string): string {
		const id = uuidV7()
		mutate({ type: 'step', op: 'upsert', id, fields: { taskId, title, position: positionAtEnd(stepsOf(taskId)) } })
		return id
	}

	/**
	 * Changes the title of a step.
	 *
	 * @param stepId the step
	 * @param title the new title, not empty
	 */
	function renameStep(stepId: string, title: string): void {
		mutate({ type: 'step', op: 'upsert', id: stepId, fields: { title } })
	}

	/**
	 * Ticks a step, or unticks it.
	 *
	 * @param stepId the step
	 * @param done whether it is done
	 */
	function setStepDone(stepId: string, done: boolean): void {
		mutate({ type: 'step', op: 'upsert', id: stepId, fields: { done } })
	}

	/**
	 * Deletes a step.
	 *
	 * @param stepId the step
	 */
	function deleteStep(stepId: string): void {
		mutate({ type: 'step', op: 'delete', id: stepId })
	}

	/**
	 * Adds a file to a task (docs/spec.md#attachments). The file shows with the task while it is
	 * on its way. A task that is not on the server yet is sent first.
	 *
	 * @param taskId the task
	 * @param file the file
	 * @return why the file could not be added; null when it was
	 */
	async function addAttachment(taskId: string, file: File): Promise<UploadProblem | null> {
		if (file.size > maxAttachmentSize()) {
			return 'tooLarge'
		}
		const upload: Upload = { id: uuidV7(), taskId, name: file.name, size: file.size }
		uploads.value = [...uploads.value, upload]
		try {
			if (!server.value.tasks.has(taskId)) {
				await sendAll()
			}
			await uploadAttachment(taskId, upload.id, file)
			await pull()
			return null
		} catch (error) {
			// By the status: a web server in front of Nextcloud may refuse a large file itself.
			const status = shareApi.statusOf(error)
			return status === 413 ? 'tooLarge' : status === 507 ? 'quotaExceeded' : 'failed'
		} finally {
			// By ID: the ref holds a reactive copy of the object.
			uploads.value = uploads.value.filter((other) => other.id !== upload.id)
		}
	}

	/**
	 * Deletes a file of a task. The server deletes it at once: it cannot be brought back.
	 *
	 * @param attachmentId the attachment
	 */
	function deleteAttachment(attachmentId: string): void {
		mutate({ type: 'attachment', op: 'delete', id: attachmentId })
	}

	/**
	 * Moves a step to a place among the other steps of its task.
	 *
	 * @param stepId the step
	 * @param index its place among the other steps
	 */
	function moveStep(stepId: string, index: number): void {
		const step = view.value.steps.get(stepId)
		if (step === undefined) {
			return
		}
		const others = stepsOf(step.taskId).filter((other) => other.id !== stepId)
		const { position } = placeAt(others.map(({ id, position }) => ({ id, position })), index)
		mutate({ type: 'step', op: 'upsert', id: stepId, fields: { position } })
	}

	/**
	 * Turns a step into a task of its own, at the bottom of its task's list (docs/spec.md#steps).
	 *
	 * @param stepId the step
	 * @return the new task's ID, or null when the step or its task is gone
	 */
	function promoteStep(stepId: string): string | null {
		const step = view.value.steps.get(stepId)
		const parent = step === undefined ? null : task(step.taskId)
		if (step === undefined || parent === null) {
			return null
		}
		const id = addTask(parent.listId, step.title, {}, true)
		deleteStep(stepId)
		return id
	}

	return {
		userId,
		loaded,
		offline,
		day,
		settings,
		navigationTree,
		lists,
		defaultList,
		myDay,
		important,
		assignedToMe,
		allByList,
		completedByList,
		suggestions,
		smartCounts,
		plannedTasks,
		smartListSort,
		refreshDay,
		list,
		listPref,
		task,
		stepsOf,
		stepCount,
		attachmentsOf,
		uploadsOf,
		hasAttachments,
		reminderAt,
		isInMyDay,
		isOwner,
		membersOf,
		isShared,
		personName,
		openCount,
		openTasksOf,
		completedTasksOf,
		onProblem,
		pull,
		sync,
		setSetting,
		setListPref,
		setSort,
		moveList,
		setListGroup,
		createGroup,
		renameGroup,
		moveGroup,
		ungroup,
		moveTask,
		moveTaskToList,
		moveInMyDay,
		createList,
		renameList,
		deleteList,
		addMember,
		removeMember,
		leaveList,
		stopSharing,
		createInviteLink,
		turnOffInviteLink,
		joinList,
		setAssignee,
		setTheme,
		duplicateList,
		addTask,
		addTaskInSmartList,
		addToMyDay,
		removeFromMyDay,
		setReminder,
		setCompleted,
		setImportant,
		renameTask,
		setNote,
		setDueDate,
		setRepeat,
		deleteTask,
		deleteTaskLater,
		sendHeld,
		copyTask,
		createListFromTask,
		addStep,
		renameStep,
		setStepDone,
		deleteStep,
		addAttachment,
		deleteAttachment,
		moveStep,
		promoteStep,
		search,
		categories,
		categoryColor,
		isCategoryNameFree,
		createCategory,
		renameCategory,
		setCategoryColor,
		deleteCategory,
		setTaskCategory,
	}
})
