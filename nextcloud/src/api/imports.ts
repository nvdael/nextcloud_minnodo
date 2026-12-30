import type { ImportFailure } from '../model/imports.ts'

import axios, { isAxiosError } from '@nextcloud/axios'
import { generateOcsUrl } from '@nextcloud/router'
import { errorCodeOf } from './share.ts'

/**
 * The calls for importing from another task app. See docs/api.md#importing.
 */

/** A task app to import from. */
export interface ImportSource {
	id: string
	/** The app's name, such as Microsoft To Do. */
	name: string
}

/** The code to enter on the other app's page. */
export interface ImportCode {
	code: string
	url: string
	/** Seconds to wait between checks. */
	interval: number
}

export interface ImportSignIn {
	status: 'waiting' | 'signedIn' | 'declined' | 'expired'
	interval: number
}

/** A list in the other app. */
export interface ImportList {
	id: string
	name: string
	/** Whether its tasks go into the user's own list Tasks. */
	isDefault: boolean
}

export interface ImportedTasks {
	imported: number
	skipped: number
	/** The tasks, by their ID in the other app, that have files. */
	withFiles: string[]
	/** For the next page; null after the last one. */
	cursor: string | null
}

export interface ImportedFiles {
	imported: number
	/** The names of the files that are too large, do not fit or cannot be fetched. */
	skipped: string[]
}

interface OcsResponse<T> {
	ocs: { data: T }
}

const headers = { 'OCS-APIRequest': 'true', Accept: 'application/json' }

/**
 * The address of an endpoint for a source.
 *
 * @param source the source's ID
 * @param path the path below it
 */
function url(source: string, path: string): string {
	return generateOcsUrl(`/apps/minnodo/api/v1/imports/{source}${path}`, { source })
}

/**
 * @param source the source's ID
 * @param path the path below it
 * @param body what to send
 */
async function post<T>(source: string, path: string, body: object = {}): Promise<T> {
	const response = await axios.post<OcsResponse<T>>(url(source, path), body, { headers })
	return response.data.ocs.data
}

/**
 * The task apps that can be imported from on this server.
 */
export async function fetchImportSources(): Promise<ImportSource[]> {
	const response = await axios.get<OcsResponse<ImportSource[]>>(generateOcsUrl('/apps/minnodo/api/v1/imports'), { headers })
	return response.data.ocs.data
}

/**
 * Starts signing in to the other app.
 *
 * @param source the source's ID
 */
export function startSignIn(source: string): Promise<ImportCode> {
	return post(source, '/sign-in')
}

/**
 * Whether the user has entered the code.
 *
 * @param source the source's ID
 */
export function checkSignIn(source: string): Promise<ImportSignIn> {
	return post(source, '/sign-in/check')
}

/**
 * Makes the server forget the access to the other app.
 *
 * @param source the source's ID
 */
export async function signOut(source: string): Promise<void> {
	await axios.delete(url(source, '/sign-in'), { headers })
}

/**
 * The lists in the other app.
 *
 * @param source the source's ID
 */
export async function fetchImportLists(source: string): Promise<ImportList[]> {
	const response = await axios.get<OcsResponse<ImportList[]>>(url(source, '/lists'), { headers })
	return response.data.ocs.data
}

/**
 * Makes the list a list is imported into.
 *
 * @param source the source's ID
 * @param body the list in the other app
 * @param body.listId the list in the other app
 * @return the list's ID in Minnodo
 */
export async function importList(source: string, body: { listId: string }): Promise<string> {
	return (await post<{ listId: string }>(source, '/lists', body)).listId
}

/**
 * Imports a page of the tasks of a list.
 *
 * @param source the source's ID
 * @param body which tasks, and where to
 * @param body.listId the list in the other app
 * @param body.intoListId the list in Minnodo
 * @param body.timeZone the user's time zone
 * @param body.cursor from the page before; empty for the first
 * @param body.completed whether to import completed tasks too
 */
export function importTasks(source: string, body: { listId: string, intoListId: string, timeZone: string, cursor: string, completed: boolean }): Promise<ImportedTasks> {
	return post(source, '/tasks', body)
}

/**
 * Imports the files of a task.
 *
 * @param source the source's ID
 * @param body the task
 * @param body.listId the list in the other app
 * @param body.taskId the task in the other app
 */
export function importFiles(source: string, body: { listId: string, taskId: string }): Promise<ImportedFiles> {
	return post(source, '/files', body)
}

/**
 * Why a call failed, for canPass() and isRefusal().
 *
 * @param error what the call threw
 */
export function failureOf(error: unknown): ImportFailure {
	return {
		code: errorCodeOf(error),
		status: isAxiosError(error) ? error.response?.status ?? 'noAnswer' : null,
	}
}
