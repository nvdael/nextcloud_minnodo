<script setup lang="ts">
import type { Sharee } from '../api/types.ts'
import type { Person } from './sharing.ts'

import { mdiClose, mdiContentCopy, mdiLinkOff, mdiLinkVariantPlus, mdiRefresh } from '@mdi/js'
import { showError, showSuccess } from '@nextcloud/dialogs'
import { t } from '@nextcloud/l10n'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcDialog from '@nextcloud/vue/components/NcDialog'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcListItemIcon from '@nextcloud/vue/components/NcListItemIcon'
import NcSelect from '@nextcloud/vue/components/NcSelect'
import NcTextField from '@nextcloud/vue/components/NcTextField'
import ConfirmDialog from './ConfirmDialog.vue'
import { searchSharees } from '../api/share.ts'
import { useSyncStore } from '../store/sync.ts'
import { listName } from './listName.ts'
import { inviteUrl, peopleOf, shareErrorMessage } from './sharing.ts'

/**
 * Who has a list (docs/spec.md#sharing-and-assigning). Its owner adds users and groups, found with
 * Nextcloud's search for sharing, removes them, turns the invite link on, makes a new one or turns
 * it off, and stops sharing. A member sees who has the list, and can leave it.
 */
const props = defineProps<{
	listId: string
}>()

const emit = defineEmits<{
	close: []
}>()

/** A user or group found, as NcSelect shows it. */
interface Option extends Sharee {
	key: string
	user?: string
	isNoUser: boolean
	subname: string
}

const store = useSyncStore()
const list = computed(() => store.list(props.listId))
const owner = computed(() => store.isOwner(props.listId))
const people = computed(() => list.value === null ? [] : peopleOf(list.value))
const link = computed(() => list.value?.inviteToken ? inviteUrl(list.value.inviteToken) : null)

const options = ref<Option[]>([])
const searching = ref(false)
const busy = ref(false)
const confirming = ref<'stop' | 'leave' | null>(null)
let searchTimer: ReturnType<typeof setTimeout> | undefined
let lastSearch = 0

// The list is gone, for example after leaving it: nothing to show.
watch(list, (current) => {
	if (current === null) {
		emit('close')
	}
})

// Who joined with the link since the last sync is shown at once.
onMounted(() => void store.sync())
onBeforeUnmount(() => clearTimeout(searchTimer))

/**
 * Searches users and groups to share with, a moment after the user stops typing. Those who have
 * the list already are left out.
 *
 * @param search what the user typed
 */
function search(search: string): void {
	clearTimeout(searchTimer)
	const query = search.trim()
	if (query === '') {
		options.value = []
		searching.value = false
		return
	}
	searching.value = true
	searchTimer = setTimeout(async () => {
		const number = ++lastSearch
		try {
			const found = await searchSharees(query)
			if (number !== lastSearch) {
				return
			}
			const have = new Set(people.value.map((person) => `${person.type}:${person.id}`))
			options.value = found.filter((sharee) => !have.has(`${sharee.type}:${sharee.id}`)).map(toOption)
		} catch {
			options.value = []
		} finally {
			if (number === lastSearch) {
				searching.value = false
			}
		}
	}, 300)
}

/**
 * A user or group found, as NcSelect shows it.
 *
 * @param sharee the user or group
 */
function toOption(sharee: Sharee): Option {
	return sharee.type === 'user'
		? { ...sharee, key: `user:${sharee.id}`, user: sharee.id, isNoUser: false, subname: '' }
		: { ...sharee, key: `group:${sharee.id}`, isNoUser: true, subname: t('minnodo', 'Group') }
}

/**
 * Runs a call for sharing, and tells the user when it failed.
 *
 * @param call the call
 */
async function run(call: () => Promise<unknown>): Promise<void> {
	busy.value = true
	try {
		await call()
	} catch (error) {
		showError(shareErrorMessage(error))
	} finally {
		busy.value = false
	}
}

/**
 * Adds the user or group picked in the search.
 *
 * @param option what was picked, or null when the field was cleared
 */
function add(option: Option | null): void {
	if (option !== null) {
		options.value = []
		void run(() => store.addMember(props.listId, option.type, option.id))
	}
}

/**
 * Removes a member.
 *
 * @param person the member
 */
function remove(person: Person): void {
	if (person.memberId !== null) {
		const memberId = person.memberId
		void run(() => store.removeMember(props.listId, memberId))
	}
}

/**
 * Copies the invite link.
 */
async function copyLink(): Promise<void> {
	if (link.value === null) {
		return
	}
	try {
		await navigator.clipboard.writeText(link.value)
		showSuccess(t('minnodo', 'Link copied'))
	} catch {
		showError(t('minnodo', 'The link could not be copied. Select it and copy it yourself.'))
	}
}

/**
 * Goes ahead with what the user confirmed: stopping sharing, or leaving the list.
 */
function confirmed(): void {
	if (confirming.value === 'stop') {
		void run(() => store.stopSharing(props.listId))
	} else if (confirming.value === 'leave') {
		void run(() => store.leaveList(props.listId))
	}
}
</script>

