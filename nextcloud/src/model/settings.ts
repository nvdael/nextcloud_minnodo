import type { Setting, SortBy } from '../api/types.ts'

/**
 * The user's settings (docs/spec.md#your-settings). The defaults, and the sort orders each smart
 * list offers, are shared with the server and Android in testdata/settings.json.
 */

export const SETTING_DEFAULTS = {
	confirmDelete: true,
	addToTop: false,
	starredToTop: true,
	completionSound: true,
	dueTodayInMyDay: false,
	showImportant: true,
	showPlanned: true,
	showAssignedToMe: true,
	showAll: false,
	showCompleted: false,
	autoHideEmptySmartLists: false,
	remindersEnabled: true,
	sharedListActivity: true,
	nextcloudNotifications: true,
	rightClickMenus: true,
	myDaySortBy: 'manual' as SortBy,
	myDaySortReversed: false,
	importantSortBy: 'manual' as SortBy,
	importantSortReversed: false,
	assignedToMeSortBy: 'manual' as SortBy,
	assignedToMeSortReversed: false,
	allSortBy: 'manual' as SortBy,
	allSortReversed: false,
}

export type Settings = typeof SETTING_DEFAULTS
export type SettingKey = keyof Settings

/** The settings with the sort order of a smart list. */
export type SortSettingKey = 'myDaySortBy' | 'importantSortBy' | 'assignedToMeSortBy' | 'allSortBy'

/** The settings that are on or off. */
export type SwitchSettingKey = { [K in SettingKey]: Settings[K] extends boolean ? K : never }[SettingKey]

/** The sort orders each smart list offers: not the one it is made of, such as importance in Important. */
export const SORT_ORDERS: Record<SortSettingKey, readonly SortBy[]> = {
	myDaySortBy: ['manual', 'importance', 'dueDate', 'title', 'createdAt'],
	importantSortBy: ['manual', 'dueDate', 'myDay', 'title', 'createdAt'],
	assignedToMeSortBy: ['manual', 'importance', 'dueDate', 'myDay', 'title', 'createdAt'],
	allSortBy: ['manual', 'importance', 'dueDate', 'myDay', 'title', 'createdAt'],
}

/**
 * The settings: the values the user set, the defaults for the others. A value of the wrong kind,
 * or a sort order the smart list does not offer, counts as not set.
 *
 * @param rows the user's settings as synced, by key
 */
export function settingsOf(rows: ReadonlyMap<string, Setting>): Settings {
	const settings: Record<string, boolean | string> = { ...SETTING_DEFAULTS }
	for (const key of Object.keys(SETTING_DEFAULTS) as SettingKey[]) {
		const value = rows.get(key)?.value
		const orders = (SORT_ORDERS as Partial<Record<string, readonly string[]>>)[key]
		if (orders !== undefined ? typeof value === 'string' && orders.includes(value) : typeof value === 'boolean') {
			settings[key] = value as boolean | string
		}
	}
	return settings as Settings
}
