import type { Invite, ListUser, Member, Sharee, Snapshot } from './types.ts'

import axios, { isAxiosError } from '@nextcloud/axios'
import { generateOcsUrl } from '@nextcloud/router'

/**
 * The calls for sharing a list, and the snapshot of a list. See docs/api.md#sharing.
 */

interface OcsResponse<T> {
	ocs: { data: T }
}

const headers = { 'OCS-APIRequest': 'true', Accept: 'application/json' }

/**
 * The HTTP status of a failed call; null when the server was not reached.
 *
 * @param error what the call threw
 */
export function statusOf(error: unknown): number | null {
	return isAxiosError(error) ? (error.response?.status ?? null) : null
}

/**
 * The error code of a failed call, such as forbidden or notFound (docs/api.md#errors); null when
 * there is none.
 *
 * @param error what the call threw
 */
export function errorCodeOf(error: unknown): string | null {
	if (!isAxiosError(error)) {
		return null
	}
	const data: unknown = error.response?.data
	const code = (data as { ocs?: { data?: { error?: unknown } } } | undefined)?.ocs?.data?.error
	return typeof code === 'string' ? code : null
}

/**
 * The address of an endpoint of the API.
 *
 * @param path the path below /api/v1, with {name} for each parameter
 * @param params the parameters
 */
function url(path: string, params: Record<string, string> = {}): string {
	return generateOcsUrl(`/apps/minnodo/api/v1${path}`, params)
}

/**
 * Users and groups to share with, found with Nextcloud's search for sharing.
 *
 * @param search what the user typed
 */
export async function searchSharees(search: string): Promise<Sharee[]> {
	const response = await axios.get<OcsResponse<Sharee[]>>(url('/sharees'), { headers, params: { search } })
	return response.data.ocs.data
}

/**
 * Adds a user or a group as a member of a list.
 *
 * @param listId the list
 * @param type user or group
 * @param principal the user's or group's ID
 */
export async function addMember(listId: string, type: 'user' | 'group', principal: string): Promise<Member> {
	const response = await axios.post<OcsResponse<Member>>(url('/lists/{listId}/members', { listId }), { type, principal }, { headers })
	return response.data.ocs.data
}

/**
 * Removes a member.
 *
 * @param listId the list
 * @param memberId the member row
 */
export async function removeMember(listId: string, memberId: string): Promise<void> {
	await axios.delete(url('/lists/{listId}/members/{memberId}', { listId, memberId }), { headers })
}

/**
 * Leaves a list.
 *
 * @param listId the list
 */
export async function leaveList(listId: string): Promise<void> {
	await axios.post(url('/lists/{listId}/leave', { listId }), {}, { headers })
}

/**
 * Removes every member of a list and turns its invite link off.
 *
 * @param listId the list
 */
export async function stopSharing(listId: string): Promise<void> {
	await axios.post(url('/lists/{listId}/stop-sharing', { listId }), {}, { headers })
}

/**
 * Turns a list's invite link on, or makes a new one.
 *
 * @param listId the list
 * @return the new token
 */
export async function enableInvite(listId: string): Promise<string> {
	const response = await axios.post<OcsResponse<{ token: string, url: string }>>(url('/lists/{listId}/invite', { listId }), {}, { headers })
	return response.data.ocs.data.token
}

/**
 * Turns a list's invite link off.
 *
 * @param listId the list
 */
export async function disableInvite(listId: string): Promise<void> {
	await axios.delete(url('/lists/{listId}/invite', { listId }), { headers })
}

/**
 * What an invite link is for.
 *
 * @param token the token of the link
 */
export async function fetchInvite(token: string): Promise<Invite> {
	const response = await axios.get<OcsResponse<Invite>>(url('/invites/{token}', { token }), { headers })
	return response.data.ocs.data
}

/**
 * Joins the list of an invite link.
 *
 * @param token the token of the link
 * @return the list's ID
 */
export async function joinList(token: string): Promise<string> {
	const response = await axios.post<OcsResponse<{ listId: string }>>(url('/invites/{token}/join', { token }), {}, { headers })
	return response.data.ocs.data.listId
}

/**
 * Everyone who has a list, the owner first.
 *
 * @param listId the list
 */
export async function fetchListUsers(listId: string): Promise<ListUser[]> {
	const response = await axios.get<OcsResponse<ListUser[]>>(url('/lists/{listId}/users', { listId }), { headers })
	return response.data.ocs.data
}

/**
 * Everything of one list the user may see.
 *
 * @param listId the list
 */
export async function fetchSnapshot(listId: string): Promise<Snapshot> {
	const response = await axios.get<OcsResponse<Snapshot>>(url('/lists/{listId}/snapshot', { listId }), { headers })
	return response.data.ocs.data
}
