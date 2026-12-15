<script setup lang="ts">
import type { Task } from '../api/types.ts'

import { mdiDelete, mdiStar, mdiStarOutline } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { useSyncStore } from '../store/sync.ts'

/**
 * One task in a list: tick it, star it, delete it.
 */
const props = defineProps<{
	task: Task
}>()

const emit = defineEmits<{
	delete: []
}>()

const store = useSyncStore()
const completed = computed(() => props.task.completedAt !== null)
</script>

<template>
	<li class="task" :class="{ 'task--completed': completed }">
		<NcCheckboxRadioSwitch
			class="task__check"
			:modelValue="completed"
			@update:modelValue="(value: boolean) => store.setCompleted(task.id, value)">
			<span class="hidden-visually">
				{{ completed ? t('minnodo', 'Mark as not completed') : t('minnodo', 'Mark as completed') }}
			</span>
		</NcCheckboxRadioSwitch>
		<span class="task__title">{{ task.title }}</span>
		<NcButton
			variant="tertiary"
			:aria-label="task.important ? t('minnodo', 'Remove importance') : t('minnodo', 'Mark as important')"
			:title="task.important ? t('minnodo', 'Remove importance') : t('minnodo', 'Mark as important')"
			@click="store.setImportant(task.id, !task.important)">
			<template #icon>
				<NcIconSvgWrapper :path="task.important ? mdiStar : mdiStarOutline" :class="{ 'task__star--on': task.important }" />
			</template>
		</NcButton>
		<NcActions>
			<NcActionButton closeAfterClick @click="emit('delete')">
				<template #icon>
					<NcIconSvgWrapper :path="mdiDelete" />
				</template>
				{{ t('minnodo', 'Delete task') }}
			</NcActionButton>
		</NcActions>
	</li>
</template>

<style scoped>
.task {
	display: flex;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2);
	min-height: var(--default-clickable-area);
	padding: 0 calc(var(--default-grid-baseline) * 2);
	border-radius: var(--border-radius-element, var(--border-radius-large));
	background-color: var(--color-main-background);
	box-shadow: 0 0 0 1px var(--color-border);
}

.task:hover {
	background-color: var(--color-background-hover);
}

.task__title {
	flex: 1 1 auto;
	min-width: 0;
	overflow-wrap: anywhere;
}

.task--completed .task__title {
	color: var(--color-text-maxcontrast);
	text-decoration: line-through;
}

.task__star--on {
	color: var(--color-primary-element);
}
</style>
