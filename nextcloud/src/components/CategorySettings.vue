<script setup lang="ts">
import { t } from '@nextcloud/l10n'
import { ref } from 'vue'
import NcTextField from '@nextcloud/vue/components/NcTextField'
import CategoryRow from './CategoryRow.vue'
import { CATEGORY_NAME_LENGTH, nameLength } from '../model/categories.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * The user's categories in the settings, by name, and a field to add one
 * (docs/spec.md#categories). A new category gets the first colour of the palette not in use.
 */
const store = useSyncStore()
const newName = ref('')
const taken = ref(false)

/**
 * Adds the category typed in the field, unless the user has one with that name.
 */
function add(): void {
	const name = newName.value.trim()
	if (name === '' || nameLength(name) > CATEGORY_NAME_LENGTH) {
		return
	}
	taken.value = store.createCategory(name) === null
	if (!taken.value) {
		newName.value = ''
	}
}
</script>

<template>
	<div class="category-settings">
		<p v-if="store.categories.length === 0" class="category-settings__empty">
			{{ t('minnodo', 'You have no categories yet.') }}
		</p>
		<ul v-else class="category-settings__list">
			<CategoryRow v-for="category in store.categories" :key="category.id" :category="category" />
		</ul>
		<form class="category-settings__new" @submit.prevent="add">
			<NcTextField
				v-model="newName"
				:label="t('minnodo', 'New category')"
				:maxlength="CATEGORY_NAME_LENGTH"
				:error="taken"
				:helperText="taken ? t('minnodo', 'You already have a category with this name') : ''"
				@update:modelValue="taken = false" />
		</form>
	</div>
</template>

<style scoped>
.category-settings {
	display: flex;
	flex-direction: column;
	gap: calc(var(--default-grid-baseline) * 2);
}

.category-settings__list {
	display: flex;
	flex-direction: column;
	gap: var(--default-grid-baseline);
}

.category-settings__empty {
	color: var(--color-text-maxcontrast);
}

.category-settings__new {
	padding-inline-start: calc(var(--default-clickable-area) + var(--default-grid-baseline));
}
</style>
