<script setup lang="ts">
import type { ImportCode, ImportList, ImportSource } from '../api/imports.ts'
import type { ImportRun } from '../model/imports.ts'

import { mdiContentCopy, mdiOpenInNew } from '@mdi/js'
import { showError, showSuccess } from '@nextcloud/dialogs'
import { getLanguage, n, t } from '@nextcloud/l10n'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcDialog from '@nextcloud/vue/components/NcDialog'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import NcNoteCard from '@nextcloud/vue/components/NcNoteCard'
import { checkSignIn, failureOf, fetchImportLists, importFiles, importList, importTasks, signOut, startSignIn } from '../api/imports.ts'
import { errorCodeOf } from '../api/share.ts'
import { importHelpUrl } from '../model/help.ts'
import { canPass, isRefusal, newImportRun, runImport } from '../model/imports.ts'
import { browserTimeZone } from '../model/reminders.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * Imports lists from another task app (docs/spec.md#importing): the user signs in there with a
 * code, chooses the lists, and sees how far it is. While it runs the dialog can only be left with
 * Stop. The access to the other app is forgotten when the dialog closes.
 */
const props = defineProps<{
	source: ImportSource
}>()

const emit = defineEmits<{
	close: []
}>()

const store = useSyncStore()
const helpUrl = importHelpUrl(props.source.id, getLanguage())

type Step = 'loading' | 'code' | 'choose' | 'running' | 'done' | 'failed'
const step = ref<Step>('loading')
const code = ref<ImportCode | null>(null)
const lists = ref<ImportList[]>([])
const chosen = ref<string[]>([])
const completed = ref(true)
const run = ref<ImportRun | null>(null)
const stopped = ref(false)
/** Why it failed, for the user. */
const problem = ref('')
/** Whether the user has access to the other app, as far as known. */
let hasAccess = false

let timer: ReturnType<typeof setTimeout> | undefined
let closed = false

const allChosen = computed({
	get: () => chosen.value.length === lists.value.length,
	set: (value) => {
		chosen.value = value ? lists.value.map((list) => list.id) : []
	},
})
const total = computed(() => chosen.value.length)
const counts = computed(() => run.value === null
	? ''
	: [
			n('minnodo', '%n task', '%n tasks', run.value.taskCount),
			...(run.value.fileCount > 0 ? [n('minnodo', '%n file', '%n files', run.value.fileCount)] : []),
		].join(', '))

onMounted(() => {
	window.addEventListener('beforeunload', warn)
	void start()
})
onBeforeUnmount(() => {
	closed = true
	stopped.value = true
	clearTimeout(timer)
	window.removeEventListener('beforeunload', warn)
	// The access also ends with the session, so a failure here does no harm.
	signOut(props.source.id).catch(() => {})
})

/**
 * Lets the browser ask before the page is left while the import runs.
 *
 * @param event the browser's event
 */
function warn(event: BeforeUnloadEvent): void {
	if (step.value === 'running') {
		event.preventDefault()
	}
}

/**
 * Shows what went wrong.
 *
 * @param error what a call threw
 */
function fail(error: unknown): void {
	// For whoever has to find out why.
	// eslint-disable-next-line no-console
	console.error('The import failed', error)
	const name = props.source.name
	switch (errorCodeOf(error)) {
		case 'notSignedIn':
			hasAccess = false
			problem.value = t('minnodo', 'You are no longer signed in to {name}. Sign in again to go on.', { name })
			break
		case 'sourceBusy':
			problem.value = t('minnodo', '{name} is busy. Try again in a few minutes.', { name })
			break
		case 'sourceFailed':
			problem.value = t('minnodo', '{name} cannot be reached or refused. If this keeps happening, ask your administrator to check the settings.', { name })
			break
		default:
			problem.value = t('minnodo', 'Something went wrong. Check your connection and try again.')
	}
	step.value = 'failed'
}

/**
 * Asks for a code to sign in with.
 */
async function start(): Promise<void> {
	step.value = 'loading'
	try {
		code.value = await startSignIn(props.source.id)
		step.value = 'code'
		checkLater(code.value.interval)
	} catch (error) {
		fail(error)
	}
}

/**
 * Checks after a while whether the user has entered the code.
 *
 * @param seconds how long to wait
 */
function checkLater(seconds: number): void {
	if (!closed) {
		timer = setTimeout(check, seconds * 1000)
	}
}

/**
 * Checks whether the user has entered the code, and goes on when they have.
 */
async function check(): Promise<void> {
	try {
		const { status, interval } = await checkSignIn(props.source.id)
		if (closed) {
			return
		}
		if (status === 'waiting') {
			checkLater(interval)
		} else if (status === 'signedIn') {
			await signedIn()
		} else {
			problem.value = status === 'declined'
				? t('minnodo', 'You did not give Minnodo access.')
				: t('minnodo', 'The code has expired.')
			step.value = 'failed'
		}
	} catch (error) {
		fail(error)
	}
}

