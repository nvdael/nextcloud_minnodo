<script setup lang="ts">
import type { Task, TaskList } from '../api/types.ts'

import { mdiArrowLeft, mdiCalendarArrowRight, mdiCalendarOutline, mdiCalendarRemove, mdiCalendarToday, mdiCheckCircleOutline, mdiCircleOutline, mdiContentCopy, mdiDelete, mdiFileMoveOutline, mdiFormatListBulleted, mdiHomeOutline, mdiPlaylistPlus, mdiStar, mdiStarOutline, mdiWeatherSunnyOff, mdiWhiteBalanceSunny } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActionInput from '@nextcloud/vue/components/NcActionInput'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcActionSeparator from '@nextcloud/vue/components/NcActionSeparator'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { addDays, dateOf, today, toLocalDate } from '../model/dates.ts'
import { useSyncStore } from '../store/sync.ts'
import { listName } from './listName.ts'

/**
 * The menu of a task, with what To Do's offers (docs/spec.md#working-with-tasks). Behind the
 * task's ⋯ button, or, with the setting Show right-click menus, where the user right-clicked:
 * then it opens at once at that point, and says when it closed.
 */
const props = defineProps<{
	task: Task
	/** For a right-click: the point in the window to open at. */
	at?: { x: number, y: number }
}>()

const emit = defineEmits<{
	delete: []
	close: []
}>()

const store = useSyncStore()
const router = useRouter()

const open = ref(props.at !== undefined)
/** The list of lists shown instead of the menu, for Move task to… and Copy task to…. */
const submenu = ref<'move' | 'copy' | null>(null)

const inMyDay = computed(() => store.isInMyDay(props.task.id))
const completed = computed(() => props.task.completedAt !== null)
const targets = computed(() => store.lists.filter((list) => submenu.value !== 'move' || list.id !== props.task.listId))

watch(open, (value) => {
	if (!value) {
		submenu.value = null
		if (props.at !== undefined) {
			emit('close')
		}
	}
})

/**
 * Sets the due date picked in the calendar.
 *
 * @param value the date picked, as midnight in the browser's time zone
 */
function pickDue(value: Date | null): void {
	if (value instanceof Date && !Number.isNaN(value.getTime())) {
		store.setDueDate(props.task.id, dateOf(value))
	}
}

/**
 * Moves or copies the task to a list, as the submenu says.
 *
 * @param list the list
 */
function sendTo(list: TaskList): void {
	if (submenu.value === 'move') {
		store.moveTaskToList(props.task.id, list.id)
	} else {
		store.copyTask(props.task.id, list.id)
	}
}

/**
 * Creates a list from the task, and opens it.
 */
function createList(): void {
	const listId = store.createListFromTask(props.task.id)
	if (listId !== null) {
		void router.push({ name: 'list', params: { listId } })
	}
}
</script>

<template>
	<Teleport to="body" :disabled="at === undefined">
		<div
			:class="{ 'task-menu--at': at !== undefined }"
			:style="at === undefined ? undefined : { left: `${at.x}px`, top: `${at.y}px` }">
			<NcActions
				v-model:open="open"
				:aria-label="t('minnodo', 'Task options')"
				:placement="at === undefined ? 'bottom' : 'bottom-start'"
				forceMenu>
				<template v-if="submenu === null">
					<NcActionButton v-if="inMyDay" closeAfterClick @click="store.removeFromMyDay(task.id)">
						<template #icon>
							<NcIconSvgWrapper :path="mdiWeatherSunnyOff" />
						</template>
						{{ t('minnodo', 'Remove from My Day') }}
					</NcActionButton>
					<NcActionButton v-else closeAfterClick @click="store.addToMyDay(task.id)">
						<template #icon>
							<NcIconSvgWrapper :path="mdiWhiteBalanceSunny" />
						</template>
						{{ t('minnodo', 'Add to My Day') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="store.setImportant(task.id, !task.important)">
						<template #icon>
							<NcIconSvgWrapper :path="task.important ? mdiStar : mdiStarOutline" />
						</template>
						{{ task.important ? t('minnodo', 'Remove importance') : t('minnodo', 'Mark as important') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="store.setCompleted(task.id, !completed)">
						<template #icon>
							<NcIconSvgWrapper :path="completed ? mdiCircleOutline : mdiCheckCircleOutline" />
						</template>
						{{ completed ? t('minnodo', 'Mark as not completed') : t('minnodo', 'Mark as completed') }}
					</NcActionButton>
					<NcActionSeparator />
					<NcActionButton closeAfterClick @click="store.setDueDate(task.id, today())">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarToday" />
						</template>
						{{ t('minnodo', 'Due today') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="store.setDueDate(task.id, addDays(today(), 1))">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarArrowRight" />
						</template>
						{{ t('minnodo', 'Due tomorrow') }}
					</NcActionButton>
					<NcActionInput
						type="date"
						isNativePicker
						:label="t('minnodo', 'Pick a date')"
						:modelValue="task.dueDate === null ? undefined : toLocalDate(task.dueDate)"
						@update:modelValue="pickDue">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarOutline" />
						</template>
					</NcActionInput>
					<NcActionButton v-if="task.dueDate !== null" closeAfterClick @click="store.setDueDate(task.id, null)">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCalendarRemove" />
						</template>
						{{ t('minnodo', 'Remove due date') }}
					</NcActionButton>
					<NcActionSeparator />
					<NcActionButton isMenu @click="submenu = 'move'">
						<template #icon>
							<NcIconSvgWrapper :path="mdiFileMoveOutline" />
						</template>
						{{ t('minnodo', 'Move task to…') }}
					</NcActionButton>
					<NcActionButton isMenu @click="submenu = 'copy'">
						<template #icon>
							<NcIconSvgWrapper :path="mdiContentCopy" />
						</template>
						{{ t('minnodo', 'Copy task to…') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="createList">
						<template #icon>
							<NcIconSvgWrapper :path="mdiPlaylistPlus" />
						</template>
						{{ t('minnodo', 'Create new list from this task') }}
					</NcActionButton>
					<NcActionSeparator />
					<NcActionButton closeAfterClick @click="emit('delete')">
						<template #icon>
							<NcIconSvgWrapper :path="mdiDelete" />
						</template>
						{{ t('minnodo', 'Delete task') }}
					</NcActionButton>
				</template>
				<template v-else>
					<NcActionButton @click="submenu = null">
						<template #icon>
							<NcIconSvgWrapper :path="mdiArrowLeft" directional />
						</template>
						{{ submenu === 'move' ? t('minnodo', 'Move task to…') : t('minnodo', 'Copy task to…') }}
					</NcActionButton>
					<NcActionSeparator />
					<NcActionButton
						v-for="list in targets"
						:key="list.id"
						closeAfterClick
						@click="sendTo(list)">
						<template #icon>
							<span v-if="listName(list).emoji" class="task-menu__emoji" aria-hidden="true">{{ listName(list).emoji }}</span>
							<NcIconSvgWrapper v-else :path="list.isDefault ? mdiHomeOutline : mdiFormatListBulleted" />
						</template>
						{{ listName(list).text }}
					</NcActionButton>
				</template>
			</NcActions>
		</div>
	</Teleport>
</template>

<style scoped>
/* A right-click: the menu's button is out of sight, just above the point, so the menu opens there. */
.task-menu--at {
	position: fixed;
	z-index: 10000;
	width: 0;
	height: 0;
	margin-top: calc(var(--default-clickable-area) * -1);
	overflow: visible;
	opacity: 0;
	pointer-events: none;
}

.task-menu__emoji {
	font-size: 18px;
	line-height: 1;
}
</style>
