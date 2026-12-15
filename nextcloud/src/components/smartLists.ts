import type { PlannedFilter, PlannedGroup, SmartListId, SuggestionGroup } from '../model/smartLists.ts'

import { mdiAccountOutline, mdiCalendarMonthOutline, mdiCheckCircleOutline, mdiInfinity, mdiStarOutline, mdiWhiteBalanceSunny } from '@mdi/js'
import { t } from '@nextcloud/l10n'

/**
 * How the smart lists, their groups and their filters are named, in the user's language
 * (docs/translations.md#terms).
 */

/** The icon of each smart list. */
export const SMART_LIST_ICONS: Record<SmartListId, string> = {
	myDay: mdiWhiteBalanceSunny,
	important: mdiStarOutline,
	planned: mdiCalendarMonthOutline,
	assigned: mdiAccountOutline,
	all: mdiInfinity,
	completed: mdiCheckCircleOutline,
}

/**
 * The name of a smart list.
 *
 * @param smartList the smart list
 */
export function smartListName(smartList: SmartListId): string {
	switch (smartList) {
		case 'myDay':
			return t('minnodo', 'My Day')
		case 'important':
			return t('minnodo', 'Important')
		case 'planned':
			return t('minnodo', 'Planned')
		case 'assigned':
			return t('minnodo', 'Assigned to me')
		case 'all':
			return t('minnodo', 'All')
		case 'completed':
			return t('minnodo', 'Completed')
	}
}

/**
 * What a smart list says while it has no tasks.
 *
 * @param smartList the smart list
 */
export function smartListEmpty(smartList: SmartListId): { name: string, description: string } {
	switch (smartList) {
		case 'myDay':
			return {
				name: t('minnodo', 'Focus on your day'),
				description: t('minnodo', 'My Day starts empty every day. Add tasks from your lists, or open the suggestions.'),
			}
		case 'important':
			return { name: t('minnodo', 'No important tasks'), description: t('minnodo', 'Star a task to see it here.') }
		case 'planned':
			return { name: t('minnodo', 'No planned tasks'), description: t('minnodo', 'Tasks with a due date appear here.') }
		case 'assigned':
			return { name: t('minnodo', 'Nothing assigned to you'), description: t('minnodo', 'Tasks assigned to you in shared lists appear here.') }
		case 'all':
			return { name: t('minnodo', 'No tasks yet'), description: t('minnodo', 'All tasks that are not completed appear here.') }
		case 'completed':
			return { name: t('minnodo', 'No completed tasks'), description: t('minnodo', 'Tasks you complete appear here.') }
	}
}

/**
 * The heading of a group in Planned.
 *
 * @param group the group
 */
export function plannedGroupName(group: PlannedGroup): string {
	switch (group) {
		case 'earlier':
			return t('minnodo', 'Earlier')
		case 'today':
			return t('minnodo', 'Today')
		case 'tomorrow':
			return t('minnodo', 'Tomorrow')
		case 'laterThisWeek':
			return t('minnodo', 'Later this week')
		case 'nextWeek':
			return t('minnodo', 'Next week')
		case 'later':
			return t('minnodo', 'Later')
	}
}

/**
 * The name of a filter of Planned.
 *
 * @param filter the filter
 */
export function plannedFilterName(filter: PlannedFilter): string {
	switch (filter) {
		case 'all':
			return t('minnodo', 'All planned')
		case 'overdue':
			return t('minnodo', 'Overdue')
		case 'today':
			return t('minnodo', 'Today')
		case 'tomorrow':
			return t('minnodo', 'Tomorrow')
		case 'thisWeek':
			return t('minnodo', 'This week')
	}
}

/**
 * The heading of a group of suggestions for My Day.
 *
 * @param group the group
 */
export function suggestionGroupName(group: SuggestionGroup): string {
	switch (group) {
		case 'overdue':
			return t('minnodo', 'Overdue')
		case 'dueSoon':
			return t('minnodo', 'Due today and tomorrow')
		case 'earlierInMyDay':
			return t('minnodo', 'Earlier in My Day')
		case 'recentlyAdded':
			return t('minnodo', 'Recently added')
	}
}
