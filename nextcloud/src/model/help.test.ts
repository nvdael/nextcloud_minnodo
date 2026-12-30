/// <reference types="vite/client" />

import { describe, expect, it } from 'vitest'
import setup from '../../../docs/nextcloud-app.md?raw'
import { importHelpUrl, MICROSOFT_SETUP_URL } from './help.ts'

const HELP = 'https://github.com/nvdael/nextcloud_minnodo/blob/main/docs/help/'

/** The help articles in this repository, by their path from here. */
const articles = import.meta.glob('../../../docs/help/*.md')

describe('importHelpUrl', () => {
	it.each([
		['en', 'import-microsoft-to-do.md'],
		['fr', 'import-microsoft-to-do.md'],
		['nl', 'import-microsoft-to-do.nl.md'],
		['de', 'import-microsoft-to-do.de.md'],
		['de-DE', 'import-microsoft-to-do.de.md'],
		['de_DE', 'import-microsoft-to-do.de.md'],
	])('has an article that exists for %s', (language, file) => {
		expect(importHelpUrl('microsoftTodo', language)).toBe(HELP + file)
		expect(Object.keys(articles)).toContain(`../../../docs/help/${file}`)
	})

	it('has none for a source without an article', () => {
		expect(importHelpUrl('other', 'nl')).toBeNull()
	})
})

it('links the administrator to a heading that exists', () => {
	expect(MICROSOFT_SETUP_URL.endsWith('/docs/nextcloud-app.md#microsoft-to-do')).toBe(true)
	expect(setup).toMatch(/^#+ Microsoft To Do\r?$/m)
})
