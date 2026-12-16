<script setup lang="ts">
import { t } from '@nextcloud/l10n'
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { useSyncStore } from '../store/sync.ts'
import { dateLabel } from './dates.ts'
import { listName } from './listName.ts'

/**
 * A list as it is printed: its name and its open tasks, in the order the list shows them, with
 * their due dates and steps (docs/spec.md#your-own-lists). Only there while printing: the page then
 * prints this and nothing else.
 */
const props = defineProps<{
	listId: string
}>()

const store = useSyncStore()
const list = computed(() => store.list(props.listId))
const tasks = computed(() => store.openTasksOf(props.listId))

onMounted(() => document.body.classList.add('minnodo-printing'))
onBeforeUnmount(() => document.body.classList.remove('minnodo-printing'))
</script>

<template>
	<Teleport to="body">
		<article v-if="list !== null" class="minnodo-print">
			<h1>{{ listName(list).emoji }} {{ listName(list).text }}</h1>
			<ul class="minnodo-print__tasks">
				<li v-for="task in tasks" :key="task.id" class="minnodo-print__task">
					<div class="minnodo-print__title">
						<span aria-hidden="true">☐</span>
						{{ task.title }}
						<span v-if="task.important" :title="t('minnodo', 'Important')">★</span>
					</div>
					<div v-if="task.dueDate !== null" class="minnodo-print__due">
						{{ t('minnodo', 'Due {date}', { date: dateLabel(task.dueDate) }, undefined, { escape: false, sanitize: false }) }}
					</div>
					<ul v-if="store.stepsOf(task.id).length > 0" class="minnodo-print__steps">
						<li v-for="step in store.stepsOf(task.id)" :key="step.id">
							<!-- U+FE0E asks for the plain glyph, so a ticked box is not drawn as an emoji. -->
							<span aria-hidden="true">{{ step.done ? '☑︎' : '☐' }}</span>
							{{ step.title }}
						</li>
					</ul>
				</li>
			</ul>
		</article>
	</Teleport>
</template>

<style>
/* Not scoped: printing hides the rest of the page, which lives outside this component. */
.minnodo-print {
	display: none;
}

@media print {
	body.minnodo-printing > :not(.minnodo-print) {
		display: none !important;
	}

	body.minnodo-printing {
		overflow: visible !important;
		height: auto !important;
		background: white !important;
	}

	body.minnodo-printing .minnodo-print {
		display: block;
		color: black;
		font-size: 12pt;
	}

	.minnodo-print h1 {
		margin: 0 0 12pt;
		font-size: 18pt;
	}

	.minnodo-print ul {
		margin: 0;
		padding: 0;
		list-style: none;
	}

	.minnodo-print__task {
		padding: 6pt 0;
		border-bottom: 1px solid #ccc;
		break-inside: avoid;
	}

	.minnodo-print__due {
		margin-inline-start: 18pt;
		color: #555;
		font-size: 10pt;
	}

	.minnodo-print__steps {
		margin-inline-start: 18pt !important;
		font-size: 11pt;
	}
}
</style>
