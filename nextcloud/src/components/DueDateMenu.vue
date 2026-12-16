<script setup lang="ts">
import { mdiCalendarArrowRight, mdiCalendarOutline, mdiCalendarRemove, mdiCalendarToday, mdiCalendarWeek } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActionInput from '@nextcloud/vue/components/NcActionInput'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { addDays, dateOf, nextMonday, today, toLocalDate } from '../model/dates.ts'

/**
 * The menu that sets a due date: To Do's choices Today, Tomorrow, Next week and Pick a date
 * (docs/spec.md#adding-a-task). Used in the task's sidebar and in the bar to add a task.
 */
const props = defineProps<{
	dueDate: string | null
	/** What the button says, or its accessible name when it shows only its icon. */
	label: string
	/** Whether the button shows the label next to its icon. */
	showLabel?: boolean
	/** Whether the menu also offers to remove the due date, when there is one. */
	removable?: boolean
	/** Whether the due date is past, for the colour of the button. */
	overdue?: boolean
}>()

const emit = defineEmits<{
	change: [dueDate: string | null]
}>()

/**
 * Sets the date picked in the calendar.
 *
 * @param value the date picked, as midnight in the browser's time zone
 */
function pick(value: Date | null): void {
	if (value instanceof Date && !Number.isNaN(value.getTime())) {
		emit('change', dateOf(value))
	}
}
</script>

<template>
	<NcActions
		:menuName="showLabel ? label : undefined"
		:aria-label="label"
		:title="showLabel ? undefined : label"
		variant="tertiary"
		:class="{ 'due-date-menu--overdue': overdue }">
		<template #icon>
			<NcIconSvgWrapper :path="mdiCalendarOutline" />
		</template>
		<NcActionButton closeAfterClick @click="emit('change', today())">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarToday" />
			</template>
			{{ t('minnodo', 'Today') }}
		</NcActionButton>
		<NcActionButton closeAfterClick @click="emit('change', addDays(today(), 1))">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarArrowRight" />
			</template>
			{{ t('minnodo', 'Tomorrow') }}
		</NcActionButton>
		<NcActionButton closeAfterClick @click="emit('change', nextMonday(today()))">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarWeek" />
			</template>
			{{ t('minnodo', 'Next week') }}
		</NcActionButton>
		<NcActionInput
			type="date"
			isNativePicker
			:label="t('minnodo', 'Pick a date')"
			:modelValue="props.dueDate === null ? undefined : toLocalDate(props.dueDate)"
			@update:modelValue="pick">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarOutline" />
			</template>
		</NcActionInput>
		<NcActionButton v-if="removable && dueDate !== null" closeAfterClick @click="emit('change', null)">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarRemove" />
			</template>
			{{ t('minnodo', 'Remove due date') }}
		</NcActionButton>
	</NcActions>
</template>

<style scoped>
.due-date-menu--overdue :deep(.button-vue) {
	color: var(--color-text-error, var(--color-error));
}
</style>
