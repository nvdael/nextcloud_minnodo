import { t } from '@nextcloud/l10n'

/**
 * How a task says whom it is assigned to (docs/spec.md#assigning): by name, or, when it is the
 * user themselves, that it is theirs.
 */

/**
 * The label of the task's *Assign to* and the tooltip in its row.
 *
 * @param assigneeId the user the task is assigned to
 * @param userId the user who is looking
 * @param name the assignee's display name
 */
export function assignedLabel(assigneeId: string, userId: string, name: string): string {
	return assigneeId === userId
		? t('minnodo', 'Assigned to you')
		: t('minnodo', 'Assigned to {name}', { name }, undefined, { escape: false, sanitize: false })
}

/**
 * What the task's row shows next to the assignee's avatar.
 *
 * @param assigneeId the user the task is assigned to
 * @param userId the user who is looking
 * @param name the assignee's display name
 */
export function assigneeText(assigneeId: string, userId: string, name: string): string {
	return assigneeId === userId ? t('minnodo', 'Assigned to you') : name
}
