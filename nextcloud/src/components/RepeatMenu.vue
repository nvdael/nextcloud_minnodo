<script setup lang="ts">
import type { Repeat } from '../api/types.ts'

import { mdiCalendarEdit, mdiCalendarMonth, mdiCalendarStar, mdiCalendarToday, mdiCalendarWeek, mdiCalendarWeekBegin, mdiRepeat, mdiRepeatOff } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { ref } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import RepeatDialog from './RepeatDialog.vue'
import { WORKDAYS } from './repeat.ts'

/**
 * The menu that sets a repeat: To Do's choices Daily, Weekdays, Weekly, Monthly, Yearly and
 * Custom (docs/spec.md#repeating-tasks). Used in the task's sidebar and in the bar to add a task.
 */
defineProps<{
	repeat: Repeat | null
	/** The due date, whose weekday a new custom weekly rule starts with. */
	dueDate: string | null
	/** What the button says, or its accessible name when it shows only its icon. */
	label: string
	/** Whether the button shows the label next to its icon. */
	showLabel?: boolean
	/** Whether the menu also offers to stop repeating, when there is a repeat. */
	removable?: boolean
}>()

const emit = defineEmits<{
	change: [repeat: Repeat | null]
}>()

const custom = ref(false)
</script>

<template>
	<NcActions
		:menuName="showLabel ? label : undefined"
		:aria-label="label"
		:title="showLabel ? undefined : label"
		variant="tertiary">
		<template #icon>
			<NcIconSvgWrapper :path="mdiRepeat" />
		</template>
		<NcActionButton closeAfterClick @click="emit('change', { frequency: 'daily', interval: 1 })">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarToday" />
			</template>
			{{ t('minnodo', 'Daily') }}
		</NcActionButton>
		<NcActionButton closeAfterClick @click="emit('change', { frequency: 'weekly', interval: 1, weekdays: [...WORKDAYS] })">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarWeekBegin" />
			</template>
			{{ t('minnodo', 'Weekdays') }}
		</NcActionButton>
		<NcActionButton closeAfterClick @click="emit('change', { frequency: 'weekly', interval: 1 })">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarWeek" />
			</template>
			{{ t('minnodo', 'Weekly') }}
		</NcActionButton>
		<NcActionButton closeAfterClick @click="emit('change', { frequency: 'monthly', interval: 1 })">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarMonth" />
			</template>
			{{ t('minnodo', 'Monthly') }}
		</NcActionButton>
		<NcActionButton closeAfterClick @click="emit('change', { frequency: 'yearly', interval: 1 })">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarStar" />
			</template>
			{{ t('minnodo', 'Yearly') }}
		</NcActionButton>
		<NcActionButton closeAfterClick @click="custom = true">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarEdit" />
			</template>
			{{ t('minnodo', 'Custom') }}
		</NcActionButton>
		<NcActionButton v-if="removable && repeat !== null" closeAfterClick @click="emit('change', null)">
			<template #icon>
				<NcIconSvgWrapper :path="mdiRepeatOff" />
			</template>
			{{ t('minnodo', 'Stop repeating') }}
		</NcActionButton>
	</NcActions>
	<RepeatDialog
		v-if="custom"
		:value="repeat"
		:dueDate="dueDate"
		@save="(rule) => emit('change', rule)"
		@close="custom = false" />
</template>
