<script setup lang="ts">
import type { TaskList } from '../api/types.ts'
import type { SmartListId } from '../model/smartLists.ts'

import { mdiCogOutline, mdiDelete, mdiFormatListBulleted, mdiHomeOutline, mdiPencil, mdiPlus } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcAppNavigation from '@nextcloud/vue/components/NcAppNavigation'
import NcAppNavigationItem from '@nextcloud/vue/components/NcAppNavigationItem'
import NcAppNavigationNewItem from '@nextcloud/vue/components/NcAppNavigationNewItem'
import NcCounterBubble from '@nextcloud/vue/components/NcCounterBubble'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import ConfirmDialog from './ConfirmDialog.vue'
import RenameDialog from './RenameDialog.vue'
import SettingsDialog from './SettingsDialog.vue'
import { shownSmartLists } from '../model/smartLists.ts'
import { useSyncStore } from '../store/sync.ts'
import { listName } from './listName.ts'
import { SMART_LIST_ICONS, smartListName } from './smartLists.ts'

/**
 * The navigation on the left: the smart lists, the lists, New list, and the settings at the bottom
 * (docs/spec.md#web-client).
 */
const store = useSyncStore()
const router = useRouter()
const route = useRoute()

const shown = computed(() => shownSmartLists(
	store.settings,
	(smartList) => smartList === 'completed' ? store.completedByList.length === 0 : (store.smartCounts[smartList] ?? 0) === 0,
	(route.meta.smartList as SmartListId | undefined) ?? null,
))

const activeListId = computed(() => typeof route.params.listId === 'string' ? route.params.listId : null)
const defaultList = computed(() => store.lists.filter((list) => list.isDefault))
const ownLists = computed(() => store.lists.filter((list) => !list.isDefault))

const renaming = ref<TaskList | null>(null)
const deleting = ref<TaskList | null>(null)
const settingsOpen = ref(false)

/**
 * Creates a list and opens it.
 *
 * @param name the name typed
 */
function create(name: string): void {
	const trimmed = name.trim()
	if (trimmed === '') {
		return
	}
	const listId = store.createList(trimmed)
	void router.push({ name: 'list', params: { listId } })
}

/**
 * Deletes a list, after asking when the setting Confirm before deleting is on.
 *
 * @param list the list
 */
function askToDelete(list: TaskList): void {
	if (store.settings.confirmDelete) {
		deleting.value = list
	} else {
		deleteList(list)
	}
}

/**
 * Deletes a list, and leaves it if it is open.
 *
 * @param list the list
 */
function deleteList(list: TaskList): void {
	if (route.params.listId === list.id) {
		void router.push({ name: 'myDay' })
	}
	store.deleteList(list.id)
}
</script>

<template>
	<NcAppNavigation :aria-label="t('minnodo', 'Lists')">
		<template #list>
			<NcAppNavigationItem
				v-for="smartList in shown"
				:key="smartList"
				:name="smartListName(smartList)"
				:to="{ name: smartList }"
				:active="route.meta.smartList === smartList">
				<template #icon>
					<NcIconSvgWrapper :path="SMART_LIST_ICONS[smartList]" />
				</template>
				<template #counter>
					<NcCounterBubble v-if="(store.smartCounts[smartList] ?? 0) > 0" :count="store.smartCounts[smartList] ?? 0" />
				</template>
			</NcAppNavigationItem>
			<NcAppNavigationItem
				v-for="list in [...defaultList, ...ownLists]"
				:key="list.id"
				:class="{ 'navigation-first-list': list.id === ownLists[0]?.id }"
				:name="listName(list).text"
				:to="{ name: 'list', params: { listId: list.id } }"
				:active="list.id === activeListId">
				<template #icon>
					<span v-if="listName(list).emoji" class="list-emoji" aria-hidden="true">{{ listName(list).emoji }}</span>
					<NcIconSvgWrapper v-else :path="list.isDefault ? mdiHomeOutline : mdiFormatListBulleted" />
				</template>
				<template #counter>
					<NcCounterBubble v-if="store.openCount(list.id) > 0" :count="store.openCount(list.id)" />
				</template>
				<template v-if="!list.isDefault && store.isOwner(list.id)" #actions>
					<NcActionButton closeAfterClick @click="renaming = list">
						<template #icon>
							<NcIconSvgWrapper :path="mdiPencil" />
						</template>
						{{ t('minnodo', 'Rename list') }}
					</NcActionButton>
					<NcActionButton closeAfterClick @click="askToDelete(list)">
						<template #icon>
							<NcIconSvgWrapper :path="mdiDelete" />
						</template>
						{{ t('minnodo', 'Delete list') }}
					</NcActionButton>
				</template>
			</NcAppNavigationItem>
			<NcAppNavigationNewItem
				:name="t('minnodo', 'New list')"
				:editPlaceholder="t('minnodo', 'New list')"
				@newItem="create">
				<template #icon>
					<NcIconSvgWrapper :path="mdiPlus" />
				</template>
			</NcAppNavigationNewItem>
		</template>
		<template #footer>
			<ul class="app-navigation-entry__settings">
				<NcAppNavigationItem :name="t('minnodo', 'Settings')" @click="settingsOpen = true">
					<template #icon>
						<NcIconSvgWrapper :path="mdiCogOutline" />
					</template>
				</NcAppNavigationItem>
			</ul>
		</template>
	</NcAppNavigation>

	<SettingsDialog v-model:open="settingsOpen" />

	<RenameDialog
		v-if="renaming"
		:value="renaming.name"
		@rename="(name) => renaming && store.renameList(renaming.id, name)"
		@close="renaming = null" />

	<ConfirmDialog
		v-if="deleting"
		:name="t('minnodo', 'Delete list')"
		:message="t('minnodo', '“{name}” and its tasks will be permanently deleted.', { name: deleting.name }, undefined, { escape: false, sanitize: false })"
		:confirmLabel="t('minnodo', 'Delete list')"
		@confirm="deleting && deleteList(deleting)"
		@close="deleting = null" />
</template>

<style scoped>
/* A line between the smart lists with Tasks and the user's own lists, as in To Do. */
.navigation-first-list {
	margin-top: var(--default-grid-baseline);
	padding-top: var(--default-grid-baseline);
	border-top: 1px solid var(--color-border);
}

.list-emoji {
	font-size: 18px;
	line-height: 1;
}
</style>
