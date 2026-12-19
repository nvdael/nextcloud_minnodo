<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import type { Task } from '../api/types.ts'

import { mdiAccountMultiplePlusOutline, mdiCheckCircleOutline, mdiChevronDown, mdiChevronRight, mdiContentCopy, mdiExitToApp, mdiFormatListChecks, mdiPalette, mdiPrinter } from '@mdi/js'
import { showError } from '@nextcloud/dialogs'
import { t } from '@nextcloud/l10n'
import { computed, nextTick, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcAvatar from '@nextcloud/vue/components/NcAvatar'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcEmptyContent from '@nextcloud/vue/components/NcEmptyContent'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import AddTaskBar from '../components/AddTaskBar.vue'
import ConfirmDialog from '../components/ConfirmDialog.vue'
import PrintList from '../components/PrintList.vue'
import ShareDialog from '../components/ShareDialog.vue'
import SortBar from '../components/SortBar.vue'
import SortMenu from '../components/SortMenu.vue'
import TaskItem from '../components/TaskItem.vue'
import ThemeBackground from '../components/ThemeBackground.vue'
import ThemeDialog from '../components/ThemeDialog.vue'
import { deleteTaskWithUndo } from '../components/deleteTask.ts'
import { useReorder } from '../components/drag.ts'
import { copyName, listName } from '../components/listName.ts'
import { revealTask } from '../components/revealTask.ts'
import { peopleOf, shareErrorMessage } from '../components/sharing.ts'
import { LIST_SORT_ORDERS } from '../components/sorting.ts'
import { accent, tint } from '../components/themes.ts'
import { themeOf } from '../model/themes.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * A list in the middle, on its theme: its name with the people who have it, the Share list button,
 * the sort menu and the list's menu, the bar to add a task, the tasks, and the completed tasks
 * under their own heading (docs/spec.md#web-client). In the list's own order the tasks can be
 * dragged to another place. The list's menu also changes its theme (for its owner), copies it,
 * prints it, and lets a member leave it.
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
const theme = computed(() => themeOf(list.value?.theme ?? ''))
const themeStyle = computed(() => ({
	'--list-accent': accent(theme.value.accent),
	backgroundColor: theme.value.kind === 'color' ? tint(theme.value.color) : undefined,
}))

const reorder = useReorder({
	kind: 'task',
	ids: () => open.value.map((task) => task.id),
	enabled: () => pref.value.sortBy === 'manual',
	move: (taskId, index) => store.moveTask(taskId, index),
})

/** Whether the completed tasks are folded open; on this device only. */
const showCompleted = ref(true)
const deleting = ref<Task | null>(null)
const choosingTheme = ref(false)
const printing = ref(false)
const sharing = ref(false)
const leaving = ref(false)

/** The people of a shared list, for the avatars in the header; at most four are shown. */
const people = computed(() => list.value === null || !store.isShared(list.value.id) ? [] : peopleOf(list.value))
const AVATARS = 4
const peopleLabel = computed(() => t('minnodo', 'People with access: {names}', { names: people.value.map((person) => person.name).join(', ') }, undefined, { escape: false, sanitize: false }))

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
 * Copies the list, and opens the copy.
 */
function duplicate(): void {
	if (list.value === null) {
		return
	}
	const copyId = store.duplicateList(list.value.id, copyName(list.value))
	if (copyId !== null) {
		void router.push({ name: 'list', params: { listId: copyId } })
	}
}

/**
 * Prints the list with the browser's printing: only the list, with its due dates and steps.
 */
async function print(): Promise<void> {
	printing.value = true
	await nextTick()
	window.addEventListener('afterprint', () => {
		printing.value = false
	}, { once: true })
	window.print()
}

/**
 * Leaves the list, which then goes from the navigation and from the screen.
 */
async function leave(): Promise<void> {
	try {
		await store.leaveList(props.listId)
	} catch (error) {
		showError(shareErrorMessage(error))
	}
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
	<div class="list-page" :style="themeStyle">
		<ThemeBackground v-if="theme.kind === 'background'" :background="theme.background" />
		<div class="list-page__scroll">
			<div class="list-view">
				<NcLoadingIcon v-if="!store.loaded" :size="44" class="list-view__loading" />
				<template v-else-if="list !== null && name !== null">
					<header class="list-view__header">
						<h2 class="list-view__name">
							<span v-if="name.emoji" aria-hidden="true">{{ name.emoji }}</span>
							{{ name.text }}
						</h2>
						<button
							v-if="people.length > 0"
							type="button"
							class="list-view__people"
							:aria-label="peopleLabel"
							:title="peopleLabel"
							@click="sharing = true">
							<NcAvatar
								v-for="person in people.slice(0, AVATARS)"
								:key="person.key"
								:user="person.type === 'user' ? person.id : undefined"
								:displayName="person.name"
								:isNoUser="person.type === 'group'"
								:iconClass="person.type === 'group' ? 'icon-group' : undefined"
								:size="28"
								disableMenu
								disableTooltip
								hideStatus />
							<span v-if="people.length > AVATARS" class="list-view__more">+{{ people.length - AVATARS }}</span>
						</button>
						<NcButton
							v-if="!list.isDefault"
							variant="tertiary"
							:aria-label="t('minnodo', 'Share list')"
							:title="t('minnodo', 'Share list')"
							@click="sharing = true">
							<template #icon>
								<NcIconSvgWrapper :path="mdiAccountMultiplePlusOutline" />
							</template>
						</NcButton>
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
							<NcActionButton v-if="store.isOwner(listId)" closeAfterClick @click="choosingTheme = true">
								<template #icon>
									<NcIconSvgWrapper :path="mdiPalette" />
								</template>
								{{ t('minnodo', 'Change theme') }}
							</NcActionButton>
							<NcActionButton closeAfterClick @click="duplicate">
								<template #icon>
									<NcIconSvgWrapper :path="mdiContentCopy" />
								</template>
								{{ t('minnodo', 'Duplicate list') }}
							</NcActionButton>
							<NcActionButton closeAfterClick @click="print">
								<template #icon>
									<NcIconSvgWrapper :path="mdiPrinter" />
								</template>
								{{ t('minnodo', 'Print list') }}
							</NcActionButton>
							<NcActionButton v-if="!store.isOwner(listId)" closeAfterClick @click="leaving = true">
								<template #icon>
									<NcIconSvgWrapper :path="mdiExitToApp" />
								</template>
								{{ t('minnodo', 'Leave list') }}
							</NcActionButton>
						</NcActions>
					</header>

					<SortBar
						v-if="pref.sortBy !== 'manual'"
						:sortBy="pref.sortBy"
						:reversed="pref.sortReversed"
						@reverse="store.setSort({ listId }, pref.sortBy, !pref.sortReversed)"
						@clear="store.setSort({ listId }, 'manual')" />

					<AddTaskBar @add="(title, extras) => list && revealTask(store.addTask(list.id, title, extras))" />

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
				<ThemeDialog v-if="choosingTheme" :listId="listId" @close="choosingTheme = false" />
				<ShareDialog v-if="sharing" :listId="listId" @close="sharing = false" />
				<ConfirmDialog
					v-if="leaving && list !== null"
					:name="t('minnodo', 'Leave list')"
					:message="t('minnodo', '“{name}” and its tasks will no longer be in your lists.', { name: listName(list).text }, undefined, { escape: false, sanitize: false })"
					:confirmLabel="t('minnodo', 'Leave list')"
					@confirm="leave"
					@close="leaving = false" />
				<PrintList v-if="printing" :listId="listId" />
			</div>
		</div>
	</div>
</template>

<style scoped>
/* The theme fills the whole area and stays put; the list scrolls over it. */
.list-page {
	position: relative;
	height: 100%;
}

.list-page__scroll {
	position: absolute;
	inset: 0;
	overflow-y: auto;
}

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
	color: var(--list-accent);
	font-size: 24px;
	line-height: var(--default-clickable-area);
}

.list-view__people {
	display: flex;
	align-items: center;
	min-height: var(--default-clickable-area);
	padding: 0 var(--default-grid-baseline);
	border: none;
	border-radius: var(--border-radius-element, var(--border-radius-large));
	background: none;
	cursor: pointer;
}

.list-view__people:hover,
.list-view__people:focus-visible {
	background-color: var(--color-background-hover);
}

/* The avatars overlap a little, as in To Do. */
.list-view__people > :not(:first-child) {
	margin-inline-start: calc(var(--default-grid-baseline) * -2);
}

.list-view__people :deep(.avatardiv) {
	box-shadow: 0 0 0 2px var(--color-main-background);
}

.list-view__more {
	margin-inline-start: calc(var(--default-grid-baseline) * 2) !important;
	color: var(--color-text-maxcontrast);
	font-size: var(--font-size-small, 13px);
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
