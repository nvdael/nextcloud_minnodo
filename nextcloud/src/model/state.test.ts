import type { Changes, Snapshot } from '../api/types.ts'

import { describe, expect, it } from 'vitest'
import { applyMutations, emptyState, withChanges, withSnapshot } from './state.ts'
import { aCategory, aList, aListGroup, aListPref, aMember, anAttachment, aStep, aTask } from './testRows.ts'

/**
 * A response of GET /sync.
 *
 * @param rows the rows in it
 */
function changes(rows: Partial<Changes>): Changes {
	return { cursor: 'c2VxOjE', hasMore: false, resyncRequired: false, firstDayOfWeek: 1, serverTime: '2026-12-14T09:30:00.000Z', ...rows }
}

describe('withChanges', () => {
	it('keeps the newest preferences of each list, and removes deleted groups', () => {
		let state = withChanges(emptyState(), changes({
			listPrefs: [aListPref({ listId: 'l1', sortBy: 'title', seq: 3 })],
			listGroups: [aListGroup({ id: 'g1', position: 'a0', seq: 3 }), aListGroup({ id: 'g2', position: 'a1', seq: 3 })],
		}))
		state = withChanges(state, changes({
			listPrefs: [aListPref({ listId: 'l1', sortBy: 'dueDate', seq: 2 })],
			listGroups: [aListGroup({ id: 'g1', position: 'a0', seq: 4, deletedAt: '2026-12-14T09:30:00.000Z' })],
		}))
		expect(state.listPrefs.get('l1')?.sortBy).toBe('title')
		expect([...state.listGroups.keys()]).toEqual(['g2'])
	})

	it('keeps the newest version of each category, and removes deleted ones', () => {
		let state = withChanges(emptyState(), changes({
			categories: [aCategory({ id: 'c1', name: 'Work', seq: 3 }), aCategory({ id: 'c2', name: 'Home', seq: 3 })],
		}))
		state = withChanges(state, changes({
			categories: [aCategory({ id: 'c1', name: 'Job', seq: 2 }), aCategory({ id: 'c2', name: 'Home', seq: 4, deletedAt: '2026-12-14T09:30:00.000Z' })],
		}))
		expect([...state.categories.values()].map((category) => category.name)).toEqual(['Work'])
	})

	it('adds the rows of a response', () => {
		const state = withChanges(emptyState(), changes({
			lists: [aList({ id: 'l1' })],
			access: [{ listId: 'l1', role: 'owner', granted: true, seq: 2 }],
			tasks: [aTask({ id: 't1', listId: 'l1' })],
			people: [{ id: 'anna', displayName: 'Anna de Vries' }],
		}))
		expect([...state.lists.keys()]).toEqual(['l1'])
		expect(state.access.get('l1')?.role).toBe('owner')
		expect([...state.tasks.keys()]).toEqual(['t1'])
		expect(state.people.get('anna')).toBe('Anna de Vries')
	})

	it('keeps a row only when its change number is higher', () => {
		let state = withChanges(emptyState(), changes({ tasks: [aTask({ id: 't1', listId: 'l1', title: 'New', seq: 5 })] }))
		state = withChanges(state, changes({ tasks: [aTask({ id: 't1', listId: 'l1', title: 'Old', seq: 4 })] }))
		expect(state.tasks.get('t1')?.title).toBe('New')
		state = withChanges(state, changes({ tasks: [aTask({ id: 't1', listId: 'l1', title: 'Newer', seq: 6 })] }))
		expect(state.tasks.get('t1')?.title).toBe('Newer')
	})

	it('keeps the user\'s task preferences by task, the newest copy only', () => {
		let state = withChanges(emptyState(), changes({ taskPrefs: [{ taskId: 't1', myDayDate: '2026-12-14', myDayPosition: 'a0', reminderAt: null, reminderTimeZone: null, seq: 5 }] }))
		state = withChanges(state, changes({ taskPrefs: [{ taskId: 't1', myDayDate: null, myDayPosition: 'a0', reminderAt: null, reminderTimeZone: null, seq: 4 }] }))
		expect(state.taskPrefs.get('t1')?.myDayDate).toBe('2026-12-14')
		state = withChanges(state, changes({ taskPrefs: [{ taskId: 't1', myDayDate: null, myDayPosition: 'a0', reminderAt: null, reminderTimeZone: null, seq: 6 }] }))
		expect(state.taskPrefs.get('t1')?.myDayDate).toBeNull()
	})

	it('removes deleted tasks', () => {
		let state = withChanges(emptyState(), changes({ tasks: [aTask({ id: 't1', listId: 'l1' })] }))
		state = withChanges(state, changes({ tasks: [aTask({ id: 't1', listId: 'l1', seq: 2, deletedAt: '2026-12-14T09:31:00.000Z' })] }))
		expect(state.tasks.size).toBe(0)
	})

	it('removes a deleted list with its tasks', () => {
		let state = withChanges(emptyState(), changes({
			lists: [aList({ id: 'l1' }), aList({ id: 'l2' })],
			tasks: [aTask({ id: 't1', listId: 'l1' }), aTask({ id: 't2', listId: 'l2' })],
		}))
		state = withChanges(state, changes({ lists: [aList({ id: 'l1', seq: 3, deletedAt: '2026-12-14T09:31:00.000Z' })] }))
		expect([...state.lists.keys()]).toEqual(['l2'])
		expect([...state.tasks.keys()]).toEqual(['t2'])
	})

	it('removes a list the user lost access to', () => {
		let state = withChanges(emptyState(), changes({
			lists: [aList({ id: 'l1' })],
			access: [{ listId: 'l1', role: 'member', granted: true, seq: 2 }],
			tasks: [aTask({ id: 't1', listId: 'l1' })],
		}))
		state = withChanges(state, changes({ access: [{ listId: 'l1', role: 'member', granted: false, seq: 3 }] }))
		expect(state.lists.size).toBe(0)
		expect(state.tasks.size).toBe(0)
	})

	it('keeps the members of lists, the newest copy only, and removes deleted ones', () => {
		let state = withChanges(emptyState(), changes({
			lists: [aList({ id: 'l1' })],
			members: [aMember({ id: 'm1', listId: 'l1', seq: 5 }), aMember({ id: 'm2', listId: 'l1', principal: 'carl', seq: 6 })],
		}))
		state = withChanges(state, changes({ members: [aMember({ id: 'm1', listId: 'l1', displayName: 'Old', seq: 4 })] }))
		expect(state.members.get('m1')?.displayName).toBe('Bram')
		state = withChanges(state, changes({ members: [aMember({ id: 'm2', listId: 'l1', seq: 7, deletedAt: '2026-12-14T09:31:00.000Z' })] }))
		expect([...state.members.keys()]).toEqual(['m1'])
	})

	it('removes the members of a list the user lost access to', () => {
		let state = withChanges(emptyState(), changes({
			lists: [aList({ id: 'l1' })],
			members: [aMember({ id: 'm1', listId: 'l1' })],
			access: [{ listId: 'l1', role: 'member', granted: true, seq: 2 }],
		}))
		state = withChanges(state, changes({ access: [{ listId: 'l1', role: 'member', granted: false, seq: 3 }] }))
		expect(state.members.size).toBe(0)
	})

	it('removes a task that moved to a list the user does not have, with its steps', () => {
		let state = withChanges(emptyState(), changes({
			lists: [aList({ id: 'l1' })],
			tasks: [aTask({ id: 't1', listId: 'l1' }), aTask({ id: 't2', listId: 'l1' })],
			steps: [aStep({ id: 's1', taskId: 't1' })],
		}))
		state = withChanges(state, changes({ taskMoves: [{ taskId: 't1', fromListId: 'l1', seq: 4 }] }))
		expect([...state.tasks.keys()]).toEqual(['t2'])
		expect(state.steps.size).toBe(0)
	})

	it('keeps steps, the newest copy only, and removes deleted ones', () => {
		let state = withChanges(emptyState(), changes({
			tasks: [aTask({ id: 't1', listId: 'l1' })],
			steps: [aStep({ id: 's1', taskId: 't1', seq: 5 }), aStep({ id: 's2', taskId: 't1', seq: 6 })],
		}))
		state = withChanges(state, changes({ steps: [aStep({ id: 's1', taskId: 't1', title: 'Old', seq: 4 })] }))
		expect(state.steps.get('s1')?.title).toBe('Oat')
		state = withChanges(state, changes({ steps: [aStep({ id: 's1', taskId: 't1', done: true, seq: 7 })] }))
		expect(state.steps.get('s1')?.done).toBe(true)
		state = withChanges(state, changes({ steps: [aStep({ id: 's2', taskId: 't1', seq: 8, deletedAt: '2026-12-14T09:31:00.000Z' })] }))
		expect([...state.steps.keys()]).toEqual(['s1'])
	})

	it('removes the steps of a deleted task, and of the tasks of a list that goes', () => {
		const deleted = '2026-12-14T09:31:00.000Z'
		let state = withChanges(emptyState(), changes({
			lists: [aList({ id: 'l1' }), aList({ id: 'l2' })],
			tasks: [aTask({ id: 't1', listId: 'l1' }), aTask({ id: 't2', listId: 'l1' }), aTask({ id: 't3', listId: 'l2' })],
			steps: [aStep({ id: 's1', taskId: 't1' }), aStep({ id: 's2', taskId: 't2' }), aStep({ id: 's3', taskId: 't3' })],
		}))
		state = withChanges(state, changes({ tasks: [aTask({ id: 't1', listId: 'l1', seq: 2, deletedAt: deleted })] }))
		expect([...state.steps.keys()]).toEqual(['s2', 's3'])
		state = withChanges(state, changes({ lists: [aList({ id: 'l1', seq: 3, deletedAt: deleted })] }))
		expect([...state.steps.keys()]).toEqual(['s3'])
	})

	it('keeps attachments, the newest copy only, and removes deleted ones and those of a deleted task', () => {
		const deleted = '2026-12-14T09:31:00.000Z'
		let state = withChanges(emptyState(), changes({
			tasks: [aTask({ id: 't1', listId: 'l1' }), aTask({ id: 't2', listId: 'l1' })],
			attachments: [anAttachment({ id: 'a1', taskId: 't1', seq: 5 }), anAttachment({ id: 'a2', taskId: 't1', seq: 6 }), anAttachment({ id: 'a3', taskId: 't2', seq: 6 })],
		}))
		state = withChanges(state, changes({ attachments: [anAttachment({ id: 'a1', taskId: 't2', seq: 4 })] }))
		expect(state.attachments.get('a1')?.taskId).toBe('t1')
		state = withChanges(state, changes({ attachments: [anAttachment({ id: 'a2', taskId: 't1', seq: 7, deletedAt: deleted })] }))
		expect([...state.attachments.keys()]).toEqual(['a1', 'a3'])
		state = withChanges(state, changes({ tasks: [aTask({ id: 't1', listId: 'l1', seq: 8, deletedAt: deleted })] }))
		expect([...state.attachments.keys()]).toEqual(['a3'])
	})

	it('keeps a step until the last page, which must bring its task', () => {
		let state = withChanges(emptyState(), changes({ hasMore: true, steps: [aStep({ id: 's1', taskId: 't1' }), aStep({ id: 's2', taskId: 't2' })] }))
		expect(state.steps.size).toBe(2)
		state = withChanges(state, changes({ tasks: [aTask({ id: 't1', listId: 'l1', seq: 2 })] }))
		expect([...state.steps.keys()]).toEqual(['s1'])
	})

	it('keeps the user\'s settings by key, the newest copy only', () => {
		let state = withChanges(emptyState(), changes({ settings: [{ key: 'confirmDelete', value: false, seq: 5 }] }))
		state = withChanges(state, changes({ settings: [{ key: 'confirmDelete', value: true, seq: 4 }] }))
		expect(state.settings.get('confirmDelete')?.value).toBe(false)
	})

	it('leaves the state alone for an empty response', () => {
		const state = emptyState()
		expect(withChanges(state, changes({}))).toBe(state)
	})

	it('never changes the state it was given', () => {
		const state = withChanges(emptyState(), changes({ tasks: [aTask({ id: 't1', listId: 'l1' })] }))
		withChanges(state, changes({ tasks: [aTask({ id: 't2', listId: 'l1' })] }))
		expect(state.tasks.size).toBe(1)
	})
})

