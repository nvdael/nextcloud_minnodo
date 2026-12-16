import type { TaskList } from '../api/types.ts'

import { t } from '@nextcloud/l10n'
import { generateUrl } from '@nextcloud/router'
import { errorCodeOf, statusOf } from '../api/share.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * What the share dialog, the list's header and the join page share (docs/spec.md#sharing-and-assigning).
 */

/** Someone who has a list, for showing: its owner, a user or a group. */
export interface Person {
	/** Unique among the people of the list. */
	key: string
	type: 'user' | 'group'
	/** The user's or group's ID. */
	id: string
	name: string
	role: 'owner' | 'member'
	/** The member row, for removing it; the owner has none. */
	memberId: string | null
}

/**
 * The people of a list: its owner first, then its members in the order they were added.
 *
 * @param list the list
 */
export function peopleOf(list: TaskList): Person[] {
	const store = useSyncStore()
	return [
		{ key: `owner:${list.ownerId}`, type: 'user', id: list.ownerId, name: store.personName(list.ownerId), role: 'owner', memberId: null },
		...store.membersOf(list.id).map((member): Person => ({
			key: member.id,
			type: member.type,
			id: member.principal,
			name: member.displayName,
			role: 'member',
			memberId: member.id,
		})),
	]
}

/**
 * The address of an invite link, as the server makes it.
 *
 * @param token the token of the link
 */
export function inviteUrl(token: string): string {
	return window.location.origin + generateUrl('/apps/minnodo/invite/{token}', { token })
}

/**
 * What to tell the user when a call for sharing failed.
 *
 * @param error what the call threw
 */
export function shareErrorMessage(error: unknown): string {
	if (statusOf(error) === null) {
		return t('minnodo', 'No connection to the server. Try again later.')
	}
	switch (errorCodeOf(error)) {
		case 'forbidden':
			return t('minnodo', 'The sharing settings of the server do not allow this.')
		case 'notFound':
			return t('minnodo', 'This list is not shared with you anymore.')
		default:
			return t('minnodo', 'Something went wrong. Try again later.')
	}
}
