import { describe, expect, it } from 'vitest'
import testdata from '../../../testdata/search.json'
import { isFound, searchWords } from './search.ts'

describe('search', () => {
	it.each(testdata.cases)('finds “$title” with “$query”: $found', ({ query, title, note, steps, found }) => {
		expect(isFound({ title, note }, steps, searchWords(query))).toBe(found)
	})
})
