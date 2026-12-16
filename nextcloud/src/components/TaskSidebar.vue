<script setup lang="ts">
import type { Repeat } from '../api/types.ts'

import { mdiCalendarArrowRight, mdiCalendarEdit, mdiCalendarMonth, mdiCalendarOutline, mdiCalendarRemove, mdiCalendarStar, mdiCalendarToday, mdiCalendarWeek, mdiCalendarWeekBegin, mdiDelete, mdiRepeat, mdiRepeatOff, mdiStar, mdiStarOutline, mdiWeatherSunnyOff, mdiWhiteBalanceSunny } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActionInput from '@nextcloud/vue/components/NcActionInput'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcAppSidebar from '@nextcloud/vue/components/NcAppSidebar'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcTextArea from '@nextcloud/vue/components/NcTextArea'
import ConfirmDialog from './ConfirmDialog.vue'
import RepeatDialog from './RepeatDialog.vue'
import StepList from './StepList.vue'
import { addDays, dateOf, nextMonday, today, toLocalDate } from '../model/dates.ts'
import { NOTE_LENGTH } from '../model/lists.ts'
import { useSyncStore } from '../store/sync.ts'
import { dateLabel, isOverdue, momentLabel } from './dates.ts'
import { listName } from './listName.ts'
import { repeatLabel, WORKDAYS } from './repeat.ts'

/**
 * The task on the right: all its fields, opened by clicking a task (docs/spec.md#web-client).
 */
const props = defineProps<{
	taskId: string
}>()

const store = useSyncStore()
const router = useRouter()
const route = useRoute()

const task = computed(() => store.task(props.taskId))
const list = computed(() => task.value === null ? null : store.list(task.value.listId))
const completed = computed(() => (task.value?.completedAt ?? null) !== null)

const title = ref('')
const editingTitle = ref(false)
const note = ref('')
const deleting = ref(false)
const customRepeat = ref(false)

// Show the task's own values when another task opens, or when they change elsewhere.
watch(() => task.value?.title, (value) => {
	if (!editingTitle.value) {
		title.value = value ?? ''
	}
}, { immediate: true })
watch(() => [props.taskId, task.value?.note] as const, ([taskId, value], old) => {
	if (old !== undefined && taskId !== old[0] && note.value !== (old[1] ?? '')) {
		// Another task opened before the note lost focus: keep what was typed.
		store.setNote(old[0], note.value)
	}
	if (old === undefined || taskId !== old[0] || note.value === (old[1] ?? '')) {
		note.value = value ?? ''
	}
}, { immediate: true })

onBeforeUnmount(saveNote)

// A task that is gone, or was never there, closes the sidebar.
watch([() => store.loaded, task], ([loaded, current]) => {
	if (loaded && current === null) {
		close()
	}
}, { immediate: true })

/**
 * Closes the sidebar, back to the list it was opened from: the address without the task.
 */
function close(): void {
	void router.push(route.path.replace(/\/tasks\/[^/]+$/, '') || '/')
}

/**
 * Saves the title, unless it is empty.
 */
function saveTitle(): void {
	const trimmed = title.value.trim()
	if (task.value === null) {
		return
	}
	if (trimmed === '' || trimmed === task.value.title) {
		title.value = task.value.title
		return
	}
	store.renameTask(task.value.id, trimmed)
}

/**
 * Saves the note, if it changed.
 */
function saveNote(): void {
	if (task.value !== null && note.value !== task.value.note) {
		store.setNote(task.value.id, note.value)
	}
}

/**
 * Sets the due date.
 *
 * @param date the date, or null to remove it
 */
function setDue(date: string | null): void {
	if (task.value !== null) {
		store.setDueDate(task.value.id, date)
	}
}

/**
 * Sets or removes the repeat.
 *
 * @param repeat the rule, or null to stop repeating
 */
function setRepeat(repeat: Repeat | null): void {
	if (task.value !== null) {
		store.setRepeat(task.value.id, repeat)
	}
}

/**
 * Sets the due date picked in the calendar.
 *
 * @param value the date picked, as midnight in the browser's time zone
 */
function pickDue(value: Date | null): void {
	if (value instanceof Date && !Number.isNaN(value.getTime())) {
		setDue(dateOf(value))
	}
}

/**
 * Deletes the task, after asking when the setting Confirm before deleting is on.
 */
function askToDelete(): void {
	if (store.settings.confirmDelete) {
		deleting.value = true
	} else {
		confirmDelete()
	}
}

