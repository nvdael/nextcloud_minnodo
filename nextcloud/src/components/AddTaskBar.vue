<script setup lang="ts">
import { t } from '@nextcloud/l10n'
import { ref } from 'vue'
import NcTextField from '@nextcloud/vue/components/NcTextField'
import { TASK_TITLE_LENGTH } from '../model/lists.ts'

/**
 * The bar to add a task: type a title and press Enter (docs/spec.md#adding-a-task).
 */
const emit = defineEmits<{
	add: [title: string]
}>()

const title = ref('')

/**
 * Adds the task typed, unless the title is empty.
 */
function add(): void {
	const trimmed = title.value.trim()
	if (trimmed === '') {
		return
	}
	emit('add', trimmed)
	title.value = ''
}
</script>

<template>
	<form @submit.prevent="add">
		<NcTextField
			v-model="title"
			:label="t('minnodo', 'Add a task')"
			:maxlength="TASK_TITLE_LENGTH" />
	</form>
</template>
