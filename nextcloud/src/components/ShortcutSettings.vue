<script setup lang="ts">
import { t } from '@nextcloud/l10n'
import { generateUrl } from '@nextcloud/router'
import { SHORTCUTS, shortcutsDisabled } from './shortcuts.ts'

/**
 * The keyboard shortcuts in the settings (docs/spec.md#web-client), and where Nextcloud turns
 * them off: the user's settings under Appearance and accessibility, for all apps.
 */
const rows: { keys: string[], action: string }[] = [
	{ keys: [SHORTCUTS.newTask], action: t('minnodo', 'Add a task') },
	{ keys: [SHORTCUTS.newList], action: t('minnodo', 'New list') },
	{ keys: [SHORTCUTS.myDay], action: t('minnodo', 'Add to My Day or remove from it') },
	{ keys: [SHORTCUTS.complete], action: t('minnodo', 'Mark as completed or not completed') },
	{ keys: [SHORTCUTS.search], action: t('minnodo', 'Search') },
	{ keys: [SHORTCUTS.sync], action: t('minnodo', 'Sync now') },
	{ keys: ['↑', '↓'], action: t('minnodo', 'Previous or next task') },
	{ keys: ['Enter'], action: t('minnodo', 'Open the task') },
	{ keys: ['Esc'], action: t('minnodo', 'Close the task') },
]
const settingsUrl = generateUrl('/settings/user/theming')
</script>

<template>
	<div class="shortcut-settings">
		<dl class="shortcut-settings__list">
			<template v-for="row in rows" :key="row.action">
				<dt>
					<kbd v-for="key in row.keys" :key="key">{{ key.length === 1 ? key.toUpperCase() : key }}</kbd>
				</dt>
				<dd>{{ row.action }}</dd>
			</template>
		</dl>
		<p class="shortcut-settings__note">
			{{ t('minnodo', 'T and D act on the task that has the focus, or else on the task that is open.') }}
		</p>
		<p class="shortcut-settings__note">
			{{ shortcutsDisabled()
				? t('minnodo', 'Keyboard shortcuts are turned off in your personal settings:')
				: t('minnodo', 'Keyboard shortcuts can be turned off for all apps in your personal settings:') }}
			<a :href="settingsUrl" class="shortcut-settings__link">{{ t('minnodo', 'Appearance and accessibility') }}</a>
		</p>
	</div>
</template>

<style scoped>
.shortcut-settings__list {
	display: grid;
	grid-template-columns: max-content 1fr;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2) calc(var(--default-grid-baseline) * 4);
	margin: 0;
}

/* Nextcloud's own style gives dt and dd padding, and dt a fixed width. */
.shortcut-settings__list dt {
	display: flex;
	gap: var(--default-grid-baseline);
	width: auto;
	padding: 0;
}

.shortcut-settings__list dd {
	margin: 0;
	padding: 0;
}

.shortcut-settings__list kbd {
	min-width: calc(var(--default-grid-baseline) * 7);
	padding: 0 var(--default-grid-baseline);
	border: 1px solid var(--color-border-dark);
	border-radius: var(--border-radius);
	box-shadow: 0 1px 0 var(--color-border-dark);
	background-color: var(--color-background-hover);
	font-family: inherit;
	text-align: center;
}

.shortcut-settings__note {
	margin-top: calc(var(--default-grid-baseline) * 3);
	color: var(--color-text-maxcontrast);
}

.shortcut-settings__link {
	color: var(--color-primary-element);
	text-decoration: underline;
}
</style>
