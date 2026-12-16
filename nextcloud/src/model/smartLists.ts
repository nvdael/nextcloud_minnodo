import type { Task, TaskList, TaskPref } from '../api/types.ts'
import type { Settings, SortSettingKey, SwitchSettingKey } from './settings.ts'

import { addDays } from './dates.ts'
import { comparePositions } from './positions.ts'
import { reminderDate } from './reminders.ts'

/**
 * Which tasks the smart lists and the My Day suggestions show, and in which order. See
 * docs/spec.md#smart-lists and docs/spec.md#my-day; the cases, shared with Android, are in
 * testdata/smart-lists.json.
 */

/** What the smart lists are made from. */
export interface SmartListData {
	/** The user's lists, in the order of the navigation. */
	lists: readonly TaskList[]
	tasks: readonly Task[]
	/** The user's own settings for tasks, by task ID. */
	taskPrefs: ReadonlyMap<string, TaskPref>
	/** Today's date, YYYY-MM-DD. */
	today: string
	/** The user's time zone, which gives the date of a reminder. */
	timeZone: string
	/**
	 * The user's first day of the week, 0 for Sunday to 6 for Saturday: the one they chose in
	 * Nextcloud, or else the one of their Nextcloud locale.
	 */
	firstDayOfWeek: number
	userId: string
	/** The setting Move starred tasks to top. */
	starredToTop: boolean
	/** The setting Show "Due today" tasks in My Day. */
	dueTodayInMyDay: boolean
}

/** The smart lists, in the order of the navigation. */
export const SMART_LISTS = ['myDay', 'important', 'planned', 'assigned', 'all', 'completed'] as const
export type SmartListId = typeof SMART_LISTS[number]

/** The setting that turns each smart list on or off; My Day is always there. */
export const SMART_LIST_SETTINGS: Partial<Record<SmartListId, SwitchSettingKey>> = {
	important: 'showImportant',
	planned: 'showPlanned',
	assigned: 'showAssignedToMe',
	all: 'showAll',
	completed: 'showCompleted',
}

/** The settings with the sort order of each smart list that can be sorted (docs/spec.md#showing-a-list). */
export const SMART_LIST_SORTS: Partial<Record<SmartListId, { by: SortSettingKey, reversed: SwitchSettingKey }>> = {
	myDay: { by: 'myDaySortBy', reversed: 'myDaySortReversed' },
	important: { by: 'importantSortBy', reversed: 'importantSortReversed' },
	assigned: { by: 'assignedToMeSortBy', reversed: 'assignedToMeSortReversed' },
	all: { by: 'allSortBy', reversed: 'allSortReversed' },
}

/**
 * The smart lists the navigation shows: those turned on, and with Auto-hide empty smart lists
 * only those with tasks. My Day is always shown, and so is the smart list that is open.
 *
 * @param settings the user's settings
 * @param isEmpty whether a smart list has no tasks
 * @param open the smart list that is open, if any
 */
export function shownSmartLists(settings: Settings, isEmpty: (smartList: SmartListId) => boolean, open: SmartListId | null): SmartListId[] {
	return SMART_LISTS.filter((smartList) => {
		const setting = SMART_LIST_SETTINGS[smartList]
		if (smartList === 'myDay' || smartList === open) {
			return true
		}
		return (setting === undefined || settings[setting]) && !(settings.autoHideEmptySmartLists && isEmpty(smartList))
	})
}

export const PLANNED_GROUPS = ['earlier', 'today', 'tomorrow', 'laterThisWeek', 'nextWeek', 'later'] as const
export type PlannedGroup = typeof PLANNED_GROUPS[number]

export const PLANNED_FILTERS = ['all', 'overdue', 'today', 'tomorrow', 'thisWeek'] as const
export type PlannedFilter = typeof PLANNED_FILTERS[number]

export const SUGGESTION_GROUPS = ['overdue', 'dueSoon', 'earlierInMyDay', 'recentlyAdded'] as const
export type SuggestionGroup = typeof SUGGESTION_GROUPS[number]

/** The most tasks a group of suggestions shows. */
export const SUGGESTIONS_PER_GROUP = 10

const RECENT = 7 * 86_400_000

/**
 * Whether a task is in My Day: its date in My Day is today.
 *
 * @param pref the user's settings for the task, if any
 * @param today today's date
 */
export function isInMyDay(pref: TaskPref | undefined, today: string): boolean {
	return pref?.myDayDate === today
}

/**
 * Whether My Day shows a task: it was added today, or it is due today and the setting Show "Due
 * today" tasks in My Day is on.
 *
 * @param data the data
 * @param task the task
 */
