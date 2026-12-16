import type { ListGroup, ListPref, TaskList } from '../api/types.ts'

import { keyBetween } from './positions.ts'

/**
 * The lists and groups in the navigation, in the user's own order (docs/spec.md#list-groups). The
 * default list *Tasks* comes first and stays there. The others are at the top level or in one of
 * the user's groups, ordered by the position in their preferences; lists the user never moved
 * have none, and come after the others in the order they were made.
 */

/** A list or a group at the top level of the navigation. */
export type NavigationEntry =
	| { kind: 'list', list: TaskList }
	| { kind: 'group', group: ListGroup, lists: TaskList[] }

export interface Navigation {
	defaultList: TaskList | null
	entries: NavigationEntry[]
}

/** Something with a place in a container: the top level or a group. */
export interface Placed {
	id: string
	/** Null when it was never moved. */
	position: string | null
}

/**
 * The navigation.
 *
 * @param lists the user's lists
 * @param prefs the user's preferences for lists, by list ID
 * @param groups the user's groups
 */
export function navigation(lists: Iterable<TaskList>, prefs: ReadonlyMap<string, ListPref>, groups: Iterable<ListGroup>): Navigation {
	const allGroups = [...groups]
	const byGroup = new Map<string, TaskList[]>()
	for (const group of allGroups) {
		byGroup.set(group.id, [])
	}
	let defaultList: TaskList | null = null
	const topLists: TaskList[] = []
	for (const list of lists) {
		if (list.isDefault) {
			defaultList = list
			continue
		}
		const groupId = prefs.get(list.id)?.groupId ?? null
		const inGroup = groupId === null ? undefined : byGroup.get(groupId)
		if (inGroup === undefined) {
			topLists.push(list)
		} else {
			inGroup.push(list)
		}
	}
	const place = (list: TaskList) => ({ id: list.id, position: prefs.get(list.id)?.position ?? null, createdAt: list.createdAt })
	const entries: { entry: NavigationEntry, place: Placed & { createdAt: string } }[] = [
		...topLists.map((list) => ({ entry: { kind: 'list' as const, list }, place: place(list) })),
		...allGroups.map((group) => ({
			entry: { kind: 'group' as const, group, lists: sortPlaced(byGroup.get(group.id) ?? [], place) },
			place: { id: group.id, position: group.position, createdAt: '' },
		})),
	]
	return { defaultList, entries: sortPlaced(entries, (item) => item.place).map((item) => item.entry) }
}

/**
 * The lists in the order of the navigation: the default list, then each list at the top level or
 * in a group, as shown.
 *
 * @param nav the navigation
 */
export function listsInOrder(nav: Navigation): TaskList[] {
	const lists = nav.defaultList === null ? [] : [nav.defaultList]
	for (const entry of nav.entries) {
		if (entry.kind === 'list') {
			lists.push(entry.list)
		} else {
			lists.push(...entry.lists)
		}
	}
	return lists
}

/**
 * The ID and position of an entry at the top level.
 *
 * @param entry the entry
 * @param prefs the user's preferences for lists
 */
export function placedEntry(entry: NavigationEntry, prefs: ReadonlyMap<string, ListPref>): Placed {
	return entry.kind === 'list'
		? { id: entry.list.id, position: prefs.get(entry.list.id)?.position ?? null }
		: { id: entry.group.id, position: entry.group.position }
}

/**
 * The positions that put an item at a place among the others of its container, in the order
 * shown. Items before that place without a position get one first, in the order shown, so that
 * they stay before it; those after it can stay without, as they come after every item that has
 * one.
 *
 * @param others the other items of the container, in the order shown
 * @param index the place among them, from 0 for the first to others.length for the last
 * @return the moved item's position, and the new positions of others
 */
export function placeAt(others: readonly Placed[], index: number): { position: string, others: Map<string, string> } {
	const assigned = new Map<string, string>()
	let previous: string | null = null
	for (const item of others.slice(0, index)) {
		if (item.position !== null && (previous === null || item.position > previous)) {
			previous = item.position
		} else if (item.position === null) {
			previous = keyBetween(previous, null)
			assigned.set(item.id, previous)
		}
	}
	const after = others[index]?.position ?? null
	return { position: between(previous, after), others: assigned }
}

/**
 * A position between two others, either of which may be missing. When two items have the same
 * position, which happens when two devices made it, there is no room between them; the item then
 * goes right after the first.
 *
 * @param before the position before, or null for the start
 * @param after the position after, or null for the end
 */
export function between(before: string | null, after: string | null): string {
	return before !== null && after !== null && before >= after ? keyBetween(before, null) : keyBetween(before, after)
}

/**
 * Orders items that have a place: those with a position by it, then those without by when they
 * were made, then by ID.
 *
 * @param items the items
 * @param placed the place of an item, and when it was made
 */
function sortPlaced<T>(items: T[], placed: (item: T) => Placed & { createdAt: string }): T[] {
	return items
		.map((item) => ({ item, place: placed(item) }))
		.sort(({ place: a }, { place: b }) => {
			if (a.position !== b.position) {
				if (a.position === null || b.position === null) {
					return a.position === null ? 1 : -1
				}
				return a.position < b.position ? -1 : 1
			}
			if (a.createdAt !== b.createdAt) {
				return a.createdAt < b.createdAt ? -1 : 1
			}
			return a.id < b.id ? -1 : a.id > b.id ? 1 : 0
		})
		.map(({ item }) => item)
}
