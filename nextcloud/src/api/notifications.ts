import axios from '@nextcloud/axios'
import { generateOcsUrl } from '@nextcloud/router'

/**
 * Withdrawing the user's Nextcloud notifications about a list or a task, because they opened it
 * from one (docs/spec.md#where-they-appear). See docs/api.md#lists and docs/api.md#tasks.
 */

const headers = { 'OCS-APIRequest': 'true', Accept: 'application/json' }

/**
 * Withdraws the user's notifications about a task: its reminder and its assignment.
 *
 * @param taskId the task
 */
export async function withdrawTaskNotifications(taskId: string): Promise<void> {
	await axios.delete(generateOcsUrl('/apps/minnodo/api/v1/tasks/{taskId}/notifications', { taskId }), { headers })
}

/**
 * Withdraws the user's notifications about a list: the activity in it and its sharing.
 *
 * @param listId the list
 */
export async function withdrawListNotifications(listId: string): Promise<void> {
	await axios.delete(generateOcsUrl('/apps/minnodo/api/v1/lists/{listId}/notifications', { listId }), { headers })
}
