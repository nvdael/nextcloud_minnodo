import type { Repeat } from '../api/types.ts'

import { describe, expect, it } from 'vitest'
import cases from '../../../testdata/repeat.json'
import { nextDueDate, nextStepId, nextTaskFields, nextTaskId, weekStartOf } from './repeat.ts'
import { aTask } from './testRows.ts'

describe('nextDueDate', () => {
	it.each(cases.nextDueDate)('$rule.frequency every $rule.interval from $from', ({ rule, from, next }) => {
		expect(nextDueDate(rule as Repeat, from)).toBe(next)
	})
})

describe('nextTaskId', () => {
	it.each(cases.nextTaskId)('after $taskId', ({ taskId, nextId }) => {
		expect(nextTaskId(taskId)).toBe(nextId)
	})
})

describe('nextStepId', () => {
	it.each(cases.nextStepId)('of $stepId in $nextTaskId', ({ nextTaskId, stepId, nextId }) => {
		expect(nextStepId(nextTaskId, stepId)).toBe(nextId)
	})
})

describe('nextTaskFields', () => {
	const repeat: Repeat = { frequency: 'weekly', interval: 1 }

	it('names the day a week starts on as rules do', () => {
		expect(weekStartOf(0)).toBe('su')
		expect(weekStartOf(1)).toBe('mo')
		expect(weekStartOf(6)).toBe('sa')
	})

	it('copies the task to the same place, due on the next date', () => {
		const task = { ...aTask({ id: 't1', listId: 'l1', title: 'Bins', note: 'Green one', important: true, position: 'a3', dueDate: '2026-12-15', completedAt: '2026-12-15T08:00:00.000Z' }), repeat }
		expect(nextTaskFields(task)).toEqual({
			listId: 'l1',
			title: 'Bins',
			note: 'Green one',
			important: true,
			categories: [],
			assigneeId: null,
			repeat,
			position: 'a3',
			dueDate: '2026-12-22',
			previousId: 't1',
		})
	})

	it('counts from today when the task has no due date', () => {
		const task = { ...aTask({ id: 't1', listId: 'l1' }), repeat }
		expect(nextTaskFields(task, '2026-12-15').dueDate).toBe('2026-12-22')
	})
})
