<script setup lang="ts">
import type { ImportSource } from '../api/imports.ts'
import type { ListGroup, TaskList } from '../api/types.ts'
import type { SmartListId } from '../model/smartLists.ts'
import type { DragItem } from './drag.ts'

import { mdiCogOutline, mdiFolderOutline, mdiFolderPlusOutline, mdiPencil, mdiPlus, mdiUngroup } from '@mdi/js'
import { showError } from '@nextcloud/dialogs'
import { t } from '@nextcloud/l10n'
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcAppNavigation from '@nextcloud/vue/components/NcAppNavigation'
import NcAppNavigationItem from '@nextcloud/vue/components/NcAppNavigationItem'
import NcAppNavigationNewItem from '@nextcloud/vue/components/NcAppNavigationNewItem'
import NcCounterBubble from '@nextcloud/vue/components/NcCounterBubble'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import ConfirmDialog from './ConfirmDialog.vue'
import ImportDialog from './ImportDialog.vue'
import NavigationListItem from './NavigationListItem.vue'
import NavigationSearch from './NavigationSearch.vue'
import RenameDialog from './RenameDialog.vue'
import SettingsDialog from './SettingsDialog.vue'
import ShareDialog from './ShareDialog.vue'
import { shownSmartLists } from '../model/smartLists.ts'
import { useSyncStore } from '../store/sync.ts'
import { dragged, endDrag, inUpperHalf, startDrag } from './drag.ts'
import { listName } from './listName.ts'
import { shareErrorMessage } from './sharing.ts'
import { openNavigation, SHORTCUTS, useShortcut } from './shortcuts.ts'
import { SMART_LIST_ICONS, smartListName } from './smartLists.ts'

/**
 * The navigation on the left: the smart lists, the default list, the user's lists and groups in
 * their own order, New list and New group, and the settings at the bottom (docs/spec.md#web-client).
 *
 * Lists and groups can be dragged to another place, and a list into a group. A task dragged from
 * the list in the middle can be dropped on another list, to move it there, or on My Day, to add it
 * to My Day (docs/spec.md#working-with-tasks). The key L starts a new list.
 */
const store = useSyncStore()
const router = useRouter()
const route = useRoute()

/** Something in the navigation to drop on. */
type Target =
	| { kind: 'smart', id: SmartListId }
	| { kind: 'list', id: string, groupId: string | null, isDefault: boolean }
	| { kind: 'group', id: string }

/** Where a drop would go: before or after the target, or into it. */
type Place = 'before' | 'after' | 'into'

const shown = computed(() => shownSmartLists(
	store.settings,
	(smartList) => smartList === 'completed' ? store.completedByList.length === 0 : (store.smartCounts[smartList] ?? 0) === 0,
	(route.meta.smartList as SmartListId | undefined) ?? null,
))

const activeListId = computed(() => typeof route.params.listId === 'string' ? route.params.listId : null)
const entries = computed(() => store.navigationTree.entries)
const groups = computed(() => entries.value.flatMap((entry) => entry.kind === 'group' ? [entry.group] : []))

const renaming = ref<TaskList | null>(null)
const renamingGroup = ref<ListGroup | null>(null)
const deleting = ref<TaskList | null>(null)
const sharing = ref<TaskList | null>(null)
const leaving = ref<TaskList | null>(null)
const settingsOpen = ref(false)
const importing = ref<ImportSource | null>(null)
const newList = useTemplateRef<InstanceType<typeof NcAppNavigationNewItem>>('newList')

useShortcut(SHORTCUTS.newList, async () => {
	openNavigation()
	await nextTick()
	newList.value?.handleNewItem()
})
/** The group whose menu is open, if any. */
const groupMenu = ref<string | null>(null)

const COLLAPSED_KEY = 'minnodo:collapsedGroups'
/** The groups the user folded shut; kept on this device only (docs/data-model.md#list-group-minnodo_list_groups-personal). */
const collapsed = ref<string[]>(readCollapsed())
watch(collapsed, (ids) => {
	try {
		localStorage.setItem(COLLAPSED_KEY, JSON.stringify(ids))
	} catch {
		// Without storage, groups open again on the next visit.
	}
})

/** Where the dragged item would be dropped, if anywhere. */
const hint = ref<{ id: string, place: Place } | null>(null)
watch(dragged, (item) => {
	if (item === null) {
		hint.value = null
	}
})

/**
 * The groups that were folded shut on this device.
 */
function readCollapsed(): string[] {
	try {
		const ids: unknown = JSON.parse(localStorage.getItem(COLLAPSED_KEY) ?? '[]')
		return Array.isArray(ids) ? ids.filter((id): id is string => typeof id === 'string') : []
	} catch {
		return []
	}
}

