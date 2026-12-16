<script setup lang="ts">
import { mdiPlus } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref, watch } from 'vue'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import StepItem from './StepItem.vue'
import { STEP_TITLE_LENGTH, STEPS_PER_TASK } from '../model/lists.ts'
import { useSyncStore } from '../store/sync.ts'
import { useReorder } from './drag.ts'

/**
 * The steps of a task, under its title in the sidebar, with a field to add the next one at the
 * bottom (docs/spec.md#steps). Enter adds the step and leaves the field ready for another. Steps
 * can be dragged to another place.
 */
const props = defineProps<{
	taskId: string
}>()

const store = useSyncStore()
const steps = computed(() => store.stepsOf(props.taskId))
const full = computed(() => steps.value.length >= STEPS_PER_TASK)
const newTitle = ref('')

const reorder = useReorder({
	kind: 'step',
	ids: () => steps.value.map((step) => step.id),
	enabled: () => true,
	move: (stepId, index) => store.moveStep(stepId, index),
})

// What was typed for one task is not added to another.
watch(() => props.taskId, () => {
	newTitle.value = ''
})

/**
 * Adds the typed step, unless the field is empty.
 */
function add(): void {
	const trimmed = newTitle.value.trim()
	if (trimmed !== '' && !full.value) {
		store.addStep(props.taskId, trimmed)
	}
	newTitle.value = ''
}
</script>

<template>
	<section class="steps" :aria-label="t('minnodo', 'Steps')">
		<ul v-if="steps.length > 0" class="steps__list" v-on="reorder.listeners">
			<StepItem
				v-for="(step, index) in steps"
				:key="step.id"
				:data-reorder-id="step.id"
				:class="reorder.lineAt(index)"
				:step="step" />
		</ul>
		<p v-if="full" class="steps__full">
			{{ t('minnodo', 'A task has at most {count} steps.', { count: STEPS_PER_TASK }) }}
		</p>
		<form v-else class="steps__add" @submit.prevent="add">
			<span aria-hidden="true" />
			<span class="steps__plus">
				<NcIconSvgWrapper :path="mdiPlus" />
			</span>
			<input
				v-model="newTitle"
				class="steps__input"
				type="text"
				:placeholder="steps.length === 0 ? t('minnodo', 'Add step') : t('minnodo', 'Next step')"
				:aria-label="steps.length === 0 ? t('minnodo', 'Add step') : t('minnodo', 'Next step')"
				:maxlength="STEP_TITLE_LENGTH"
				@keydown.esc.stop="newTitle = ''">
		</form>
	</section>
</template>

<style scoped>
/* One grid for the steps and the field below them, so the plus lines up with the checkboxes and
   the field with the titles. The first column holds the handles to drag the steps. */
.steps {
	display: grid;
	grid-template-columns: auto auto minmax(0, 1fr) auto;
	column-gap: var(--default-grid-baseline);
}

.steps__list,
.steps__add {
	display: grid;
	grid-template-columns: subgrid;
	grid-column: 1 / -1;
	align-items: center;
}

.steps__plus {
	display: flex;
	align-items: center;
	justify-content: center;
	color: var(--color-primary-element);
}

.steps .steps__input {
	grid-column: 3 / -1;
	width: 100%;
	margin: 0;
	border-color: transparent;
	background-color: transparent;
}

.steps .steps__input:hover {
	border-color: var(--color-border-maxcontrast);
}

.steps .steps__input:focus {
	border-color: var(--color-main-text);
	background-color: var(--color-main-background);
}

.steps__full {
	grid-column: 1 / -1;
	color: var(--color-text-maxcontrast);
	padding-inline-start: calc(var(--default-grid-baseline) * 2);
}
</style>
