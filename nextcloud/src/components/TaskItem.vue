<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import type { Task } from '../api/types.ts'

import { mdiCalendarOutline, mdiDelete, mdiNoteTextOutline, mdiRepeat, mdiStar, mdiStarOutline, mdiWeatherSunnyOff, mdiWhiteBalanceSunny } from '@mdi/js'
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
import { dragged, endDrag, startDrag } from './drag.ts'
import { listName } from './listName.ts'

/**
 * One task in a list: tick it, star it, delete it, open it in the sidebar, or drag it: to another
 * place in the list, to another list or to My Day in the navigation. Under the title:
 * whether it is in My Day, its list in a smart list, how many of its steps are done, the due date,
 * whether it repeats and whether it has a note.
 */
const props = defineProps<{
	task: Task
	/** The address that opens the task in the sidebar. */
	to: RouteLocationRaw
	/** Whether the task is open in the sidebar. */
	selected?: boolean
	/** Whether to show the name of its list, in a smart list. */
	showList?: boolean
	/** Whether to leave out that it is in My Day, in My Day itself. */
	hideMyDay?: boolean
}>()

const emit = defineEmits<{
	delete: []
}>()

const store = useSyncStore()
const completed = computed(() => props.task.completedAt !== null)
const overdue = computed(() => props.task.dueDate !== null && !completed.value && isOverdue(props.task.dueDate))
const inMyDay = computed(() => store.isInMyDay(props.task.id))
const listText = computed(() => {
	const list = props.showList ? store.list(props.task.listId) : null
	return list === null ? null : listName(list).text
})
const steps = computed(() => store.stepCount(props.task.id))
const hasMeta = computed(() => (inMyDay.value && !props.hideMyDay) || listText.value !== null || steps.value !== null
	|| props.task.dueDate !== null || props.task.repeat !== null || props.task.note !== '')
</script>

<template>
	<li
		class="task"
		:class="{ 'task--completed': completed, 'task--selected': selected, 'task--dragged': dragged?.id === task.id }"
		draggable="true"
		@dragstart="startDrag($event, { kind: 'task', id: task.id, listId: task.listId })"
		@dragend="endDrag">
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
			<span v-if="hasMeta" class="task__meta">
				<span v-if="inMyDay && !hideMyDay" class="task__label">
					<NcIconSvgWrapper :path="mdiWhiteBalanceSunny" :size="16" />
					{{ t('minnodo', 'My Day') }}
				</span>
				<span v-if="listText !== null">{{ listText }}</span>
				<span v-if="steps !== null" :title="t('minnodo', 'Steps')">
					{{ t('minnodo', '{done} of {total}', { done: steps.done, total: steps.total }) }}
				</span>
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
			<NcActionButton v-if="inMyDay" closeAfterClick @click="store.removeFromMyDay(task.id)">
				<template #icon>
					<NcIconSvgWrapper :path="mdiWeatherSunnyOff" />
				</template>
				{{ t('minnodo', 'Remove from My Day') }}
			</NcActionButton>
			<NcActionButton v-else closeAfterClick @click="store.addToMyDay(task.id)">
				<template #icon>
					<NcIconSvgWrapper :path="mdiWhiteBalanceSunny" />
				</template>
				{{ t('minnodo', 'Add to My Day') }}
			</NcActionButton>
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
	position: relative;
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

.task--dragged {
	opacity: .5;
}

/* Where a dragged task would go: a line in the gap before or after this one. */
.task.drop-before::before,
.task.drop-after::after {
	position: absolute;
	inset-inline: 0;
	height: 2px;
	border-radius: 1px;
	background-color: var(--color-primary-element);
	content: '';
}

.task.drop-before::before {
	top: calc(var(--default-grid-baseline) / -2 - 1px);
}

.task.drop-after::after {
	bottom: calc(var(--default-grid-baseline) / -2 - 1px);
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

.task__label,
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
