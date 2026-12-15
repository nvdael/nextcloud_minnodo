import type { Changes, Mutation, MutationResults } from './types.ts'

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
 */
export async function sendMutations(deviceId: string, mutations: Mutation[]): Promise<MutationResults> {
	const response = await axios.post<OcsResponse<MutationResults>>(generateOcsUrl('/apps/minnodo/api/v1/sync'), {
		deviceId,
		mutations,
	}, { headers })
	return response.data.ocs.data
}
