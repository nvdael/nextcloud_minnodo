<script setup lang="ts">
import type { AdminSettings, AdminSettingsChange } from '../api/admin.ts'

import { showError } from '@nextcloud/dialogs'
import { getCanonicalLocale, t } from '@nextcloud/l10n'
import { generateUrl } from '@nextcloud/router'
import { computed, nextTick, onMounted, reactive, ref, useTemplateRef } from 'vue'
import NcCheckboxRadioSwitch from '@nextcloud/vue/components/NcCheckboxRadioSwitch'
import NcInputField from '@nextcloud/vue/components/NcInputField'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import NcNoteCard from '@nextcloud/vue/components/NcNoteCard'
import NcSettingsSection from '@nextcloud/vue/components/NcSettingsSection'
import { fetchAdminSettings, saveAdminSettings } from '../api/admin.ts'
import {
	fromGigabytes,
	fromMegabytes,
	isValidAttachmentQuota,
	isValidClientId,
	isValidMaxAttachmentSize,
	isValidPollInterval,
	MAX_POLL_INTERVAL,
	MIN_POLL_INTERVAL,
	parseNumber,
	toGigabytes,
	toMegabytes,
} from '../model/admin.ts'
import { formatSize } from '../model/files.ts'
import { MICROSOFT_SETUP_URL } from '../model/help.ts'

/**
 * The administration page (docs/nextcloud-app.md#administration-settings). A field is saved when
 * it is left or Enter is pressed, if its value is valid; the switch is saved at once.
 */
type Field = 'pollInterval' | 'maxAttachmentSize' | 'attachmentQuota' | 'microsoftClientId'

const settings = ref<AdminSettings | null>(null)
const loadFailed = ref(false)
const text = reactive<Record<Field, string>>({ pollInterval: '', maxAttachmentSize: '', attachmentQuota: '', microsoftClientId: '' })
const invalid = reactive<Record<Field, boolean>>({ pollInterval: false, maxAttachmentSize: false, attachmentQuota: false, microsoftClientId: false })
const saved = reactive<Record<Field, boolean>>({ pollInterval: false, maxAttachmentSize: false, attachmentQuota: false, microsoftClientId: false })
const noLimit = ref(true)
const quotaField = useTemplateRef<InstanceType<typeof NcInputField>>('quotaField')

const basicSettingsUrl = generateUrl('/settings/admin/server')

const phpLimit = computed(() => {
	const value = settings.value
	return value !== null && value.phpUploadLimit !== null && value.phpUploadLimit < value.maxAttachmentSize
		? formatSize(value.phpUploadLimit, getCanonicalLocale())
		: null
})
const cronMissing = computed(() => settings.value !== null && settings.value.backgroundJobsMode !== 'cron')

const quotaHelp = computed(() => {
	if (invalid.attachmentQuota) {
		return t('minnodo', 'A number of GB above 0, with at most one decimal.')
	}
	return text.attachmentQuota.trim() === '' ? t('minnodo', 'No limit until you enter a size.') : ''
})

onMounted(async () => {
	try {
		show(await fetchAdminSettings())
	} catch {
		loadFailed.value = true
	}
})

/**
 * Shows the settings as the server has them.
 *
 * @param value the settings
 */
function show(value: AdminSettings): void {
	settings.value = value
	text.pollInterval = String(value.pollInterval)
	text.maxAttachmentSize = String(toMegabytes(value.maxAttachmentSize))
	text.attachmentQuota = value.attachmentQuota === null ? '' : String(toGigabytes(value.attachmentQuota))
	text.microsoftClientId = value.microsoftClientId ?? ''
	noLimit.value = value.attachmentQuota === null
	for (const field of Object.keys(invalid) as Field[]) {
		invalid[field] = false
	}
}

/**
 * The change a field asks for; null when its value is not valid, or empty when there is nothing
 * to save.
 *
 * @param field the field
 * @param current the settings as saved
 */
function changeOf(field: Field, current: AdminSettings): AdminSettingsChange | null {
	const value = parseNumber(text[field])
	switch (field) {
		case 'pollInterval':
			if (!isValidPollInterval(value)) {
				return null
			}
			return value === current.pollInterval ? {} : { pollInterval: value }
		case 'maxAttachmentSize':
			if (!isValidMaxAttachmentSize(value)) {
				return null
			}
			return fromMegabytes(value) === current.maxAttachmentSize ? {} : { maxAttachmentSize: fromMegabytes(value) }
		case 'attachmentQuota':
			// Right after the switch is turned off the field is empty: there is still no limit.
			if (text.attachmentQuota.trim() === '') {
				return {}
			}
			if (!isValidAttachmentQuota(value)) {
				return null
			}
			return fromGigabytes(value) === current.attachmentQuota ? {} : { attachmentQuota: fromGigabytes(value) }
		case 'microsoftClientId': {
			const id = text.microsoftClientId.trim().toLowerCase()
			if (id !== '' && !isValidClientId(id)) {
				return null
			}
			return id === (current.microsoftClientId ?? '') ? {} : { microsoftClientId: id === '' ? null : id }
		}
	}
}

/**
 * Saves a field once it is left or Enter is pressed.
 *
 * @param field the field
 */
async function onChange(field: Field): Promise<void> {
	const current = settings.value
	if (current === null) {
		return
	}
	const change = changeOf(field, current)
	invalid[field] = change === null
	if (change !== null && Object.keys(change).length > 0) {
		await save(change, field)
	}
}

/**
 * Turns the limit on the space per user off, or shows the field to set one.
 *
 * @param value whether there is no limit
 */
