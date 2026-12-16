import type { Repeat, Task } from '../api/types.ts'

import { today } from './dates.ts'
import { uuidV5 } from './uuid.ts'

/**
 * Repeating tasks: the next due date, and the next task that completing one creates. See
 * docs/spec.md#repeating-tasks and docs/sync.md#repeating-tasks; the cases, shared with Android,
 * are in testdata/repeat.json.
 */

export type Weekday = NonNullable<Repeat['weekdays']>[number]

/** The days of the week, from Monday, as repeat rules name them. */
export const WEEKDAYS: readonly Weekday[] = ['mo', 'tu', 'we', 'th', 'fr', 'sa', 'su']

/**
 * The day a week starts on, as repeat rules name it.
 *
 * @param firstDay the first day of the week as Nextcloud has it, 0 for Sunday to 6 for Saturday
 */
export function weekStartOf(firstDay: number): Weekday {
	return WEEKDAYS[(firstDay + 6) % 7] ?? 'mo'
}

/** The namespace of derived IDs (docs/data-model.md#identifiers). */
const NAMESPACE = '79e4825a-290e-491e-b125-5d3824de561b'

const DAY = 86_400_000
const WEEK = 7 * DAY

/** The highest interval of a repeat rule. */
export const REPEAT_INTERVAL_MAX = 999

/**
 * The due date of the next task: the first date after the current due date that fits the rule.
 *
 * - Weekly with days: the next of those days in the same week, else in the week *interval* weeks
 *   after it. Weeks start on the rule's weekStart, Monday when it has none. Without days: the due
 *   date's own weekday.
 * - Monthly keeps the day of the month, or takes the last day of a shorter month; yearly on
 *   29 February takes 28 February in other years.
 *
 * @param rule the repeat rule
 * @param dueDate the current due date, as YYYY-MM-DD
 */
export function nextDueDate(rule: Repeat, dueDate: string): string {
	const [year, month, day] = dueDate.split('-').map(Number)
	switch (rule.frequency) {
		case 'daily':
			return format(new Date(Date.UTC(year, month - 1, day + rule.interval)))
		case 'monthly':
			return addMonths(year, month, day, rule.interval)
		case 'yearly':
			return addMonths(year, month, day, 12 * rule.interval)
		case 'weekly': {
			const start = Date.UTC(year, month - 1, day)
			const weekdayOf = (time: number) => (new Date(time).getUTCDay() + 6) % 7
			const days = new Set((rule.weekdays ?? []).map((weekday) => WEEKDAYS.indexOf(weekday)))
			if (days.size === 0) {
				days.add(weekdayOf(start))
			}
			const first = WEEKDAYS.indexOf(rule.weekStart ?? 'mo')
			const weekOf = (time: number) => time - ((weekdayOf(time) - first + 7) % 7) * DAY
			const firstWeek = weekOf(start)
			for (let time = start + DAY; ; time += DAY) {
				const weeks = Math.round((weekOf(time) - firstWeek) / WEEK)
				if (weeks % rule.interval === 0 && days.has(weekdayOf(time))) {
					return format(new Date(time))
				}
			}
		}
	}
}

/**
 * The ID of the next task of a repeating task. Every device makes the same one, so a task
 * completed on two devices offline gets one next task.
 *
 * @param taskId the repeating task
 */
export function nextTaskId(taskId: string): string {
	return uuidV5(NAMESPACE, `${taskId}/next`)
}

/**
 * The ID of the copy of a step in the next task of a repeating task: the same on every device.
 *
 * @param nextTaskId the next task's ID
 * @param stepId the ID of the step in the task that was completed
 */
export function nextStepId(nextTaskId: string, stepId: string): string {
	return uuidV5(NAMESPACE, `${nextTaskId}/${stepId}`)
}

/**
 * The fields of the next task of a repeating task: a copy in the same place, due on the next date.
 * Not copied: completion, My Day and (once they exist) attachments. The steps are copied apart,
 * see nextStepId.
 *
 * @param task the repeating task
 * @param now today's date, for a task without a due date; a parameter for the tests
 */
export function nextTaskFields(task: Task & { repeat: Repeat }, now: string = today()): Partial<Task> {
	return {
		listId: task.listId,
		title: task.title,
		note: task.note,
		important: task.important,
		categories: task.categories,
		assigneeId: task.assigneeId,
		repeat: task.repeat,
		position: task.position,
		dueDate: nextDueDate(task.repeat, task.dueDate ?? now),
		previousId: task.id,
	}
}

/**
 * A date some months later, on the same day or the last day of a shorter month.
 *
 * @param year the year
 * @param month the month, 1 to 12
 * @param day the day of the month
 * @param months how many months later
 */
function addMonths(year: number, month: number, day: number, months: number): string {
	const first = new Date(Date.UTC(year, month - 1 + months, 1))
	const lastDay = new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0)).getUTCDate()
	first.setUTCDate(Math.min(day, lastDay))
	return format(first)
}

/**
 * A UTC date as YYYY-MM-DD.
 *
 * @param date the date at midnight UTC
 */
function format(date: Date): string {
	return date.toISOString().slice(0, 10)
}