function isShownInMyDay(data: SmartListData, task: Task): boolean {
	return isInMyDay(data.taskPrefs.get(task.id), data.today) || (data.dueTodayInMyDay && task.dueDate === data.today)
}

/**
 * My Day: the open tasks added to it today, and with the setting those due today; starred first
 * (with the setting Move starred tasks to top), then in My Day order, those without a place in it
 * last. Apart from them the completed ones, the last completed first.
 *
 * @param data the data
 */
export function myDay(data: SmartListData): { open: Task[], completed: Task[] } {
	const position = (task: Task) => {
		const pref = data.taskPrefs.get(task.id)
		return isInMyDay(pref, data.today) ? pref?.myDayPosition ?? null : null
	}
	const tasks = data.tasks.filter((task) => isShownInMyDay(data, task))
	const open = tasks.filter((task) => task.completedAt === null).sort((a, b) => {
		if (data.starredToTop && a.important !== b.important) {
			return a.important ? -1 : 1
		}
		const pa = position(a)
		const pb = position(b)
		if (pa !== pb) {
			return pa === null ? 1 : pb === null ? -1 : pa < pb ? -1 : 1
		}
		return compareIds(a, b)
	})
	return { open, completed: lastCompletedFirst(tasks.filter((task) => task.completedAt !== null)) }
}

/**
 * Important: the open starred tasks, in the order of the lists.
 *
 * @param data the data
 */
export function important(data: SmartListData): Task[] {
	return openTasks(data).filter((task) => task.important).sort(listOrder(data))
}

/**
 * Assigned to me: the open tasks assigned to the user, in the order of the lists.
 *
 * @param data the data
 */
export function assignedToMe(data: SmartListData): Task[] {
	return openTasks(data).filter((task) => task.assigneeId === data.userId).sort(listOrder(data))
}

/**
 * Planned: the open tasks with a due date or with a reminder of the user's, in groups by their
 * date, and in each group by that date and then in the order of the lists. The date of a task is
 * its due date, or else the date of the reminder in the user's time zone. Weeks start on the
 * user's first day of the week. Only groups with tasks.
 *
 * @param data the data
 * @param filter which tasks to show
 */
export function planned(data: SmartListData, filter: PlannedFilter = 'all'): { group: PlannedGroup, tasks: Task[] }[] {
	const tomorrow = addDays(data.today, 1)
	const weekEnd = addDays(data.today, (data.firstDayOfWeek + 6 - dayOfWeek(data.today)) % 7)
	const nextWeekEnd = addDays(weekEnd, 7)
	const fits: Record<PlannedFilter, (due: string) => boolean> = {
		all: () => true,
		overdue: (due) => due < data.today,
		today: (due) => due === data.today,
		tomorrow: (due) => due === tomorrow,
		thisWeek: (due) => due >= data.today && due <= weekEnd,
	}
	const groupOf = (due: string): PlannedGroup => {
		if (due < data.today) {
			return 'earlier'
		}
		if (due === data.today) {
			return 'today'
		}
		if (due === tomorrow) {
			return 'tomorrow'
		}
		if (due <= weekEnd) {
			return 'laterThisWeek'
		}
		return due <= nextWeekEnd ? 'nextWeek' : 'later'
	}
	const byList = listOrder(data)
	const dates = new Map<Task, string>()
	for (const task of openTasks(data)) {
		const reminderAt = data.taskPrefs.get(task.id)?.reminderAt ?? null
		const date = task.dueDate ?? (reminderAt === null ? null : reminderDate(reminderAt, data.timeZone))
		if (date !== null && fits[filter](date)) {
			dates.set(task, date)
		}
	}
	const dateOf = (task: Task): string => dates.get(task) ?? ''
	const tasks = [...dates.keys()].sort((a, b) => dateOf(a) !== dateOf(b) ? (dateOf(a) < dateOf(b) ? -1 : 1) : byList(a, b))
	return PLANNED_GROUPS
		.map((group) => ({ group, tasks: tasks.filter((task) => groupOf(dateOf(task)) === group) }))
		.filter(({ tasks }) => tasks.length > 0)
}

/**
 * All: the open tasks by list, in the order of the lists. Only lists with tasks.
 *
 * @param data the data
 */
export function all(data: SmartListData): { list: TaskList, tasks: Task[] }[] {
	const tasks = openTasks(data).sort(listOrder(data))
	return byList(data, tasks)
}

/**
 * Completed: the completed tasks by list, in the order of the lists, the last completed first.
 * Only lists with tasks.
 *
 * @param data the data
 */
export function completed(data: SmartListData): { list: TaskList, tasks: Task[] }[] {
	return byList(data, lastCompletedFirst(data.tasks.filter((task) => task.completedAt !== null)))
}

