import type { Task, TaskList, TaskPref } from '../api/types.ts'
import type { PlannedFilter, PlannedGroup, SmartListData, SuggestionGroup } from './smartLists.ts'

import { describe, expect, it } from 'vitest'
import testdata from '../../../testdata/smart-lists.json'
import { all, assignedToMe, completed, important, myDay, planned, PLANNED_GROUPS, SUGGESTION_GROUPS, suggestions } from './smartLists.ts'
import { aList, aTask } from './testRows.ts'

interface Case {
	name: string
	today: string
	now: string
	userId: string
	firstDayOfWeek: number
	lists: { id: string, isDefault?: boolean }[]
	tasks: (Partial<Task> & { id: string, listId: string })[]
	taskPrefs: Omit<TaskPref, 'seq'>[]
	expect: {
		myDay?: string[]
		myDayCompleted?: string[]
		important?: string[]
		assignedToMe?: string[]
		planned?: Record<PlannedGroup, string[]>
		plannedFilters?: Partial<Record<PlannedFilter, string[]>>
		all?: [string, string[]][]
		completed?: [string, string[]][]
		suggestions?: Record<SuggestionGroup, string[]>
	}
}

const cases = testdata.cases as Case[]

/**
 * The data of a case, with the defaults of the test data for the fields a task leaves out.
 *
 * @param c the case
 */
function dataOf(c: Case): SmartListData {
	return {
		lists: c.lists.map((list): TaskList => aList({ id: list.id, isDefault: list.isDefault ?? false })),
		tasks: c.tasks.map((task) => aTask({ ...testdata.taskDefaults, ...task })),
		taskPrefs: new Map(c.taskPrefs.map((pref) => [pref.taskId, { ...pref, seq: 1 }])),
		today: c.today,
		firstDayOfWeek: c.firstDayOfWeek,
		userId: c.userId,
	}
}

const ids = (tasks: Task[]) => tasks.map((task) => task.id)

describe('smart lists', () => {
	it.each(cases)('$name', (c) => {
		const data = dataOf(c)
		const expected = c.expect
		if (expected.myDay) {
			expect(ids(myDay(data).open)).toEqual(expected.myDay)
		}
		if (expected.myDayCompleted) {
			expect(ids(myDay(data).completed)).toEqual(expected.myDayCompleted)
		}
		if (expected.important) {
			expect(ids(important(data))).toEqual(expected.important)
		}
		if (expected.assignedToMe) {
			expect(ids(assignedToMe(data))).toEqual(expected.assignedToMe)
		}
		if (expected.planned) {
			const groups = planned(data)
			expect(Object.fromEntries(PLANNED_GROUPS.map((group) => [group, ids(groups.find((g) => g.group === group)?.tasks ?? [])])))
				.toEqual(expected.planned)
		}
		for (const [filter, expectedIds] of Object.entries(expected.plannedFilters ?? {})) {
			expect(planned(data, filter as PlannedFilter).flatMap(({ tasks }) => ids(tasks)), filter).toEqual(expectedIds)
		}
		if (expected.all) {
			expect(all(data).map(({ list, tasks }) => [list.id, ids(tasks)])).toEqual(expected.all)
		}
		if (expected.completed) {
			expect(completed(data).map(({ list, tasks }) => [list.id, ids(tasks)])).toEqual(expected.completed)
		}
		if (expected.suggestions) {
			const groups = suggestions(data, Date.parse(c.now))
			expect(Object.fromEntries(SUGGESTION_GROUPS.map((group) => [group, ids(groups.find((g) => g.group === group)?.tasks ?? [])])))
				.toEqual(expected.suggestions)
		}
	})
})
