import { emit } from '@nextcloud/event-bus'
import { useHotKey } from '@nextcloud/vue/composables/useHotKey'
import { nextTick } from 'vue'
import { useRoute } from 'vue-router'
import { useSyncStore } from '../store/sync.ts'
import { isKey } from './keys.ts'

/**
 * Minnodo's keyboard shortcuts (docs/spec.md#web-client): the letters of To Do's shortcuts,
 * without Ctrl, which the browser keeps for itself.
 */
export const SHORTCUTS = {
	newTask: 'n',
	newList: 'l',
	myDay: 't',
	complete: 'd',
	search: 'f',
	sync: 'r',
} as const

interface NextcloudWindow {
	OCP?: { Accessibility?: { disableKeyboardShortcuts?: () => boolean } }
}

/**
 * Whether the user turned keyboard shortcuts off in Nextcloud's settings, under Appearance and
 * accessibility.
 */
export function shortcutsDisabled(): boolean {
	return (window as NextcloudWindow).OCP?.Accessibility?.disableKeyboardShortcuts?.() ?? false
}

/** Whether a menu or another popover is open: it has the keys then. */
function popoverOpen(): boolean {
	return document.querySelector('.v-popper__popper--shown') !== null
}

/**
 * Makes a key do something, with Nextcloud's `useHotKey`: not while the user types in a field,
 * not with a dialog or a menu open, and not at all when the user turned shortcuts off in
 * Nextcloud. The key does nothing else then; at other times it keeps its usual meaning.
 *
 * @param key the key, as `KeyboardEvent.key`
 * @param action what it does
 * @param when when it does it, if not always
 */
export function useShortcut(key: string, action: () => void, when: () => boolean = () => true): void {
	useHotKey((event) => isKey(event, key) && !popoverOpen() && when(), () => action(), { prevent: true })
}

/**
 * Opens the navigation, which is closed on a phone.
 */
export function openNavigation(): void {
	emit('toggle-navigation', { open: true })
}

/** The task rows in the middle of the page, from the top. */
function taskRows(): HTMLElement[] {
	return [...document.querySelectorAll<HTMLElement>('#app-content-vue li.task[data-task-id]')]
}

/** The task row with the focus, if any. */
function focusedRow(): HTMLElement | null {
	return document.activeElement instanceof HTMLElement ? document.activeElement.closest<HTMLElement>('li.task[data-task-id]') : null
}

/**
 * Puts the focus on a task row, on the link that opens it.
 *
 * @param row the row
 */
function focusRow(row: HTMLElement): void {
	row.querySelector<HTMLElement>('.task__main')?.focus()
}

/**
 * The shortcuts for tasks: T and D act on the task row with the focus, or else on the task open
 * in the sidebar; the arrow keys move the focus to the task above or below; R syncs at once.
 * Enter on a row opens the task, as any link does.
 */
export function useTaskShortcuts(): void {
	const store = useSyncStore()
	const route = useRoute()

	/** The task T and D act on. */
	const target = (): string | null => focusedRow()?.dataset.taskId
		?? (typeof route.params.taskId === 'string' ? route.params.taskId : null)

	/**
	 * Keeps the focus in the list when the row with it moves away, as a completed task does: on
	 * the row that came after it, or else the one before.
	 *
	 * @param change the change that may move the row
	 */
	const keepFocus = async (change: () => void): Promise<void> => {
		const row = focusedRow()
		const rows = taskRows()
		const index = row === null ? -1 : rows.indexOf(row)
		const neighbours = index === -1 ? [] : [rows[index + 1], rows[index - 1]].map((other) => other?.dataset.taskId)
		change()
		await nextTick()
		if (row === null || document.activeElement !== document.body) {
			return
		}
		const next = neighbours
			.map((taskId) => taskRows().find((other) => other.dataset.taskId === taskId))
			.find((other) => other !== undefined)
		if (next !== undefined) {
			focusRow(next)
		}
	}

	useShortcut(SHORTCUTS.myDay, () => {
		const taskId = target()
		if (taskId !== null && store.task(taskId) !== null) {
			void keepFocus(() => store.isInMyDay(taskId) ? store.removeFromMyDay(taskId) : store.addToMyDay(taskId))
		}
	}, () => target() !== null)

	useShortcut(SHORTCUTS.complete, () => {
		const taskId = target()
		const task = taskId === null ? null : store.task(taskId)
		if (task !== null) {
			void keepFocus(() => store.setCompleted(task.id, task.completedAt === null))
		}
	}, () => target() !== null)

	useShortcut(SHORTCUTS.sync, () => void store.sync())

	/**
	 * Moves the focus to the next task row, or the one before. Without a row with the focus it
	 * starts at the open task, or else at the top or the bottom.
	 *
	 * @param step 1 for down, -1 for up
	 */
	const move = (step: 1 | -1): void => {
		const rows = taskRows()
		const row = focusedRow()
		const index = row === null ? -1 : rows.indexOf(row)
		const selected = rows.find((other) => other.classList.contains('task--selected'))
		const next = index !== -1
			? rows[Math.min(Math.max(index + step, 0), rows.length - 1)]
			: selected ?? (step === 1 ? rows[0] : rows[rows.length - 1])
		if (next !== undefined) {
			focusRow(next)
		}
	}
	// Only from a task row or from nowhere, so the arrow keys keep their meaning elsewhere.
	const fromTasks = (): boolean => taskRows().length > 0
		&& (document.activeElement === document.body || document.activeElement === null || focusedRow() !== null)
	useShortcut('ArrowDown', () => move(1), fromTasks)
	useShortcut('ArrowUp', () => move(-1), fromTasks)
}
