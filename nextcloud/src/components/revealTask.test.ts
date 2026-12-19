import { describe, expect, it, vi } from 'vitest'
import { revealTask } from './revealTask.ts'

/**
 * A page with one task row, which records how it was scrolled to.
 *
 * @param taskId the task on the page
 */
function pageWith(taskId: string) {
	const row = { scrollIntoView: vi.fn() }
	const root = {
		querySelector: vi.fn((selector: string) => (selector === `[data-task-id="${taskId}"]` ? row : null)),
	} as unknown as Pick<ParentNode, 'querySelector'>
	return { row, root }
}

describe('revealTask', () => {
	it('scrolls the new task into view as little as needed', async () => {
		const { row, root } = pageWith('t1')
		await revealTask('t1', root)
		expect(row.scrollIntoView).toHaveBeenCalledWith({ block: 'nearest' })
	})

	it('does nothing when no task was added', async () => {
		const { row, root } = pageWith('t1')
		await revealTask(null, root)
		expect(root.querySelector).not.toHaveBeenCalled()
		expect(row.scrollIntoView).not.toHaveBeenCalled()
	})

	it('does nothing when the task is not on the screen', async () => {
		const { row, root } = pageWith('t1')
		await revealTask('t2', root)
		expect(row.scrollIntoView).not.toHaveBeenCalled()
	})
})
