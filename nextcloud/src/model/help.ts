/**
 * The documentation the app links to: in the public copy of the repository on GitHub, as it is now
 * on main (docs/releasing.md#the-copy-on-github).
 */
const DOCS = 'https://github.com/nvdael/nextcloud_minnodo/blob/main/docs'

/** The help article about importing from each source, in docs/help/. */
const IMPORT_ARTICLES: Record<string, string> = {
	microsoftTodo: 'import-microsoft-to-do',
}

/** How an administrator sets up importing from Microsoft To Do; in English only. */
export const MICROSOFT_SETUP_URL = `${DOCS}/nextcloud-app.md#microsoft-to-do`

/**
 * The help article about importing from a source, in the user's language or else in English.
 *
 * @param source the source's ID
 * @param language the user's language in Nextcloud, such as nl or de-DE
 * @return its address, or null when there is no article
 */
export function importHelpUrl(source: string, language: string): string | null {
	const article = IMPORT_ARTICLES[source]
	if (article === undefined) {
		return null
	}
	const base = language.toLowerCase().split(/[-_]/)[0]
	return `${DOCS}/help/${article}${base === 'nl' || base === 'de' ? `.${base}` : ''}.md`
}
