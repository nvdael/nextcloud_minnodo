import { showUndo } from '@nextcloud/dialogs'
import { t } from '@nextcloud/l10n'
import { useSyncStore } from '../store/sync.ts'

/**
 * Deletes a task, with a message that offers to undo it for a few seconds. The deletion is sent
 * to the server only once the message is gone (docs/spec.md#working-with-tasks).
 *
 * @param taskId the task
 */
export function deleteTaskWithUndo(taskId: string): void {
	const held = useSyncStore().deleteTaskLater(taskId)
	let undone = false
	showUndo(t('minnodo', 'Task deleted'), () => {
		undone = true
		held.undo()
	}, {
		onRemove: () => {
			if (!undone) {
				held.send()
			}
		},
	})
}
