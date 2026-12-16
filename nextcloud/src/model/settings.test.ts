import { describe, expect, it } from 'vitest'
import testdata from '../../../testdata/settings.json'
import { SETTING_DEFAULTS, settingsOf, SORT_ORDERS } from './settings.ts'

describe('settings', () => {
	it('has the defaults and the sort orders of the shared test data', () => {
		expect(SETTING_DEFAULTS).toEqual(testdata.defaults)
		expect(SORT_ORDERS).toEqual(testdata.sortOrders)
	})

	it('takes the values the user set, and the defaults for the others', () => {
		const settings = settingsOf(new Map([
			['confirmDelete', { key: 'confirmDelete', value: false, seq: 3 }],
			['futureSetting', { key: 'futureSetting', value: true, seq: 4 }],
		]))
		expect(settings).toEqual({ ...SETTING_DEFAULTS, confirmDelete: false })
	})

	it('takes only sort orders the smart list offers, and values of the right kind', () => {
		const settings = settingsOf(new Map([
			['myDaySortBy', { key: 'myDaySortBy', value: 'title', seq: 1 }],
			['importantSortBy', { key: 'importantSortBy', value: 'importance', seq: 2 }],
			['allSortBy', { key: 'allSortBy', value: true, seq: 3 }],
			['addToTop', { key: 'addToTop', value: 'yes', seq: 4 }],
		]))
		expect(settings).toEqual({ ...SETTING_DEFAULTS, myDaySortBy: 'title' })
	})
})
