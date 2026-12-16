/**
 * The themes of a list: a colour of the palette or a background drawn in code
 * (docs/data-model.md#themes). The same as in testdata/themes.json, which Android follows too.
 */

/** The palette, in the order the theme picker offers it. */
export const COLORS = ['blue', 'purple', 'pink', 'red', 'orange', 'yellow', 'green', 'teal', 'gray', 'brown'] as const

export type ColorName = typeof COLORS[number]

/** A point as fractions of the width and the height, from the top left. */
export type Point = [number, number]

/** One layer of a background, drawn over the ones before it. */
export type Layer =
	| { type: 'fill', color: ColorName }
	| { type: 'linear', from: Point, to: Point, stops: { offset: number, color: ColorName }[] }
		/** The radius is a fraction of the shorter side. */
	| { type: 'circle', center: Point, radius: number, color: ColorName, opacity: number }

export interface Background {
	/** The colour of the list's name and icon. */
	accent: ColorName
	layers: Layer[]
}

/** The theme a list shows when its own is not known, such as one added in a later version. */
export const FALLBACK_THEME = 'color:blue'

export const BACKGROUNDS = {
	sunrise: {
		accent: 'orange',
		layers: [
			{ type: 'linear', from: [0, 0], to: [1, 1], stops: [{ offset: 0, color: 'yellow' }, { offset: 0.5, color: 'orange' }, { offset: 1, color: 'pink' }] },
			{ type: 'circle', center: [0.8, 0.25], radius: 0.2, color: 'yellow', opacity: 0.8 },
		],
	},
	ocean: {
		accent: 'blue',
		layers: [
			{ type: 'linear', from: [0, 0], to: [0, 1], stops: [{ offset: 0, color: 'teal' }, { offset: 1, color: 'blue' }] },
			{ type: 'circle', center: [0.1, 1], radius: 0.55, color: 'blue', opacity: 0.5 },
			{ type: 'circle', center: [0.85, 1.05], radius: 0.45, color: 'teal', opacity: 0.5 },
		],
	},
	forest: {
		accent: 'green',
		layers: [
			{ type: 'linear', from: [0, 0], to: [1, 0], stops: [{ offset: 0, color: 'green' }, { offset: 1, color: 'teal' }] },
			{ type: 'circle', center: [0.2, 0.95], radius: 0.45, color: 'green', opacity: 0.6 },
			{ type: 'circle', center: [0.7, 1], radius: 0.35, color: 'teal', opacity: 0.6 },
			{ type: 'circle', center: [0.95, 0.85], radius: 0.25, color: 'green', opacity: 0.4 },
		],
	},
	bubbles: {
		accent: 'purple',
		layers: [
			{ type: 'fill', color: 'purple' },
			{ type: 'circle', center: [0.15, 0.2], radius: 0.12, color: 'pink', opacity: 0.7 },
			{ type: 'circle', center: [0.85, 0.3], radius: 0.2, color: 'teal', opacity: 0.5 },
			{ type: 'circle', center: [0.4, 0.85], radius: 0.25, color: 'blue', opacity: 0.5 },
			{ type: 'circle', center: [0.9, 0.9], radius: 0.1, color: 'yellow', opacity: 0.6 },
		],
	},
	dusk: {
		accent: 'purple',
		layers: [
			{ type: 'linear', from: [0, 0], to: [0, 1], stops: [{ offset: 0, color: 'blue' }, { offset: 0.6, color: 'purple' }, { offset: 1, color: 'pink' }] },
			{ type: 'circle', center: [0.15, 0.2], radius: 0.1, color: 'yellow', opacity: 0.9 },
		],
	},
	autumn: {
		accent: 'brown',
		layers: [
			{ type: 'linear', from: [0, 1], to: [1, 0], stops: [{ offset: 0, color: 'brown' }, { offset: 0.5, color: 'orange' }, { offset: 1, color: 'yellow' }] },
			{ type: 'circle', center: [0.85, 0.15], radius: 0.3, color: 'red', opacity: 0.4 },
			{ type: 'circle', center: [0.1, 0.9], radius: 0.2, color: 'brown', opacity: 0.5 },
		],
	},
} as const satisfies Record<string, Background>

export type BackgroundName = keyof typeof BACKGROUNDS

/** The background names, in the order the theme picker offers them. */
export const BACKGROUND_NAMES = Object.keys(BACKGROUNDS) as BackgroundName[]

/** A theme as a client shows it. */
export type Theme =
	| { kind: 'color', color: ColorName, accent: ColorName }
	| { kind: 'background', name: BackgroundName, background: Background, accent: ColorName }

/**
 * The theme a list shows: its own, or the fallback when this client does not know it.
 *
 * @param theme the list's theme, such as color:green or background:ocean
 */
export function themeOf(theme: string): Theme {
	const [kind, name] = theme.split(':', 2)
	if (kind === 'color' && (COLORS as readonly string[]).includes(name ?? '')) {
		const color = name as ColorName
		return { kind: 'color', color, accent: color }
	}
	if (kind === 'background' && name !== undefined && Object.hasOwn(BACKGROUNDS, name)) {
		const background: Background = BACKGROUNDS[name as BackgroundName]
		return { kind: 'background', name: name as BackgroundName, background, accent: background.accent }
	}
	return { kind: 'color', color: 'blue', accent: 'blue' }
}