/**
 * Folds a group open or shut.
 *
 * @param groupId the group
 * @param open whether it is open
 */
function setOpen(groupId: string, open: boolean): void {
	collapsed.value = open ? collapsed.value.filter((id) => id !== groupId) : [...collapsed.value, groupId]
}

/**
 * Opens a group's menu on a right-click, instead of the browser's, when the setting Show
 * right-click menus is on.
 *
 * @param event the right-click
 * @param groupId the group
 */
function openGroupMenu(event: MouseEvent, groupId: string): void {
	if (store.settings.rightClickMenus) {
		event.preventDefault()
		groupMenu.value = groupId
	}
}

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
 * Creates a group at the bottom.
 *
 * @param name the name typed
 */
function createGroup(name: string): void {
	const trimmed = name.trim()
	if (trimmed !== '') {
		store.createGroup(trimmed)
	}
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

/**
 * Leaves a list someone else owns. When it is open, the page goes back to the start once the list
 * is gone.
 *
 * @param list the list
 */
async function leave(list: TaskList): Promise<void> {
	try {
		await store.leaveList(list.id)
	} catch (error) {
		showError(shareErrorMessage(error))
	}
}

/**
 * The row of a navigation item, without the lists of a group under it.
 *
 * @param event a drag event on the item
 */
function rowOf(event: DragEvent): Element {
	const item = event.currentTarget as HTMLElement
	return item.querySelector(':scope > .app-navigation-entry') ?? item
}

/**
 * Where the dragged item would go when dropped on a target, or null when it cannot be dropped
 * there.
 *
 * @param item the dragged item
 * @param target the target
 * @param event the drag event
 */
function placeFor(item: DragItem, target: Target, event: DragEvent): Place | null {
	switch (item.kind) {
		case 'task':
			if (target.kind === 'smart') {
				return target.id === 'myDay' && !store.isInMyDay(item.id) ? 'into' : null
			}
			return target.kind === 'list' && target.id !== item.listId ? 'into' : null
		case 'list': {
			if (target.kind === 'group') {
				// The top of a group's row puts the list before the group, the rest into it.
				const rect = rowOf(event).getBoundingClientRect()
				return event.clientY < rect.top + rect.height / 4 ? 'before' : 'into'
			}
			if (target.kind === 'list' && !target.isDefault && target.id !== item.id) {
				return inUpperHalf(event, rowOf(event)) ? 'before' : 'after'
			}
			return null
		}
		case 'group':
			if ((target.kind === 'group' && target.id !== item.id) || (target.kind === 'list' && !target.isDefault && target.groupId === null)) {
				return inUpperHalf(event, rowOf(event)) ? 'before' : 'after'
			}
			return null
	}
	return null
}

/**
 * Shows where the dragged item would go, if it can go to this target. Otherwise the event goes on
 * to the group around it, if any.
 *
 * @param event the dragover event
 * @param target the target
 */
function onDragover(event: DragEvent, target: Target): void {
	const item = dragged.value
	const place = item === null ? null : placeFor(item, target, event)
	if (place === null) {
		return
	}
	event.preventDefault()
	event.stopPropagation()
	if (event.dataTransfer !== null) {
		event.dataTransfer.dropEffect = 'move'
	}
	hint.value = { id: target.id, place }
}

/**
 * Hides the hint when the pointer leaves its target.
 *
 * @param event the dragleave event
 * @param target the target
 */
function onDragleave(event: DragEvent, target: Target): void {
	if (hint.value?.id === target.id && !(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node | null)) {
		hint.value = null
	}
}

/**
 * Drops the dragged item on a target.
 *
 * @param event the drop event
 * @param target the target
 */
function onDrop(event: DragEvent, target: Target): void {
	const item = dragged.value
	const place = hint.value?.id === target.id ? hint.value.place : null
	if (item === null || place === null) {
		return
	}
	event.preventDefault()
	event.stopPropagation()
	hint.value = null
	if (item.kind === 'task') {
		if (target.kind === 'smart') {
			store.addToMyDay(item.id)
		} else {
			store.moveTaskToList(item.id, target.id)
		}
	} else if (item.kind === 'list' && target.kind === 'group' && place === 'into') {
		store.moveList(item.id, target.id, 0)
		setOpen(target.id, true)
	} else if (item.kind === 'list') {
		const groupId = target.kind === 'list' ? target.groupId : null
		store.moveList(item.id, groupId, indexAt(groupId, item.id, target.id, place))
	} else if (item.kind === 'group') {
		store.moveGroup(item.id, indexAt(null, item.id, target.id, place))
	}
	endDrag()
}

/**
 * The place a dragged item goes to among the others at its level: before or after the target.
 *
 * @param groupId the group of that level, or null for the top level
 * @param movedId the dragged item
 * @param targetId the item it is dropped on
 * @param place before or after it
 */
function indexAt(groupId: string | null, movedId: string, targetId: string, place: Place): number {
	const level = groupId === null
		? entries.value.map((entry) => entry.kind === 'list' ? entry.list.id : entry.group.id)
		: entries.value.flatMap((entry) => entry.kind === 'group' && entry.group.id === groupId ? entry.lists.map((list) => list.id) : [])
	const others = level.filter((id) => id !== movedId)
	const index = others.indexOf(targetId)
	return index === -1 ? others.length : index + (place === 'after' ? 1 : 0)
}

/**
 * The classes that show a hint on a target.
 *
 * @param id the target's ID
 */
function hintClass(id: string): Record<string, boolean> {
	return {
		'nav-drop--before': hint.value?.id === id && hint.value.place === 'before',
		'nav-drop--after': hint.value?.id === id && hint.value.place === 'after',
		'nav-drop--into': hint.value?.id === id && hint.value.place === 'into',
	}
}
</script>

<template>
	<NcAppNavigation :aria-label="t('minnodo', 'Lists')">
		<template #search>
			<NavigationSearch />
		</template>
		<template #list>
			<NcAppNavigationItem
				v-for="smartList in shown"
				:key="smartList"
				:class="hintClass(smartList)"
				:name="smartListName(smartList)"
				:to="{ name: smartList }"
				:active="route.meta.smartList === smartList"
				@dragover="onDragover($event, { kind: 'smart', id: smartList })"
				@dragleave="onDragleave($event, { kind: 'smart', id: smartList })"
				@drop="onDrop($event, { kind: 'smart', id: smartList })">
				<template #icon>
					<NcIconSvgWrapper :path="SMART_LIST_ICONS[smartList]" />
				</template>
				<template #counter>
					<NcCounterBubble v-if="(store.smartCounts[smartList] ?? 0) > 0" :count="store.smartCounts[smartList] ?? 0" />
				</template>
			</NcAppNavigationItem>

			<NavigationListItem
				v-if="store.defaultList"
				:class="hintClass(store.defaultList.id)"
				:list="store.defaultList"
				:groupId="null"
				:groups="groups"
				:active="store.defaultList.id === activeListId"
				@dragover="onDragover($event, { kind: 'list', id: store.defaultList.id, groupId: null, isDefault: true })"
				@dragleave="onDragleave($event, { kind: 'list', id: store.defaultList.id, groupId: null, isDefault: true })"
				@drop="onDrop($event, { kind: 'list', id: store.defaultList.id, groupId: null, isDefault: true })" />

			<template v-for="(entry, index) in entries" :key="entry.kind === 'list' ? entry.list.id : entry.group.id">
				<NavigationListItem
					v-if="entry.kind === 'list'"
					:class="{ ...hintClass(entry.list.id), 'navigation-first-entry': index === 0 }"
					:list="entry.list"
					:groupId="null"
					:groups="groups"
					:active="entry.list.id === activeListId"
					draggable="true"
					@dragstart.stop="startDrag($event, { kind: 'list', id: entry.list.id })"
					@dragend="endDrag"
					@dragover="onDragover($event, { kind: 'list', id: entry.list.id, groupId: null, isDefault: false })"
					@dragleave="onDragleave($event, { kind: 'list', id: entry.list.id, groupId: null, isDefault: false })"
					@drop="onDrop($event, { kind: 'list', id: entry.list.id, groupId: null, isDefault: false })"
					@share="sharing = entry.list"
					@rename="renaming = entry.list"
					@delete="askToDelete(entry.list)"
					@leave="leaving = entry.list" />
				<NcAppNavigationItem
					v-else
					:class="{ ...hintClass(entry.group.id), 'navigation-first-entry': index === 0 }"
					:name="entry.group.name"
					allowCollapse
					:open="!collapsed.includes(entry.group.id)"
					:menuOpen="groupMenu === entry.group.id"
					draggable="true"
					@update:open="(open: boolean) => setOpen(entry.group.id, open)"
					@update:menuOpen="(open: boolean) => groupMenu = open ? entry.group.id : null"
					@contextmenu="openGroupMenu($event, entry.group.id)"
					@dragstart.stop="startDrag($event, { kind: 'group', id: entry.group.id })"
					@dragend="endDrag"
					@dragover="onDragover($event, { kind: 'group', id: entry.group.id })"
					@dragleave="onDragleave($event, { kind: 'group', id: entry.group.id })"
					@drop="onDrop($event, { kind: 'group', id: entry.group.id })">
					<template #icon>
						<NcIconSvgWrapper :path="mdiFolderOutline" />
					</template>
					<template #actions>
						<NcActionButton closeAfterClick @click="renamingGroup = entry.group">
							<template #icon>
								<NcIconSvgWrapper :path="mdiPencil" />
							</template>
							{{ t('minnodo', 'Rename group') }}
						</NcActionButton>
						<NcActionButton closeAfterClick @click="store.ungroup(entry.group.id)">
							<template #icon>
								<NcIconSvgWrapper :path="mdiUngroup" />
							</template>
							{{ t('minnodo', 'Ungroup lists') }}
						</NcActionButton>
					</template>
					<NavigationListItem
						v-for="list in entry.lists"
						:key="list.id"
						:class="hintClass(list.id)"
						:list="list"
						:groupId="entry.group.id"
						:groups="groups"
						:active="list.id === activeListId"
						draggable="true"
						@dragstart.stop="startDrag($event, { kind: 'list', id: list.id })"
						@dragend="endDrag"
						@dragover="onDragover($event, { kind: 'list', id: list.id, groupId: entry.group.id, isDefault: false })"
						@dragleave="onDragleave($event, { kind: 'list', id: list.id, groupId: entry.group.id, isDefault: false })"
						@drop="onDrop($event, { kind: 'list', id: list.id, groupId: entry.group.id, isDefault: false })"
						@share="sharing = list"
						@rename="renaming = list"
						@delete="askToDelete(list)"
						@leave="leaving = list" />
				</NcAppNavigationItem>
			</template>

			<NcAppNavigationNewItem
				ref="newList"
				:class="{ 'navigation-first-entry': entries.length === 0 }"
				:name="t('minnodo', 'New list')"
				:editPlaceholder="t('minnodo', 'New list')"
				@newItem="create">
				<template #icon>
					<NcIconSvgWrapper :path="mdiPlus" />
				</template>
			</NcAppNavigationNewItem>
			<NcAppNavigationNewItem
				:name="t('minnodo', 'New group')"
				:editPlaceholder="t('minnodo', 'New group')"
				@newItem="createGroup">
				<template #icon>
					<NcIconSvgWrapper :path="mdiFolderPlusOutline" />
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

	<SettingsDialog v-model:open="settingsOpen" @import="(source) => importing = source" />

	<ImportDialog v-if="importing" :source="importing" @close="importing = null" />

	<RenameDialog
		v-if="renaming"
		:value="renaming.name"
		@rename="(name) => renaming && store.renameList(renaming.id, name)"
		@close="renaming = null" />

	<RenameDialog
		v-if="renamingGroup"
		:name="t('minnodo', 'Rename group')"
		:value="renamingGroup.name"
		@rename="(name) => renamingGroup && store.renameGroup(renamingGroup.id, name)"
		@close="renamingGroup = null" />

	<ConfirmDialog
		v-if="deleting"
		:name="t('minnodo', 'Delete list')"
		:message="t('minnodo', '“{name}” and its tasks will be permanently deleted.', { name: deleting.name }, undefined, { escape: false, sanitize: false })"
		:confirmLabel="t('minnodo', 'Delete list')"
		@confirm="deleting && deleteList(deleting)"
		@close="deleting = null" />

	<ShareDialog v-if="sharing" :listId="sharing.id" @close="sharing = null" />

	<ConfirmDialog
		v-if="leaving"
		:name="t('minnodo', 'Leave list')"
		:message="t('minnodo', '“{name}” and its tasks will no longer be in your lists.', { name: listName(leaving).text }, undefined, { escape: false, sanitize: false })"
		:confirmLabel="t('minnodo', 'Leave list')"
		@confirm="leaving && leave(leaving)"
		@close="leaving = null" />
</template>

<style scoped>
/* A line between the smart lists with Tasks and the user's own lists and groups, as in To Do. */
.navigation-first-entry {
	margin-top: var(--default-grid-baseline);
	padding-top: var(--default-grid-baseline);
	border-top: 1px solid var(--color-border);
}

/* Where a dragged list or group would go, or the list a dragged task would move to. */
.nav-drop--before > :deep(.app-navigation-entry) {
	box-shadow: inset 0 2px 0 var(--color-primary-element);
}

.nav-drop--after > :deep(.app-navigation-entry) {
	box-shadow: inset 0 -2px 0 var(--color-primary-element);
}

.nav-drop--into > :deep(.app-navigation-entry) {
	outline: 2px solid var(--color-primary-element);
	outline-offset: -2px;
}
</style>
