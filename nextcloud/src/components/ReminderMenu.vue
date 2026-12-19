<script setup lang="ts">
import type { ReminderChoices } from '../model/reminders.ts'

import { mdiBellOffOutline, mdiBellOutline, mdiCalendarClock, mdiCalendarWeek, mdiClockOutline, mdiWeatherSunset } from '@mdi/js'
import { getCanonicalLocale, t } from '@nextcloud/l10n'
import { ref } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import ReminderDialog from './ReminderDialog.vue'
import { browserTimeZone, reminderChoices } from '../model/reminders.ts'
import { timeLabel } from './dates.ts'

/**
 * The menu that sets a reminder: To Do's choices Later today, Tomorrow, Next week and Pick a date
 * & time (docs/spec.md#adding-a-task). Used in the task's sidebar and in the bar to add a task.
 */
const props = defineProps<{
	reminderAt: string | null
	/** What the button says, or its accessible name when it shows only its icon. */
	label: string
	/** Whether the button shows the label next to its icon. */
	showLabel?: boolean
	/** Whether the menu also offers to remove the reminder, when there is one. */
	removable?: boolean
}>()

const emit = defineEmits<{
	change: [reminderAt: string | null]
}>()

// The choices depend on the time, so they are worked out each time the menu opens.
const choices = ref<ReminderChoices>(reminderChoices(new Date(), browserTimeZone()))
// Whether Pick a date & time is open.
const picking = ref(false)

/**
 * Works out the choices again for the time the menu opens.
 */
function refresh(): void {
	choices.value = reminderChoices(new Date(), browserTimeZone())
}

/**
 * The weekday and time of a choice, such as Mon 09:00.
 *
 * @param moment the moment in ISO 8601
 */
function dayAndTime(moment: string): string {
	return `${new Date(moment).toLocaleDateString(getCanonicalLocale(), { weekday: 'short' })} ${timeLabel(moment)}`
}

/**
 * Sets the date and time picked.
 *
 * @param value the moment picked, in ISO 8601
 */
function pick(value: string): void {
	if (value !== props.reminderAt) {
		emit('change', value)
	}
}
</script>

<template>
	<NcActions
		:menuName="showLabel ? label : undefined"
		:aria-label="label"
		:title="showLabel ? undefined : label"
		variant="tertiary"
		@open="refresh">
		<template #icon>
			<NcIconSvgWrapper :path="mdiBellOutline" />
		</template>
		<NcActionButton
			v-if="choices.laterToday !== null"
			closeAfterClick
			:description="timeLabel(choices.laterToday)"
			@click="choices.laterToday && emit('change', choices.laterToday)">
			<template #icon>
				<NcIconSvgWrapper :path="mdiWeatherSunset" />
			</template>
			{{ t('minnodo', 'Later today') }}
		</NcActionButton>
		<NcActionButton closeAfterClick :description="dayAndTime(choices.tomorrow)" @click="emit('change', choices.tomorrow)">
			<template #icon>
				<NcIconSvgWrapper :path="mdiClockOutline" />
			</template>
			{{ t('minnodo', 'Tomorrow') }}
		</NcActionButton>
		<NcActionButton closeAfterClick :description="dayAndTime(choices.nextWeek)" @click="emit('change', choices.nextWeek)">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarWeek" />
			</template>
			{{ t('minnodo', 'Next week') }}
		</NcActionButton>
		<NcActionButton closeAfterClick @click="picking = true">
			<template #icon>
				<NcIconSvgWrapper :path="mdiCalendarClock" />
			</template>
			{{ t('minnodo', 'Pick a date & time') }}
		</NcActionButton>
		<NcActionButton v-if="removable && reminderAt !== null" closeAfterClick @click="emit('change', null)">
			<template #icon>
				<NcIconSvgWrapper :path="mdiBellOffOutline" />
			</template>
			{{ t('minnodo', 'Remove reminder') }}
		</NcActionButton>
	</NcActions>
	<!-- Starts at the reminder there is, or else at the first of To Do's choices. -->
	<ReminderDialog
		v-if="picking"
		:start="reminderAt ?? choices.laterToday ?? choices.tomorrow"
		@save="pick"
		@close="picking = false" />
</template>
