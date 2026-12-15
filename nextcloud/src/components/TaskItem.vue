<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import type { Task } from '../api/types.ts'

import { mdiCalendarOutline, mdiDelete, mdiNoteTextOutline, mdiRepeat, mdiStar, mdiStarOutline } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { useSyncStore } from '../store/sync.ts'
import { dateLabel, isOverdue } from './dates.ts'

/**
 * One task in a list: tick it, star it, delete it, or open it in the sidebar. Under the title:
 * the due date, and whether it has a note.
 */
const props = defineProps<{
	task: Task
	/** The address that opens the task in the sidebar. */
	to: RouteLocationRaw
	/** Whether the task is open in the sidebar. */
	selected?: boolean
}>()

const emit = defineEmits<{
	delete: []
}>()

const store = useSyncStore()
const completed = computed(() => props.task.completedAt !== null)
const overdue = computed(() => props.task.dueDate !== null && !completed.value && isOverdue(props.task.dueDate))
</script>

<template>
	<li class="task" :class="{ 'task--completed': completed, 'task--selected': selected }">
		<NcCheckboxRadioSwitch
			class="task__check"
			:modelValue="completed"
			@update:modelValue="(value: boolean) => store.setCompleted(task.id, value)">
			<span class="hidden-visually">
				{{ completed ? t('minnodo', 'Mark as not completed') : t('minnodo', 'Mark as completed') }}
			</span>
		</NcCheckboxRadioSwitch>
		<RouterLink class="task__main" :to="to" :aria-current="selected ? 'true' : undefined">
			<span class="task__title">{{ task.title }}</span>
			<span v-if="task.dueDate !== null || task.repeat !== null || task.note !== ''" class="task__meta">
				<span v-if="task.dueDate !== null" class="task__due" :class="{ 'task__due--overdue': overdue }">
					<NcIconSvgWrapper :path="mdiCalendarOutline" :size="16" />
					{{ dateLabel(task.dueDate) }}
				</span>
				<NcIconSvgWrapper
					v-if="task.repeat !== null"
					:path="mdiRepeat"
					:size="16"
					:name="t('minnodo', 'Repeats')" />
				<NcIconSvgWrapper
					v-if="task.note !== ''"
					:path="mdiNoteTextOutline"
					:size="16"
					:name="t('minnodo', 'Note')" />
			</span>
		</RouterLink>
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

.task--selected {
	background-color: var(--color-primary-element-light);
}

.task__main {
	display: flex;
	flex: 1 1 auto;
	flex-direction: column;
	justify-content: center;
	min-width: 0;
	min-height: var(--default-clickable-area);
	padding: var(--default-grid-baseline) 0;
	color: inherit;
}

.task__title {
	overflow-wrap: anywhere;
}

.task--completed .task__title {
	color: var(--color-text-maxcontrast);
	text-decoration: line-through;
}

.task__meta {
	display: flex;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2);
	color: var(--color-text-maxcontrast);
	font-size: var(--font-size-small, 13px);
}

.task__due {
	display: inline-flex;
	align-items: center;
	gap: var(--default-grid-baseline);
}

.task__due--overdue {
	color: var(--color-text-error, var(--color-error));
}

.task__star--on {
	color: var(--color-primary-element);
}
</style>
