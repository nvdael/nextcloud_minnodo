<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import type { Task } from '../api/types.ts'

import { mdiCheckCircleOutline, mdiChevronDown, mdiChevronRight, mdiFormatListChecks } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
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
import { LIST_SORT_ORDERS } from '../components/sorting.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * A list in the middle: its name with the sort menu and the list's menu, the bar to add a task,
 * the tasks, and the completed tasks under their own heading (docs/spec.md#web-client). In the
 * list's own order the tasks can be dragged to another place.
 */
const props = defineProps<{
	listId: string
	/** The task open in the sidebar, if any. */
	taskId?: string
}>()

const store = useSyncStore()
const router = useRouter()

const list = computed(() => store.list(props.listId))
const name = computed(() => list.value === null ? null : listName(list.value))
const open = computed(() => list.value === null ? [] : store.openTasksOf(list.value.id))
const completed = computed(() => list.value === null ? [] : store.completedTasksOf(list.value.id))
const pref = computed(() => store.listPref(props.listId))

const reorder = useReorder({
	kind: 'task',
	ids: () => open.value.map((task) => task.id),
	enabled: () => pref.value.sortBy === 'manual',
	move: (taskId, index) => store.moveTask(taskId, index),
})

/** Whether the completed tasks are folded open; on this device only. */
const showCompleted = ref(true)
const deleting = ref<Task | null>(null)

// A list that is gone, or was never there, leads back to the start.
watch([() => store.loaded, list], ([loaded, current]) => {
	if (loaded && current === null) {
		void router.replace({ name: 'myDay' })
	}
})

/**
 * The address that opens a task in the sidebar, next to this list.
 *
 * @param task the task
 */
function taskRoute(task: Task): RouteLocationRaw {
	return { name: 'list-task', params: { listId: props.listId, taskId: task.id } }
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
	<div class="list-view">
		<NcLoadingIcon v-if="!store.loaded" :size="44" class="list-view__loading" />
		<template v-else-if="list !== null && name !== null">
			<header class="list-view__header">
				<h2 class="list-view__name">
					<span v-if="name.emoji" aria-hidden="true">{{ name.emoji }}</span>
					{{ name.text }}
				</h2>
				<SortMenu
					:orders="LIST_SORT_ORDERS"
					:sortBy="pref.sortBy"
					@sort="(sortBy) => store.setSort({ listId }, sortBy)" />
				<NcActions :aria-label="t('minnodo', 'List options')" forceMenu variant="tertiary">
					<NcActionButton closeAfterClick @click="store.setListPref(listId, { showCompleted: !pref.showCompleted })">
						<template #icon>
							<NcIconSvgWrapper :path="mdiCheckCircleOutline" />
						</template>
						{{ pref.showCompleted ? t('minnodo', 'Hide completed tasks') : t('minnodo', 'Show completed tasks') }}
					</NcActionButton>
				</NcActions>
			</header>

			<SortBar
				v-if="pref.sortBy !== 'manual'"
				:sortBy="pref.sortBy"
				:reversed="pref.sortReversed"
				@reverse="store.setSort({ listId }, pref.sortBy, !pref.sortReversed)"
				@clear="store.setSort({ listId }, 'manual')" />

			<AddTaskBar @add="(title, extras) => list && store.addTask(list.id, title, extras)" />

			<ul class="list-view__tasks" v-on="reorder.listeners">
				<TaskItem
					v-for="(task, index) in open"
					:key="task.id"
					:data-reorder-id="task.id"
					:class="reorder.lineAt(index)"
					:task="task"
					:to="taskRoute(task)"
					:selected="task.id === taskId"
					@delete="askToDelete(task)" />
			</ul>

			<template v-if="completed.length > 0 && pref.showCompleted">
				<NcButton
					class="list-view__completed"
					variant="tertiary"
					:aria-expanded="showCompleted ? 'true' : 'false'"
					@click="showCompleted = !showCompleted">
					<template #icon>
						<NcIconSvgWrapper :path="showCompleted ? mdiChevronDown : mdiChevronRight" />
					</template>
					{{ t('minnodo', 'Completed') }} {{ completed.length }}
				</NcButton>
				<ul v-if="showCompleted" class="list-view__tasks">
					<TaskItem
						v-for="task in completed"
						:key="task.id"
						:task="task"
						:to="taskRoute(task)"
						:selected="task.id === taskId"
						@delete="askToDelete(task)" />
				</ul>
			</template>

			<NcEmptyContent
				v-if="open.length === 0 && completed.length === 0"
				:name="t('minnodo', 'No tasks yet')"
				:description="t('minnodo', 'Tasks you add appear here.')">
				<template #icon>
					<NcIconSvgWrapper :path="mdiFormatListChecks" />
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
.list-view {
	display: flex;
	flex-direction: column;
	gap: calc(var(--default-grid-baseline) * 3);
	max-width: 900px;
	margin: 0 auto;
	padding: calc(var(--default-grid-baseline) * 4);
	/* Room for the button that opens the navigation on small screens. */
	padding-inline-start: calc(var(--default-clickable-area) + var(--default-grid-baseline) * 4);
}

.list-view__loading {
	margin-top: 20vh;
}

.list-view__header {
	display: flex;
	align-items: center;
	gap: var(--default-grid-baseline);
}

.list-view__name {
	flex: 1 1 auto;
	min-width: 0;
	margin: 0;
	font-size: 24px;
	line-height: var(--default-clickable-area);
}

.list-view__tasks {
	display: flex;
	flex-direction: column;
	gap: var(--default-grid-baseline);
	margin: 0;
	padding: 0;
	list-style: none;
}

.list-view__completed {
	align-self: flex-start;
}
</style>
