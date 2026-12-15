<script setup lang="ts">
import { t } from '@nextcloud/l10n'
import NcDialog from '@nextcloud/vue/components/NcDialog'

/**
 * Asks before something is deleted (the setting Confirm before deleting, on by default).
 */
defineProps<{
	/** The dialog's heading. */
	name: string
	/** What will happen. */
	message: string
	/** The label of the button that goes ahead. */
	confirmLabel: string
}>()

const emit = defineEmits<{
	confirm: []
	close: []
}>()

/**
 * Tells the parent how the dialog was closed.
 *
 * @param result what the clicked button returned; nothing when the dialog was dismissed
 */
function closing(result?: unknown): void {
	if (result === 'confirm') {
		emit('confirm')
	}
	emit('close')
}
</script>

<template>
	<NcDialog
		:name="name"
		:message="message"
		:buttons="[
			{ label: t('minnodo', 'Cancel'), callback: () => 'cancel' },
			{ label: confirmLabel, variant: 'error', callback: () => 'confirm' },
		]"
		@closing="closing" />
</template>