async function onNoLimit(value: boolean): Promise<void> {
	noLimit.value = value
	if (!value) {
		await nextTick()
		quotaField.value?.focus()
		return
	}
	text.attachmentQuota = ''
	invalid.attachmentQuota = false
	if (settings.value !== null && settings.value.attachmentQuota !== null) {
		await save({ attachmentQuota: null }, null)
	}
}

/**
 * Saves a change, and shows a tick by its field for a moment. When it fails, the page shows the
 * settings as they were.
 *
 * @param change the change
 * @param field the field it came from, if any
 */
async function save(change: AdminSettingsChange, field: Field | null): Promise<void> {
	try {
		const result = await saveAdminSettings(change)
		settings.value = result
		if (field !== null) {
			saved[field] = true
			setTimeout(() => {
				saved[field] = false
			}, 2000)
		}
	} catch {
		showError(t('minnodo', 'A change could not be saved.'))
		if (settings.value !== null) {
			show(settings.value)
		}
	}
}
</script>

<template>
	<NcSettingsSection name="Minnodo" :description="t('minnodo', 'For everyone who uses Minnodo on this server.')">
		<NcLoadingIcon v-if="settings === null && !loadFailed" :size="32" />
		<NcNoteCard v-else-if="settings === null" type="error" :text="t('minnodo', 'The settings could not be loaded.')" />
		<div v-else class="minnodo-admin">
			<NcInputField
				v-model="text.pollInterval"
				type="number"
				:min="MIN_POLL_INTERVAL"
				:max="MAX_POLL_INTERVAL"
				step="1"
				:label="t('minnodo', 'Sync interval (seconds)')"
				:helperText="t('minnodo', 'How often an open app looks for changes, from {min} to {max} seconds.', { min: MIN_POLL_INTERVAL, max: MAX_POLL_INTERVAL })"
				:error="invalid.pollInterval"
				:success="saved.pollInterval"
				@change="onChange('pollInterval')" />

			<NcInputField
				v-model="text.maxAttachmentSize"
				type="number"
				min="1"
				step="1"
				:label="t('minnodo', 'Largest attachment (MB)')"
				:helperText="invalid.maxAttachmentSize ? t('minnodo', 'A whole number of MB, at least 1.') : ''"
				:error="invalid.maxAttachmentSize"
				:success="saved.maxAttachmentSize"
				@change="onChange('maxAttachmentSize')" />
			<NcNoteCard v-if="phpLimit !== null" type="warning">
				{{ t('minnodo', 'PHP accepts uploads up to {size}, so larger files cannot be added. Raise upload_max_filesize and post_max_size to allow more.', { size: phpLimit }) }}
			</NcNoteCard>

			<NcCheckboxRadioSwitch
				:modelValue="noLimit"
				type="switch"
				@update:modelValue="onNoLimit">
				{{ t('minnodo', 'No limit for attachments per user') }}
			</NcCheckboxRadioSwitch>
			<NcInputField
				v-if="!noLimit"
				ref="quotaField"
				v-model="text.attachmentQuota"
				type="number"
				min="0.1"
				step="0.1"
				:label="t('minnodo', 'Space for attachments per user (GB)')"
				:helperText="quotaHelp"
				:error="invalid.attachmentQuota"
				:success="saved.attachmentQuota"
				@change="onChange('attachmentQuota')" />

			<h3 class="minnodo-admin__heading">
				{{ t('minnodo', 'Import from {name}', { name: 'Microsoft To Do' }) }}
			</h3>
			<p>
				{{ t('minnodo', 'To let everyone import their lists, register an app with Microsoft and enter its client ID here. In Microsoft Entra, choose “Any Entra ID Tenant + Personal Microsoft accounts” and allow public client flows. A client secret is not needed.') }}
				<a
					href="https://entra.microsoft.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade"
					target="_blank"
					rel="noopener noreferrer"
					class="minnodo-admin__link">{{ t('minnodo', 'Open Microsoft Entra') }}</a>
				·
				<a
					:href="MICROSOFT_SETUP_URL"
					target="_blank"
					rel="noopener noreferrer"
					class="minnodo-admin__link">{{ t('minnodo', 'Step-by-step instructions') }}</a>
			</p>
			<NcInputField
				v-model="text.microsoftClientId"
				type="text"
				autocomplete="off"
				spellcheck="false"
				:label="t('minnodo', 'Client ID')"
				:helperText="invalid.microsoftClientId ? t('minnodo', 'A client ID looks like 00000000-0000-0000-0000-000000000000.') : t('minnodo', 'Without a client ID, nobody sees the import. During an import, this server connects to Microsoft.')"
				:error="invalid.microsoftClientId"
				:success="saved.microsoftClientId"
				@change="onChange('microsoftClientId')" />

			<NcNoteCard v-if="cronMissing" type="warning">
				{{ t('minnodo', 'Background jobs do not run with cron, so reminders may come late.') }}
				<a :href="basicSettingsUrl" class="minnodo-admin__link">{{ t('minnodo', 'Open the basic settings') }}</a>
			</NcNoteCard>
		</div>
	</NcSettingsSection>
</template>

<style scoped>
.minnodo-admin {
	display: flex;
	flex-direction: column;
	gap: calc(2 * var(--default-grid-baseline));
	max-width: 500px;
}

.minnodo-admin__heading {
	margin: calc(4 * var(--default-grid-baseline)) 0 0;
	font-size: var(--default-font-size);
	font-weight: bold;
}

.minnodo-admin__link {
	text-decoration: underline;
}
</style>
