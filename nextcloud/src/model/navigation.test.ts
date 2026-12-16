import type { ListPref } from '../api/types.ts'

import { describe, expect, it } from 'vitest'
import { between, listsInOrder, navigation, placeAt } from './navigation.ts'
import { aList, aListGroup, aListPref } from './testRows.ts'

/**
 * Preferences by list ID.
 *
 * @param prefs the preferences
 */
function prefsOf(...prefs: ListPref[]): Map<string, ListPref> {
	return new Map(prefs.map((pref) => [pref.listId, pref]))
}

/**
 * The navigation as IDs: a list as its ID, a group as its ID with its lists.
 *
 * @param nav the navigation
 */
function shape(nav: ReturnType<typeof navigation>): (string | [string, string[]])[] {
	return nav.entries.map((entry) => entry.kind === 'list' ? entry.list.id : [entry.group.id, entry.lists.map((list) => list.id)])
}

describe('navigation', () => {
	it('puts the default list apart, then the lists as they were made when none was moved', () => {
		const nav = navigation([
			aList({ id: 'b', createdAt: '2026-12-14T09:02:00.000Z' }),
			aList({ id: 'a', createdAt: '2026-12-14T09:03:00.000Z' }),
			aList({ id: 'd', createdAt: '2026-12-14T09:05:00.000Z', isDefault: true }),
			aList({ id: 'c', createdAt: '2026-12-14T09:02:00.000Z' }),
		], new Map(), [])
		expect(nav.defaultList?.id).toBe('d')
		expect(shape(nav)).toEqual(['b', 'c', 'a'])
		expect(listsInOrder(nav).map((list) => list.id)).toEqual(['d', 'b', 'c', 'a'])
	})

	it('orders lists and groups by position, those never moved after them, and lists in their group', () => {
		const nav = navigation(
			[
				aList({ id: 'tasks', isDefault: true }),
				aList({ id: 'new', createdAt: '2026-12-14T10:00:00.000Z' }),
				aList({ id: 'moved' }),
				aList({ id: 'home1' }),
				aList({ id: 'home2' }),
				aList({ id: 'lost' }),
			],
			prefsOf(
				aListPref({ listId: 'moved', position: 'a2' }),
				aListPref({ listId: 'home1', groupId: 'home', position: 'a5' }),
				aListPref({ listId: 'home2', groupId: 'home', position: 'a1' }),
				// A group that is gone leaves its lists at the top level.
				aListPref({ listId: 'lost', groupId: 'gone', position: 'a0' }),
			),
			[aListGroup({ id: 'home', position: 'a1' }), aListGroup({ id: 'empty', position: 'a3' })],
		)
		expect(shape(nav)).toEqual(['lost', ['home', ['home2', 'home1']], 'moved', ['empty', []], 'new'])
		expect(listsInOrder(nav).map((list) => list.id)).toEqual(['tasks', 'lost', 'home2', 'home1', 'moved', 'new'])
	})
})

describe('placeAt', () => {
	it('puts an item between its neighbours and changes nothing else', () => {
		const others = [{ id: 'a', position: 'a0' }, { id: 'b', position: 'a1' }]
		const start = placeAt(others, 0)
		expect(start.position < 'a0').toBe(true)
		expect(start.others.size).toBe(0)
		const middle = placeAt(others, 1)
		expect(middle.position > 'a0' && middle.position < 'a1').toBe(true)
		expect(placeAt(others, 2).position > 'a1').toBe(true)
	})

	it('gives items that were never moved a position when the item goes after them', () => {
		const others = [{ id: 'a', position: 'a0' }, { id: 'b', position: null }, { id: 'c', position: null }]
		const result = placeAt(others, 2)
		expect([...result.others.keys()]).toEqual(['b'])
		const b = result.others.get('b') ?? ''
		expect(b > 'a0').toBe(true)
		expect(result.position > b).toBe(true)

		// Before them, they can stay as they are: they come after every item with a position.
		expect(placeAt(others, 1).others.size).toBe(0)
	})
})

describe('between', () => {
	it('finds room after the first of two equal positions', () => {
		expect(between('a1', 'a1') > 'a1').toBe(true)
		expect(between(null, null)).toBe('a0')
	})
})
