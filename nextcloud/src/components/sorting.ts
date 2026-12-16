import type { SortBy } from '../api/types.ts'

import { t } from '@nextcloud/l10n'

/**
 * How the sort choices are named, in the user's language (docs/spec.md#showing-a-list).
 */

/** The sort choices of a list. */
export const LIST_SORT_ORDERS: readonly SortBy[] = ['manual', 'importance', 'dueDate', 'myDay', 'title', 'createdAt']

/**
 * The name of a sort choice, in the sort menu.
 *
 * @param sortBy the sort choice, not manual
 */
export function sortName(sortBy: Exclude<SortBy, 'manual'>): string {
	switch (sortBy) {
		case 'importance':
			return t('minnodo', 'Importance')
		case 'dueDate':
			return t('minnodo', 'Due date')
		case 'myDay':
			return t('minnodo', 'Added to My Day')
		case 'title':
			return t('minnodo', 'Alphabetically')
		case 'createdAt':
			return t('minnodo', 'Creation date')
	}
}

/**
 * What the bar above a sorted list says.
 *
 * @param sortBy the sort choice, not manual
 */
export function sortedByText(sortBy: Exclude<SortBy, 'manual'>): string {
	switch (sortBy) {
		case 'importance':
			return t('minnodo', 'Sorted by importance')
		case 'dueDate':
			return t('minnodo', 'Sorted by due date')
		case 'myDay':
			return t('minnodo', 'Sorted by My Day')
		case 'title':
			return t('minnodo', 'Sorted alphabetically')
		case 'createdAt':
			return t('minnodo', 'Sorted by creation date')
	}
}
