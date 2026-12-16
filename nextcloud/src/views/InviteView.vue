<script setup lang="ts">
import type { Invite } from '../api/types.ts'

import { mdiAccountMultiplePlusOutline, mdiLinkOff } from '@mdi/js'
import { showError } from '@nextcloud/dialogs'
import { n, t } from '@nextcloud/l10n'
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcEmptyContent from '@nextcloud/vue/components/NcEmptyContent'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import { fetchInvite, statusOf } from '../api/share.ts'
import { shareErrorMessage } from '../components/sharing.ts'
import { useSyncStore } from '../store/sync.ts'

/**
 * Joining a list with its invite link: the list's name and owner, with a button to join it, or to
 * open it for someone who has it already (docs/spec.md#joining-with-a-link).
 */
const props = defineProps<{
	token: string
}>()

const store = useSyncStore()
const router = useRouter()

const invite = ref<Invite | null>(null)
/** Why there is no invite to show: the link does not work, or the server was not reached. */
const problem = ref<'gone' | 'offline' | null>(null)
const joining = ref(false)
/** The list's name, with its emoji: the default list, which has a name of its own, is never shared. */
const name = computed(() => invite.value?.name ?? '')
const description = computed(() => {
	if (invite.value === null) {
		return ''
	}
	const shares = t('minnodo', '{owner} shares this list.', { owner: invite.value.ownerName }, undefined, { escape: false, sanitize: false })
	return invite.value.memberCount === 0
		? shares
		: `${shares} ${n('minnodo', '%n other person has access.', '%n other people have access.', invite.value.memberCount)}`
})

watch(() => props.token, async (token) => {
	invite.value = null
	problem.value = null
	try {
		invite.value = await fetchInvite(token)
	} catch (error) {
		problem.value = statusOf(error) === null ? 'offline' : 'gone'
	}
}, { immediate: true })

/**
 * Opens the list.
 *
 * @param listId the list
 */
function open(listId: string): void {
	void router.replace({ name: 'list', params: { listId } })
}

/**
 * Joins the list, and opens it once it is synced.
 */
async function join(): Promise<void> {
	joining.value = true
	try {
		open(await store.joinList(props.token))
	} catch (error) {
		showError(shareErrorMessage(error))
	} finally {
		joining.value = false
	}
}
</script>

<template>
	<div class="invite-view">
		<NcLoadingIcon v-if="invite === null && problem === null" :size="44" class="invite-view__loading" />
		<NcEmptyContent
			v-else-if="invite !== null"
			:name="t('minnodo', 'Join “{name}”', { name }, undefined, { escape: false, sanitize: false })"
			:description="description">
			<template #icon>
				<NcIconSvgWrapper :path="mdiAccountMultiplePlusOutline" />
			</template>
			<template #action>
				<NcButton v-if="invite.isMember" variant="primary" @click="invite && open(invite.listId)">
					{{ t('minnodo', 'Open list') }}
				</NcButton>
				<NcButton
					v-else
					variant="primary"
					:disabled="joining"
					@click="join">
					<template v-if="joining" #icon>
						<NcLoadingIcon />
					</template>
					{{ t('minnodo', 'Join list') }}
				</NcButton>
			</template>
		</NcEmptyContent>
		<NcEmptyContent
			v-else-if="problem === 'gone'"
			:name="t('minnodo', 'This invite link does not work')"
			:description="t('minnodo', 'It was turned off or replaced by a new link. Ask the owner of the list for a new one.')">
			<template #icon>
				<NcIconSvgWrapper :path="mdiLinkOff" />
			</template>
		</NcEmptyContent>
		<NcEmptyContent
			v-else
			:name="t('minnodo', 'No connection to the server')"
			:description="t('minnodo', 'Try again later.')">
			<template #icon>
				<NcIconSvgWrapper :path="mdiLinkOff" />
			</template>
		</NcEmptyContent>
	</div>
</template>

<style scoped>
.invite-view {
	display: flex;
	flex-direction: column;
	align-items: center;
	height: 100%;
	padding: calc(var(--default-grid-baseline) * 4);
}

.invite-view__loading {
	margin-top: 20vh;
}
</style>