/**
 * The suggestions for My Day: open tasks that are not in it, in four groups. A task is in the
 * first group it fits, also when that group is full. Each group shows the most relevant first:
 *
 * 1. overdue, the latest due date first;
 * 2. due today and tomorrow;
 * 3. earlier in My Day, the latest day first;
 * 4. recently added: created by the user in the last seven days, without a due date, newest first.
 *
 * Only groups with tasks.
 *
 * @param data the data
 * @param now the current moment, in milliseconds
 */
export function suggestions(data: SmartListData, now: number): { group: SuggestionGroup, tasks: Task[] }[] {
	const tomorrow = addDays(data.today, 1)
	const myDayDate = (task: Task) => data.taskPrefs.get(task.id)?.myDayDate ?? null
	const groupOf = (task: Task): SuggestionGroup | null => {
		if (task.dueDate !== null && task.dueDate < data.today) {
			return 'overdue'
		}
		if (task.dueDate !== null && task.dueDate <= tomorrow) {
			return 'dueSoon'
		}
		const earlier = myDayDate(task)
		if (earlier !== null && earlier < data.today) {
			return 'earlierInMyDay'
		}
		if (task.createdBy === data.userId && task.dueDate === null && Date.parse(task.createdAt) > now - RECENT) {
			return 'recentlyAdded'
		}
		return null
	}
	const byList = listOrder(data)
	const descending = (a: string, b: string) => a > b ? -1 : 1
	const orders: Record<SuggestionGroup, (a: Task, b: Task) => number> = {
		overdue: (a, b) => a.dueDate !== b.dueDate ? descending(a.dueDate ?? '', b.dueDate ?? '') : byList(a, b),
		dueSoon: (a, b) => a.dueDate !== b.dueDate ? -descending(a.dueDate ?? '', b.dueDate ?? '') : byList(a, b),
		earlierInMyDay: (a, b) => myDayDate(a) !== myDayDate(b) ? descending(myDayDate(a) ?? '', myDayDate(b) ?? '') : byList(a, b),
		recentlyAdded: (a, b) => {
			const difference = Date.parse(b.createdAt) - Date.parse(a.createdAt)
			return difference !== 0 ? difference : byList(a, b)
		},
	}
	const candidates = openTasks(data).filter((task) => !isShownInMyDay(data, task))
	return SUGGESTION_GROUPS
		.map((group) => ({
			group,
			tasks: candidates.filter((task) => groupOf(task) === group).sort(orders[group]).slice(0, SUGGESTIONS_PER_GROUP),
		}))
		.filter(({ tasks }) => tasks.length > 0)
}

/**
 * The open tasks, in no order.
 *
 * @param data the data
 */
function openTasks(data: SmartListData): Task[] {
	return data.tasks.filter((task) => task.completedAt === null)
}

/**
 * Orders tasks as the lists show them: by list in the order of the navigation, then in each list
 * starred first (with the setting Move starred tasks to top) and then by position.
 *
 * @param data the data
 */
function listOrder(data: SmartListData): (a: Task, b: Task) => number {
	const index = new Map(data.lists.map((list, i) => [list.id, i]))
	return (a, b) => {
		const ia = index.get(a.listId) ?? Number.MAX_SAFE_INTEGER
		const ib = index.get(b.listId) ?? Number.MAX_SAFE_INTEGER
		if (ia !== ib) {
			return ia - ib
		}
		if (data.starredToTop && a.important !== b.important) {
			return a.important ? -1 : 1
		}
		return comparePositions(a, b)
	}
}

/**
 * Tasks grouped by list, in the order of the lists, keeping the order of the tasks.
 *
 * @param data the data
 * @param tasks the tasks
 */
function byList(data: SmartListData, tasks: Task[]): { list: TaskList, tasks: Task[] }[] {
	return data.lists
		.map((list) => ({ list, tasks: tasks.filter((task) => task.listId === list.id) }))
		.filter(({ tasks }) => tasks.length > 0)
}

/**
 * Completed tasks, the last completed first.
 *
 * @param tasks the tasks
 */
function lastCompletedFirst(tasks: Task[]): Task[] {
	return tasks.sort((a, b) => a.completedAt !== b.completedAt ? ((a.completedAt ?? '') > (b.completedAt ?? '') ? -1 : 1) : compareIds(a, b))
}

/**
 * Orders by ID, when nothing else decides.
 *
 * @param a a task
 * @param b another task
 */
function compareIds(a: Task, b: Task): number {
	return a.id < b.id ? -1 : a.id > b.id ? 1 : 0
}

/**
 * The day of the week of a date, from 0 for Sunday to 6 for Saturday.
 *
 * @param date the date
 */
function dayOfWeek(date: string): number {
	return new Date(`${date}T00:00:00Z`).getUTCDay()
}
