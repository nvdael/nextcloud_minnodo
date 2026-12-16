<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import type { Task } from '../api/types.ts'

import { mdiCheckAll, mdiMagnify } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref } from 'vue'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcEmptyContent from '@nextcloud/vue/components/NcEmptyContent'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import ConfirmDialog from '../components/ConfirmDialog.vue'
import TaskItem from '../components/TaskItem.vue'
import { deleteTaskWithUndo } from '../components/deleteTask.ts'
import { listName } from '../components/listName.ts'
import { searchWords } from '../model/search.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * The results of search in the middle, by list (docs/spec.md#search). Completed tasks show only when
 * the user asks for them.
 */
const props = defineProps<{
	query: string
	/** The task open in the sidebar, if any. */
	taskId?: string
}>()

const store = useSyncStore()
const showCompleted = ref(false)
const deleting = ref<Task | null>(null)

const hasWords = computed(() => searchWords(props.query).length > 0)
const results = computed(() => store.search(props.query))
const groups = computed(() => results.value
	.map((result) => ({
		list: result.list,
		name: listName(result.list),
		tasks: showCompleted.value ? [...result.open, ...result.completed] : result.open,
	}))
	.filter((group) => group.tasks.length > 0))
const completedCount = computed(() => results.value.reduce((count, result) => count + result.completed.length, 0))

/**
 * The address that opens a task in the sidebar, next to the results.
 *
 * @param task the task
 */
function taskRoute(task: Task): RouteLocationRaw {
	return { name: 'search-task', params: { taskId: task.id }, query: { q: props.query } }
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
	<div class="search-view">
		<NcLoadingIcon v-if="!store.loaded" :size="44" class="search-view__loading" />
		<template v-else>
			<header class="search-view__header">
				<h2 class="search-view__name">
					<NcIconSvgWrapper :path="mdiMagnify" />
					{{ hasWords ? t('minnodo', 'Searching for “{query}”', { query: query.trim() }, undefined, { escape: false, sanitize: false }) : t('minnodo', 'Search') }}
				</h2>
				<NcButton
					v-if="completedCount > 0"
					variant="tertiary"
					:aria-pressed="showCompleted ? 'true' : 'false'"
					@click="showCompleted = !showCompleted">
					<template #icon>
						<NcIconSvgWrapper :path="mdiCheckAll" />
					</template>
					{{ showCompleted ? t('minnodo', 'Hide completed tasks') : t('minnodo', 'Show completed tasks') }}
				</NcButton>
			</header>

			<section v-for="group in groups" :key="group.list.id" class="search-view__group">
				<h3 class="search-view__heading">
					<span v-if="group.name.emoji" aria-hidden="true">{{ group.name.emoji }}</span>
					{{ group.name.text }}
					<span class="search-view__count">{{ group.tasks.length }}</span>
				</h3>
				<ul class="search-view__tasks">
					<TaskItem
						v-for="task in group.tasks"
						:key="task.id"
						:task="task"
						:to="taskRoute(task)"
						:selected="task.id === taskId"
						@delete="askToDelete(task)" />
				</ul>
			</section>

			<NcEmptyContent
				v-if="groups.length === 0"
				:name="hasWords ? t('minnodo', 'No tasks found') : t('minnodo', 'Search your tasks')"
				:description="hasWords
					? (completedCount > 0 ? t('minnodo', 'Only completed tasks match. Show them, or try other words.') : t('minnodo', 'Try other words.'))
					: t('minnodo', 'Search finds tasks by their title, note and steps.')">
				<template #icon>
					<NcIconSvgWrapper :path="mdiMagnify" />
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
.search-view {
	display: flex;
	flex-direction: column;
	gap: calc(var(--default-grid-baseline) * 3);
	max-width: 900px;
	margin: 0 auto;
	padding: calc(var(--default-grid-baseline) * 4);
	/* Room for the button that opens the navigation on small screens. */
	padding-inline-start: calc(var(--default-clickable-area) + var(--default-grid-baseline) * 4);
}

.search-view__loading {
	margin-top: 20vh;
}

.search-view__header {
	display: flex;
	/* On a phone the button goes under the heading. */
	flex-wrap: wrap;
	align-items: flex-start;
	justify-content: space-between;
	gap: calc(var(--default-grid-baseline) * 2);
}

.search-view__name {
	display: flex;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2);
	margin: 0;
	font-size: 24px;
	line-height: var(--default-clickable-area);
	overflow-wrap: anywhere;
}

.search-view__group {
	display: flex;
	flex-direction: column;
	gap: var(--default-grid-baseline);
}

.search-view__heading {
	display: flex;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2);
	margin: 0;
	padding-inline-start: calc(var(--default-grid-baseline) * 2);
	font-size: inherit;
	font-weight: bold;
}

.search-view__count {
	color: var(--color-text-maxcontrast);
	font-weight: normal;
}

.search-view__tasks {
	display: flex;
	flex-direction: column;
	gap: var(--default-grid-baseline);
	margin: 0;
	padding: 0;
	list-style: none;
}
</style>
