import axios from '@nextcloud/axios'
import { generateOcsUrl } from '@nextcloud/router'

/**
 * The calls of the administration page. See docs/api.md#administration.
 */

export interface AdminSettings {
	/** Seconds between syncs while an app is open. */
	pollInterval: number
	/** The largest attachment, in bytes. */
	maxAttachmentSize: number
	/** The bytes a user's attachments may take in total; null for no limit. */
	attachmentQuota: number | null
	/** The client ID of the app registered with Microsoft, for importing from Microsoft To Do; null without one. */
	microsoftClientId: string | null
	/** The largest upload PHP accepts, in bytes; null when PHP sets no limit. */
	phpUploadLimit: number | null
	/** How Nextcloud runs background jobs: ajax, webcron or cron. */
	backgroundJobsMode: string
}

export type AdminSettingsChange = Partial<Pick<AdminSettings, 'pollInterval' | 'maxAttachmentSize' | 'attachmentQuota' | 'microsoftClientId'>>

interface OcsResponse<T> {
	ocs: { data: T }
}

const headers = { 'OCS-APIRequest': 'true', Accept: 'application/json' }
const url = generateOcsUrl('/apps/minnodo/api/v1/admin/settings')

/**
 * The administrator's settings.
 */
export async function fetchAdminSettings(): Promise<AdminSettings> {
	const response = await axios.get<OcsResponse<AdminSettings>>(url, { headers })
	return response.data.ocs.data
}

/**
 * Changes some of the administrator's settings.
 *
 * @param change the settings to change
 * @return all settings after the change
 */
export async function saveAdminSettings(change: AdminSettingsChange): Promise<AdminSettings> {
	const response = await axios.put<OcsResponse<AdminSettings>>(url, change, { headers })
	return response.data.ocs.data
}
