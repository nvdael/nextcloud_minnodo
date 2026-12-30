import type { ImportedFiles, ImportedTasks, ImportList } from '../api/imports.ts'

/**
 * Going through an import (docs/nextcloud-app.md#importing): list by list, page by page, and the
 * files of each page's tasks. How far it is is kept in an ImportRun, which only moves on after a
 * step succeeded, so an import that failed goes on where it was.
 */

export interface ImportRun {
	readonly timeZone: string
	/** Whether completed tasks are imported too. */
	readonly completed: boolean
	/** The lists still to do; the first is the current one. */
	lists: ImportList[]
	/** The list in Minnodo the current one goes into; null until it is made. */
	intoListId: string | null
	/** The next page of the current list; null after the last one. */
	cursor: string | null
	/** The tasks whose files are still to do. */
	filesOf: string[]
	/** What was imported so far. */
	listCount: number
	taskCount: number
	fileCount: number
	/** Tasks Minnodo refused. */
	skippedTasks: number
	/** The names of files that are too large, do not fit or cannot be fetched. */
	skippedFiles: string[]
	/** Tasks whose files could not be fetched at all. */
	tasksWithoutFiles: number
	/** Whether it waits before it does a step again. */
	waiting: boolean
}

/** The steps of an import, for one source. */
export interface ImportSteps {
	list: (body: { listId: string }) => Promise<string>
	tasks: (body: { listId: string, intoListId: string, timeZone: string, cursor: string, completed: boolean }) => Promise<ImportedTasks>
	files: (body: { listId: string, taskId: string }) => Promise<ImportedFiles>
	/** Whether a failed step can work when it is done again after a while. */
	isTemporary: (error: unknown) => boolean
	/** Whether a failed step fails again however often it is done. */
	isRefused: (error: unknown) => boolean
	/** Waits a number of seconds. */
	wait: (seconds: number) => Promise<void>
}

/** The seconds to wait before each new try after a failure that can pass. */
const WAITS = [5, 15, 30, 60]

/**
 * A new import.
 *
 * @param lists the lists to import
 * @param completed whether to import completed tasks too
 * @param timeZone the user's time zone
 */
export function newImportRun(lists: ImportList[], completed: boolean, timeZone: string): ImportRun {
	return {
		timeZone,
		completed,
		lists: [...lists],
		intoListId: null,
		cursor: '',
		filesOf: [],
		listCount: 0,
		taskCount: 0,
		fileCount: 0,
		skippedTasks: 0,
		skippedFiles: [],
		tasksWithoutFiles: 0,
		waiting: false,
	}
}

/**
 * Does the rest of an import, until it is done, stopped or a step fails.
 *
 * @param run how far it is; changed on the way
 * @param steps the steps
 * @param stopped whether the user stopped it, asked before every step
 */
export async function runImport(run: ImportRun, steps: ImportSteps, stopped: () => boolean): Promise<void> {
	while (run.lists.length > 0 && !stopped()) {
		const { timeZone, completed } = run
		const listId = run.lists[0].id
		if (run.intoListId === null) {
			run.intoListId = await patiently(() => steps.list({ listId }), run, steps, stopped)
		} else if (run.filesOf.length > 0) {
			const taskId = run.filesOf[0]
			try {
				const files = await patiently(() => steps.files({ listId, taskId }), run, steps, stopped)
				run.fileCount += files.imported
				run.skippedFiles.push(...files.skipped)
			} catch (error) {
				// The files of one task must not keep the other tasks out.
				if (!steps.isRefused(error)) {
					throw error
				}
				run.tasksWithoutFiles++
			}
			run.filesOf.shift()
		} else if (run.cursor !== null) {
			const { intoListId, cursor } = run
			const page = await patiently(() => steps.tasks({ listId, intoListId, timeZone, cursor, completed }), run, steps, stopped)
			if (page.cursor !== null && page.cursor === cursor) {
				throw new Error('The next page is the same page')
			}
			run.cursor = page.cursor
			run.filesOf = [...page.withFiles]
			run.taskCount += page.imported
			run.skippedTasks += page.skipped
		} else {
			run.lists.shift()
			run.listCount++
			run.intoListId = null
			run.cursor = ''
		}
	}
}

/**
 * Does a step, and does it again after a while when it failed for something that can pass.
 *
 * @param step the step
 * @param run where to say that it waits
 * @param steps how to tell, and how to wait
 * @param stopped whether the user stopped the import
 */
async function patiently<T>(step: () => Promise<T>, run: ImportRun, steps: ImportSteps, stopped: () => boolean): Promise<T> {
	for (const seconds of WAITS) {
		try {
			return await step()
		} catch (error) {
			if (!steps.isTemporary(error) || stopped()) {
				throw error
			}
			run.waiting = true
			await steps.wait(seconds)
			run.waiting = false
			if (stopped()) {
				throw error
			}
		}
	}
	return step()
}

/** Why a step failed. */
export interface ImportFailure {
	/** The error code of Minnodo's API; null for an answer of, for example, a proxy. */
	code: string | null
	/** The HTTP status; null when it was not a call that failed. */
	status: number | 'noAnswer' | null
}

/**
 * Whether a step that failed can work when it is done again after a while: the other app asks to
 * slow down or has a problem, the connection broke, or a server gave up waiting. Doing a step again
 * adds nothing twice.
 *
 * @param failure why it failed
 */
export function canPass(failure: ImportFailure): boolean {
	const { code, status } = failure
	if (code !== null) {
		return code === 'sourceBusy'
	}
	return status === 'noAnswer' || status === 429 || (status !== null && status >= 500)
}

/**
 * Whether the other app or this server refused a step, so that it fails again however often it is
 * done. Not when the user has to sign in again.
 *
 * @param failure why it failed
 */
export function isRefusal(failure: ImportFailure): boolean {
	const { code, status } = failure
	return code === 'sourceFailed' || code === 'notFound' || (code === null && status === 500)
}
