import type { Setting } from '../api/types.ts'

/**
 * The user's settings (docs/spec.md#your-settings). The defaults, shared with the server and
 * Android, are in testdata/settings.json.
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
}

export type SettingKey = keyof typeof SETTING_DEFAULTS
export type Settings = Record<SettingKey, boolean>

/**
 * The settings: the values the user set, the defaults for the others.
 *
 * @param rows the user's settings as synced, by key
 */
export function settingsOf(rows: ReadonlyMap<string, Setting>): Settings {
	const settings: Settings = { ...SETTING_DEFAULTS }
	for (const key of Object.keys(SETTING_DEFAULTS) as SettingKey[]) {
		const value = rows.get(key)?.value
		if (typeof value === 'boolean') {
			settings[key] = value
		}
	}
	return settings
}