/**
 * Goes on with an import that was under way, or shows the lists to choose from.
 */
async function signedIn(): Promise<void> {
	hasAccess = true
	if (run.value !== null) {
		await work()
		return
	}
	step.value = 'loading'
	lists.value = await fetchImportLists(props.source.id)
	allChosen.value = true
	step.value = 'choose'
}

/**
 * Starts importing the chosen lists.
 */
function begin(): void {
	const wanted = lists.value.filter((list) => chosen.value.includes(list.id))
	run.value = newImportRun(wanted, completed.value, browserTimeZone())
	void work()
}

/**
 * Does the rest of the import.
 */
async function work(): Promise<void> {
	if (run.value === null) {
		return
	}
	const source = props.source.id
	step.value = 'running'
	try {
		await runImport(run.value, {
			list: (body) => importList(source, body),
			tasks: (body) => importTasks(source, body),
			files: (body) => importFiles(source, body),
			isTemporary: (error) => canPass(failureOf(error)),
			isRefused: (error) => isRefusal(failureOf(error)),
			wait: (seconds) => new Promise((resolve) => {
				setTimeout(resolve, seconds * 1000)
			}),
		}, () => stopped.value)
		step.value = 'done'
	} catch (error) {
		if (stopped.value) {
			step.value = 'done'
		} else {
			fail(error)
		}
	}
	void store.sync()
}

/**
 * Tries again after a failure: goes on where it was, after signing in again when that is needed.
 */
async function retry(): Promise<void> {
	if (!hasAccess) {
		await start()
		return
	}
	try {
		await signedIn()
	} catch (error) {
		fail(error)
	}
}

/**
 * Copies the code.
 */
async function copyCode(): Promise<void> {
	try {
		await navigator.clipboard.writeText(code.value?.code ?? '')
		showSuccess(t('minnodo', 'Code copied'))
	} catch {
		showError(t('minnodo', 'The code could not be copied. Select it and copy it yourself.'))
	}
}
</script>

