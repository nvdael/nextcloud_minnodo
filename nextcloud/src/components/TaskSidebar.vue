<script setup lang="ts">
import type { Repeat } from '../api/types.ts'

import { mdiAccountRemoveOutline, mdiBellOffOutline, mdiCalendarRemove, mdiDelete, mdiRepeatOff, mdiStar, mdiStarOutline, mdiWeatherSunnyOff, mdiWhiteBalanceSunny } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcAppSidebar from '@nextcloud/vue/components/NcAppSidebar'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcTextArea from '@nextcloud/vue/components/NcTextArea'
import AssignMenu from './AssignMenu.vue'
import AttachmentList from './AttachmentList.vue'
import CategoryLabel from './CategoryLabel.vue'
import CategoryMenu from './CategoryMenu.vue'
import ConfirmDialog from './ConfirmDialog.vue'
import DueDateMenu from './DueDateMenu.vue'
import ReminderMenu from './ReminderMenu.vue'
import RepeatMenu from './RepeatMenu.vue'
import StepList from './StepList.vue'
import { NOTE_LENGTH } from '../model/lists.ts'
import { useSyncStore } from '../store/sync.ts'
import { addFiles } from './attachments.ts'
import { dateLabel, isOverdue, momentLabel, reminderLabel } from './dates.ts'
import { deleteTaskWithUndo } from './deleteTask.ts'
import { listName } from './listName.ts'
import { repeatLabel } from './repeat.ts'
import { useShortcut } from './shortcuts.ts'

/**
 * The task on the right: all its fields, opened by clicking a task (docs/spec.md#web-client).
 * Escape closes it. Files dropped onto it are added to the task.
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
/** Whether the task's list is shared: then the task can be assigned, and shows who did what. */
const shared = computed(() => task.value !== null && store.isShared(task.value.listId))

const title = ref('')
const editingTitle = ref(false)
const note = ref('')
const deleting = ref(false)
/** Whether files are being dragged over the task. */
const dropping = ref(false)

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
 * Closes the sidebar, back to the list it was opened from: the address without the task, with
 * what was searched for, if anything.
 */
function close(): void {
	void router.push({ path: route.path.replace(/\/tasks\/[^/]+$/, '') || '/', query: route.query })
}

useShortcut('Escape', close)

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
 * Sets the user's reminder.
 *
 * @param reminderAt the moment in ISO 8601, or null to remove it
 */
function setReminder(reminderAt: string | null): void {
	if (task.value !== null) {
		store.setReminder(task.value.id, reminderAt)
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
		deleteTaskWithUndo(taskId)
	}
}

/**
 * Whether a drag carries files from the computer, rather than a step being moved.
 *
 * @param event the drag
 */
function carriesFiles(event: DragEvent): boolean {
	return event.dataTransfer?.types.includes('Files') ?? false
}

/**
 * Lets files be dropped onto the task.
 *
 * @param event the drag over the task
 */
function dragOver(event: DragEvent): void {
	if (carriesFiles(event) && event.dataTransfer !== null) {
		event.preventDefault()
		event.dataTransfer.dropEffect = 'copy'
		dropping.value = true
	}
}

/**
 * Stops showing where files go when the drag leaves the task.
 *
 * @param event the drag leaving an element of the task
 */
function dragLeave(event: DragEvent): void {
	const to = event.relatedTarget
	if (!(to instanceof Node) || !(event.currentTarget as HTMLElement).contains(to)) {
		dropping.value = false
	}
}

/**
 * Adds the dropped files to the task.
 *
 * @param event the drop
 */
function drop(event: DragEvent): void {
	dropping.value = false
	if (task.value !== null && carriesFiles(event)) {
		event.preventDefault()
		void addFiles(store, task.value.id, Array.from(event.dataTransfer?.files ?? []))
	}
}

