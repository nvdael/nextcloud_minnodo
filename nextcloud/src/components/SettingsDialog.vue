<script setup lang="ts">
import type { SwitchSettingKey } from '../model/settings.ts'

import { t } from '@nextcloud/l10n'
import NcAppSettingsDialog from '@nextcloud/vue/components/NcAppSettingsDialog'
import NcAppSettingsSection from '@nextcloud/vue/components/NcAppSettingsSection'
import NcFormBox from '@nextcloud/vue/components/NcFormBox'
import NcFormBoxSwitch from '@nextcloud/vue/components/NcFormBoxSwitch'
import CategorySettings from './CategorySettings.vue'
import ShortcutSettings from './ShortcutSettings.vue'
import { SMART_LIST_SETTINGS, SMART_LISTS } from '../model/smartLists.ts'
import { useSyncStore } from '../store/sync.ts'
import { smartListName } from './smartLists.ts'

/**
 * The user's settings (docs/spec.md#your-settings). Each change is saved at once and synced, so
 * it is the same on every device. Settings whose feature is not built yet are left out.
 */
const open = defineModel<boolean>('open', { required: true })

const store = useSyncStore()

const general: { key: SwitchSettingKey, label: string }[] = [
	{ key: 'confirmDelete', label: t('minnodo', 'Confirm before deleting') },
	{ key: 'addToTop', label: t('minnodo', 'Add new tasks on top') },
	{ key: 'starredToTop', label: t('minnodo', 'Move starred tasks to top') },
	{ key: 'completionSound', label: t('minnodo', 'Play completion sound') },
	{ key: 'dueTodayInMyDay', label: t('minnodo', 'Show “Due today” tasks in My Day') },
	{ key: 'rightClickMenus', label: t('minnodo', 'Show right-click menus') },
]
const notifications: { key: SwitchSettingKey, label: string, description: string }[] = [
	{ key: 'remindersEnabled', label: t('minnodo', 'Reminders'), description: t('minnodo', 'Be reminded of tasks at the time you chose.') },
	{
		key: 'sharedListActivity',
		label: t('minnodo', 'Shared list activity'),
		description: t('minnodo', 'Hear when others change a list you share, assign a task to you or share a list with you.'),
	},
	{
		key: 'nextcloudNotifications',
		label: t('minnodo', 'Also via Nextcloud notifications'),
		description: t('minnodo', 'Show reminders and activity in shared lists in Nextcloud’s notifications too, on the web and in Nextcloud’s apps.'),
	},
]
const smartLists = SMART_LISTS.flatMap((smartList) => {
	const key = SMART_LIST_SETTINGS[smartList]
	return key === undefined ? [] : [{ key, label: smartListName(smartList) }]
})
</script>

<template>
	<NcAppSettingsDialog v-model:open="open" :name="t('minnodo', 'Settings')" showNavigation>
		<NcAppSettingsSection id="general" :name="t('minnodo', 'General')">
			<NcFormBox>
				<NcFormBoxSwitch
					v-for="setting in general"
					:key="setting.key"
					:modelValue="store.settings[setting.key]"
					:label="setting.label"
					@update:modelValue="(value: boolean) => store.setSetting(setting.key, value)" />
			</NcFormBox>
		</NcAppSettingsSection>
		<NcAppSettingsSection id="smart-lists" :name="t('minnodo', 'Smart lists')">
			<NcFormBox>
				<NcFormBoxSwitch
					v-for="setting in smartLists"
					:key="setting.key"
					:modelValue="store.settings[setting.key]"
					:label="setting.label"
					@update:modelValue="(value: boolean) => store.setSetting(setting.key, value)" />
			</NcFormBox>
			<NcFormBox>
				<NcFormBoxSwitch
					:modelValue="store.settings.autoHideEmptySmartLists"
					:label="t('minnodo', 'Auto-hide empty smart lists')"
					@update:modelValue="(value: boolean) => store.setSetting('autoHideEmptySmartLists', value)" />
			</NcFormBox>
		</NcAppSettingsSection>
		<NcAppSettingsSection id="notifications" :name="t('minnodo', 'Notifications')">
			<NcFormBox>
				<NcFormBoxSwitch
					v-for="setting in notifications"
					:key="setting.key"
					:modelValue="store.settings[setting.key]"
					:label="setting.label"
					:description="setting.description"
					@update:modelValue="(value: boolean) => store.setSetting(setting.key, value)" />
			</NcFormBox>
		</NcAppSettingsSection>
		<NcAppSettingsSection id="categories" :name="t('minnodo', 'Categories')">
			<CategorySettings />
		</NcAppSettingsSection>
		<NcAppSettingsSection id="shortcuts" :name="t('minnodo', 'Keyboard shortcuts')">
			<ShortcutSettings />
		</NcAppSettingsSection>
	</NcAppSettingsDialog>
</template>
