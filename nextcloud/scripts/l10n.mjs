// Keeps the translations of the server and the web client in order; see docs/translations.md.
//
//   node scripts/l10n.mjs          writes the generated files
//   node scripts/l10n.mjs --check  only checks, for CI
//
// The files to edit are l10n/nl.json and l10n/de.json. Generated from them:
// - l10n/de_DE.json, an exact copy of de.json: Nextcloud's formal German (de_DE) gets the same
//   informal texts, because Nextcloud does not fall back from de_DE to de;
// - l10n/<language>.js for every language, which Nextcloud loads in the browser.
//
// Both modes fail when a text in src/, lib/ or templates/ has no translation, when a translation
// is no longer used, or (with --check) when a generated file is out of date.

import { existsSync, readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join, relative } from 'node:path'
import process from 'node:process'
import { fileURLToPath } from 'node:url'

const APP = 'minnodo'
const LANGUAGES = ['nl', 'de']
const COPIES = { de_DE: 'de' }

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const l10nDir = join(root, 'l10n')
const checkOnly = process.argv.includes('--check')

// A string in single or double quotes: its quote is regex group `group`, its text the next one.
const string = (group) => `(['"])((?:\\\\.|(?!\\${group})[^\\\\])*)\\${group}`
// The first string of a call has its text in group 2, the second in group 4.
const first = string(1)
const second = string(3)
const app = String.raw`['"]${APP}['"]\s*,\s*`

const patterns = {
	script: [
		{ plural: false, regex: new RegExp(String.raw`\bt\(\s*${app}${first}`, 'g') },
		{ plural: true, regex: new RegExp(String.raw`\bn\(\s*${app}${first}\s*,\s*${second}`, 'g') },
	],
	php: [
		{ plural: false, regex: new RegExp(String.raw`->t\(\s*${first}`, 'g') },
		{ plural: true, regex: new RegExp(String.raw`->n\(\s*${first}\s*,\s*${second}`, 'g') },
	],
}

/**
 * The files below a folder, with their paths.
 *
 * @param {string} dir the folder
 * @return {string[]} the paths
 */
function filesIn(dir) {
	if (!existsSync(dir)) {
		return []
	}
	return readdirSync(dir, { withFileTypes: true, recursive: true })
		.filter((entry) => entry.isFile())
		.map((entry) => join(entry.parentPath, entry.name))
}

/**
 * The text of a string literal, without its escapes.
 *
 * @param {string} literal the characters between the quotes
 * @return {string} the text
 */
function unescape(literal) {
	return literal.replace(/\\(.)/g, (_, char) => ({ n: '\n', t: '\t' })[char] ?? char)
}

// Every text the code translates, with where it is used first.
const used = new Map()
const sources = [
	...filesIn(join(root, 'src')).filter((file) => /\.(ts|js|vue)$/.test(file) && !/\.test\.ts$/.test(file)).map((file) => [file, patterns.script]),
	...[...filesIn(join(root, 'lib')), ...filesIn(join(root, 'templates'))].filter((file) => file.endsWith('.php')).map((file) => [file, patterns.php]),
]
for (const [file, filePatterns] of sources) {
	const code = readFileSync(file, 'utf8')
	for (const { plural, regex } of filePatterns) {
		for (const match of code.matchAll(regex)) {
			const key = plural ? `_${unescape(match[2])}_::_${unescape(match[4])}_` : unescape(match[2])
			if (!used.has(key)) {
				const line = code.slice(0, match.index).split('\n').length
				used.set(key, { plural, where: `${relative(root, file).replaceAll('\\', '/')}:${line}` })
			}
		}
	}
}

const problems = []

const translations = {}
for (const language of LANGUAGES) {
	const file = join(l10nDir, `${language}.json`)
	translations[language] = JSON.parse(readFileSync(file, 'utf8'))
	const texts = translations[language].translations
	for (const [key, { plural, where }] of used) {
		const text = texts[key]
		const complete = plural
			? Array.isArray(text) && text.length > 0 && text.every((form) => form !== '')
			: typeof text === 'string' && text !== ''
		if (!complete) {
			problems.push(`l10n/${language}.json: no translation for "${key}", used in ${where}`)
		}
	}
	for (const key of Object.keys(texts)) {
		if (!used.has(key)) {
			problems.push(`l10n/${language}.json: "${key}" is translated but no longer used`)
		}
	}
}

// The generated files and their contents.
const generated = new Map()
for (const [copy, original] of Object.entries(COPIES)) {
	generated.set(`${copy}.json`, readFileSync(join(l10nDir, `${original}.json`), 'utf8'))
	translations[copy] = translations[original]
}
for (const [language, { translations: texts, pluralForm }] of Object.entries(translations)) {
	const body = JSON.stringify(texts, null, 4).replaceAll('\n', '\n    ')
	generated.set(`${language}.js`, `OC.L10N.register(\n    "${APP}",\n    ${body},\n    ${JSON.stringify(pluralForm)}\n);\n`)
}

for (const [name, content] of generated) {
	const file = join(l10nDir, name)
	const current = existsSync(file) ? readFileSync(file, 'utf8') : null
	if (current === content) {
		continue
	}
	if (checkOnly) {
		problems.push(`l10n/${name} is out of date: run npm run l10n`)
	} else {
		writeFileSync(file, content)
		console.log(`Wrote l10n/${name}`)
	}
}

if (problems.length > 0) {
	console.error(problems.join('\n'))
	process.exit(1)
}
console.log(`Translations complete: ${used.size} texts in ${LANGUAGES.join(', ')}`)
