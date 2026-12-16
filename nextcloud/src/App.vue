<script setup lang="ts">
import { getCapabilities } from '@nextcloud/capabilities'
import { showError } from '@nextcloud/dialogs'
import { t } from '@nextcloud/l10n'
import { onBeforeUnmount, onMounted } from 'vue'
import { RouterView } from 'vue-router'
import NcAppContent from '@nextcloud/vue/components/NcAppContent'
import NcContent from '@nextcloud/vue/components/NcContent'
import ListNavigation from './components/ListNavigation.vue'
import { useTaskShortcuts } from './components/shortcuts.ts'
import { useSyncStore } from './store/sync.ts'

const store = useSyncStore()
useTaskShortcuts()

store.onProblem((problem) => {
	showError(problem === 'rejected'
		? t('minnodo', 'A change could not be saved.')
		: t('minnodo', 'No connection to the server. Changes will be sent once it is back.'))
})

// Sync every few seconds while the tab is visible, and at once when it becomes visible again
// (docs/sync.md#when-clients-sync).
const minnodo = (getCapabilities() as { minnodo?: { pollInterval?: number } }).minnodo
const interval = (minnodo?.pollInterval ?? 5) * 1000
let timer: ReturnType<typeof setInterval> | undefined

/**
 * Syncs when the tab is visible, and moves My Day to the next day after midnight.
 */
function syncIfVisible(): void {
	if (document.visibilityState === 'visible') {
		store.refreshDay()
		void store.sync()
	}
}

onMounted(() => {
	void store.pull()
	timer = setInterval(syncIfVisible, interval)
	document.addEventListener('visibilitychange', syncIfVisible)
	// A deletion that could still be undone goes now, if the browser lets it.
	window.addEventListener('pagehide', store.sendHeld)
})

onBeforeUnmount(() => {
	clearInterval(timer)
	document.removeEventListener('visibilitychange', syncIfVisible)
	window.removeEventListener('pagehide', store.sendHeld)
})
</script>

<template>
	<NcContent appName="minnodo">
		<ListNavigation />
		<NcAppContent>
			<RouterView />
		</NcAppContent>
		<RouterView name="sidebar" />
	</NcContent>
</template>
