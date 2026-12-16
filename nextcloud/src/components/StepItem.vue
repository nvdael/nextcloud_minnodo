<script setup lang="ts">
import type { Step } from '../api/types.ts'

import { mdiArrowUpBoldBoxOutline, mdiDelete } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { ref, watch } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import ConfirmDialog from './ConfirmDialog.vue'
import { STEP_TITLE_LENGTH } from '../model/lists.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * One step of a task in the sidebar: tick it, change its title in place, or use its menu to
 * promote it to a task or delete it (docs/spec.md#steps).
 */
const props = defineProps<{
	step: Step
}>()

const store = useSyncStore()
const title = ref(props.step.title)
const editing = ref(false)
const deleting = ref(false)

// Show the step's own title when it changes elsewhere, unless the user is typing.
watch(() => props.step.title, (value) => {
	if (!editing.value) {
		title.value = value
	}
})

/**
 * Saves the title when it lost focus, unless it is empty.
 */
function save(): void {
	editing.value = false
	const trimmed = title.value.trim()
	if (trimmed === '' || trimmed === props.step.title) {
		title.value = props.step.title
		return
	}
	store.renameStep(props.step.id, trimmed)
}

/**
 * Deletes the step, after asking when the setting Confirm before deleting is on.
 */
function askToDelete(): void {
	if (store.settings.confirmDelete) {
		deleting.value = true
	} else {
		store.deleteStep(props.step.id)
	}
}

/**
 * Puts the title back as it was and stops editing.
 *
 * @param event the key press
 */
function cancel(event: KeyboardEvent): void {
	title.value = props.step.title
	;(event.target as HTMLInputElement).blur()
}
</script>

<template>
	<li class="step" :class="{ 'step--done': step.done }">
		<NcCheckboxRadioSwitch
			:modelValue="step.done"
			@update:modelValue="(value: boolean) => store.setStepDone(step.id, value)">
			<span class="hidden-visually">
				{{ step.done ? t('minnodo', 'Mark as not completed') : t('minnodo', 'Mark as completed') }}
			</span>
		</NcCheckboxRadioSwitch>
		<input
			v-model="title"
			class="step__title"
			type="text"
			:aria-label="t('minnodo', 'Step')"
			:maxlength="STEP_TITLE_LENGTH"
			@focus="editing = true"
			@blur="save"
			@keydown.enter.prevent="($event.target as HTMLInputElement).blur()"
			@keydown.esc.stop="cancel">
		<NcActions class="step__actions">
			<NcActionButton closeAfterClick @click="store.promoteStep(step.id)">
				<template #icon>
					<NcIconSvgWrapper :path="mdiArrowUpBoldBoxOutline" />
				</template>
				{{ t('minnodo', 'Promote to task') }}
			</NcActionButton>
			<NcActionButton closeAfterClick @click="askToDelete">
				<template #icon>
					<NcIconSvgWrapper :path="mdiDelete" />
				</template>
				{{ t('minnodo', 'Delete step') }}
			</NcActionButton>
		</NcActions>
		<ConfirmDialog
			v-if="deleting"
			:name="t('minnodo', 'Delete step')"
			:message="t('minnodo', '“{title}” will be permanently deleted.', { title: step.title }, undefined, { escape: false, sanitize: false })"
			:confirmLabel="t('minnodo', 'Delete step')"
			@confirm="store.deleteStep(step.id)"
			@close="deleting = false" />
	</li>
</template>

<style scoped>
/* A row of the grid of StepList: checkbox, title, menu. */
.step {
	display: grid;
	grid-template-columns: subgrid;
	grid-column: 1 / -1;
	align-items: center;
}

.step .step__title {
	width: 100%;
	margin: 0;
	border-color: transparent;
	background-color: transparent;
}

.step .step__title:hover {
	border-color: var(--color-border-maxcontrast);
}

.step .step__title:focus {
	border-color: var(--color-main-text);
	background-color: var(--color-main-background);
}

.step--done .step__title:not(:focus) {
	color: var(--color-text-maxcontrast);
	text-decoration: line-through;
}

/* With a mouse, the menu shows on the step under it, as in Nextcloud's own lists. */
@media (hover: hover) {
	.step:not(:hover, :focus-within) .step__actions {
		opacity: 0;
	}
}
</style>
