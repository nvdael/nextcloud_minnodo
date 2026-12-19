import type { Changes, Mutation, MutationResults } from './types.ts'

import { getRequestToken } from '@nextcloud/auth'
import axios from '@nextcloud/axios'
import { generateOcsUrl } from '@nextcloud/router'

/**
 * The calls to /sync. See docs/api.md#sync.
 */

interface OcsResponse<T> {
	ocs: { data: T }
}

const headers = { 'OCS-APIRequest': 'true', Accept: 'application/json' }

/**
 * Everything that changed since the cursor.
 *
 * @param cursor the cursor of the previous response; empty for everything
 */
export async function fetchChanges(cursor: string): Promise<Changes> {
	const response = await axios.get<OcsResponse<Changes>>(generateOcsUrl('/apps/minnodo/api/v1/sync'), {
		headers,
		params: { cursor },
	})
	return response.data.ocs.data
}

/**
 * Sends a batch of mutations; the results come in the same order.
 *
 * @param deviceId the ID of this tab
 * @param mutations at most 500 mutations
 * @param keepalive whether the request outlives the page, for when it closes
 */
export async function sendMutations(deviceId: string, mutations: Mutation[], keepalive = false): Promise<MutationResults> {
	const url = generateOcsUrl('/apps/minnodo/api/v1/sync')
	if (!keepalive) {
		const response = await axios.post<OcsResponse<MutationResults>>(url, { deviceId, mutations }, { headers })
		return response.data.ocs.data
	}
	// Only fetch() sends a request that outlives the page; the browser takes at most 64 KiB of
	// those. Through Axios's fetch adapter it lacked Nextcloud's headers and failed the CSRF check,
	// so this sets them itself.
	const response = await fetch(url, {
		method: 'POST',
		keepalive: true,
		credentials: 'same-origin',
		headers: { ...headers, 'Content-Type': 'application/json', requesttoken: getRequestToken() ?? '' },
		body: JSON.stringify({ deviceId, mutations }),
	})
	if (!response.ok) {
		throw new Error(`The server answered ${response.status}`)
	}
	return ((await response.json()) as OcsResponse<MutationResults>).ocs.data
}
