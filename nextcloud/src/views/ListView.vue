<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import type { Task } from '../api/types.ts'

import { mdiChevronDown, mdiChevronRight, mdiFormatListChecks } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcEmptyContent from '@nextcloud/vue/components/NcEmptyContent'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import NcTextField from '@nextcloud/vue/components/NcTextField'
import ConfirmDialog from '../components/ConfirmDialog.vue'
import TaskItem from '../components/TaskItem.vue'
import { listName } from '../components/listName.ts'
import { TASK_TITLE_LENGTH } from '../model/lists.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * A list in the middle: its name, the bar to add a task, the tasks, and the completed tasks
 * under their own heading (docs/spec.md#web-client).
 */
const props = defineProps<{
	/** The list; none for the default list. */
	listId?: string
	/** The task open in the sidebar, if any. */
	taskId?: string
}>()

const store = useSyncStore()
const router = useRouter()

const list = computed(() => props.listId === undefined ? store.defaultList : store.list(props.listId))
const name = computed(() => list.value === null ? null : listName(list.value))
const open = computed(() => list.value === null ? [] : store.openTasksOf(list.value.id))
const completed = computed(() => list.value === null ? [] : store.completedTasksOf(list.value.id))

const title = ref('')
const showCompleted = ref(true)
const deleting = ref<Task | null>(null)

// A list that is gone, or was never there, leads back to the start.
watch([() => store.loaded, list], ([loaded, current]) => {
	if (loaded && current === null && props.listId !== undefined) {
		void router.replace({ name: 'home' })
	}
})

/**
 * The address that opens a task in the sidebar, next to this list.
 *
 * @param task the task
 */
function taskRoute(task: Task): RouteLocationRaw {
	return props.listId === undefined
		? { name: 'home-task', params: { taskId: task.id } }
		: { name: 'list-task', params: { listId: props.listId, taskId: task.id } }
}

/**
 * Adds the task typed in the bar.
 */
function add(): void {
	const trimmed = title.value.trim()
	if (list.value === null || trimmed === '') {
		return
	}
	store.addTask(list.value.id, trimmed)
	title.value = ''
}
</script>

<template>
	<div class="list-view">
		<NcLoadingIcon v-if="!store.loaded" :size="44" class="list-view__loading" />
		<template v-else-if="list !== null && name !== null">
			<h2 class="list-view__name">
				<span v-if="name.emoji" aria-hidden="true">{{ name.emoji }}</span>
				{{ name.text }}
			</h2>

			<form class="list-view__add" @submit.prevent="add">
				<NcTextField
					v-model="title"
					:label="t('minnodo', 'Add a task')"
					:maxlength="TASK_TITLE_LENGTH" />
			</form>

			<ul class="list-view__tasks">
				<TaskItem
					v-for="task in open"
					:key="task.id"
					:task="task"
					:to="taskRoute(task)"
					:selected="task.id === taskId"
					@delete="deleting = task" />
			</ul>

			<template v-if="completed.length > 0">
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
						@delete="deleting = task" />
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
			@confirm="deleting && store.deleteTask(deleting.id)"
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

.list-view__name {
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
