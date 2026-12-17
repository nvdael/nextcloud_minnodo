import type { Attachment } from './types.ts'

import axios from '@nextcloud/axios'
import { getCapabilities } from '@nextcloud/capabilities'
import { generateOcsUrl } from '@nextcloud/router'

/**
 * Uploading and downloading the files of tasks. See docs/api.md#attachments; deleting one is a
 * mutation.
 */

interface OcsResponse<T> {
	ocs: { data: T }
}

const headers = { 'OCS-APIRequest': 'true', Accept: 'application/json' }

/** The largest attachment when the server does not say: 25 MB. */
const DEFAULT_MAX_SIZE = 25 * 1024 * 1024

/**
 * The largest attachment the administrator allows, in bytes, from Nextcloud's capabilities.
 */
export function maxAttachmentSize(): number {
	const size = (getCapabilities() as { minnodo?: { maxAttachmentSize?: unknown } }).minnodo?.maxAttachmentSize
	return typeof size === 'number' && size > 0 ? size : DEFAULT_MAX_SIZE
}

/**
 * Uploads a file to a task. Sending the same ID again returns the attachment it made.
 *
 * @param taskId the task, which must be on the server
 * @param id the new attachment's ID
 * @param file the file
 */
export async function uploadAttachment(taskId: string, id: string, file: File): Promise<Attachment> {
	const form = new FormData()
	form.append('id', id)
	form.append('file', file)
	const response = await axios.post<OcsResponse<Attachment>>(generateOcsUrl('/apps/minnodo/api/v1/tasks/{taskId}/attachments', { taskId }), form, { headers })
	return response.data.ocs.data
}

/**
 * The address that downloads an attachment's file. The server always sends it as a download.
 *
 * @param attachmentId the attachment
 */
export function attachmentUrl(attachmentId: string): string {
	return generateOcsUrl('/apps/minnodo/api/v1/attachments/{attachmentId}/content', { attachmentId })
}
