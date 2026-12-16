import { describe, expect, it } from 'vitest'
import testdata from '../../../testdata/settings.json'
import { SETTING_DEFAULTS, settingsOf } from './settings.ts'

describe('settings', () => {
	it('has the defaults of the shared test data', () => {
		expect(SETTING_DEFAULTS).toEqual(testdata.defaults)
	})

	it('takes the values the user set, and the defaults for the others', () => {
		const settings = settingsOf(new Map([
			['confirmDelete', { key: 'confirmDelete', value: false, seq: 3 }],
			['futureSetting', { key: 'futureSetting', value: true, seq: 4 }],
		]))
		expect(settings).toEqual({ ...SETTING_DEFAULTS, confirmDelete: false })
	})
})