describe('withSnapshot', () => {
	const snapshot: Snapshot = {
		serverTime: '2026-12-14T09:30:00.000Z',
		lists: [aList({ id: 'l2', ownerId: 'carl', seq: 2 })],
		members: [aMember({ id: 'm1', listId: 'l2', principal: 'anna', seq: 3 })],
		listPrefs: [],
		tasks: [aTask({ id: 't1', listId: 'l2', seq: 2 })],
		steps: [aStep({ id: 's1', taskId: 't1', seq: 2 })],
		attachments: [anAttachment({ id: 'a1', taskId: 't1', seq: 2 })],
		taskPrefs: [{ taskId: 't1', myDayDate: '2026-12-14', myDayPosition: 'a0', reminderAt: null, reminderTimeZone: null, seq: 3 }],
		people: [{ id: 'carl', displayName: 'Carl' }],
	}

	it('adds everything of a list the user was given', () => {
		const given = withChanges(emptyState(), changes({ access: [{ listId: 'l2', role: 'member', granted: true, seq: 9 }] }))
		const state = withSnapshot(given, snapshot)
		expect([...state.lists.keys()]).toEqual(['l2'])
		expect([...state.members.keys()]).toEqual(['m1'])
		expect([...state.tasks.keys()]).toEqual(['t1'])
		expect([...state.steps.keys()]).toEqual(['s1'])
		expect([...state.attachments.keys()]).toEqual(['a1'])
		expect(state.taskPrefs.get('t1')?.myDayDate).toBe('2026-12-14')
		expect(state.people.get('carl')).toBe('Carl')
	})

	it('leaves out a list the user no longer has, and keeps newer rows', () => {
		const lost = withChanges(emptyState(), changes({ access: [{ listId: 'l2', role: 'member', granted: false, seq: 9 }] }))
		expect(withSnapshot(lost, snapshot)).toBe(lost)

		const newer = withChanges(emptyState(), changes({
			access: [{ listId: 'l2', role: 'member', granted: true, seq: 9 }],
			tasks: [aTask({ id: 't1', listId: 'l2', title: 'Bread', seq: 8 })],
		}))
		expect(withSnapshot(newer, snapshot).tasks.get('t1')?.title).toBe('Bread')
	})
})