const dueText = computed(() => {
	const due = task.value?.dueDate
	return due ? t('minnodo', 'Due {date}', { date: dateLabel(due) }, undefined, { escape: false, sanitize: false }) : t('minnodo', 'Add due date')
})
const reminderAt = computed(() => task.value === null ? null : store.reminderAt(task.value.id))
const reminderText = computed(() => reminderAt.value === null
	? t('minnodo', 'Remind me')
	: t('minnodo', 'Remind me: {when}', { when: reminderLabel(reminderAt.value) }, undefined, { escape: false, sanitize: false }))
const repeatText = computed(() => task.value?.repeat ? repeatLabel(task.value.repeat) : t('minnodo', 'Repeat'))
const createdText = computed(() => {
	if (task.value === null) {
		return ''
	}
	const date = momentLabel(task.value.createdAt)
	return byWhom(task.value.createdBy)
		? t('minnodo', 'Created by {name} on {date}', { name: store.personName(task.value.createdBy), date }, undefined, { escape: false, sanitize: false })
		: t('minnodo', 'Created on {date}', { date }, undefined, { escape: false, sanitize: false })
})
const completedText = computed(() => {
	if (!task.value?.completedAt) {
		return ''
	}
	const date = momentLabel(task.value.completedAt)
	const by = task.value.completedBy
	return by !== null && byWhom(by)
		? t('minnodo', 'Completed by {name} on {date}', { name: store.personName(by), date }, undefined, { escape: false, sanitize: false })
		: t('minnodo', 'Completed on {date}', { date }, undefined, { escape: false, sanitize: false })
})

/**
 * Whether to say who did something: in a shared list, or when someone else did it, as in a list
 * that is no longer shared.
 *
 * @param userId who did it
 */
function byWhom(userId: string): boolean {
	return shared.value || userId !== store.userId
}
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

		<div
			class="task-details"
			:class="{ 'task-details--dropping': dropping }"
			@dragover="dragOver"
			@dragleave="dragLeave"
			@drop="drop">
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
				<ReminderMenu
					:reminderAt="reminderAt"
					:label="reminderText"
					showLabel
					@change="setReminder" />
				<NcButton
					v-if="reminderAt !== null"
					variant="tertiary"
					:aria-label="t('minnodo', 'Remove reminder')"
					:title="t('minnodo', 'Remove reminder')"
					@click="setReminder(null)">
					<template #icon>
						<NcIconSvgWrapper :path="mdiBellOffOutline" />
					</template>
				</NcButton>
			</div>

			<div class="task-details__row">
				<DueDateMenu
					:dueDate="task.dueDate"
					:label="dueText"
					showLabel
					:overdue="task.dueDate !== null && !completed && isOverdue(task.dueDate)"
					@change="setDue" />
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
				<RepeatMenu
					:repeat="task.repeat"
					:dueDate="task.dueDate"
					:label="repeatText"
					showLabel
					@change="setRepeat" />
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

			<div v-if="shared || task.assigneeId !== null" class="task-details__row">
				<AssignMenu :task="task" />
				<NcButton
					v-if="task.assigneeId !== null"
					variant="tertiary"
					:aria-label="t('minnodo', 'Remove assignment')"
					:title="t('minnodo', 'Remove assignment')"
					@click="store.setAssignee(task.id, null)">
					<template #icon>
						<NcIconSvgWrapper :path="mdiAccountRemoveOutline" />
					</template>
				</NcButton>
			</div>

			<div class="task-details__row task-details__categories">
				<CategoryMenu :task="task" />
				<CategoryLabel
					v-for="name in task.categories"
					:key="name"
					:name="name"
					removable
					@remove="store.setTaskCategory(task.id, name, false)" />
			</div>

			<AttachmentList :taskId="task.id" />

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

/* Files dragged over the task: they are added when dropped. */
.task-details--dropping {
	outline: 2px dashed var(--color-primary-element);
	outline-offset: calc(var(--default-grid-baseline) * -1);
	border-radius: var(--border-radius-large);
	background-color: var(--color-primary-element-light);
}

.task-details__row {
	display: flex;
	align-items: center;
	gap: var(--default-grid-baseline);
}

.task-details__categories {
	flex-wrap: wrap;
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
