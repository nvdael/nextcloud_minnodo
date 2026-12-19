<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import type { Task } from '../api/types.ts'

import { mdiBellOutline, mdiCalendarOutline, mdiNoteTextOutline, mdiPaperclip, mdiRepeat, mdiStar, mdiStarOutline, mdiWhiteBalanceSunny } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import NcAvatar from '@nextcloud/vue/components/NcAvatar'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import CategoryLabel from './CategoryLabel.vue'
import TaskMenu from './TaskMenu.vue'
import { useSyncStore } from '../store/sync.ts'
import { assignedLabel, assigneeText } from './assignee.ts'
import { dateLabel, isOverdue, reminderLabel } from './dates.ts'
import { dragged, endDrag, startDrag } from './drag.ts'
import { listName } from './listName.ts'

/**
 * One task in a list: tick it, star it, open it in the sidebar, use its menu, or drag it: to
 * another place in the list, to another list or to My Day in the navigation. With the setting Show
 * right-click menus, right-clicking it opens its menu where the pointer is. Under the title:
 * whether it is in My Day, its list in a smart list, whom it is assigned to, how many of its steps
 * are done, the due date, whether it repeats, whether it has files or a note, and its categories.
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
const reminderAt = computed(() => store.reminderAt(props.task.id))
const hasFiles = computed(() => store.hasAttachments(props.task.id))
const hasMeta = computed(() => (inMyDay.value && !props.hideMyDay) || listText.value !== null || props.task.assigneeId !== null || steps.value !== null
	|| props.task.dueDate !== null || reminderAt.value !== null || props.task.repeat !== null || hasFiles.value || props.task.note !== ''
	|| props.task.categories.length > 0)

/** Where the task was right-clicked, while its menu is open there. */
const contextAt = ref<{ x: number, y: number } | null>(null)

/**
 * Opens the task's menu where it was right-clicked, instead of the browser's, when the setting
 * Show right-click menus is on.
 *
 * @param event the right-click
 */
function openMenuAt(event: MouseEvent): void {
	if (store.settings.rightClickMenus) {
		event.preventDefault()
		contextAt.value = { x: event.clientX, y: event.clientY }
	}
}
</script>

<template>
	<li
		class="task"
		:data-task-id="task.id"
		:class="{ 'task--completed': completed, 'task--selected': selected, 'task--dragged': dragged?.id === task.id }"
		draggable="true"
		@dragstart="startDrag($event, { kind: 'task', id: task.id, listId: task.listId })"
		@dragend="endDrag"
		@contextmenu="openMenuAt">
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
				<span v-if="task.assigneeId !== null" class="task__label" :title="assignedLabel(task.assigneeId, store.userId, store.personName(task.assigneeId))">
					<NcAvatar
						:user="task.assigneeId"
						:displayName="store.personName(task.assigneeId)"
						:size="16"
						disableMenu
						disableTooltip
						hideStatus />
					{{ assigneeText(task.assigneeId, store.userId, store.personName(task.assigneeId)) }}
				</span>
				<span v-if="steps !== null" :title="t('minnodo', 'Steps')">
					{{ t('minnodo', '{done} of {total}', { done: steps.done, total: steps.total }) }}
				</span>
				<span v-if="task.dueDate !== null" class="task__due" :class="{ 'task__due--overdue': overdue }">
					<NcIconSvgWrapper :path="mdiCalendarOutline" :size="16" />
					{{ dateLabel(task.dueDate) }}
				</span>
				<span v-if="reminderAt !== null" class="task__label" :title="t('minnodo', 'Reminder')">
					<NcIconSvgWrapper :path="mdiBellOutline" :size="16" />
					{{ reminderLabel(reminderAt) }}
				</span>
				<NcIconSvgWrapper
					v-if="task.repeat !== null"
					:path="mdiRepeat"
					:size="16"
					:name="t('minnodo', 'Repeats')" />
				<NcIconSvgWrapper
					v-if="hasFiles"
					:path="mdiPaperclip"
					:size="16"
					:name="t('minnodo', 'Files attached')" />
				<NcIconSvgWrapper
					v-if="task.note !== ''"
					:path="mdiNoteTextOutline"
					:size="16"
					:name="t('minnodo', 'Note')" />
				<CategoryLabel v-for="name in task.categories" :key="name" :name="name" />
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
		<TaskMenu :task="task" @delete="emit('delete')" />
		<TaskMenu
			v-if="contextAt !== null"
			:key="`${contextAt.x},${contextAt.y}`"
			:task="task"
			:at="contextAt"
			@delete="emit('delete')"
			@close="contextAt = null" />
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
	flex-wrap: wrap;
	align-items: center;
	gap: var(--default-grid-baseline) calc(var(--default-grid-baseline) * 2);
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