<template>
	<NcDialog
		v-if="list !== null"
		:name="t('minnodo', 'Share list')"
		size="normal"
		@closing="emit('close')">
		<div class="share-dialog">
			<p class="share-dialog__list">
				{{ listName(list).emoji }} {{ listName(list).text }}
			</p>

			<NcSelect
				v-if="owner"
				:modelValue="null"
				:options="options"
				:loading="searching"
				:disabled="busy"
				:filterBy="() => true"
				label="displayName"
				:inputLabel="t('minnodo', 'Add people or groups')"
				:placeholder="t('minnodo', 'Search for people or groups')"
				@search="search"
				@update:modelValue="add">
				<template #option="option">
					<NcListItemIcon
						:name="option.displayName"
						:subname="option.subname"
						:user="option.user"
						:isNoUser="option.isNoUser"
						:iconClass="option.isNoUser ? 'icon-group' : undefined"
						:avatarSize="32" />
				</template>
			</NcSelect>

			<ul class="share-dialog__people" :aria-label="t('minnodo', 'People with access')">
				<li v-for="person in people" :key="person.key" class="share-dialog__person">
					<NcListItemIcon
						:name="person.name"
						:subname="person.role === 'owner' ? t('minnodo', 'Owner') : person.type === 'group' ? t('minnodo', 'Group') : ''"
						:user="person.type === 'user' ? person.id : undefined"
						:isNoUser="person.type === 'group'"
						:iconClass="person.type === 'group' ? 'icon-group' : undefined"
						:avatarSize="32">
						<NcButton
							v-if="owner && person.memberId !== null"
							variant="tertiary"
							:disabled="busy"
							:aria-label="t('minnodo', 'Remove {name}', { name: person.name }, undefined, { escape: false, sanitize: false })"
							:title="t('minnodo', 'Remove {name}', { name: person.name }, undefined, { escape: false, sanitize: false })"
							@click="remove(person)">
							<template #icon>
								<NcIconSvgWrapper :path="mdiClose" />
							</template>
						</NcButton>
					</NcListItemIcon>
				</li>
			</ul>

			<section v-if="owner" class="share-dialog__link" :aria-label="t('minnodo', 'Invite link')">
				<h3 class="share-dialog__heading">
					{{ t('minnodo', 'Invite link') }}
				</h3>
				<template v-if="link !== null">
					<p class="share-dialog__hint">
						{{ t('minnodo', 'Anyone with an account on this Nextcloud who opens the link can join the list.') }}
					</p>
					<div class="share-dialog__link-row">
						<NcTextField
							:modelValue="link"
							:label="t('minnodo', 'Invite link')"
							readonly
							@focus="($event: FocusEvent) => ($event.target as HTMLInputElement).select()" />
						<NcButton :disabled="busy" @click="copyLink">
							<template #icon>
								<NcIconSvgWrapper :path="mdiContentCopy" />
							</template>
							{{ t('minnodo', 'Copy link') }}
						</NcButton>
						<NcActions :aria-label="t('minnodo', 'Link options')" :disabled="busy" forceMenu>
							<NcActionButton closeAfterClick @click="run(() => store.createInviteLink(listId))">
								<template #icon>
									<NcIconSvgWrapper :path="mdiRefresh" />
								</template>
								{{ t('minnodo', 'Create a new link') }}
							</NcActionButton>
							<NcActionButton closeAfterClick @click="run(() => store.turnOffInviteLink(listId))">
								<template #icon>
									<NcIconSvgWrapper :path="mdiLinkOff" />
								</template>
								{{ t('minnodo', 'Limit access to current members') }}
							</NcActionButton>
						</NcActions>
					</div>
				</template>
				<NcButton v-else :disabled="busy" @click="run(() => store.createInviteLink(listId))">
					<template #icon>
						<NcIconSvgWrapper :path="mdiLinkVariantPlus" />
					</template>
					{{ t('minnodo', 'Create invite link') }}
				</NcButton>
			</section>
		</div>

		<template #actions>
			<NcButton
				v-if="owner && (people.length > 1 || link !== null)"
				variant="error"
				:disabled="busy"
				@click="confirming = 'stop'">
				{{ t('minnodo', 'Stop sharing') }}
			</NcButton>
			<NcButton
				v-else-if="!owner"
				variant="error"
				:disabled="busy"
				@click="confirming = 'leave'">
				{{ t('minnodo', 'Leave list') }}
			</NcButton>
		</template>

		<ConfirmDialog
			v-if="confirming === 'stop'"
			:name="t('minnodo', 'Stop sharing')"
			:message="t('minnodo', 'Everyone but you loses access to “{name}”, and the invite link stops working.', { name: listName(list).text }, undefined, { escape: false, sanitize: false })"
			:confirmLabel="t('minnodo', 'Stop sharing')"
			@confirm="confirmed"
			@close="confirming = null" />
		<ConfirmDialog
			v-if="confirming === 'leave'"
			:name="t('minnodo', 'Leave list')"
			:message="t('minnodo', '“{name}” and its tasks will no longer be in your lists.', { name: listName(list).text }, undefined, { escape: false, sanitize: false })"
			:confirmLabel="t('minnodo', 'Leave list')"
			@confirm="confirmed"
			@close="confirming = null" />
	</NcDialog>
</template>

<style scoped>
.share-dialog {
	display: flex;
	flex-direction: column;
	gap: calc(var(--default-grid-baseline) * 3);
	padding-bottom: calc(var(--default-grid-baseline) * 2);
}

.share-dialog__list {
	margin: 0;
	color: var(--color-text-maxcontrast);
}

.share-dialog__people {
	display: flex;
	flex-direction: column;
	gap: var(--default-grid-baseline);
	margin: 0;
	padding: 0;
	list-style: none;
}

.share-dialog__person :deep(.option) {
	width: 100%;
}

.share-dialog__heading {
	margin: 0 0 var(--default-grid-baseline);
	font-size: var(--default-font-size);
	font-weight: bold;
}

.share-dialog__hint {
	margin: 0 0 var(--default-grid-baseline);
	color: var(--color-text-maxcontrast);
}

.share-dialog__link-row {
	display: flex;
	align-items: flex-end;
	gap: var(--default-grid-baseline);
}

.share-dialog__link-row > * {
	flex: 0 0 auto;
}

.share-dialog__link-row > :first-child {
	flex: 1 1 auto;
	min-width: 0;
}
</style>
