<script setup lang="ts">
import type { ListUser, Task } from '../api/types.ts'

import { mdiAccountOutline } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcActionText from '@nextcloud/vue/components/NcActionText'
import NcAvatar from '@nextcloud/vue/components/NcAvatar'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { fetchListUsers } from '../api/share.ts'
import { useSyncStore } from '../store/sync.ts'
import { assignedLabel } from './assignee.ts'

/**
 * Assign to, in the task's sidebar: everyone who has the task's list, asked from the server when
 * the menu opens, since the members of a group are the server's to know
 * (docs/spec.md#assigning).
 */
const props = defineProps<{
	task: Task
}>()

const store = useSyncStore()
const users = ref<ListUser[] | null>(null)
const failed = ref(false)
const label = computed(() => props.task.assigneeId === null
	? t('minnodo', 'Assign to')
	: assignedLabel(props.task.assigneeId, store.userId, store.personName(props.task.assigneeId)))

/**
 * Gets the people the task can be assigned to, each time the menu opens: who has the list may
 * have changed.
 */
async function load(): Promise<void> {
	failed.value = false
	try {
		users.value = await fetchListUsers(props.task.listId)
	} catch {
		failed.value = true
	}
}
</script>

<template>
	<NcActions
		:menuName="label"
		:aria-label="label"
		variant="tertiary"
		@open="load">
		<template #icon>
			<NcAvatar
				v-if="task.assigneeId !== null"
				:user="task.assigneeId"
				:displayName="store.personName(task.assigneeId)"
				:size="24"
				disableMenu
				disableTooltip
				hideStatus />
			<NcIconSvgWrapper v-else :path="mdiAccountOutline" />
		</template>
		<NcActionText v-if="failed">
			{{ t('minnodo', 'No connection to the server. Try again later.') }}
		</NcActionText>
		<NcActionText v-else-if="users === null">
			{{ t('minnodo', 'Loading…') }}
		</NcActionText>
		<!-- No one assigned is undefined: Vue would turn '' into true for a Boolean prop, checking everyone. -->
		<NcActionButton
			v-for="user in users ?? []"
			:key="user.id"
			type="radio"
			:value="user.id"
			:modelValue="task.assigneeId ?? undefined"
			closeAfterClick
			@update:modelValue="store.setAssignee(task.id, user.id)">
			<template #icon>
				<NcAvatar
					:user="user.id"
					:displayName="user.displayName"
					:size="24"
					disableMenu
					disableTooltip
					hideStatus />
			</template>
			{{ user.id === store.userId ? t('minnodo', '{name} (you)', { name: user.displayName }, undefined, { escape: false, sanitize: false }) : user.displayName }}
		</NcActionButton>
	</NcActions>
</template>
