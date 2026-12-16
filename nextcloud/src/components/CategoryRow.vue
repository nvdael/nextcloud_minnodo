<script setup lang="ts">
import type { Category } from '../api/types.ts'

import { mdiDelete } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref, watch } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcTextField from '@nextcloud/vue/components/NcTextField'
import { CATEGORY_NAME_LENGTH, isColor, nameLength, NO_CATEGORY_COLOR } from '../model/categories.ts'
import { COLORS } from '../model/themes.ts'
import { useSyncStore } from '../store/sync.ts'
import { colorName, swatch } from './themes.ts'

/**
 * One of the user's categories in the settings: its colour, its name, which is saved with Enter or
 * when the field loses focus, and a button that deletes it (docs/spec.md#categories).
 */
const props = defineProps<{
	category: Category
}>()

const store = useSyncStore()
const name = ref(props.category.name)
const taken = ref(false)
const color = computed(() => isColor(props.category.color) ? props.category.color : NO_CATEGORY_COLOR)

// Show the new name when it changes elsewhere, unless it is being edited.
watch(() => props.category.name, (value) => {
	name.value = value
	taken.value = false
})

/**
 * Saves the name. An empty name puts the old one back; a name another category has is not saved.
 */
function save(): void {
	const trimmed = name.value.trim()
	if (trimmed === '' || nameLength(trimmed) > CATEGORY_NAME_LENGTH) {
		reset()
		return
	}
	taken.value = !store.renameCategory(props.category.id, trimmed)
}

/**
 * Puts the saved name back.
 */
function reset(): void {
	name.value = props.category.name
	taken.value = false
}
</script>

<template>
	<li class="category-row">
		<NcActions
			:aria-label="t('minnodo', 'Color of {name}', { name: category.name }, undefined, { escape: false, sanitize: false })"
			:title="t('minnodo', 'Color of {name}', { name: category.name }, undefined, { escape: false, sanitize: false })"
			variant="tertiary">
			<template #icon>
				<span class="category-row__swatch" :style="{ backgroundColor: swatch(color) }" />
			</template>
			<NcActionButton
				v-for="option in COLORS"
				:key="option"
				type="radio"
				:value="option"
				:modelValue="color"
				closeAfterClick
				@update:modelValue="store.setCategoryColor(category.id, option)">
				<template #icon>
					<span class="category-row__swatch" :style="{ backgroundColor: swatch(option) }" />
				</template>
				{{ colorName(option) }}
			</NcActionButton>
		</NcActions>
		<NcTextField
			v-model="name"
			class="category-row__name"
			labelOutside
			:aria-label="t('minnodo', 'Category name')"
			:maxlength="CATEGORY_NAME_LENGTH"
			:error="taken"
			:helperText="taken ? t('minnodo', 'You already have a category with this name') : ''"
			@keydown.enter.prevent="save"
			@keydown.esc.stop="reset"
			@blur="taken ? reset() : save()" />
		<NcButton
			variant="tertiary"
			:aria-label="t('minnodo', 'Delete category {name}', { name: category.name }, undefined, { escape: false, sanitize: false })"
			:title="t('minnodo', 'Delete category {name}', { name: category.name }, undefined, { escape: false, sanitize: false })"
			@click="store.deleteCategory(category.id)">
			<template #icon>
				<NcIconSvgWrapper :path="mdiDelete" />
			</template>
		</NcButton>
	</li>
</template>

<style scoped>
.category-row {
	display: flex;
	align-items: flex-start;
	gap: var(--default-grid-baseline);
}

.category-row__name {
	flex: 1 1 auto;
}

.category-row__swatch {
	display: inline-block;
	width: 20px;
	height: 20px;
	border-radius: 50%;
}
</style>
