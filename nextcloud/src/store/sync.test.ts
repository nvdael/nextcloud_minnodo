import type { Attachment, Changes, Mutation, MutationResults } from '../api/types.ts'

import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { uploadAttachment } from '../api/attachments.ts'
import { fetchSnapshot } from '../api/share.ts'
import { fetchChanges, sendMutations } from '../api/sync.ts'
import { today } from '../model/dates.ts'
import { browserTimeZone } from '../model/reminders.ts'
import { nextStepId, nextTaskId } from '../model/repeat.ts'
import { aCategory, aList, aListGroup, aListPref, aMember, anAttachment, aStep, aTask } from '../model/testRows.ts'
import { useSyncStore } from './sync.ts'

vi.mock('@nextcloud/auth', () => ({ getCurrentUser: () => ({ uid: 'anna' }) }))
vi.mock('../api/sync.ts', () => ({ fetchChanges: vi.fn(), sendMutations: vi.fn() }))
vi.mock('../api/share.ts', () => ({ fetchSnapshot: vi.fn(), statusOf: (error: { status?: number }) => error.status ?? null }))
// The largest attachment is 100 bytes here.
vi.mock('../api/attachments.ts', () => ({ maxAttachmentSize: () => 100, uploadAttachment: vi.fn() }))

const fetchMock = vi.mocked(fetchChanges)
const sendMock = vi.mocked(sendMutations)
const snapshotMock = vi.mocked(fetchSnapshot)
const uploadMock = vi.mocked(uploadAttachment)

/**
 * A response of GET /sync.
 *
 * @param rows the rows in it, and other fields that differ
 */
function changes(rows: Partial<Changes> = {}): Changes {
	return { cursor: 'c2VxOjE', hasMore: false, resyncRequired: false, firstDayOfWeek: 1, serverTime: new Date().toISOString(), ...rows }
}

/**
 * A response of POST /sync with one result per mutation.
 *
 * @param statuses the result of each mutation
 */
function results(...statuses: ('applied' | 'ignored' | 'rejected')[]): MutationResults {
	return {
		serverTime: new Date().toISOString(),
		results: statuses.map((status) => status === 'rejected' ? { status, reason: 'forbidden' } : { status }),
	}
}

/**
 * Waits until every promise that is ready has run.
 */
async function settle(): Promise<void> {
	for (let i = 0; i < 20; i++) {
		await Promise.resolve()
	}
}

/**
 * An error of a call the server answered with a status, as statusOf reads it here.
 *
 * @param status the HTTP status
 */
function failed(status: number): Error {
	return Object.assign(new Error(`Status ${status}`), { status })
}

/**
 * A promise and the functions that keep or break it.
 */
function deferred<T>() {
	let resolve!: (value: T) => void
	let reject!: (reason: unknown) => void
	const promise = new Promise<T>((res, rej) => {
		resolve = res
		reject = rej
	})
	return { promise, resolve, reject }
}

const defaultList = aList({ id: 'l1', name: 'Tasks', isDefault: true })

beforeEach(() => {
	setActivePinia(createPinia())
	fetchMock.mockReset()
	sendMock.mockReset()
	snapshotMock.mockReset()
	uploadMock.mockReset()
})

