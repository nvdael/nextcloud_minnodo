<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import type { Task, TaskList } from '../api/types.ts'
import type { PlannedFilter, SmartListId } from '../model/smartLists.ts'

import { mdiChevronDown, mdiChevronRight, mdiFilterVariant, mdiLightbulbOutline } from '@mdi/js'
import { getCanonicalLocale, t } from '@nextcloud/l10n'
import { computed, ref } from 'vue'
import NcActionRadio from '@nextcloud/vue/components/NcActionRadio'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcEmptyContent from '@nextcloud/vue/components/NcEmptyContent'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import AddTaskBar from '../components/AddTaskBar.vue'
import ConfirmDialog from '../components/ConfirmDialog.vue'
import SortBar from '../components/SortBar.vue'
import SortMenu from '../components/SortMenu.vue'
import TaskItem from '../components/TaskItem.vue'
import { deleteTaskWithUndo } from '../components/deleteTask.ts'
import { useReorder } from '../components/drag.ts'
import { listName } from '../components/listName.ts'
import { revealTask } from '../components/revealTask.ts'
import { plannedFilterName, plannedGroupName, SMART_LIST_ICONS, smartListEmpty, smartListName } from '../components/smartLists.ts'
import { toLocalDate } from '../model/dates.ts'
import { SORT_ORDERS } from '../model/settings.ts'
import { PLANNED_FILTERS, SMART_LIST_SORTS } from '../model/smartLists.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * A smart list in the middle: My Day with its date and suggestions, Planned in groups with a
 * filter, All and Completed by list, the others as one list (docs/spec.md#smart-lists). Those that
 * can be sorted have the sort menu. In My Day's own order its tasks can be dragged to another
 * place.
 */
const props = defineProps<{
	smartList: SmartListId
	/** The task open in the sidebar, if any. */
	taskId?: string
}>()

/** A part of the list, under its own heading if it has a name. */
interface Section {
	key: string
	name: string | null
	emoji: string | null
	tasks: Task[]
	/** Whether the tasks show the name of their list. */
	showList: boolean
}

const store = useSyncStore()

const filter = ref<PlannedFilter>('all')
const collapsed = ref<string[]>([])
const showCompleted = ref(true)
const deleting = ref<Task | null>(null)

const sections = computed<Section[]>(() => {
	const one = (tasks: Task[]): Section[] => [{ key: props.smartList, name: null, emoji: null, tasks, showList: true }]
	switch (props.smartList) {
		case 'myDay':
			return one(store.myDay.open)
		case 'important':
			return one(store.important)
		case 'assigned':
			return one(store.assignedToMe)
		case 'planned':
			return store.plannedTasks(filter.value)
				.map(({ group, tasks }) => ({ key: group, name: plannedGroupName(group), emoji: null, tasks, showList: true }))
		case 'all':
			return store.allByList.map(byList)
		case 'completed':
			return store.completedByList.map(byList)
	}
	return []
})
const completed = computed(() => props.smartList === 'myDay' ? store.myDay.completed : [])
const sortOrders = computed(() => {
	const keys = SMART_LIST_SORTS[props.smartList]
	return keys === undefined ? null : SORT_ORDERS[keys.by]
})
const sort = computed(() => store.smartListSort(props.smartList))

const reorder = useReorder({
	kind: 'task',
	ids: () => store.myDay.open.map((task) => task.id),
	enabled: () => props.smartList === 'myDay' && sort.value.sortBy === 'manual',
	move: (taskId, index) => store.moveInMyDay(taskId, index),
})
const empty = computed(() => sections.value.every((section) => section.tasks.length === 0) && completed.value.length === 0)
const emptyText = computed(() => smartListEmpty(props.smartList))
const dateText = computed(() => toLocalDate(store.day).toLocaleDateString(getCanonicalLocale(), { weekday: 'long', day: 'numeric', month: 'long' }))

/**
 * The section of a list, in All and Completed.
 *
 * @param group the list and its tasks
 * @param group.list the list
 * @param group.tasks its tasks
 */
function byList({ list, tasks }: { list: TaskList, tasks: Task[] }): Section {
	const name = listName(list)
	return { key: list.id, name: name.text, emoji: name.emoji, tasks, showList: false }
}

/**
 * Collapses a section, or expands it.
 *
 * @param key the section
 */
function toggle(key: string): void {
	collapsed.value = collapsed.value.includes(key) ? collapsed.value.filter((other) => other !== key) : [...collapsed.value, key]
}

/**
 * The address that opens a task in the sidebar, next to this smart list.
 *
 * @param task the task
 */
function taskRoute(task: Task): RouteLocationRaw {
	return { name: `${props.smartList}-task`, params: { taskId: task.id } }
}
/**
 * Deletes a task, after asking when the setting Confirm before deleting is on.
 *
 * @param task the task
 */
function askToDelete(task: Task): void {
	if (store.settings.confirmDelete) {
		deleting.value = task
	} else {
		deleteTaskWithUndo(task.id)
	}
}
</script>

<template>
	<div class="smart-list">
		<NcLoadingIcon v-if="!store.loaded" :size="44" class="smart-list__loading" />
		<template v-else>
			<header class="smart-list__header">
				<div>
					<h2 class="smart-list__name">
						<NcIconSvgWrapper :path="SMART_LIST_ICONS[smartList]" />
						{{ smartListName(smartList) }}
					</h2>
					<p v-if="smartList === 'myDay'" class="smart-list__date">
						{{ dateText }}
					</p>
				</div>
				<div class="smart-list__tools">
					<SortMenu
						v-if="sortOrders !== null"
						:orders="sortOrders"
						:sortBy="sort.sortBy"
						@sort="(sortBy) => store.setSort({ smartList }, sortBy)" />
					<NcButton v-if="smartList === 'myDay'" :to="{ name: 'suggestions' }" variant="secondary">
						<template #icon>
							<NcIconSvgWrapper :path="mdiLightbulbOutline" />
						</template>
						{{ t('minnodo', 'Suggestions') }}
					</NcButton>
					<NcActions
						v-else-if="smartList === 'planned'"
						:menuName="plannedFilterName(filter)"
						forceName
						variant="tertiary">
						<template #icon>
							<NcIconSvgWrapper :path="mdiFilterVariant" />
						</template>
						<NcActionRadio
							v-for="option in PLANNED_FILTERS"
							:key="option"
							name="planned-filter"
							:value="option"
							:modelValue="filter"
							@update:modelValue="filter = option">
							{{ plannedFilterName(option) }}
						</NcActionRadio>
					</NcActions>
				</div>
			</header>

			<SortBar
				v-if="sort.sortBy !== 'manual'"
				:sortBy="sort.sortBy"
				:reversed="sort.reversed"
				@reverse="store.setSort({ smartList }, sort.sortBy, !sort.reversed)"
				@clear="store.setSort({ smartList }, 'manual')" />

			<AddTaskBar v-if="smartList !== 'completed'" @add="(title, extras) => revealTask(store.addTaskInSmartList(smartList, title, extras))" />

			<template v-for="section in sections" :key="section.key">
				<h3 v-if="section.name !== null" class="smart-list__heading">
					<NcButton
						variant="tertiary"
						:aria-expanded="collapsed.includes(section.key) ? 'false' : 'true'"
						@click="toggle(section.key)">
						<template #icon>
							<NcIconSvgWrapper :path="collapsed.includes(section.key) ? mdiChevronRight : mdiChevronDown" />
						</template>
						<span v-if="section.emoji" aria-hidden="true">{{ section.emoji }}</span>
						{{ section.name }} {{ section.tasks.length }}
					</NcButton>
				</h3>
				<ul v-if="!collapsed.includes(section.key)" class="smart-list__tasks" v-on="reorder.listeners">
					<TaskItem
						v-for="(task, index) in section.tasks"
						:key="task.id"
						:data-reorder-id="task.id"
						:class="smartList === 'myDay' ? reorder.lineAt(index) : {}"
						:task="task"
						:to="taskRoute(task)"
						:selected="task.id === taskId"
						:showList="section.showList"
						:hideMyDay="smartList === 'myDay'"
						@delete="askToDelete(task)" />
				</ul>
			</template>

			<template v-if="completed.length > 0">
				<NcButton
					class="smart-list__completed"
					variant="tertiary"
					:aria-expanded="showCompleted ? 'true' : 'false'"
					@click="showCompleted = !showCompleted">
					<template #icon>
						<NcIconSvgWrapper :path="showCompleted ? mdiChevronDown : mdiChevronRight" />
					</template>
					{{ t('minnodo', 'Completed') }} {{ completed.length }}
				</NcButton>
				<ul v-if="showCompleted" class="smart-list__tasks">
					<TaskItem
						v-for="task in completed"
						:key="task.id"
						:task="task"
						:to="taskRoute(task)"
						:selected="task.id === taskId"
						showList
						hideMyDay
						@delete="askToDelete(task)" />
				</ul>
			</template>

			<NcEmptyContent v-if="empty" :name="emptyText.name" :description="emptyText.description">
				<template #icon>
					<NcIconSvgWrapper :path="SMART_LIST_ICONS[smartList]" />
				</template>
			</NcEmptyContent>
		</template>

		<ConfirmDialog
			v-if="deleting"
			:name="t('minnodo', 'Delete task')"
			:message="t('minnodo', '“{title}” will be permanently deleted.', { title: deleting.title }, undefined, { escape: false, sanitize: false })"
			:confirmLabel="t('minnodo', 'Delete task')"
			@confirm="deleting && deleteTaskWithUndo(deleting.id)"
			@close="deleting = null" />
	</div>
</template>

<style scoped>
.smart-list {
	display: flex;
	flex-direction: column;
	gap: calc(var(--default-grid-baseline) * 3);
	max-width: 900px;
	margin: 0 auto;
	padding: calc(var(--default-grid-baseline) * 4);
	/* Room for the button that opens the navigation on small screens. */
	padding-inline-start: calc(var(--default-clickable-area) + var(--default-grid-baseline) * 4);
}

.smart-list__loading {
	margin-top: 20vh;
}

.smart-list__header {
	display: flex;
	align-items: flex-start;
	justify-content: space-between;
	gap: calc(var(--default-grid-baseline) * 2);
}

.smart-list__name {
	display: flex;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2);
	margin: 0;
	font-size: 24px;
	line-height: var(--default-clickable-area);
}

.smart-list__date {
	margin: 0;
	color: var(--color-text-maxcontrast);
}

.smart-list__tools {
	display: flex;
	align-items: center;
	gap: var(--default-grid-baseline);
}

.smart-list__heading {
	margin: 0;
	font-size: inherit;
}

.smart-list__tasks {
	display: flex;
	flex-direction: column;
	gap: var(--default-grid-baseline);
	margin: 0;
	padding: 0;
	list-style: none;
}

.smart-list__completed {
	align-self: flex-start;
}
</style>
