import { describe, expect, it } from 'vitest'
import testdata from '../../../testdata/categories.json'
import { CATEGORIES_PER_TASK, CATEGORY_NAME_LENGTH, categoryColor, nameLength, nextColor, renamed, withCategory } from './categories.ts'

describe('categories', () => {
	it('has the limits of the shared test data', () => {
		expect(CATEGORIES_PER_TASK).toBe(testdata.maxPerTask)
		expect(CATEGORY_NAME_LENGTH).toBe(testdata.maxNameLength)
	})

	it.each(testdata.colors)('shows $name in $color', ({ categories, name, color }) => {
		expect(categoryColor(categories, name)).toBe(color)
	})

	it.each(testdata.toggle)('gives $names the category $name: $on', ({ names, name, on, result }) => {
		expect(withCategory(names, name, on)).toEqual(result)
	})

	it.each(testdata.rename)('renames $from to $to on $names', ({ names, from, to, result }) => {
		expect(renamed(names, from, to)).toEqual(result)
	})

	it.each(testdata.nextColor)('gives a new category $color after $used', ({ used, color }) => {
		expect(nextColor(used)).toBe(color)
	})

	it('counts a name in code points', () => {
		expect(nameLength('🛒 Shop')).toBe(6)
	})
})
