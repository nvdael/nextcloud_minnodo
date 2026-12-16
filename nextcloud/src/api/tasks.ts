import axios from '@nextcloud/axios'
import { generateOcsUrl } from '@nextcloud/router'

/**
 * The calls for a single task outside the sync. See docs/api.md#tasks.
 */

const headers = { 'OCS-APIRequest': 'true', Accept: 'application/json' }

/**
 * Withdraws the user's Nextcloud notifications about a task, because they opened it from one.
 *
 * @param taskId the task
 */
export async function withdrawNotifications(taskId: string): Promise<void> {
	await axios.delete(generateOcsUrl('/apps/minnodo/api/v1/tasks/{taskId}/notifications', { taskId }), { headers })
}
