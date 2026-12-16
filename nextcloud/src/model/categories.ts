import type { ColorName } from './themes.ts'

import { COLORS } from './themes.ts'

/**
 * The rules for categories (docs/spec.md#categories): a task holds category names, and each user
 * sees a name in the colour of their own category with that name. The cases are in
 * testdata/categories.json, which Android follows too.
 */

/** The most categories a task has (docs/data-model.md#limits). */
export const CATEGORIES_PER_TASK = 25

/** The longest name of a category, in characters (code points). */
export const CATEGORY_NAME_LENGTH = 100

/** The colour of a name the user has no category for. */
export const NO_CATEGORY_COLOR: ColorName = 'gray'

/** What a category needs for these rules. */
export interface NamedColor {
	name: string
	color: string
}

/**
 * Whether two names are the same category: names are compared ignoring case, as the server does.
 *
 * @param a a name
 * @param b another name
 */
export function sameName(a: string, b: string): boolean {
	return a.toLowerCase() === b.toLowerCase()
}

/**
 * The length of a name as the limit counts it, in code points.
 *
 * @param name the name
 */
export function nameLength(name: string): number {
	return [...name].length
}

/**
 * The user's category with this name, if there is one.
 *
 * @param categories the user's categories
 * @param name the name
 */
export function findCategory<C extends NamedColor>(categories: Iterable<C>, name: string): C | null {
	for (const category of categories) {
		if (sameName(category.name, name)) {
			return category
		}
	}
	return null
}

/**
 * The colour a name shows in: that of the user's category with the name, or gray when there is
 * none, or when its colour is not in the palette.
 *
 * @param categories the user's categories
 * @param name the name on a task
 */
export function categoryColor(categories: Iterable<NamedColor>, name: string): ColorName {
	const color = findCategory(categories, name)?.color
	return color !== undefined && isColor(color) ? color : NO_CATEGORY_COLOR
}

/**
 * A task's names after giving it a category or taking it away. A task has each name once, and at
 * most CATEGORIES_PER_TASK of them.
 *
 * @param names the task's names
 * @param name the category
 * @param on whether the task gets it
 */
export function withCategory(names: readonly string[], name: string, on: boolean): string[] {
	if (!on) {
		return names.filter((other) => !sameName(other, name))
	}
	if (names.some((other) => sameName(other, name)) || names.length >= CATEGORIES_PER_TASK) {
		return [...names]
	}
	return [...names, name]
}

/**
 * A task's names after the user renamed one of their categories. The new name takes the old one's
 * place; a name the task already has is not added twice.
 *
 * @param names the task's names
 * @param from the old name
 * @param to the new name
 */
export function renamed(names: readonly string[], from: string, to: string): string[] {
	const result: string[] = []
	for (const name of names) {
		const next = sameName(name, from) ? to : name
		if (!result.some((other) => sameName(other, next))) {
			result.push(next)
		}
	}
	return result
}

/**
 * The colour a new category gets: the first colour of the palette not in use, or else the palette
 * again from the start, by the number of categories.
 *
 * @param used the colours of the user's categories
 */
export function nextColor(used: readonly string[]): ColorName {
	return COLORS.find((color) => !used.includes(color)) ?? COLORS[used.length % COLORS.length] ?? 'blue'
}

/**
 * Whether a colour is in the palette.
 *
 * @param color the colour's name
 */
export function isColor(color: string): color is ColorName {
	return (COLORS as readonly string[]).includes(color)
}
