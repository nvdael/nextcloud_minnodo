<script setup lang="ts">
import type { Repeat } from '../api/types.ts'
import type { NewTaskExtras } from '../store/sync.ts'

import { t } from '@nextcloud/l10n'
import { ref, useTemplateRef } from 'vue'
import NcTextField from '@nextcloud/vue/components/NcTextField'
import DueDateMenu from './DueDateMenu.vue'
import ReminderMenu from './ReminderMenu.vue'
import RepeatMenu from './RepeatMenu.vue'
import { TASK_TITLE_LENGTH } from '../model/lists.ts'
import { dateLabel, reminderLabel } from './dates.ts'
import { repeatLabel } from './repeat.ts'
import { SHORTCUTS, useShortcut } from './shortcuts.ts'

/**
 * The bar to add a task: type a title and press Enter. Its buttons set a due date, a reminder and
 * a repeat before the task is added; they start empty again for the next task (docs/spec.md#adding-a-task).
 * The key N goes to it.
 */
const emit = defineEmits<{
	add: [title: string, extras: NewTaskExtras]
}>()

const title = ref('')
const dueDate = ref<string | null>(null)
const reminderAt = ref<string | null>(null)
const repeat = ref<Repeat | null>(null)
const field = useTemplateRef<InstanceType<typeof NcTextField>>('field')

useShortcut(SHORTCUTS.newTask, () => field.value?.focus())

/**
 * Adds the task typed, unless the title is empty.
 */
function add(): void {
	const trimmed = title.value.trim()
	if (trimmed === '') {
		return
	}
	const extras: NewTaskExtras = {}
	if (dueDate.value !== null) {
		extras.dueDate = dueDate.value
	}
	if (reminderAt.value !== null) {
		extras.reminderAt = reminderAt.value
	}
	if (repeat.value !== null) {
		extras.repeat = repeat.value
	}
	emit('add', trimmed, extras)
	title.value = ''
	dueDate.value = null
	reminderAt.value = null
	repeat.value = null
}
</script>

<template>
	<form class="add-task" @submit.prevent="add">
		<NcTextField
			ref="field"
			v-model="title"
			class="add-task__title"
			:label="t('minnodo', 'Add a task')"
			:maxlength="TASK_TITLE_LENGTH" />
		<DueDateMenu
			:dueDate="dueDate"
			:label="dueDate === null ? t('minnodo', 'Add due date') : t('minnodo', 'Due {date}', { date: dateLabel(dueDate) }, undefined, { escape: false, sanitize: false })"
			:showLabel="dueDate !== null"
			removable
			@change="(value) => dueDate = value" />
		<ReminderMenu
			:reminderAt="reminderAt"
			:label="reminderAt === null ? t('minnodo', 'Remind me') : t('minnodo', 'Remind me: {when}', { when: reminderLabel(reminderAt) }, undefined, { escape: false, sanitize: false })"
			:showLabel="reminderAt !== null"
			removable
			@change="(value) => reminderAt = value" />
		<RepeatMenu
			:repeat="repeat"
			:dueDate="dueDate"
			:label="repeat === null ? t('minnodo', 'Repeat') : repeatLabel(repeat)"
			:showLabel="repeat !== null"
			removable
			@change="(value) => repeat = value" />
	</form>
</template>

<style scoped>
.add-task {
	display: flex;
	align-items: center;
	gap: var(--default-grid-baseline);
}

.add-task__title {
	flex: 1 1 auto;
}
</style>
