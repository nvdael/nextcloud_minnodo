import { describe, expect, it } from 'vitest'
import { completedTasks, openTasks, positionAtEnd, positionAtStart, sortLists, sortSteps, splitEmoji, stepCounts } from './lists.ts'
import { aList, aStep, aTask } from './testRows.ts'

describe('splitEmoji', () => {
	it.each([
		['🛒 Groceries', '🛒', 'Groceries'],
		['🛒Groceries', '🛒', 'Groceries'],
		['👨‍👩‍👧 Family', '👨‍👩‍👧', 'Family'],
		['🇳🇱 Holland', '🇳🇱', 'Holland'],
		['❤️ Love', '❤️', 'Love'],
	])('takes the emoji from %s', (name, emoji, text) => {
		expect(splitEmoji(name)).toEqual({ emoji, text })
	})

	it.each([
		'Groceries',
		'1 thing',
		'',
		'🛒',
	])('leaves %s alone', (name) => {
		expect(splitEmoji(name)).toEqual({ emoji: null, text: name })
	})
})

describe('sortLists', () => {
	it('puts the default list first, then the others as they were made', () => {
		const lists = [
			aList({ id: 'b', createdAt: '2026-12-14T09:02:00.000Z' }),
			aList({ id: 'a', createdAt: '2026-12-14T09:03:00.000Z' }),
			aList({ id: 'd', createdAt: '2026-12-14T09:05:00.000Z', isDefault: true }),
			aList({ id: 'c', createdAt: '2026-12-14T09:02:00.000Z' }),
		]
		expect(sortLists(lists).map((list) => list.id)).toEqual(['d', 'b', 'c', 'a'])
	})
})

describe('openTasks', () => {
	it('shows important tasks on top, then the list order, without completed tasks', () => {
		const tasks = [
			aTask({ id: 't1', listId: 'l', position: 'a0' }),
			aTask({ id: 't2', listId: 'l', position: 'a1', important: true }),
			aTask({ id: 't3', listId: 'l', position: 'Zz' }),
			aTask({ id: 't4', listId: 'l', position: 'a2', completedAt: '2026-12-14T09:30:00.000Z' }),
		]
		expect(openTasks(tasks).map((task) => task.id)).toEqual(['t2', 't3', 't1'])
		expect(openTasks(tasks, false).map((task) => task.id)).toEqual(['t3', 't1', 't2'])
	})
})

describe('positionAtStart', () => {
	it('starts an empty list at a0', () => {
		expect(positionAtStart([])).toBe('a0')
	})

	it('goes before every task, completed ones included', () => {
		const tasks = [
			aTask({ id: 't1', listId: 'l', position: 'a3' }),
			aTask({ id: 't2', listId: 'l', position: 'a1', completedAt: '2026-12-14T09:30:00.000Z' }),
		]
		expect(positionAtStart(tasks)).toBe('a0')
	})
})

describe('completedTasks', () => {
	it('shows the most recently completed first', () => {
		const tasks = [
			aTask({ id: 't1', listId: 'l', completedAt: '2026-12-14T09:30:00.000Z' }),
			aTask({ id: 't2', listId: 'l', completedAt: '2026-12-14T09:31:00.000Z' }),
			aTask({ id: 't3', listId: 'l' }),
		]
		expect(completedTasks(tasks).map((task) => task.id)).toEqual(['t2', 't1'])
	})
})

describe('positionAtEnd', () => {
	it('starts an empty list at a0', () => {
		expect(positionAtEnd([])).toBe('a0')
	})

	it('goes after every task, completed ones included', () => {
		const tasks = [
			aTask({ id: 't1', listId: 'l', position: 'a3' }),
			aTask({ id: 't2', listId: 'l', position: 'a7', completedAt: '2026-12-14T09:30:00.000Z' }),
			aTask({ id: 't3', listId: 'l', position: 'a5' }),
		]
		expect(positionAtEnd(tasks)).toBe('a8')
	})
})

describe('sortSteps', () => {
	it('puts the steps of a task in their order', () => {
		const steps = [aStep({ id: 's1', taskId: 't', position: 'a2' }), aStep({ id: 's2', taskId: 't', position: 'a0' }), aStep({ id: 's3', taskId: 't', position: 'a1' })]
		expect(sortSteps(steps).map((step) => step.id)).toEqual(['s2', 's3', 's1'])
	})
})

describe('stepCounts', () => {
	it('counts the steps of each task, and those done', () => {
		const counts = stepCounts([
			aStep({ id: 's1', taskId: 't1', done: true }),
			aStep({ id: 's2', taskId: 't1' }),
			aStep({ id: 's3', taskId: 't1' }),
			aStep({ id: 's4', taskId: 't2' }),
		])
		expect(counts.get('t1')).toEqual({ done: 1, total: 3 })
		expect(counts.get('t2')).toEqual({ done: 0, total: 1 })
		expect(counts.has('t3')).toBe(false)
	})
})
