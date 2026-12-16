import { describe, expect, it } from 'vitest'
import testdata from '../../../testdata/themes.json'
import { BACKGROUNDS, COLORS, FALLBACK_THEME, themeOf } from './themes.ts'

describe('themes', () => {
	it('has the palette and the backgrounds of the shared test data', () => {
		expect(COLORS).toEqual(testdata.colors)
		expect(BACKGROUNDS).toEqual(testdata.backgrounds)
		expect(FALLBACK_THEME).toBe(testdata.fallback)
	})

	it('draws backgrounds only in colours of the palette', () => {
		const colors = Object.values(BACKGROUNDS).flatMap((background) => [
			background.accent,
			...background.layers.flatMap((layer) => 'stops' in layer ? layer.stops.map((stop) => stop.color) : [layer.color]),
		])
		expect(colors.every((color) => (COLORS as readonly string[]).includes(color))).toBe(true)
	})

	it('reads a theme, and shows the fallback for one it does not know', () => {
		expect(themeOf('color:green')).toEqual({ kind: 'color', color: 'green', accent: 'green' })
		expect(themeOf('background:ocean')).toMatchObject({ kind: 'background', name: 'ocean', accent: 'blue' })
		for (const unknown of ['color:mauve', 'background:galaxy', 'image:cat', 'background:constructor', '']) {
			expect(themeOf(unknown)).toEqual(themeOf(FALLBACK_THEME))
		}
	})
})