/**
 * Deletes the task and closes the sidebar.
 */
function confirmDelete(): void {
	if (task.value !== null) {
		const taskId = task.value.id
		close()
		store.deleteTask(taskId)
	}
}

const dueText = computed(() => {
	const due = task.value?.dueDate
	return due ? t('minnodo', 'Due {date}', { date: dateLabel(due) }, undefined, { escape: false, sanitize: false }) : t('minnodo', 'Add due date')
})
const repeatText = computed(() => task.value?.repeat ? repeatLabel(task.value.repeat) : t('minnodo', 'Repeat'))
const createdText = computed(() => task.value === null
	? ''
	: t('minnodo', 'Created on {date}', { date: momentLabel(task.value.createdAt) }, undefined, { escape: false, sanitize: false }))
const completedText = computed(() => task.value?.completedAt
	? t('minnodo', 'Completed on {date}', { date: momentLabel(task.value.completedAt) }, undefined, { escape: false, sanitize: false })
	: '')
</script>

<template>
	<NcAppSidebar
		v-if="task !== null"
		v-model:name="title"
		v-model:nameEditable="editingTitle"
		:class="{ 'task-sidebar--completed': completed }"
		:namePlaceholder="t('minnodo', 'Title')"
		:subname="list === null ? '' : listName(list).text"
		@submitName="saveTitle"
		@dismissEditing="title = task.title"
		@close="close">
		<template #tertiary-actions>
			<NcCheckboxRadioSwitch
				:modelValue="completed"
				@update:modelValue="(value: boolean) => task && store.setCompleted(task.id, value)">
				<span class="hidden-visually">
					{{ completed ? t('minnodo', 'Mark as not completed') : t('minnodo', 'Mark as completed') }}
				</span>
			</NcCheckboxRadioSwitch>
		</template>
		<!-- On its own here, so NcActions shows it as a button right of the title, as in To Do.
			The sidebar's own star would take the place of the checkbox. -->
		<template #secondary-actions>
			<NcActionButton @click="store.setImportant(task.id, !task.important)">
				<template #icon>
					<NcIconSvgWrapper :path="task.important ? mdiStar : mdiStarOutline" :class="{ 'task-details__star--on': task.important }" />
				</template>
				{{ task.important ? t('minnodo', 'Remove importance') : t('minnodo', 'Mark as important') }}
			</NcActionButton>
		</template>

		<div class="task-details">
			<StepList :taskId="task.id" />

			<div class="task-details__row">
				<NcButton v-if="!store.isInMyDay(task.id)" variant="tertiary" @click="store.addToMyDay(task.id)">
					<template #icon>
						<NcIconSvgWrapper :path="mdiWhiteBalanceSunny" />
					</template>
					{{ t('minnodo', 'Add to My Day') }}
				</NcButton>
				<template v-else>
					<span class="task-details__my-day">
						<span class="task-details__icon">
							<NcIconSvgWrapper :path="mdiWhiteBalanceSunny" />
						</span>
						{{ t('minnodo', 'Added to My Day') }}
					</span>
					<NcButton
						variant="tertiary"
						:aria-label="t('minnodo', 'Remove from My Day')"
						:title="t('minnodo', 'Remove from My Day')"
						@click="store.removeFromMyDay(task.id)">
						<template #icon>
							<NcIconSvgWrapper :path="mdiWeatherSunnyOff" />
						</template>
					</NcButton>
				</template>
			</div>

			<div class="task-details__row">
				<NcActions
					:menuName="dueText"
					forceName
					variant="tertiary"
					:class="{ 'task-details__overdue': task.dueDate !== null && !completed && isOverdue(task.dueDate) }">
					<template #icon>
						<NcIconSvgWrapper :path="mdiCalendarOutline" />
					</template>
					<NcActionButton closeAfterClick @click="setDue(today())">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarToday" />
						</template>
						{{ t('minnodo', 'Today') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="setDue(addDays(today(), 1))">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarArrowRight" />
						</template>
						{{ t('minnodo', 'Tomorrow') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="setDue(nextMonday(today()))">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarWeek" />
						</template>
						{{ t('minnodo', 'Next week') }}
					</NcActionButton>
					<NcActionInput
						type="date"
						isNativePicker
						:label="t('minnodo', 'Pick a date')"
						:modelValue="task.dueDate === null ? undefined : toLocalDate(task.dueDate)"
						@update:modelValue="pickDue">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarOutline" />
						</template>
					</NcActionInput>
				</NcActions>
				<NcButton
					v-if="task.dueDate !== null"
					variant="tertiary"
					:aria-label="t('minnodo', 'Remove due date')"
					:title="t('minnodo', 'Remove due date')"
					@click="setDue(null)">
					<template #icon>
						<NcIconSvgWrapper :path="mdiCalendarRemove" />
					</template>
				</NcButton>
			</div>

			<div class="task-details__row">
				<NcActions :menuName="repeatText" forceName variant="tertiary">
					<template #icon>
						<NcIconSvgWrapper :path="mdiRepeat" />
					</template>
					<NcActionButton closeAfterClick @click="setRepeat({ frequency: 'daily', interval: 1 })">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarToday" />
						</template>
						{{ t('minnodo', 'Daily') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="setRepeat({ frequency: 'weekly', interval: 1, weekdays: [...WORKDAYS] })">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarWeekBegin" />
						</template>
						{{ t('minnodo', 'Weekdays') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="setRepeat({ frequency: 'weekly', interval: 1 })">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarWeek" />
						</template>
						{{ t('minnodo', 'Weekly') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="setRepeat({ frequency: 'monthly', interval: 1 })">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarMonth" />
						</template>
						{{ t('minnodo', 'Monthly') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="setRepeat({ frequency: 'yearly', interval: 1 })">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarStar" />
						</template>
						{{ t('minnodo', 'Yearly') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="customRepeat = true">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarEdit" />
						</template>
						{{ t('minnodo', 'Custom') }}
					</NcActionButton>
				</NcActions>
				<NcButton
					v-if="task.repeat !== null"
					variant="tertiary"
					:aria-label="t('minnodo', 'Stop repeating')"
					:title="t('minnodo', 'Stop repeating')"
					@click="setRepeat(null)">
					<template #icon>
						<NcIconSvgWrapper :path="mdiRepeatOff" />
					</template>
				</NcButton>
			</div>

			<NcTextArea
				v-model="note"
				class="task-details__note"
				:label="t('minnodo', 'Note')"
				:maxlength="NOTE_LENGTH"
				resize="vertical"
				@blur="saveNote" />

			<div class="task-details__footer">
				<div class="task-details__dates">
					<span>{{ createdText }}</span>
					<span v-if="completedText">{{ completedText }}</span>
				</div>
				<NcButton
					variant="tertiary"
					:aria-label="t('minnodo', 'Delete task')"
					:title="t('minnodo', 'Delete task')"
					@click="askToDelete">
					<template #icon>
						<NcIconSvgWrapper :path="mdiDelete" />
					</template>
				</NcButton>
			</div>
		</div>

		<RepeatDialog
			v-if="customRepeat"
			:value="task.repeat"
			:dueDate="task.dueDate"
			@save="setRepeat"
			@close="customRepeat = false" />
		<ConfirmDialog
			v-if="deleting"
			:name="t('minnodo', 'Delete task')"
			:message="t('minnodo', '“{title}” will be permanently deleted.', { title: task.title }, undefined, { escape: false, sanitize: false })"
			:confirmLabel="t('minnodo', 'Delete task')"
			@confirm="confirmDelete"
			@close="deleting = false" />
	</NcAppSidebar>
</template>

<style scoped>
.task-details {
	display: flex;
	flex-direction: column;
	gap: calc(var(--default-grid-baseline) * 3);
	padding: calc(var(--default-grid-baseline) * 2);
	min-height: 100%;
}

.task-details__row {
	display: flex;
	align-items: center;
	gap: var(--default-grid-baseline);
}

.task-details__my-day {
	display: flex;
	align-items: center;
	min-height: var(--default-clickable-area);
	padding-inline-end: calc(var(--default-grid-baseline) * 3);
	color: var(--color-primary-element);
	font-weight: bold;
}

.task-details__icon {
	display: flex;
	align-items: center;
	justify-content: center;
	width: var(--default-clickable-area);
}

.task-details__star--on {
	color: var(--color-primary-element);
}

.task-details__overdue :deep(.button-vue) {
	color: var(--color-text-error, var(--color-error));
}

.task-sidebar--completed :deep(.app-sidebar-header__mainname) {
	text-decoration: line-through;
	color: var(--color-text-maxcontrast);
}

.task-details__note :deep(textarea) {
	min-height: 160px;
}

.task-details__footer {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: calc(var(--default-grid-baseline) * 2);
	margin-top: auto;
	color: var(--color-text-maxcontrast);
}

.task-details__dates {
	display: flex;
	flex-direction: column;
}
</style>
