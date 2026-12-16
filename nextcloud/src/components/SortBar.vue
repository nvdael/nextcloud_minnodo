<script setup lang="ts">
import type { SortBy } from '../api/types.ts'

import { mdiClose, mdiSortAscending, mdiSortDescending } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { sortedByText } from './sorting.ts'

/**
 * The bar above a sorted list, as in To Do: how it is sorted, a button that reverses the order
 * and one that takes the sort away.
 */
defineProps<{
	sortBy: Exclude<SortBy, 'manual'>
	reversed: boolean
}>()

const emit = defineEmits<{
	reverse: []
	clear: []
}>()
</script>

<template>
	<div class="sort-bar">
		<span class="sort-bar__text">{{ sortedByText(sortBy) }}</span>
		<NcButton
			variant="tertiary"
			:aria-label="t('minnodo', 'Reverse sort order')"
			:title="t('minnodo', 'Reverse sort order')"
			@click="emit('reverse')">
			<template #icon>
				<NcIconSvgWrapper :path="reversed ? mdiSortDescending : mdiSortAscending" />
			</template>
		</NcButton>
		<NcButton
			variant="tertiary"
			:aria-label="t('minnodo', 'Remove sort order')"
			:title="t('minnodo', 'Remove sort order')"
			@click="emit('clear')">
			<template #icon>
				<NcIconSvgWrapper :path="mdiClose" />
			</template>
		</NcButton>
	</div>
</template>

<style scoped>
.sort-bar {
	display: flex;
	align-items: center;
	justify-content: flex-end;
	gap: var(--default-grid-baseline);
	color: var(--color-text-maxcontrast);
}
</style>
