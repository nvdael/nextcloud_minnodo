import { recommended } from '@nextcloud/eslint-config'

export default [
	// Besides what .gitignore leaves out: the generated translations and the PHP tools.
	{
		ignores: ['l10n/', 'vendor-bin/'],
	},
	...recommended,
	{
		// Command-line scripts report on the console.
		files: ['scripts/**'],
		rules: {
			'no-console': 'off',
		},
	},
]
