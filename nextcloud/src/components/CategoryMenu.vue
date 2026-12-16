<script setup lang="ts">
import type { Task } from '../api/types.ts'

import { mdiTag, mdiTagOutline, mdiTagPlusOutline } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActionInput from '@nextcloud/vue/components/NcActionInput'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { CATEGORIES_PER_TASK, CATEGORY_NAME_LENGTH, findCategory, nameLength, sameName } from '../model/categories.ts'
import { useSyncStore } from '../store/sync.ts'
import { swatch } from './themes.ts'

/**
 * Pick a category, in the task's sidebar (docs/spec.md#categories): the user's categories, ticked
 * when the task has them, then the task's names the user has no category for, and a field that
 * makes a new category and gives it to the task at once.
 */
const props = defineProps<{
	task: Task
}>()

const store = useSyncStore()
const newName = ref('')

const full = computed(() => props.task.categories.length >= CATEGORIES_PER_TASK)
const options = computed(() => [
	...store.categories.map((category) => ({ name: category.name, color: store.categoryColor(category.name) })),
	...props.task.categories
		.filter((name) => findCategory(store.categories, name) === null)
		.map((name) => ({ name, color: store.categoryColor(name) })),
])

/**
 * Whether the task has a category.
 *
 * @param name the category's name
 */
function has(name: string): boolean {
	return props.task.categories.some((other) => sameName(other, name))
}

/**
 * Gives the task the category typed in the field: the user's own with that name, or else a new
 * one.
 */
function addNew(): void {
	const name = newName.value.trim()
	if (name === '' || nameLength(name) > CATEGORY_NAME_LENGTH) {
		return
	}
	const existing = findCategory(store.categories, name)
	if (existing === null) {
		store.createCategory(name)
	}
	store.setTaskCategory(props.task.id, existing?.name ?? name, true)
	newName.value = ''
}
</script>

<template>
	<NcActions
		:menuName="task.categories.length === 0 ? t('minnodo', 'Pick a category') : undefined"
		:aria-label="t('minnodo', 'Pick a category')"
		:title="task.categories.length === 0 ? undefined : t('minnodo', 'Pick a category')"
		variant="tertiary">
		<template #icon>
			<NcIconSvgWrapper :path="mdiTagOutline" />
		</template>
		<NcActionButton
			v-for="option in options"
			:key="option.name"
			type="checkbox"
			:modelValue="has(option.name)"
			:disabled="full && !has(option.name)"
			@update:modelValue="(on: boolean) => store.setTaskCategory(task.id, option.name, on)">
			<template #icon>
				<NcIconSvgWrapper :path="mdiTag" :style="{ color: swatch(option.color) }" />
			</template>
			{{ option.name }}
		</NcActionButton>
		<NcActionInput
			v-model="newName"
			:label="t('minnodo', 'New category')"
			:maxlength="CATEGORY_NAME_LENGTH"
			:disabled="full"
			@submit="addNew">
			<template #icon>
				<NcIconSvgWrapper :path="mdiTagPlusOutline" />
			</template>
		</NcActionInput>
	</NcActions>
</template>
