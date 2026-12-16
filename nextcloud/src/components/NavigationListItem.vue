<script setup lang="ts">
import type { ListGroup, TaskList } from '../api/types.ts'

import { mdiContentCopy, mdiDelete, mdiFormatListBulleted, mdiHomeOutline, mdiPencil } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActionCaption from '@nextcloud/vue/components/NcActionCaption'
import NcActionSeparator from '@nextcloud/vue/components/NcActionSeparator'
import NcAppNavigationItem from '@nextcloud/vue/components/NcAppNavigationItem'
import NcCounterBubble from '@nextcloud/vue/components/NcCounterBubble'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import { themeOf } from '../model/themes.ts'
import { useSyncStore } from '../store/sync.ts'
import { copyName, listName } from './listName.ts'
import { accent } from './themes.ts'

/**
 * A list in the navigation, with its icon in the colour of its theme, the number of its open tasks
 * and its menu: rename and delete for its owner, duplicate for anyone, and the group to put it in
 * for anyone with groups (docs/spec.md#list-groups).
 * With the setting Show right-click menus, right-clicking it opens the menu. The navigation makes
 * it draggable and a place to drop on.
 */
const props = defineProps<{
	list: TaskList
	/** The group it is in, if any. */
	groupId: string | null
	/** The user's groups. */
	groups: readonly ListGroup[]
	active: boolean
}>()

const emit = defineEmits<{
	rename: []
	delete: []
}>()

const store = useSyncStore()
const router = useRouter()
const name = computed(() => listName(props.list))
const owner = computed(() => !props.list.isDefault && store.isOwner(props.list.id))
const iconColor = computed(() => accent(themeOf(props.list.theme).accent))
const menuOpen = ref(false)

/**
 * Copies the list, and opens the copy.
 */
function duplicate(): void {
	const copyId = store.duplicateList(props.list.id, copyName(props.list))
	if (copyId !== null) {
		void router.push({ name: 'list', params: { listId: copyId } })
	}
}

/**
 * Opens the list's menu on a right-click, instead of the browser's, when the setting Show
 * right-click menus is on.
 *
 * @param event the right-click
 */
function openMenu(event: MouseEvent): void {
	if (store.settings.rightClickMenus) {
		event.preventDefault()
		// Not the menu of the group the list is in.
		event.stopPropagation()
		menuOpen.value = true
	}
}
</script>

<template>
	<NcAppNavigationItem
		v-model:menuOpen="menuOpen"
		:name="name.text"
		:to="{ name: 'list', params: { listId: list.id } }"
		:active="active"
		@contextmenu="openMenu">
		<template #icon>
			<span v-if="name.emoji" class="list-emoji" aria-hidden="true">{{ name.emoji }}</span>
			<NcIconSvgWrapper v-else :path="list.isDefault ? mdiHomeOutline : mdiFormatListBulleted" :style="{ color: iconColor }" />
		</template>
		<template #counter>
			<NcCounterBubble v-if="store.openCount(list.id) > 0" :count="store.openCount(list.id)" />
		</template>
		<template #actions>
			<template v-if="owner">
				<NcActionButton closeAfterClick @click="emit('rename')">
					<template #icon>
						<NcIconSvgWrapper :path="mdiPencil" />
					</template>
					{{ t('minnodo', 'Rename list') }}
				</NcActionButton>
				<NcActionButton closeAfterClick @click="emit('delete')">
					<template #icon>
						<NcIconSvgWrapper :path="mdiDelete" />
					</template>
					{{ t('minnodo', 'Delete list') }}
				</NcActionButton>
			</template>
			<NcActionButton closeAfterClick @click="duplicate">
				<template #icon>
					<NcIconSvgWrapper :path="mdiContentCopy" />
				</template>
				{{ t('minnodo', 'Duplicate list') }}
			</NcActionButton>
			<template v-if="groups.length > 0 && !list.isDefault">
				<NcActionSeparator />
				<NcActionCaption :name="t('minnodo', 'Group')" />
				<NcActionButton
					type="radio"
					value=""
					:modelValue="groupId ?? ''"
					closeAfterClick
					@update:modelValue="store.setListGroup(list.id, null)">
					{{ t('minnodo', 'No group') }}
				</NcActionButton>
				<NcActionButton
					v-for="group in groups"
					:key="group.id"
					type="radio"
					:value="group.id"
					:modelValue="groupId ?? ''"
					closeAfterClick
					@update:modelValue="store.setListGroup(list.id, group.id)">
					{{ group.name }}
				</NcActionButton>
			</template>
		</template>
	</NcAppNavigationItem>
</template>

<style scoped>
.list-emoji {
	font-size: 18px;
	line-height: 1;
}
</style>
