<script setup lang="ts">
import { t } from '@nextcloud/l10n'
import { ref } from 'vue'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcDateTimePicker from '@nextcloud/vue/components/NcDateTimePicker'
import NcDateTimePickerNative from '@nextcloud/vue/components/NcDateTimePickerNative'
import NcDialog from '@nextcloud/vue/components/NcDialog'

/**
 * To Do's *Pick a date & time* for a reminder: a calendar, whose weeks start on the user's first
 * day of the week in Nextcloud, and a time below it, in the browser's time zone.
 *
 * The calendar and the time are two pickers: Nextcloud's datetime picker only takes a day once its
 * time is picked as well, in a second step, which an inline picker never finishes.
 */
const props = defineProps<{
	/** The moment to start at, in ISO 8601. */
	start: string
}>()

const emit = defineEmits<{
	save: [reminderAt: string]
	close: []
}>()

const moment = ref<Date>(new Date(props.start))

/**
 * Takes the day picked, at the time already set.
 *
 * @param value what the calendar gives
 */
function pickDay(value: Date | [Date, Date] | null): void {
	if (value instanceof Date && !Number.isNaN(value.getTime())) {
		const next = new Date(moment.value)
		next.setFullYear(value.getFullYear(), value.getMonth(), value.getDate())
		moment.value = next
	}
}

/**
 * Takes the time picked, on the day already set.
 *
 * @param value what the time field gives: a time on some day, or nothing while it is empty
 */
function pickTime(value: Date | null): void {
	if (value instanceof Date && !Number.isNaN(value.getTime())) {
		const next = new Date(moment.value)
		next.setHours(value.getHours(), value.getMinutes(), 0, 0)
		moment.value = next
	}
}

/**
 * Saves the moment picked.
 */
function submit(): void {
	emit('save', moment.value.toISOString())
	emit('close')
}
</script>

<template>
	<NcDialog
		:name="t('minnodo', 'Pick a date & time')"
		size="small"
		isForm
		@submit="submit"
		@closing="emit('close')">
		<div class="reminder-dialog">
			<NcDateTimePicker
				:modelValue="moment"
				type="date"
				inline
				:ariaLabelMenu="t('minnodo', 'Pick a date')"
				@update:modelValue="pickDay" />
			<NcDateTimePickerNative
				class="reminder-dialog__time"
				:modelValue="moment"
				type="time"
				:label="t('minnodo', 'Time')"
				@update:modelValue="pickTime" />
		</div>
		<template #actions>
			<NcButton variant="tertiary" @click="emit('close')">
				{{ t('minnodo', 'Cancel') }}
			</NcButton>
			<NcButton type="submit" variant="primary">
				{{ t('minnodo', 'Save') }}
			</NcButton>
		</template>
	</NcDialog>
</template>

<style scoped>
.reminder-dialog {
	display: flex;
	flex-direction: column;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 3);
	padding-bottom: calc(var(--default-grid-baseline) * 2);
}

.reminder-dialog__time {
	width: 100%;
	max-width: 260px;
}
</style>
