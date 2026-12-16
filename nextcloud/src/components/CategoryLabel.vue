<script setup lang="ts">
import { mdiClose } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed } from 'vue'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { useSyncStore } from '../store/sync.ts'
import { labelStyle } from './themes.ts'

/**
 * A category name on a task, in the colour of the user's own category with that name, or in gray
 * when they have none (docs/spec.md#categories).
 */
const props = defineProps<{
	name: string
	/** Whether it has a button that takes the category away from the task. */
	removable?: boolean
}>()

const emit = defineEmits<{
	remove: []
}>()

const store = useSyncStore()
const style = computed(() => labelStyle(store.categoryColor(props.name)))
</script>

<template>
	<span class="category-label" :class="{ 'category-label--removable': removable }" :style="style">
		<span class="category-label__name">{{ name }}</span>
		<NcButton
			v-if="removable"
			class="category-label__remove"
			variant="tertiary-no-background"
			size="small"
			:aria-label="t('minnodo', 'Remove category {name}', { name }, undefined, { escape: false, sanitize: false })"
			:title="t('minnodo', 'Remove category {name}', { name }, undefined, { escape: false, sanitize: false })"
			@click="emit('remove')">
			<template #icon>
				<NcIconSvgWrapper :path="mdiClose" :size="16" inline />
			</template>
		</NcButton>
	</span>
</template>

<style scoped>
.category-label {
	display: inline-flex;
	align-items: center;
	max-width: 100%;
	padding: 0 calc(var(--default-grid-baseline) * 2);
	border-radius: var(--border-radius-pill, 100px);
	font-size: var(--font-size-small, 13px);
	line-height: 20px;
}

.category-label--removable {
	padding-inline-end: 0;
	line-height: 24px;
}

.category-label__name {
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

/* The cross takes the colour of the name. */
.category-label .category-label__remove {
	color: inherit;
}
</style>