<template>
	<NcDialog
		:name="t('minnodo', 'Import from {name}', { name: source.name })"
		size="normal"
		:noClose="step === 'running'"
		:closeOnClickOutside="false"
		@closing="emit('close')">
		<div class="import-dialog" aria-live="polite">
			<NcLoadingIcon v-if="step === 'loading'" :size="32" />

			<template v-else-if="step === 'code' && code !== null">
				<p>{{ t('minnodo', 'Open the page of {name}, enter this code and sign in. Minnodo can then read your tasks until the import is done; it never sees your password.', { name: source.name }) }}</p>
				<div class="import-dialog__code-row">
					<code class="import-dialog__code">{{ code.code }}</code>
					<NcButton @click="copyCode">
						<template #icon>
							<NcIconSvgWrapper :path="mdiContentCopy" />
						</template>
						{{ t('minnodo', 'Copy code') }}
					</NcButton>
					<NcButton
						variant="primary"
						:href="code.url"
						target="_blank"
						rel="noopener noreferrer">
						<template #icon>
							<NcIconSvgWrapper :path="mdiOpenInNew" />
						</template>
						{{ t('minnodo', 'Open the page') }}
					</NcButton>
				</div>
				<p class="import-dialog__waiting">
					<NcLoadingIcon :size="20" />
					{{ t('minnodo', 'Waiting until you have signed in…') }}
				</p>
			</template>

			<template v-else-if="step === 'choose'">
				<p v-if="lists.length === 0">
					{{ t('minnodo', 'There are no lists to import.') }}
				</p>
				<template v-else>
					<fieldset class="import-dialog__lists">
						<legend>{{ t('minnodo', 'Which lists do you want to import?') }}</legend>
						<NcCheckboxRadioSwitch v-model="allChosen" :indeterminate="total > 0 && !allChosen">
							{{ t('minnodo', 'All lists') }}
						</NcCheckboxRadioSwitch>
						<NcCheckboxRadioSwitch
							v-for="list in lists"
							:key="list.id"
							v-model="chosen"
							class="import-dialog__list"
							name="import-lists"
							:value="list.id">
							{{ list.isDefault ? t('minnodo', '{name} (goes into your list Tasks)', { name: list.name }, undefined, { escape: false, sanitize: false }) : list.name }}
						</NcCheckboxRadioSwitch>
					</fieldset>
					<NcCheckboxRadioSwitch v-model="completed" type="switch">
						{{ t('minnodo', 'Import completed tasks too') }}
					</NcCheckboxRadioSwitch>
					<NcNoteCard type="info">
						{{ t('minnodo', 'My Day, groups, themes, sharing and your own order of tasks do not come along. If you import a list again, tasks that are still in Minnodo stay as they are.') }}
					</NcNoteCard>
				</template>
			</template>

			<template v-else-if="step === 'running' && run !== null">
				<p class="import-dialog__waiting">
					<NcLoadingIcon :size="20" />
					{{ t('minnodo', 'Importing list {number} of {total}: {name}', { number: Math.min(run.listCount + 1, total), total, name: run.lists[0]?.name ?? '' }, undefined, { escape: false, sanitize: false }) }}
				</p>
				<p>{{ counts }}</p>
				<NcNoteCard v-if="run.waiting" type="warning" :text="t('minnodo', 'No answer yet from {name} or the server. Minnodo tries again by itself.', { name: source.name })" />
				<p class="import-dialog__hint">
					{{ t('minnodo', 'Keep this page open until the import is done.') }}
				</p>
			</template>

			<template v-else-if="step === 'done' && run !== null">
				<NcNoteCard v-if="run.lists.length > 0" type="warning" :text="t('minnodo', 'The import was stopped. What was imported so far is in your lists.')" />
				<NcNoteCard v-else type="success" :text="t('minnodo', 'The import is done.')" />
				<p>{{ n('minnodo', '%n list', '%n lists', run.listCount) }}, {{ counts }}</p>
				<p v-if="run.skippedTasks > 0">
					{{ n('minnodo', '%n task could not be imported.', '%n tasks could not be imported.', run.skippedTasks) }}
				</p>
				<p v-if="run.tasksWithoutFiles > 0">
					{{ n('minnodo', 'The files of %n task could not be fetched.', 'The files of %n tasks could not be fetched.', run.tasksWithoutFiles) }}
				</p>
				<template v-if="run.skippedFiles.length > 0">
					<p>{{ t('minnodo', 'These files were left out, because they are too large, do not fit in your space for attachments or could not be fetched:') }}</p>
					<ul class="import-dialog__skipped">
						<li v-for="(name, index) in run.skippedFiles" :key="index">
							{{ name }}
						</li>
					</ul>
				</template>
			</template>

			<template v-else-if="step === 'failed'">
				<NcNoteCard type="error" :text="problem" />
				<p v-if="run !== null">
					{{ t('minnodo', 'The import is not complete yet.') }} {{ n('minnodo', '%n list', '%n lists', run.listCount) }}, {{ counts }}
				</p>
			</template>

			<a
				v-if="helpUrl !== null && step !== 'loading'"
				class="import-dialog__help"
				:href="helpUrl"
				target="_blank"
				rel="noopener noreferrer">{{ t('minnodo', 'Help with importing') }}</a>
		</div>

		<template #actions>
			<NcButton
				v-if="step === 'choose' && lists.length > 0"
				variant="primary"
				:disabled="total === 0"
				@click="begin">
				{{ t('minnodo', 'Import') }}
			</NcButton>
			<NcButton v-else-if="step === 'running'" :disabled="stopped" @click="stopped = true">
				{{ t('minnodo', 'Stop') }}
			</NcButton>
			<NcButton v-else-if="step === 'failed'" variant="primary" @click="retry">
				{{ t('minnodo', 'Try again') }}
			</NcButton>
			<NcButton v-else-if="step === 'done'" variant="primary" @click="emit('close')">
				{{ t('minnodo', 'Close') }}
			</NcButton>
		</template>
	</NcDialog>
</template>

<style scoped>
.import-dialog {
	display: flex;
	flex-direction: column;
	gap: calc(var(--default-grid-baseline) * 3);
	padding-bottom: calc(var(--default-grid-baseline) * 2);
}

.import-dialog p {
	margin: 0;
}

.import-dialog__code-row {
	display: flex;
	flex-wrap: wrap;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2);
}

.import-dialog__code {
	padding: var(--default-grid-baseline) calc(var(--default-grid-baseline) * 3);
	border-radius: var(--border-radius-element);
	background-color: var(--color-background-dark);
	font-size: 1.5em;
	letter-spacing: 0.1em;
	user-select: all;
}

.import-dialog__waiting {
	display: flex;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2);
}

.import-dialog__hint {
	color: var(--color-text-maxcontrast);
}

.import-dialog__help {
	align-self: flex-start;
	text-decoration: underline;
}

.import-dialog__lists {
	margin: 0;
	padding: 0;
	border: 0;
}

.import-dialog__list {
	margin-inline-start: calc(var(--default-grid-baseline) * 6);
}

.import-dialog__skipped {
	max-height: 200px;
	overflow-y: auto;
	padding-inline-start: calc(var(--default-grid-baseline) * 5);
	list-style: disc;
}
</style>
