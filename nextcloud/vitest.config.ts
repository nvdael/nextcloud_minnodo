import { defineConfig } from 'vitest/config'

// Separate from vite.config.ts: the tests cover the rules in src/model/, which need none of the
// plugins that build the app for Nextcloud.
export default defineConfig({
	test: {
		include: ['src/**/*.test.ts'],
	},
})
