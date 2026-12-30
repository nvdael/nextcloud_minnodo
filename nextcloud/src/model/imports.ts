import type { ImportedFiles, ImportedTasks, ImportList } from '../api/imports.ts'

/**
 * Going through an import (docs/nextcloud-app.md#importing): list by list, page by page, and the
 * files of each page's tasks. How far it is is kept in an ImportRun, which only moves on after a
 * step succeeded, so an import that failed goes on where it was.
 */

export interface ImportRun {
	readonly importId: string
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
	/** The names of files that are too large or do not fit. */
	skippedFiles: string[]
}

/** The steps of an import, for one source. */
export interface ImportSteps {
	list: (body: { importId: string, listId: string }) => Promise<string>
	tasks: (body: { importId: string, listId: string, intoListId: string, timeZone: string, cursor: string, completed: boolean }) => Promise<ImportedTasks>
	files: (body: { importId: string, listId: string, taskId: string }) => Promise<ImportedFiles>
	/** Whether a failed step works when it is tried again after a while. */
	isBusy: (error: unknown) => boolean
	/** Waits a number of seconds. */
	wait: (seconds: number) => Promise<void>
}

/** The seconds to wait before each new try when the other app asks to slow down. */
const WAITS = [5, 15, 30, 60]

/**
 * A new import.
 *
 * @param importId a new UUID
 * @param lists the lists to import
 * @param completed whether to import completed tasks too
 * @param timeZone the user's time zone
 */
export function newImportRun(importId: string, lists: ImportList[], completed: boolean, timeZone: string): ImportRun {
	return {
		importId,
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
		const { importId, timeZone, completed } = run
		const listId = run.lists[0].id
		if (run.intoListId === null) {
			run.intoListId = await patiently(() => steps.list({ importId, listId }), steps, stopped)
		} else if (run.filesOf.length > 0) {
			const taskId = run.filesOf[0]
			const files = await patiently(() => steps.files({ importId, listId, taskId }), steps, stopped)
			run.filesOf.shift()
			run.fileCount += files.imported
			run.skippedFiles.push(...files.skipped)
		} else if (run.cursor !== null) {
			const { intoListId, cursor } = run
			const page = await patiently(() => steps.tasks({ importId, listId, intoListId, timeZone, cursor, completed }), steps, stopped)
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
 * Does a step, and tries it again after a while when the other app asks to slow down.
 *
 * @param step the step
 * @param steps how to tell, and how to wait
 * @param stopped whether the user stopped the import
 */
async function patiently<T>(step: () => Promise<T>, steps: ImportSteps, stopped: () => boolean): Promise<T> {
	for (const seconds of WAITS) {
		try {
			return await step()
		} catch (error) {
			if (!steps.isBusy(error) || stopped()) {
				throw error
			}
			await steps.wait(seconds)
		}
	}
	return step()
}
