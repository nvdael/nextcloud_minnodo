import { ref, shallowRef, watch } from 'vue'

/**
 * Dragging and dropping in the page, with the browser's own drag and drop (docs/spec.md#web-client).
 * What is dragged is kept here, because a drop target cannot read the data of a drag before the
 * drop.
 */

/** Something that can be dragged. */
export type DragItem =
	| { kind: 'task', id: string, listId: string }
	| { kind: 'step', id: string }
	| { kind: 'list', id: string }
	| { kind: 'group', id: string }

/** What is being dragged in this tab, if anything. */
export const dragged = shallowRef<DragItem | null>(null)

/**
 * Starts dragging an item.
 *
 * @param event the dragstart event
 * @param item the item
 * @param image the element the pointer drags along, by default the one the listener is on
 */
export function startDrag(event: DragEvent, item: DragItem, image?: HTMLElement): void {
	dragged.value = item
	const transfer = event.dataTransfer
	if (transfer === null) {
		return
	}
	transfer.effectAllowed = 'move'
	// Firefox starts a drag only when it carries data.
	transfer.setData('application/x-minnodo', item.id)
	const element = image ?? (event.currentTarget instanceof HTMLElement ? event.currentTarget : null)
	if (element !== null) {
		const rect = element.getBoundingClientRect()
		transfer.setDragImage(element, event.clientX - rect.left, event.clientY - rect.top)
	}
}

/**
 * Ends a drag, dropped or not. A drop target calls it too: the element that was dragged may be
 * gone after the drop, and with it its dragend.
 */
export function endDrag(): void {
	dragged.value = null
}

/**
 * Whether the pointer is in the upper half of an element.
 *
 * @param event the drag event
 * @param element the element
 */
export function inUpperHalf(event: DragEvent, element: Element): boolean {
	const rect = element.getBoundingClientRect()
	return event.clientY < rect.top + rect.height / 2
}

/**
 * Moving items of one kind within a list that shows them one under the other, by dragging. The
 * list's element gets the listeners; each item's element gets the attribute data-reorder-id with
 * its ID. While an item is dragged over the list, `indicator` is the place it would go: a line
 * shows there.
 *
 * @param options what to reorder
 * @param options.kind the kind of the items
 * @param options.ids the IDs of the items, as shown
 * @param options.enabled whether the items can be moved now, such as only in the list's own order
 * @param options.move moves an item to a place among the others
 */
export function useReorder(options: {
	kind: DragItem['kind']
	ids: () => string[]
	enabled: () => boolean
	move: (id: string, index: number) => void
}) {
	/** The place, among all items, before which the dragged item would go; null for none. */
	const indicator = ref<number | null>(null)
	// A drag that ends anywhere, or is called off, takes the line away.
	watch(dragged, (item) => {
		if (item === null) {
			indicator.value = null
		}
	})

	/**
	 * The place of the dragged item, if it is one of these.
	 */
	function from(): number {
		const item = dragged.value
		return item === null || item.kind !== options.kind || !options.enabled() ? -1 : options.ids().indexOf(item.id)
	}

	/**
	 * Shows where the dragged item would go.
	 *
	 * @param event the dragover event
	 */
	function onDragover(event: DragEvent): void {
		const start = from()
		if (start === -1) {
			return
		}
		event.preventDefault()
		if (event.dataTransfer !== null) {
			event.dataTransfer.dropEffect = 'move'
		}
		const list = event.currentTarget as HTMLElement
		const rows = [...list.querySelectorAll(':scope > [data-reorder-id]')]
		const index = rows.findIndex((row) => inUpperHalf(event, row))
		const place = index === -1 ? rows.length : index
		indicator.value = place === start || place === start + 1 ? null : place
	}

	/**
	 * Hides the line when the pointer leaves the list.
	 *
	 * @param event the dragleave event
	 */
	function onDragleave(event: DragEvent): void {
		if (!(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node | null)) {
			indicator.value = null
		}
	}

	/**
	 * Moves the dragged item to where the line was.
	 *
	 * @param event the drop event
	 */
	function onDrop(event: DragEvent): void {
		const start = from()
		const place = indicator.value
		indicator.value = null
		if (start === -1 || place === null) {
			return
		}
		event.preventDefault()
		const item = dragged.value
		if (item !== null) {
			options.move(item.id, place > start ? place - 1 : place)
		}
		endDrag()
	}

	/**
	 * The classes that show the line at an item: before it, or after the last one.
	 *
	 * @param index the item's place
	 */
	function lineAt(index: number): Record<string, boolean> {
		const count = options.ids().length
		return {
			'drop-before': indicator.value === index,
			'drop-after': indicator.value === count && index === count - 1,
		}
	}

	return {
		indicator,
		listeners: { dragover: onDragover, dragleave: onDragleave, drop: onDrop },
		lineAt,
	}
}
