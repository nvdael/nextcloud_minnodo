import { nextTick } from 'vue'

/**
 * Scrolls a task just added into view once it is on the screen, as little as needed: a task added
 * at the bottom of a long list would otherwise be out of sight. Android does the same.
 *
 * @param taskId the new task, or null when none was added
 * @param root where to look for its row; a parameter for the tests
 */
export async function revealTask(taskId: string | null, root: Pick<ParentNode, 'querySelector'> = document): Promise<void> {
	if (taskId === null) {
		return
	}
	await nextTick()
	root.querySelector(`[data-task-id="${taskId}"]`)?.scrollIntoView({ block: 'nearest' })
}
