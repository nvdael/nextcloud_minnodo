<script setup lang="ts">
import type { Task } from '../api/types.ts'

import { mdiLightbulbOutline, mdiPlus } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { useRouter } from 'vue-router'
import NcAppSidebar from '@nextcloud/vue/components/NcAppSidebar'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcEmptyContent from '@nextcloud/vue/components/NcEmptyContent'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { useSyncStore } from '../store/sync.ts'
import { dateLabel, isOverdue } from './dates.ts'
import { listName } from './listName.ts'
import { useShortcut } from './shortcuts.ts'
import { suggestionGroupName } from './smartLists.ts'

/**
 * The suggestions for My Day on the right: tasks to add to it, in groups (docs/spec.md#my-day).
 * Escape closes them.
 */
const store = useSyncStore()
const router = useRouter()

/**
 * Closes the suggestions, back to My Day.
 */
function close(): void {
	void router.push({ name: 'myDay' })
}

useShortcut('Escape', close)

/**
 * The name of a task's list.
 *
 * @param task the task
 */
function listText(task: Task): string {
	const list = store.list(task.listId)
	return list === null ? '' : listName(list).text
}
</script>

<template>
	<NcAppSidebar
		:name="t('minnodo', 'Suggestions')"
		:subname="t('minnodo', 'Tasks to add to My Day')"
		@close="close">
		<div class="suggestions">
			<section v-for="group in store.suggestions" :key="group.group">
				<h3 class="suggestions__heading">
					{{ suggestionGroupName(group.group) }}
				</h3>
				<ul class="suggestions__tasks">
					<li v-for="task in group.tasks" :key="task.id" class="suggestion">
						<div class="suggestion__main">
							<span class="suggestion__title">{{ task.title }}</span>
							<span class="suggestion__meta">
								<span>{{ listText(task) }}</span>
								<span v-if="task.dueDate !== null" :class="{ 'suggestion__due--overdue': isOverdue(task.dueDate) }">
									{{ dateLabel(task.dueDate) }}
								</span>
							</span>
						</div>
						<NcButton
							variant="tertiary"
							:aria-label="t('minnodo', 'Add “{title}” to My Day', { title: task.title }, undefined, { escape: false, sanitize: false })"
							:title="t('minnodo', 'Add to My Day')"
							@click="store.addToMyDay(task.id)">
							<template #icon>
								<NcIconSvgWrapper :path="mdiPlus" />
							</template>
						</NcButton>
					</li>
				</ul>
			</section>
			<NcEmptyContent
				v-if="store.suggestions.length === 0"
				:name="t('minnodo', 'No suggestions right now')"
				:description="t('minnodo', 'Overdue tasks, tasks due soon and tasks you added recently appear here.')">
				<template #icon>
					<NcIconSvgWrapper :path="mdiLightbulbOutline" />
				</template>
			</NcEmptyContent>
		</div>
	</NcAppSidebar>
</template>

<style scoped>
.suggestions {
	display: flex;
	flex-direction: column;
	gap: calc(var(--default-grid-baseline) * 4);
	padding: calc(var(--default-grid-baseline) * 2);
}

.suggestions__heading {
	margin: 0 0 var(--default-grid-baseline);
	font-size: inherit;
	font-weight: bold;
}

.suggestions__tasks {
	display: flex;
	flex-direction: column;
	gap: var(--default-grid-baseline);
	margin: 0;
	padding: 0;
	list-style: none;
}

.suggestion {
	display: flex;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2);
	padding-inline-start: calc(var(--default-grid-baseline) * 2);
	border-radius: var(--border-radius-element, var(--border-radius-large));
	box-shadow: 0 0 0 1px var(--color-border);
}

.suggestion__main {
	display: flex;
	flex: 1 1 auto;
	flex-direction: column;
	min-width: 0;
	padding: var(--default-grid-baseline) 0;
}

.suggestion__title {
	overflow-wrap: anywhere;
}

.suggestion__meta {
	display: flex;
	gap: calc(var(--default-grid-baseline) * 2);
	color: var(--color-text-maxcontrast);
	font-size: var(--font-size-small, 13px);
}

.suggestion__due--overdue {
	color: var(--color-text-error, var(--color-error));
}
</style>
