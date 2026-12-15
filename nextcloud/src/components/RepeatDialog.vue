<script setup lang="ts">
import type { Repeat } from '../api/types.ts'
import type { Weekday } from '../model/repeat.ts'

import { t } from '@nextcloud/l10n'
import { ref } from 'vue'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcDialog from '@nextcloud/vue/components/NcDialog'
import NcInputField from '@nextcloud/vue/components/NcInputField'
import NcRadioGroup from '@nextcloud/vue/components/NcRadioGroup'
import NcRadioGroupButton from '@nextcloud/vue/components/NcRadioGroupButton'
import { today, toLocalDate } from '../model/dates.ts'
import { REPEAT_INTERVAL_MAX, WEEKDAYS } from '../model/repeat.ts'
import { weekdayName, weekdaysFrom } from './repeat.ts'

/**
 * To Do's *Custom* repeat: every so many days, weeks (on chosen days), months or years.
 */
const props = defineProps<{
	/** The task's current rule, if it has one. */
	value: Repeat | null
	/** The task's due date, whose weekday a new weekly rule starts with. */
	dueDate: string | null
}>()

const emit = defineEmits<{
	save: [rule: Repeat]
	close: []
}>()

/** The day buttons, in the order of the user's week. */
const ORDER = weekdaysFrom()

const frequency = ref<Repeat['frequency']>(props.value?.frequency ?? 'weekly')
const interval = ref<number | string>(props.value?.interval ?? 1)
const days = ref<Weekday[]>(props.value?.weekdays?.length
	? [...props.value.weekdays]
	: [WEEKDAYS[(toLocalDate(props.dueDate ?? today()).getDay() + 6) % 7]])

/**
 * Turns a day on or off.
 *
 * @param day the day
 * @param on whether it is on
 */
function setDay(day: Weekday, on: boolean): void {
	days.value = WEEKDAYS.filter((other) => other === day ? on : days.value.includes(other))
}

/**
 * Saves the rule. The form checks the interval before this runs.
 */
function submit(): void {
	const rule: Repeat = { frequency: frequency.value, interval: Math.round(Number(interval.value)) }
	if (frequency.value === 'weekly' && days.value.length > 0) {
		rule.weekdays = days.value
	}
	emit('save', rule)
	emit('close')
}
</script>

<template>
	<NcDialog
		:name="t('minnodo', 'Repeat')"
		size="normal"
		isForm
		@submit="submit"
		@closing="emit('close')">
		<div class="repeat-dialog">
			<NcInputField
				v-model="interval"
				type="number"
				:label="t('minnodo', 'Every')"
				:min="1"
				:max="REPEAT_INTERVAL_MAX"
				step="1"
				required />
			<NcRadioGroup v-model="frequency" :label="t('minnodo', 'Period')" hideLabel>
				<NcRadioGroupButton value="daily" :label="t('minnodo', 'Days')" />
				<NcRadioGroupButton value="weekly" :label="t('minnodo', 'Weeks')" />
				<NcRadioGroupButton value="monthly" :label="t('minnodo', 'Months')" />
				<NcRadioGroupButton value="yearly" :label="t('minnodo', 'Years')" />
			</NcRadioGroup>
			<div
				v-if="frequency === 'weekly'"
				role="group"
				:aria-label="t('minnodo', 'On these days')"
				class="repeat-dialog__days">
				<NcButton
					v-for="day in ORDER"
					:key="day"
					:pressed="days.includes(day)"
					@update:pressed="(on: boolean) => setDay(day, on)">
					{{ weekdayName(day) }}
				</NcButton>
			</div>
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
.repeat-dialog {
	display: flex;
	flex-direction: column;
	gap: calc(var(--default-grid-baseline) * 3);
	padding-bottom: calc(var(--default-grid-baseline) * 2);
}

.repeat-dialog__days {
	display: flex;
	gap: var(--default-grid-baseline);
}

.repeat-dialog__days > * {
	flex: 1 1 0;
}
</style>
