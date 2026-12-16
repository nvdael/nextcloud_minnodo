import type { SortBy } from '../api/types.ts'

import { describe, expect, it } from 'vitest'
import testdata from '../../../testdata/sorting.json'
import { sortTasks } from './sorting.ts'
import { aTask } from './testRows.ts'

const tasks = testdata.tasks.map(({ id, title, important, dueDate, createdAt }) => aTask({ id, listId: 'l', title, important, dueDate, createdAt }))
const inMyDay = new Set(testdata.tasks.filter((task) => task.inMyDay).map((task) => task.id))
const context = {
	isInMyDay: (task: { id: string }) => inMyDay.has(task.id),
	compareTitles: new Intl.Collator('en', { sensitivity: 'accent' }).compare,
}

describe('sortTasks', () => {
	describe('the shared cases in testdata/sorting.json', () => {
		it.each(testdata.cases)('sorts by $sortBy, reversed $reversed', ({ sortBy, reversed, order }) => {
			expect(sortTasks(tasks, sortBy as SortBy, reversed, context).map((task) => task.id)).toEqual(order)
		})
	})

	it('leaves the tasks it was given as they were', () => {
		const copy = [...tasks]
		sortTasks(tasks, 'title', false, context)
		expect(tasks).toEqual(copy)
	})
})