describe('the sync store', () => {
	it('gets every page of changes on the first sync', async () => {
		fetchMock
			.mockResolvedValueOnce(changes({ lists: [defaultList], cursor: 'page1', hasMore: true }))
			.mockResolvedValueOnce(changes({ tasks: [aTask({ id: 't1', listId: 'l1' })], cursor: 'page2' }))
		const store = useSyncStore()

		await store.pull()

		expect(fetchMock.mock.calls.map((call) => call[0])).toEqual(['', 'page1'])
		expect(store.loaded).toBe(true)
		expect(store.defaultList?.id).toBe('l1')
		expect(store.openTasksOf('l1').map((task) => task.title)).toEqual(['Milk'])
	})

	it('starts over when the server asks for a full resync', async () => {
		fetchMock
			.mockResolvedValueOnce(changes({ lists: [aList({ id: 'gone' })], cursor: 'old' }))
			.mockResolvedValueOnce(changes({ resyncRequired: true, cursor: '' }))
			.mockResolvedValueOnce(changes({ lists: [defaultList], cursor: 'new' }))
		const store = useSyncStore()

		await store.pull()
		await store.pull()

		expect(fetchMock.mock.calls.map((call) => call[0])).toEqual(['', 'old', ''])
		expect(store.lists.map((list) => list.id)).toEqual(['l1'])
	})

	it('gets everything of a list the user was given since an earlier sync', async () => {
		const given = aList({ id: 'l2', ownerId: 'bram', name: 'Holiday' })
		fetchMock
			.mockResolvedValueOnce(changes({ lists: [defaultList], access: [{ listId: 'l1', role: 'owner', granted: true, seq: 1 }] }))
			.mockResolvedValueOnce(changes({ access: [{ listId: 'l2', role: 'member', granted: true, seq: 9 }], cursor: 'c2VxOjk' }))
		snapshotMock.mockResolvedValueOnce({
			serverTime: new Date().toISOString(),
			lists: [given],
			members: [aMember({ id: 'm1', listId: 'l2', principal: 'anna' })],
			listPrefs: [],
			tasks: [aTask({ id: 't1', listId: 'l2', title: 'Tickets' })],
			steps: [],
			attachments: [],
			taskPrefs: [],
			people: [{ id: 'bram', displayName: 'Bram' }],
		})
		const store = useSyncStore()

		await store.pull()
		// A first sync gets everything anyway.
		expect(snapshotMock).not.toHaveBeenCalled()
		await store.pull()

		expect(snapshotMock.mock.calls).toEqual([['l2']])
		expect(store.lists.map((list) => list.name)).toEqual(['Tasks', 'Holiday'])
		expect(store.openTasksOf('l2').map((task) => task.title)).toEqual(['Tickets'])
		expect(store.isShared('l2')).toBe(true)
		expect(store.personName('bram')).toBe('Bram')
	})

	it('tries again at the next sync when the snapshot did not arrive', async () => {
		fetchMock
			.mockResolvedValueOnce(changes({ lists: [defaultList] }))
			.mockResolvedValueOnce(changes({ access: [{ listId: 'l2', role: 'member', granted: true, seq: 9 }] }))
			.mockResolvedValue(changes())
		snapshotMock
			.mockRejectedValueOnce(new Error('offline'))
			.mockResolvedValueOnce({
				serverTime: new Date().toISOString(),
				lists: [aList({ id: 'l2', name: 'Holiday' })],
				members: [],
				listPrefs: [],
				tasks: [],
				steps: [],
				attachments: [],
				taskPrefs: [],
				people: [],
			})
		const store = useSyncStore()

		await store.pull()
		await store.pull()
		expect(store.offline).toBe(true)
		expect(store.lists.map((list) => list.name)).toEqual(['Tasks'])
		await store.pull()

		expect(snapshotMock.mock.calls).toEqual([['l2'], ['l2']])
		expect(store.lists.map((list) => list.name)).toEqual(['Tasks', 'Holiday'])
	})

	it('shows a change at once, and keeps showing it until a sync after the answer', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList] }))
		const store = useSyncStore()
		await store.pull()

		const answer = deferred<MutationResults>()
		sendMock.mockReturnValueOnce(answer.promise)
		const pulled = deferred<Changes>()
		fetchMock.mockReturnValueOnce(pulled.promise)

		store.addTask('l1', 'Bread')
		expect(store.openTasksOf('l1').map((task) => task.title)).toEqual(['Bread'])

		answer.resolve(results('applied'))
		await settle()
		// Answered, but the server's rows have not arrived yet.
		expect(store.openTasksOf('l1').map((task) => task.title)).toEqual(['Bread'])

		const sent = sendMock.mock.calls[0]![1][0] as Mutation
		expect(sent).toMatchObject({ type: 'task', op: 'upsert', fields: { listId: 'l1', title: 'Bread', position: 'a0' } })
		// Someone else renamed it since: now the server's row shows, without the change on top.
		pulled.resolve(changes({ tasks: [aTask({ id: sent.id, listId: 'l1', title: 'Brood', seq: 3 })] }))
		await settle()
		expect(store.openTasksOf('l1').map((task) => task.title)).toEqual(['Brood'])
	})

	it('drops a rejected change and says so', async () => {
		fetchMock.mockResolvedValue(changes({ lists: [defaultList] }))
		const store = useSyncStore()
		await store.pull()
		const problems: string[] = []
		store.onProblem((problem) => problems.push(problem))
		sendMock.mockResolvedValueOnce(results('rejected'))

		store.createList('Holiday')
		expect(store.lists.map((list) => list.name)).toEqual(['Tasks', 'Holiday'])
		await settle()

		expect(store.lists.map((list) => list.name)).toEqual(['Tasks'])
		expect(problems).toEqual(['rejected'])
	})

	it('keeps changes that did not reach the server, says so once, and sends them later', async () => {
		fetchMock.mockResolvedValue(changes({ lists: [defaultList] }))
		const store = useSyncStore()
		await store.pull()
		const problems: string[] = []
		store.onProblem((problem) => problems.push(problem))
		sendMock.mockRejectedValue(new Error('Network Error'))

		store.addTask('l1', 'Bread')
		await settle()
		store.addTask('l1', 'Cheese')
		await settle()

		expect(problems).toEqual(['offline'])
		expect(store.offline).toBe(true)
		expect(store.openTasksOf('l1').map((task) => task.title)).toEqual(['Bread', 'Cheese'])

		sendMock.mockReset()
		sendMock.mockResolvedValueOnce(results('applied', 'applied'))
		await store.sync()
		await settle()

		expect(sendMock).toHaveBeenCalledTimes(1)
		expect(sendMock.mock.calls[0]![1].map((mutation) => mutation.fields?.title)).toEqual(['Bread', 'Cheese'])
		expect(store.offline).toBe(false)
	})

	it('keeps an answered change on screen when the sync after it fails', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockResolvedValueOnce(results('applied'))
		fetchMock.mockRejectedValueOnce(new Error('Network Error'))

		store.addTask('l1', 'Bread')
		await settle()

		expect(fetchMock).toHaveBeenCalledTimes(2)
		expect(store.openTasksOf('l1').map((task) => task.title)).toEqual(['Bread'])
	})

	it('deletes a list with its tasks, and only sends the deletion of the list', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList, aList({ id: 'l2' })],
			tasks: [aTask({ id: 't1', listId: 'l2' })],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValueOnce(new Promise(() => {}))

		store.deleteList('l2')

		expect(store.lists.map((list) => list.id)).toEqual(['l1'])
		expect(store.openTasksOf('l2')).toEqual([])
		expect(sendMock.mock.calls[0]![1]).toMatchObject([{ type: 'list', op: 'delete', id: 'l2' }])
	})

	it('stamps each mutation with a later clock', async () => {
		fetchMock.mockResolvedValue(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockResolvedValue(results('applied'))

		store.setImportant('t1', true)
		store.setCompleted('t1', true)
		await settle()

		const [first, second] = sendMock.mock.calls.flatMap((call) => call[1])
		expect(first!.clock).toBeGreaterThan(0)
		expect(second!.clock).toBeGreaterThan(first!.clock)
		expect(Date.parse(second!.fields!.completedAt as string)).toBeLessThan(second!.clock)
	})

	it('changes the title, the note and the due date of a task', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		store.renameTask('t1', 'Oat milk')
		store.setNote('t1', 'The one in the blue carton')
		store.setDueDate('t1', '2026-12-15')

		expect(store.task('t1')).toMatchObject({ title: 'Oat milk', note: 'The one in the blue carton', dueDate: '2026-12-15' })
		store.setDueDate('t1', null)
		expect(store.task('t1')?.dueDate).toBeNull()
	})

	it('creates the next task when a repeating task is completed, once', async () => {
		const repeat = { frequency: 'weekly', interval: 1 } as const
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1', title: 'Bins', position: 'a3', dueDate: '2026-12-15', repeat })] }))
		const store = useSyncStore()
		await store.pull()
		fetchMock.mockResolvedValue(changes())
		sendMock.mockImplementation(async (_device, mutations) => results(...mutations.map(() => 'applied' as const)))

		store.setCompleted('t1', true)
		store.setCompleted('t1', false)
		store.setCompleted('t1', true)

		const nextId = nextTaskId('t1')
		expect(store.openTasksOf('l1').map((task) => task.id)).toEqual([nextId])
		expect(store.task(nextId)).toMatchObject({ title: 'Bins', position: 'a3', dueDate: '2026-12-22', repeat, previousId: 't1', completedAt: null })
		expect(store.completedTasksOf('l1').map((task) => task.id)).toEqual(['t1'])
		await settle()
		const created = sendMock.mock.calls.flatMap((call) => call[1]).filter((mutation) => mutation.id === nextId)
		expect(created).toHaveLength(1)
	})

	it('gives the next task of a repeating task its steps, unticked', async () => {
		const repeat = { frequency: 'daily', interval: 1 } as const
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			tasks: [aTask({ id: 't1', listId: 'l1', dueDate: '2026-12-15', repeat })],
			steps: [aStep({ id: 's1', taskId: 't1', title: 'Oat', position: 'a0', done: true }), aStep({ id: 's2', taskId: 't1', title: 'Soy', position: 'a1' })],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		store.setCompleted('t1', true)

		const nextId = nextTaskId('t1')
		expect(store.stepsOf(nextId).map(({ id, title, done, position }) => ({ id, title, done, position }))).toEqual([
			{ id: nextStepId(nextId, 's1'), title: 'Oat', done: false, position: 'a0' },
			{ id: nextStepId(nextId, 's2'), title: 'Soy', done: false, position: 'a1' },
		])
		expect(store.stepCount('t1')).toEqual({ done: 1, total: 2 })
		expect(store.stepCount(nextId)).toEqual({ done: 0, total: 2 })
	})

	it('sets and removes a reminder in the browser\'s time zone, and moves it to the next task of a repeating task', async () => {
		const repeat = { frequency: 'weekly', interval: 1 } as const
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			tasks: [aTask({ id: 't1', listId: 'l1', dueDate: '2027-03-23', repeat }), aTask({ id: 't2', listId: 'l1' })],
			taskPrefs: [{ taskId: 't1', myDayDate: null, myDayPosition: null, reminderAt: '2027-03-23T08:00:00.000Z', reminderTimeZone: 'Europe/Amsterdam', seq: 1 }],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		store.setReminder('t2', '2027-01-04T08:00:00.000Z')
		expect(store.reminderAt('t2')).toBe('2027-01-04T08:00:00.000Z')
		expect(sendMock.mock.calls[0]?.[1][0]).toMatchObject({
			type: 'taskPref',
			id: 't2',
			fields: { reminderAt: '2027-01-04T08:00:00.000Z', reminderTimeZone: browserTimeZone() },
		})
		store.setReminder('t2', null)
		expect(store.reminderAt('t2')).toBeNull()
		expect(store.plannedTasks('all').flatMap(({ tasks }) => tasks.map((task) => task.id))).toEqual(['t1'])

		// 09:00 in Amsterdam stays 09:00 after the change to summer time on 28 March.
		store.setCompleted('t1', true)
		expect(store.reminderAt(nextTaskId('t1'))).toBe('2027-03-30T07:00:00.000Z')
	})

	it('adds a task with a reminder', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		const id = store.addTask('l1', 'Call Bram', { reminderAt: '2027-01-04T08:00:00.000Z' })
		expect(store.reminderAt(id)).toBe('2027-01-04T08:00:00.000Z')
		expect(store.plannedTasks('all').flatMap(({ tasks }) => tasks.map((task) => task.id))).toEqual([id])
	})

	it('adds steps at the bottom, ticks, renames and deletes them', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		const first = store.addStep('t1', 'Oat')
		const second = store.addStep('t1', 'Soy')
		store.setStepDone(first, true)
		store.renameStep(second, 'Soy milk')
		expect(store.stepsOf('t1').map(({ title, done }) => ({ title, done }))).toEqual([
			{ title: 'Oat', done: true },
			{ title: 'Soy milk', done: false },
		])
		expect(store.stepCount('t1')).toEqual({ done: 1, total: 2 })

		store.deleteStep(first)
		expect(store.stepsOf('t1').map((step) => step.id)).toEqual([second])
		store.deleteStep(second)
		expect(store.stepCount('t1')).toBeNull()
	})

	it('promotes a step to a task at the bottom of its task\'s list', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			tasks: [aTask({ id: 't1', listId: 'l1', position: 'a5' })],
			steps: [aStep({ id: 's1', taskId: 't1', title: 'Call the plumber', done: true })],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		const id = store.promoteStep('s1')

		expect(store.task(id!)).toMatchObject({ listId: 'l1', title: 'Call the plumber', position: 'a6', completedAt: null })
		expect(store.stepsOf('t1')).toEqual([])
		expect(store.promoteStep('s1')).toBeNull()
	})

	it('makes a task due today when it gets a repeat, and stops the repeat without a due date', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		store.setRepeat('t1', { frequency: 'daily', interval: 1 })
		expect(store.task('t1')).toMatchObject({ repeat: { frequency: 'daily', interval: 1 }, dueDate: today() })

		store.setDueDate('t1', null)
		expect(store.task('t1')).toMatchObject({ repeat: null, dueDate: null })
	})

	it('adds tasks to My Day at the bottom, and removes them', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			tasks: [aTask({ id: 't1', listId: 'l1' }), aTask({ id: 't2', listId: 'l1' })],
			taskPrefs: [{ taskId: 't1', myDayDate: today(), myDayPosition: 'a5', reminderAt: null, reminderTimeZone: null, seq: 1 }],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		store.addToMyDay('t2')
		expect(store.myDay.open.map((task) => task.id)).toEqual(['t1', 't2'])
		expect(store.isInMyDay('t2')).toBe(true)
		const sent = sendMock.mock.calls[0]?.[1][0]
		expect(sent).toMatchObject({ type: 'taskPref', op: 'upsert', id: 't2', fields: { myDayDate: today() } })
		expect(String(sent?.fields?.myDayPosition) > 'a5').toBe(true)

		store.removeFromMyDay('t1')
		expect(store.myDay.open.map((task) => task.id)).toEqual(['t2'])
		expect(store.isInMyDay('t1')).toBe(false)
		expect(store.smartCounts.myDay).toBe(1)
	})

	it('empties My Day after midnight', async () => {
		vi.useFakeTimers({ toFake: ['Date'] })
		try {
			vi.setSystemTime(new Date(2026, 11, 15, 23, 59))
			fetchMock.mockResolvedValueOnce(changes({
				lists: [defaultList],
				tasks: [aTask({ id: 't1', listId: 'l1' })],
				taskPrefs: [{ taskId: 't1', myDayDate: '2026-12-15', myDayPosition: 'a0', reminderAt: null, reminderTimeZone: null, seq: 1 }],
			}))
			const store = useSyncStore()
			await store.pull()
			expect(store.myDay.open.map((task) => task.id)).toEqual(['t1'])

			vi.setSystemTime(new Date(2026, 11, 16, 0, 1))
			store.refreshDay()

			expect(store.day).toBe('2026-12-16')
			expect(store.myDay.open).toEqual([])
			expect(store.suggestions.find((group) => group.group === 'earlierInMyDay')?.tasks.map((task) => task.id)).toEqual(['t1'])
		} finally {
			vi.useRealTimers()
		}
	})

	it('adds a task typed in a smart list to Tasks, with the smart list\'s property', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList, aList({ id: 'l2' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		store.addTaskInSmartList('myDay', 'Call the plumber')
		store.addTaskInSmartList('important', 'File taxes')
		store.addTaskInSmartList('planned', 'Bins out')
		store.addTaskInSmartList('assigned', 'Book a table')

		expect(store.openTasksOf('l1').map((task) => task.title)).toEqual(['File taxes', 'Call the plumber', 'Bins out', 'Book a table'])
		expect(store.myDay.open.map((task) => task.title)).toEqual(['Call the plumber'])
		expect(store.important.map((task) => task.title)).toEqual(['File taxes'])
		expect(store.plannedTasks('today').flatMap((group) => group.tasks.map((task) => task.title))).toEqual(['Bins out'])
		expect(store.assignedToMe.map((task) => task.title)).toEqual(['Book a table'])
	})

	it('gives a weekly repeat the user\'s first day of the week', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1', dueDate: '2026-12-19' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))
		const page = globalThis as { firstDay?: number }
		page.firstDay = 0
		try {
			store.setRepeat('t1', { frequency: 'weekly', interval: 2, weekdays: ['sa', 'su'] })
			expect(store.task('t1')?.repeat).toEqual({ frequency: 'weekly', interval: 2, weekdays: ['sa', 'su'], weekStart: 'su' })

			store.setRepeat('t1', { frequency: 'monthly', interval: 1 })
			expect(store.task('t1')?.repeat).toEqual({ frequency: 'monthly', interval: 1 })
		} finally {
			delete page.firstDay
		}
	})

	it('follows the settings for new tasks and for starred tasks, and shows a changed setting at once', async () => {
		const today_ = today()
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			tasks: [aTask({ id: 't1', listId: 'l1', position: 'a1' }), aTask({ id: 't2', listId: 'l1', position: 'a2', important: true })],
			taskPrefs: [{ taskId: 't1', myDayDate: today_, myDayPosition: 'a1', reminderAt: null, reminderTimeZone: null, seq: 2 }],
			settings: [{ key: 'addToTop', value: true, seq: 3 }, { key: 'starredToTop', value: false, seq: 4 }],
		}))
		const store = useSyncStore()
		await store.pull()
		fetchMock.mockResolvedValue(changes())
		sendMock.mockImplementation(async (_device, mutations) => results(...mutations.map(() => 'applied' as const)))

		expect(store.settings).toMatchObject({ addToTop: true, starredToTop: false, confirmDelete: true })
		expect(store.openTasksOf('l1').map((task) => task.id)).toEqual(['t1', 't2'])
		const added = store.addTask('l1', 'Bread')
		expect(store.openTasksOf('l1')[0]?.id).toBe(added)
		store.addTaskInSmartList('myDay', 'Butter')
		expect(store.myDay.open[0]?.title).toBe('Butter')

		store.setSetting('starredToTop', true)
		expect(store.settings.starredToTop).toBe(true)
		expect(store.openTasksOf('l1')[0]?.id).toBe('t2')
		await settle()
		const sent = sendMock.mock.calls.flatMap((call) => call[1]).filter((mutation) => mutation.type === 'setting')
		expect(sent).toMatchObject([{ op: 'upsert', id: 'starredToTop', fields: { value: true } }])
	})

	it('promotes a step to the bottom of the list, also with new tasks on top', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			tasks: [aTask({ id: 't1', listId: 'l1', position: 'a5' })],
			steps: [aStep({ id: 's1', taskId: 't1', title: 'Call the plumber' })],
			settings: [{ key: 'addToTop', value: true, seq: 3 }],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		expect(store.task(store.promoteStep('s1')!)?.position).toBe('a6')
	})

	it('knows which lists the user owns', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList, aList({ id: 'l2', ownerId: 'bram' })] }))
		const store = useSyncStore()
		await store.pull()

		expect(store.isOwner('l1')).toBe(true)
		expect(store.isOwner('l2')).toBe(false)
	})

	it('sorts a list and a smart list as the user chose, and drags only in the own order', async () => {
		const today_ = today()
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			tasks: [
				aTask({ id: 't1', listId: 'l1', position: 'a1', title: 'cherry' }),
				aTask({ id: 't2', listId: 'l1', position: 'a2', title: 'apple', important: true }),
				aTask({ id: 't3', listId: 'l1', position: 'a3', title: 'Banana' }),
			],
			taskPrefs: [
				{ taskId: 't1', myDayDate: today_, myDayPosition: 'a1', reminderAt: null, reminderTimeZone: null, seq: 2 },
				{ taskId: 't3', myDayDate: today_, myDayPosition: 'a2', reminderAt: null, reminderTimeZone: null, seq: 2 },
			],
			listPrefs: [aListPref({ listId: 'l1', sortBy: 'title' })],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		// Sorted, starred tasks are not on top: the sort decides.
		expect(store.openTasksOf('l1').map((task) => task.id)).toEqual(['t2', 't3', 't1'])
		store.setSort({ listId: 'l1' }, 'title', true)
		expect(store.openTasksOf('l1').map((task) => task.id)).toEqual(['t1', 't3', 't2'])
		store.setSort({ listId: 'l1' }, 'manual')
		expect(store.openTasksOf('l1').map((task) => task.id)).toEqual(['t2', 't1', 't3'])

		expect(store.myDay.open.map((task) => task.id)).toEqual(['t1', 't3'])
		store.setSort({ smartList: 'myDay' }, 'title')
		expect(store.smartListSort('myDay')).toEqual({ sortBy: 'title', reversed: false })
		expect(store.myDay.open.map((task) => task.id)).toEqual(['t3', 't1'])
	})

	it('drags tasks within their list, in My Day, and to another list', async () => {
		const today_ = today()
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList, aList({ id: 'l2' })],
			tasks: [
				aTask({ id: 't1', listId: 'l1', position: 'a1' }),
				aTask({ id: 't2', listId: 'l1', position: 'a2' }),
				aTask({ id: 't3', listId: 'l1', position: 'a3', important: true }),
				aTask({ id: 't4', listId: 'l2', position: 'a0' }),
				aTask({ id: 't5', listId: 'l1', position: 'a4', dueDate: today_ }),
			],
			taskPrefs: [
				{ taskId: 't1', myDayDate: today_, myDayPosition: 'a1', reminderAt: null, reminderTimeZone: null, seq: 2 },
				{ taskId: 't2', myDayDate: today_, myDayPosition: 'a2', reminderAt: null, reminderTimeZone: null, seq: 2 },
			],
			settings: [{ key: 'dueTodayInMyDay', value: true, seq: 3 }],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))
		const order = (listId: string) => store.openTasksOf(listId).map((task) => task.id)

		expect(order('l1')).toEqual(['t3', 't1', 't2', 't5'])
		store.moveTask('t2', 1)
		expect(order('l1')).toEqual(['t3', 't2', 't1', 't5'])
		// A task that is not starred stays below the starred ones.
		store.moveTask('t5', 0)
		expect(order('l1')).toEqual(['t3', 't5', 't2', 't1'])

		// A task due today gets a place in My Day when it is dragged there.
		expect(store.myDay.open.map((task) => task.id)).toEqual(['t1', 't2', 't5'])
		store.moveInMyDay('t5', 0)
		expect(store.myDay.open.map((task) => task.id)).toEqual(['t5', 't1', 't2'])
		expect(store.isInMyDay('t5')).toBe(true)

		store.moveTaskToList('t1', 'l2')
		expect(order('l2')).toEqual(['t4', 't1'])
		expect(order('l1')).toEqual(['t3', 't5', 't2'])
	})

	it('moves steps', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			tasks: [aTask({ id: 't1', listId: 'l1' })],
			steps: [aStep({ id: 's1', taskId: 't1', position: 'a1' }), aStep({ id: 's2', taskId: 't1', position: 'a2' })],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		store.moveStep('s2', 0)
		expect(store.stepsOf('t1').map((step) => step.id)).toEqual(['s2', 's1'])
	})

	it('orders lists and groups in the navigation, and ungroups a group where it was', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [
				defaultList,
				aList({ id: 'l2', createdAt: '2026-12-14T09:01:00.000Z' }),
				aList({ id: 'l3', createdAt: '2026-12-14T09:02:00.000Z' }),
				aList({ id: 'l4', createdAt: '2026-12-14T09:03:00.000Z' }),
			],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))
		const shape = () => store.navigationTree.entries.map((entry) => entry.kind === 'list'
			? entry.list.id
			: [entry.group.name, entry.lists.map((list) => list.id)])

		expect(shape()).toEqual(['l2', 'l3', 'l4'])
		store.moveList('l4', null, 0)
		expect(shape()).toEqual(['l4', 'l2', 'l3'])

		// A new group goes at the bottom, after the lists that were never moved.
		const home = store.createGroup('Home')
		expect(shape()).toEqual(['l4', 'l2', 'l3', ['Home', []]])
		store.moveList('l2', home, 0)
		store.setListGroup('l3', home)
		expect(shape()).toEqual(['l4', ['Home', ['l2', 'l3']]])
		expect(store.lists.map((list) => list.id)).toEqual(['l1', 'l4', 'l2', 'l3'])

		store.moveGroup(home, 0)
		store.renameGroup(home, 'House')
		expect(shape()).toEqual([['House', ['l2', 'l3']], 'l4'])
		store.setListGroup('l3', null)
		expect(shape()).toEqual([['House', ['l2']], 'l3', 'l4'])

		store.ungroup(home)
		expect(shape()).toEqual(['l2', 'l3', 'l4'])
	})

	it('shows a list in a group that is gone at the top level', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList, aList({ id: 'l2' })],
			listPrefs: [aListPref({ listId: 'l2', groupId: 'g1', position: 'a0' })],
			listGroups: [aListGroup({ id: 'g1', position: 'a1', deletedAt: '2026-12-14T10:00:00.000Z' })],
		}))
		const store = useSyncStore()
		await store.pull()

		expect(store.navigationTree.entries.map((entry) => entry.kind)).toEqual(['list'])
	})

	it('holds a deleted task back until it is sent, and brings it back with undo', async () => {
		fetchMock.mockResolvedValue(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1' }), aTask({ id: 't2', listId: 'l1' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockResolvedValue(results('applied'))

		const first = store.deleteTaskLater('t1')
		store.setImportant('t2', true)
		await settle()
		expect(store.task('t1')).toBeNull()
		expect(sendMock.mock.calls.flatMap((call) => call[1])).toMatchObject([{ type: 'task', op: 'upsert', id: 't2' }])

		first.undo()
		first.send()
		await settle()
		expect(store.task('t1')).not.toBeNull()
		expect(sendMock.mock.calls.flatMap((call) => call[1])).toHaveLength(1)

		// The answer never comes, so the deletion stays on screen.
		sendMock.mockReturnValue(new Promise(() => {}))
		const second = store.deleteTaskLater('t1')
		second.send()
		second.undo()
		await settle()
		expect(store.task('t1')).toBeNull()
		expect(sendMock.mock.calls.flatMap((call) => call[1]).at(-1)).toMatchObject({ type: 'task', op: 'delete', id: 't1' })
	})

	it('sends the held deletions when the page closes', async () => {
		fetchMock.mockResolvedValue(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockResolvedValue(results('applied'))

		store.deleteTaskLater('t1')
		await settle()
		expect(sendMock).not.toHaveBeenCalled()

		store.sendHeld()
		await settle()
		expect(sendMock.mock.calls[0]![1]).toMatchObject([{ type: 'task', op: 'delete', id: 't1' }])
		// In a request that outlives the page.
		expect(sendMock.mock.calls[0]![2]).toBe(true)
	})

	it('copies a task with its steps, open and without what is personal', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList, aList({ id: 'l2' })],
			tasks: [
				aTask({
					id: 't1',
					listId: 'l1',
					title: 'Plan the trip',
					note: 'Ask Bram',
					important: true,
					dueDate: '2026-12-20',
					repeat: { frequency: 'monthly', interval: 1 },
					categories: ['Holiday'],
					assigneeId: 'bram',
					completedAt: '2026-12-15T10:00:00.000Z',
					completedBy: 'anna',
				}),
				aTask({ id: 't2', listId: 'l2', position: 'a3' }),
			],
			steps: [aStep({ id: 's1', taskId: 't1', title: 'Book a hotel', done: true, position: 'a0' }), aStep({ id: 's2', taskId: 't1', title: 'Pack', position: 'a1' })],
			taskPrefs: [{ taskId: 't1', myDayDate: today(), myDayPosition: 'a0', reminderAt: null, reminderTimeZone: null, seq: 3 }],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		const id = store.copyTask('t1', 'l2')!

		expect(store.task(id)).toMatchObject({
			listId: 'l2',
			title: 'Plan the trip',
			note: 'Ask Bram',
			important: true,
			dueDate: '2026-12-20',
			repeat: { frequency: 'monthly', interval: 1 },
			categories: ['Holiday'],
			assigneeId: null,
			completedAt: null,
			position: 'a4',
		})
		expect(store.stepsOf(id).map((step) => [step.title, step.done])).toEqual([['Book a hotel', true], ['Pack', false]])
		expect(store.isInMyDay(id)).toBe(false)
		expect(store.task('t1')?.listId).toBe('l1')
		expect(store.copyTask('t1', 'gone')).toBeNull()
	})

	it('creates a list named after a task, and moves the task to it', async () => {
		const title = '🧳 ' + 'x'.repeat(300)
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1', title })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		const listId = store.createListFromTask('t1')!

		expect(store.list(listId)?.name).toBe([...title].slice(0, 255).join(''))
		expect(store.task('t1')?.listId).toBe(listId)
		expect(store.lists.at(-1)?.id).toBe(listId)
		expect(store.createListFromTask('gone')).toBeNull()
	})

	it('adds a task with the due date and the repeat set in the bar', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		const page = globalThis as { firstDay?: number }
		page.firstDay = 1
		let weekly: string
		try {
			weekly = store.addTask('l1', 'Bins out', { repeat: { frequency: 'weekly', interval: 1 } })
		} finally {
			delete page.firstDay
		}
		const dated = store.addTask('l1', 'Call Bram', { dueDate: '2026-12-24', repeat: { frequency: 'yearly', interval: 1 } })
		store.addTaskInSmartList('planned', 'Buy a tree', { dueDate: '2026-12-20' })

		expect(store.task(weekly)).toMatchObject({ dueDate: today(), repeat: { frequency: 'weekly', interval: 1, weekStart: 'mo' } })
		expect(store.task(dated)).toMatchObject({ dueDate: '2026-12-24', repeat: { frequency: 'yearly', interval: 1 } })
		expect(store.openTasksOf('l1').find((task) => task.title === 'Buy a tree')?.dueDate).toBe('2026-12-20')
	})

	it('duplicates a list right after it, with its theme and its open tasks and their steps', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList, aList({ id: 'l2', name: '🛒 Groceries', theme: 'background:ocean' }), aList({ id: 'l3', name: 'Work' })],
			listGroups: [aListGroup({ id: 'g1', name: 'Home', position: 'a0' })],
			listPrefs: [aListPref({ listId: 'l2', groupId: 'g1', position: 'a0' }), aListPref({ listId: 'l3', groupId: 'g1', position: 'a1' })],
			tasks: [
				aTask({ id: 't1', listId: 'l2', title: 'Milk', position: 'a0' }),
				aTask({ id: 't2', listId: 'l2', title: 'Bread', position: 'a1', completedAt: '2026-12-15T10:00:00.000Z' }),
				aTask({ id: 't3', listId: 'l2', title: 'Eggs', position: 'a2' }),
			],
			steps: [aStep({ id: 's1', taskId: 't1', title: 'Oat milk', done: true })],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		const copyId = store.duplicateList('l2', '🛒 Groceries (copy)')!

		expect(store.list(copyId)).toMatchObject({ name: '🛒 Groceries (copy)', theme: 'background:ocean', ownerId: 'anna' })
		const group = store.navigationTree.entries[0]
		expect(group?.kind === 'group' ? group.lists.map((list) => list.id) : null).toEqual(['l2', copyId, 'l3'])
		const copies = store.openTasksOf(copyId)
		expect(copies.map((task) => task.title)).toEqual(['Milk', 'Eggs'])
		expect(store.completedTasksOf(copyId)).toEqual([])
		expect(store.stepsOf(copies[0]!.id).map((step) => [step.title, step.done])).toEqual([['Oat milk', true]])
		expect(store.openTasksOf('l2').map((task) => task.title)).toEqual(['Milk', 'Eggs'])

		const ofDefault = store.duplicateList('l1', 'Tasks (copy)')!
		expect(store.lists.map((list) => list.id).slice(0, 2)).toEqual(['l1', ofDefault])
		expect(store.duplicateList('gone', 'Gone (copy)')).toBeNull()
	})

	it('changes the theme of a list', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList, aList({ id: 'l2' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		store.setTheme('l2', 'background:forest')

		expect(store.list('l2')?.theme).toBe('background:forest')
		expect(sendMock.mock.calls[0]![1]).toMatchObject([{ type: 'list', op: 'upsert', id: 'l2', fields: { theme: 'background:forest' } }])
	})

	it('finds tasks by title, note and steps, by list in the order of the navigation', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList, aList({ id: 'l2', name: 'Groceries' })],
			listPrefs: [aListPref({ listId: 'l2', position: 'a0' })],
			tasks: [
				aTask({ id: 't1', listId: 'l1', title: 'Call the bakery', position: 'a0' }),
				aTask({ id: 't2', listId: 'l2', title: 'Shop', note: 'Bread and milk', position: 'a1' }),
				aTask({ id: 't3', listId: 'l2', title: 'Bake', position: 'a0' }),
				aTask({ id: 't4', listId: 'l2', title: 'Old bread', completedAt: '2026-12-14T09:30:00.000Z' }),
				aTask({ id: 't5', listId: 'l1', title: 'Milk' }),
			],
			steps: [aStep({ id: 's1', taskId: 't3', title: 'Bread dough' })],
		}))
		const store = useSyncStore()
		await store.pull()

		const results = store.search('BREAD')
		expect(results.map((result) => [result.list.id, result.open.map((task) => task.id), result.completed.map((task) => task.id)]))
			.toEqual([['l2', ['t3', 't2'], ['t4']]])
		expect(store.search('ba').map((result) => result.list.id)).toEqual(['l1', 'l2'])
		expect(store.search('  ')).toEqual([])
	})

	it('lists the categories by name and shows a name without a category in gray', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			categories: [aCategory({ id: 'c1', name: 'work', color: 'teal' }), aCategory({ id: 'c2', name: 'Errands', color: 'red' })],
		}))
		const store = useSyncStore()
		await store.pull()

		expect(store.categories.map((category) => category.name)).toEqual(['Errands', 'work'])
		expect(store.categoryColor('Work')).toBe('teal')
		expect(store.categoryColor('Home')).toBe('gray')
	})

	it('creates a category in the first colour not in use, but not with a name in use', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList], categories: [aCategory({ id: 'c1', name: 'Work', color: 'blue' })] }))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		expect(store.createCategory('WORK')).toBeNull()
		const id = store.createCategory('Home')

		expect(store.categories.find((category) => category.id === id)).toMatchObject({ name: 'Home', color: 'purple' })
		expect(sendMock).toHaveBeenCalledTimes(1)
	})

	it('renames a category on every task that has it', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			categories: [aCategory({ id: 'c1', name: 'Work' }), aCategory({ id: 'c2', name: 'Home' })],
			tasks: [
				aTask({ id: 't1', listId: 'l1', categories: ['work', 'Errands'] }),
				aTask({ id: 't2', listId: 'l1', categories: ['Errands'] }),
			],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		expect(store.renameCategory('c1', 'home')).toBe(false)
		expect(store.renameCategory('c1', 'Job')).toBe(true)

		expect(store.categories.map((category) => category.name)).toEqual(['Home', 'Job'])
		expect(store.task('t1')?.categories).toEqual(['Job', 'Errands'])
		expect(store.task('t2')?.categories).toEqual(['Errands'])
	})

	it('gives a task a category and takes it away, and keeps the names when a category is deleted', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			categories: [aCategory({ id: 'c1', name: 'Work', color: 'green' })],
			tasks: [aTask({ id: 't1', listId: 'l1' })],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))

		store.setTaskCategory('t1', 'Work', true)
		store.setTaskCategory('t1', 'Home', true)
		store.setTaskCategory('t1', 'home', false)
		expect(store.task('t1')?.categories).toEqual(['Work'])

		store.deleteCategory('c1')
		expect(store.categories).toEqual([])
		expect(store.task('t1')?.categories).toEqual(['Work'])
		expect(store.categoryColor('Work')).toBe('gray')
	})

	it('shows a file while it is on its way, and then the server\'s attachment', async () => {
		fetchMock.mockResolvedValueOnce(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1' })] }))
		const store = useSyncStore()
		await store.pull()
		const uploaded = deferred<Attachment>()
		uploadMock.mockReturnValueOnce(uploaded.promise)
		const file = new File(['receipt'], 'receipt.pdf', { type: 'application/pdf' })

		const adding = store.addAttachment('t1', file)
		await settle()
		expect(store.uploadsOf('t1').map(({ name, size }) => ({ name, size }))).toEqual([{ name: 'receipt.pdf', size: 7 }])
		const [taskId, id, sent] = uploadMock.mock.calls[0]!
		expect(taskId).toBe('t1')
		expect(sent).toBe(file)

		const attachment = anAttachment({ id, taskId: 't1', size: 7 })
		fetchMock.mockResolvedValueOnce(changes({ attachments: [attachment] }))
		uploaded.resolve(attachment)

		expect(await adding).toBeNull()
		expect(store.uploadsOf('t1')).toEqual([])
		expect(store.attachmentsOf('t1')).toEqual([attachment])
		expect(store.hasAttachments('t1')).toBe(true)
	})

	it('sends a new task before a file for it', async () => {
		fetchMock.mockResolvedValue(changes({ lists: [defaultList] }))
		const store = useSyncStore()
		await store.pull()
		const answer = deferred<MutationResults>()
		sendMock.mockReturnValueOnce(answer.promise)

		const taskId = store.addTask('l1', 'Taxes')
		uploadMock.mockResolvedValueOnce(anAttachment({ id: 'a1', taskId }))
		const adding = store.addAttachment(taskId, new File(['form'], 'form.pdf'))
		await settle()
		expect(uploadMock).not.toHaveBeenCalled()

		answer.resolve(results('applied'))
		expect(await adding).toBeNull()
		expect(uploadMock.mock.calls[0]![0]).toBe(taskId)
	})

	it('refuses a file that is too large before sending it, and says why the server refused one', async () => {
		fetchMock.mockResolvedValue(changes({ lists: [defaultList], tasks: [aTask({ id: 't1', listId: 'l1' })] }))
		const store = useSyncStore()
		await store.pull()

		expect(await store.addAttachment('t1', new File(['x'.repeat(101)], 'large.bin'))).toBe('tooLarge')
		expect(uploadMock).not.toHaveBeenCalled()

		uploadMock
			.mockRejectedValueOnce(failed(413))
			.mockRejectedValueOnce(failed(507))
			.mockRejectedValueOnce(new Error('Network Error'))
		const file = new File(['x'], 'note.txt')
		expect(await store.addAttachment('t1', file)).toBe('tooLarge')
		expect(await store.addAttachment('t1', file)).toBe('quotaExceeded')
		expect(await store.addAttachment('t1', file)).toBe('failed')
		expect(store.uploadsOf('t1')).toEqual([])
	})

	it('lists the files of a task, the oldest first, and deletes one at once', async () => {
		fetchMock.mockResolvedValueOnce(changes({
			lists: [defaultList],
			tasks: [aTask({ id: 't1', listId: 'l1' })],
			attachments: [
				anAttachment({ id: 'a2', taskId: 't1', createdAt: '2026-12-02T09:00:00.000Z' }),
				anAttachment({ id: 'a1', taskId: 't1', createdAt: '2026-12-01T09:00:00.000Z' }),
			],
		}))
		const store = useSyncStore()
		await store.pull()
		sendMock.mockReturnValue(new Promise(() => {}))
		expect(store.attachmentsOf('t1').map((attachment) => attachment.id)).toEqual(['a1', 'a2'])

		store.deleteAttachment('a1')
		expect(store.attachmentsOf('t1').map((attachment) => attachment.id)).toEqual(['a2'])
		expect(sendMock.mock.calls[0]![1]).toMatchObject([{ type: 'attachment', op: 'delete', id: 'a1' }])
		store.deleteAttachment('a2')
		expect(store.hasAttachments('t1')).toBe(false)
	})
})
