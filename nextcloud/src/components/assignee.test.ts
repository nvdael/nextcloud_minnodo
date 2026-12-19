import { describe, expect, it, vi } from 'vitest'
import { assignedLabel, assigneeText } from './assignee.ts'

vi.mock('@nextcloud/l10n', () => ({
	t: (_app: string, text: string, vars?: Record<string, string>) => text.replace(/\{(\w+)\}/g, (_match, key: string) => vars?.[key] ?? ''),
}))

describe('assignedLabel', () => {
	it('names someone else', () => {
		expect(assignedLabel('bram', 'anna', 'Bram')).toBe('Assigned to Bram')
	})

	it('says a task assigned to the user is theirs', () => {
		expect(assignedLabel('anna', 'anna', 'anna')).toBe('Assigned to you')
	})
})

describe('assigneeText', () => {
	it('shows the name of someone else, and for the user that it is theirs', () => {
		expect(assigneeText('bram', 'anna', 'Bram')).toBe('Bram')
		expect(assigneeText('anna', 'anna', 'anna')).toBe('Assigned to you')
	})
})
