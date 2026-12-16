<script setup lang="ts">
import type { SortBy } from '../api/types.ts'

import { mdiCalendarOutline, mdiCalendarPlusOutline, mdiSortAlphabeticalAscending, mdiSortVariant, mdiStarOutline, mdiWhiteBalanceSunny } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { sortName } from './sorting.ts'

/**
 * The menu to sort a list or a smart list (docs/spec.md#showing-a-list). Its own order is not in
 * the menu: the bar above the sorted list takes the sort away.
 */
const props = defineProps<{
	/** The sort choices it offers. */
	orders: readonly SortBy[]
	sortBy: SortBy
}>()

const emit = defineEmits<{
	sort: [sortBy: SortBy]
}>()

const choices = computed(() => props.orders.filter((order): order is Exclude<SortBy, 'manual'> => order !== 'manual'))

const ICONS: Record<Exclude<SortBy, 'manual'>, string> = {
	importance: mdiStarOutline,
	dueDate: mdiCalendarOutline,
	myDay: mdiWhiteBalanceSunny,
	title: mdiSortAlphabeticalAscending,
	createdAt: mdiCalendarPlusOutline,
}
</script>

<template>
	<NcActions :menuName="t('minnodo', 'Sort')" forceName variant="tertiary">
		<template #icon>
			<NcIconSvgWrapper :path="mdiSortVariant" />
		</template>
		<NcActionButton
			v-for="order in choices"
			:key="order"
			type="radio"
			:value="order"
			:modelValue="sortBy"
			closeAfterClick
			@update:modelValue="emit('sort', order)">
			<template #icon>
				<NcIconSvgWrapper :path="ICONS[order]" />
			</template>
			{{ sortName(order) }}
		</NcActionButton>
	</NcActions>
</template>
