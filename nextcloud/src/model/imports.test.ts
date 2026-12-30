import type { ImportSteps } from './imports.ts'

import { describe, expect, it, vi } from 'vitest'
import { canPass, isRefusal, newImportRun, runImport } from './imports.ts'

const LISTS = [{ id: 'a', name: 'Tasks', isDefault: true }, { id: 'b', name: 'Groceries', isDefault: false }]
const busy = new Error('busy')
const refused = new Error('refused')

/**
 * Steps that succeed: list a has two pages, with files in the first; list b has one task.
 */
function steps() {
	return {
		list: vi.fn<ImportSteps['list']>(async ({ listId }) => `into-${listId}`),
		tasks: vi.fn<ImportSteps['tasks']>(async ({ listId, cursor }) => listId === 'a' && cursor === ''
			? { imported: 2, skipped: 1, withFiles: ['t1', 't2'], cursor: 'page-2' }
			: { imported: 1, skipped: 0, withFiles: [], cursor: null }),
		files: vi.fn<ImportSteps['files']>(async ({ taskId }) => ({ imported: 1, skipped: taskId === 't2' ? ['film.mp4'] : [] })),
		isTemporary: (error: unknown) => error === busy,
		isRefused: (error: unknown) => error === refused,
		wait: vi.fn<ImportSteps['wait']>(async () => {}),
	}
}

/**
 * An import of both lists.
 */
function run() {
	return newImportRun(LISTS, true, 'Europe/Amsterdam')
}

describe('runImport', () => {
	it('goes through every list, page and file', async () => {
		const s = steps()
		const r = run()
		await runImport(r, s, () => false)

		expect(r).toMatchObject({ lists: [], listCount: 2, taskCount: 4, skippedTasks: 1, fileCount: 2, skippedFiles: ['film.mp4'] })
		expect(s.tasks.mock.calls.map(([body]) => [body.listId, body.intoListId, body.cursor])).toEqual([['a', 'into-a', ''], ['a', 'into-a', 'page-2'], ['b', 'into-b', '']])
		expect(s.files.mock.calls.map(([body]) => body.taskId)).toEqual(['t1', 't2'])
	})

	it('goes on where it failed', async () => {
		const s = steps()
		const r = run()
		s.files.mockRejectedValueOnce(new Error('offline'))
		await expect(runImport(r, s, () => false)).rejects.toThrow('offline')
		expect(r).toMatchObject({ taskCount: 2, fileCount: 0, filesOf: ['t1', 't2'] })

		await runImport(r, s, () => false)
		expect(r).toMatchObject({ listCount: 2, taskCount: 4, fileCount: 2 })
		expect(s.list).toHaveBeenCalledTimes(2)
		expect(s.tasks).toHaveBeenCalledTimes(3)
	})

	it('waits longer each time the other app is busy, and then gives up', async () => {
		const s = steps()
		s.list.mockRejectedValueOnce(busy).mockRejectedValueOnce(busy)
		await runImport(run(), s, () => false)
		expect(s.wait.mock.calls).toEqual([[5], [15]])

		const always = steps()
		always.list.mockRejectedValue(busy)
		await expect(runImport(run(), always, () => false)).rejects.toBe(busy)
		expect(always.list).toHaveBeenCalledTimes(5)
	})

	it('stops before the next step', async () => {
		const s = steps()
		const r = run()
		await runImport(r, s, () => s.tasks.mock.calls.length > 0)
		expect(r).toMatchObject({ taskCount: 2, listCount: 0 })
		expect(s.files).not.toHaveBeenCalled()
	})

	it('says that it waits, and stops while waiting', async () => {
		const s = steps()
		const r = run()
		let stopped = false
		s.tasks.mockRejectedValue(busy)
		s.wait.mockImplementation(async () => {
			expect(r.waiting).toBe(true)
			stopped = true
		})
		await expect(runImport(r, s, () => stopped)).rejects.toBe(busy)
		expect(r.waiting).toBe(false)
		expect(s.tasks).toHaveBeenCalledTimes(1)
	})

	it('goes on with the other tasks when the files of one are refused', async () => {
		const s = steps()
		const r = run()
		s.files.mockRejectedValueOnce(refused)
		await runImport(r, s, () => false)
		expect(r).toMatchObject({ lists: [], listCount: 2, taskCount: 4, fileCount: 1, tasksWithoutFiles: 1 })
	})

	it('does not go round in circles', async () => {
		const s = steps()
		s.tasks.mockResolvedValue({ imported: 1, skipped: 0, withFiles: [], cursor: 'page-2' })
		await expect(runImport(run(), s, () => false)).rejects.toThrow('same page')
	})
})

describe('a step that failed', () => {
	it.each([
		['no answer', null, 'noAnswer', true, false],
		['a proxy that gave up', null, 504, true, false],
		['an error in the server', null, 500, true, true],
		['the other app is busy', 'sourceBusy', 503, true, false],
		['the other app refused', 'sourceFailed', 502, false, true],
		['the task is gone', 'notFound', 404, false, true],
		['signed out of the other app', 'notSignedIn', 409, false, false],
		['logged out of Nextcloud', null, 401, false, false],
		['a mistake in the client', null, null, false, false],
	] as const)('%s', (_, code, status, temporary, refused) => {
		expect(canPass({ code, status })).toBe(temporary)
		expect(isRefusal({ code, status })).toBe(refused)
	})
})