describe('applyMutations', () => {
	const base = withChanges(emptyState(), changes({
		lists: [aList({ id: 'l1' }), aList({ id: 'l2', name: 'Work' })],
		tasks: [aTask({ id: 't1', listId: 'l1', assigneeId: 'bram' })],
	}))

	it('shows the server state when nothing is on its way', () => {
		const view = applyMutations(base, [], 'anna')
		expect(view.tasks).toBe(base.tasks)
	})

	it('shows a new task with the defaults the server gives it', () => {
		const view = applyMutations(base, [
			{ type: 'task', op: 'upsert', id: 't2', clock: 1797240600123, fields: { listId: 'l1', title: 'Bread', position: 'a1' } },
		], 'anna')
		expect(view.tasks.get('t2')).toMatchObject({
			listId: 'l1',
			title: 'Bread',
			position: 'a1',
			important: false,
			completedAt: null,
			createdAt: '2026-12-14T09:30:00.123Z',
			createdBy: 'anna',
		})
	})

	it('shows a new list owned by the user', () => {
		const view = applyMutations(base, [
			{ type: 'list', op: 'upsert', id: 'l3', clock: 1797240600123, fields: { name: 'Holiday' } },
		], 'anna')
		expect(view.lists.get('l3')).toMatchObject({ name: 'Holiday', ownerId: 'anna', theme: 'color:blue', isDefault: false })
	})

	it('shows task preferences the user just set, also before the server has any', () => {
		const view = applyMutations(base, [
			{ type: 'taskPref', op: 'upsert', id: 't1', clock: 1797240600123, fields: { myDayDate: '2026-12-14', myDayPosition: 'a0' } },
			{ type: 'taskPref', op: 'upsert', id: 't1', clock: 1797240600124, fields: { myDayDate: null } },
		], 'anna')
		expect(view.taskPrefs.get('t1')).toEqual({ taskId: 't1', myDayDate: null, myDayPosition: 'a0', reminderAt: null, reminderTimeZone: null, seq: 0 })
		expect(base.taskPrefs.size).toBe(0)
	})

	it('changes only the fields of the mutation', () => {
		const view = applyMutations(base, [
			{ type: 'task', op: 'upsert', id: 't1', clock: 1797240600123, fields: { important: true } },
		], 'anna')
		expect(view.tasks.get('t1')).toMatchObject({ title: 'Milk', important: true })
		expect(base.tasks.get('t1')?.important).toBe(false)
	})

	it('records who completed a task, and forgets it when the task is reopened', () => {
		let view = applyMutations(base, [
			{ type: 'task', op: 'upsert', id: 't1', clock: 2, fields: { completedAt: '2026-12-14T09:30:00.000Z' } },
		], 'anna')
		expect(view.tasks.get('t1')?.completedBy).toBe('anna')
		view = applyMutations(base, [
			{ type: 'task', op: 'upsert', id: 't1', clock: 2, fields: { completedAt: '2026-12-14T09:30:00.000Z' } },
			{ type: 'task', op: 'upsert', id: 't1', clock: 3, fields: { completedAt: null } },
		], 'anna')
		expect(view.tasks.get('t1')?.completedBy).toBeNull()
	})

	it('clears the assignment of a task that moves to another list', () => {
		const view = applyMutations(base, [
			{ type: 'task', op: 'upsert', id: 't1', clock: 2, fields: { listId: 'l2' } },
		], 'anna')
		expect(view.tasks.get('t1')).toMatchObject({ listId: 'l2', assigneeId: null })
	})

	it('hides a deleted task', () => {
		const view = applyMutations(base, [{ type: 'task', op: 'delete', id: 't1', clock: 2 }], 'anna')
		expect(view.tasks.has('t1')).toBe(false)
	})

	it('shows a new step, and its changes, until it is deleted', () => {
		let view = applyMutations(base, [
			{ type: 'step', op: 'upsert', id: 's1', clock: 2, fields: { taskId: 't1', title: 'Oat', position: 'a0' } },
			{ type: 'step', op: 'upsert', id: 's1', clock: 3, fields: { done: true } },
		], 'anna')
		expect(view.steps.get('s1')).toEqual({ id: 's1', taskId: 't1', title: 'Oat', done: true, position: 'a0', seq: 0, deletedAt: null })
		expect(base.steps.size).toBe(0)
		view = applyMutations(base, [
			{ type: 'step', op: 'upsert', id: 's1', clock: 2, fields: { taskId: 't1', title: 'Oat', position: 'a0' } },
			{ type: 'step', op: 'delete', id: 's1', clock: 3 },
		], 'anna')
		expect(view.steps.size).toBe(0)
	})

	it('hides a deleted attachment', () => {
		const withFile = withChanges(base, changes({ attachments: [anAttachment({ id: 'a1', taskId: 't1', seq: 2 })] }))
		const view = applyMutations(withFile, [{ type: 'attachment', op: 'delete', id: 'a1', clock: 2 }], 'anna')
		expect(view.attachments.size).toBe(0)
		expect(withFile.attachments.size).toBe(1)
	})

	it('shows a setting the user just changed', () => {
		const view = applyMutations(base, [{ type: 'setting', op: 'upsert', id: 'showAll', clock: 2, fields: { value: true } }], 'anna')
		expect(view.settings.get('showAll')).toEqual({ key: 'showAll', value: true, seq: 0 })
		expect(base.settings.size).toBe(0)
	})

	it('hides a deleted list with its tasks', () => {
		const view = applyMutations(base, [{ type: 'list', op: 'delete', id: 'l1', clock: 2 }], 'anna')
		expect([...view.lists.keys()]).toEqual(['l2'])
		expect(view.tasks.size).toBe(0)
	})

	it('shows the preferences and groups the user just changed', () => {
		const view = applyMutations(base, [
			{ type: 'listPref', op: 'upsert', id: 'l1', clock: 2, fields: { sortBy: 'title' } },
			{ type: 'listGroup', op: 'upsert', id: 'g1', clock: 3, fields: { name: 'Home', position: 'a0' } },
			{ type: 'listGroup', op: 'upsert', id: 'g2', clock: 4, fields: { name: 'Work', position: 'a1' } },
			{ type: 'listGroup', op: 'delete', id: 'g2', clock: 5 },
		], 'anna')
		expect(view.listPrefs.get('l1')).toEqual(aListPref({ listId: 'l1', sortBy: 'title', seq: 0 }))
		expect([...view.listGroups.values()]).toEqual([aListGroup({ id: 'g1', name: 'Home', position: 'a0', seq: 0 })])
		expect(base.listPrefs.size).toBe(0)
	})

	it('shows the categories the user just changed', () => {
		const view = applyMutations(base, [
			{ type: 'category', op: 'upsert', id: 'c1', clock: 2, fields: { name: 'Work', color: 'teal' } },
			{ type: 'category', op: 'upsert', id: 'c2', clock: 3, fields: { name: 'Home' } },
			{ type: 'category', op: 'delete', id: 'c2', clock: 4 },
		], 'anna')
		expect([...view.categories.values()]).toEqual([aCategory({ id: 'c1', name: 'Work', color: 'teal', seq: 0 })])
	})
})
