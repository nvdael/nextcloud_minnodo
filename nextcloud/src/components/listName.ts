import type { TaskList } from '../api/types.ts'

import { t } from '@nextcloud/l10n'
import { splitEmoji } from '../model/lists.ts'

/**
 * How a list's name is shown: the default list in the user's language (the server stores
 * "Tasks"), any other with the emoji it starts with apart, for its icon.
 *
 * @param list the list
 */
export function listName(list: TaskList): { emoji: string | null, text: string } {
	return list.isDefault ? { emoji: null, text: t('minnodo', 'Tasks') } : splitEmoji(list.name)
}

/**
 * The name of a copy of a list, for Duplicate list: its own name, emoji included, and that it is
 * a copy.
 *
 * @param list the list
 */
export function copyName(list: TaskList): string {
	const name = list.isDefault ? t('minnodo', 'Tasks') : list.name
	return t('minnodo', '{name} (copy)', { name }, undefined, { escape: false, sanitize: false })
}
