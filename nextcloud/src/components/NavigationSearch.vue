<script setup lang="ts">
import { emit } from '@nextcloud/event-bus'
import { t } from '@nextcloud/l10n'
import { useIsMobile } from '@nextcloud/vue/composables/useIsMobile'
import { nextTick, ref, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import NcAppNavigationSearch from '@nextcloud/vue/components/NcAppNavigationSearch'
import { openNavigation, SHORTCUTS, useShortcut } from './shortcuts.ts'

/**
 * The search field at the top of the navigation (docs/spec.md#search). Typing shows the results at
 * their own address, which follows what is typed; emptying the field goes back to where the user
 * was. Opening anything else empties it. The key F goes to it.
 */
const route = useRoute()
const router = useRouter()
const isMobile = useIsMobile()

const searching = (): boolean => route.name === 'search' || route.name === 'search-task'
const query = ref(searching() && typeof route.query.q === 'string' ? route.query.q : '')
/** Where the user was before searching. */
let before: string | null = null

watch(query, (value) => {
	if (value.trim() === '') {
		if (searching()) {
			void router.push(before ?? '/')
		}
		return
	}
	if (searching()) {
		void router.replace({ name: route.name ?? 'search', params: route.params, query: { q: value } })
	} else {
		before = route.fullPath
		void router.push({ name: 'search', query: { q: value } })
	}
})

// Follow the address: Back and Forward, and leaving the results by opening a list.
watch(() => [route.name, route.query.q] as const, ([, q]) => {
	if (!searching()) {
		query.value = ''
	} else if (typeof q === 'string' && q !== query.value) {
		query.value = q
	}
})

const field = useTemplateRef<InstanceType<typeof NcAppNavigationSearch>>('field')

// F, as Ctrl+F in To Do; Ctrl+F itself stays Nextcloud's, for its own search.
useShortcut(SHORTCUTS.search, async () => {
	openNavigation()
	await nextTick()
	field.value?.$el.querySelector('input')?.focus()
})

/**
 * On a phone, closes the navigation, which covers the results.
 */
function showResults(): void {
	if (isMobile.value) {
		emit('toggle-navigation', { open: false })
	}
}
</script>

<template>
	<NcAppNavigationSearch
		ref="field"
		v-model="query"
		:label="t('minnodo', 'Search')"
		@keydown.enter="showResults" />
</template>
