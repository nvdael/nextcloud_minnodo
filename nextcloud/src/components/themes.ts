import type { BackgroundName, ColorName } from '../model/themes.ts'

import { t } from '@nextcloud/l10n'

/**
 * How the web client shows the palette (docs/data-model.md#themes). Each colour is mixed with
 * Nextcloud's own background and text colours, so the same theme works in light and dark mode.
 */
const HEX: Record<ColorName, string> = {
	blue: '#3b82f6',
	purple: '#8b5cf6',
	pink: '#ec4899',
	red: '#ef4444',
	orange: '#f97316',
	yellow: '#eab308',
	green: '#22c55e',
	teal: '#14b8a6',
	gray: '#6b7280',
	brown: '#a0522d',
}

/**
 * A colour as the background of a list, or as part of a background: light in light mode, dark in
 * dark mode.
 *
 * @param color the palette colour
 * @param strength how much of the colour, in percent, against the page's background
 */
export function tint(color: ColorName, strength = 25): string {
	return `color-mix(in srgb, ${HEX[color]} ${strength}%, var(--color-main-background))`
}

/**
 * A colour for the list's name and icon: darker in light mode and lighter in dark mode, so it
 * stands out against a tint.
 *
 * @param color the palette colour
 */
export function accent(color: ColorName): string {
	return `color-mix(in srgb, ${HEX[color]} 70%, var(--color-main-text))`
}

/**
 * The colours of a category label: a light tint with dark text in light mode, and the other way
 * round in dark mode, so the name stays readable in every colour.
 *
 * @param color the palette colour
 */
export function labelStyle(color: ColorName): { backgroundColor: string, color: string } {
	return {
		backgroundColor: tint(color, 25),
		color: `color-mix(in srgb, ${HEX[color]} 45%, var(--color-main-text))`,
	}
}

/**
 * The plain colour, for a swatch.
 *
 * @param color the palette colour
 */
export function swatch(color: ColorName): string {
	return HEX[color]
}

/**
 * The name of a colour, for the theme picker.
 *
 * @param color the palette colour
 */
export function colorName(color: ColorName): string {
	const names: Record<ColorName, string> = {
		blue: t('minnodo', 'Blue'),
		purple: t('minnodo', 'Purple'),
		pink: t('minnodo', 'Pink'),
		red: t('minnodo', 'Red'),
		orange: t('minnodo', 'Orange'),
		yellow: t('minnodo', 'Yellow'),
		green: t('minnodo', 'Green'),
		teal: t('minnodo', 'Teal'),
		gray: t('minnodo', 'Gray'),
		brown: t('minnodo', 'Brown'),
	}
	return names[color]
}

/**
 * The name of a background, for the theme picker.
 *
 * @param background the background
 */
export function backgroundName(background: BackgroundName): string {
	const names: Record<BackgroundName, string> = {
		sunrise: t('minnodo', 'Sunrise'),
		ocean: t('minnodo', 'Ocean'),
		forest: t('minnodo', 'Forest'),
		bubbles: t('minnodo', 'Bubbles'),
		dusk: t('minnodo', 'Dusk'),
		autumn: t('minnodo', 'Autumn'),
	}
	return names[background]
}
