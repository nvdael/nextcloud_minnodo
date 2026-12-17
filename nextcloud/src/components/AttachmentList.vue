<script setup lang="ts">
import type { Attachment } from '../api/types.ts'

import { mdiDelete, mdiDownload, mdiPaperclip } from '@mdi/js'
import { t } from '@nextcloud/l10n'
import { computed, ref } from 'vue'
import NcActionButton from '@nextcloud/vue/components/NcActionButton'
import NcActionLink from '@nextcloud/vue/components/NcActionLink'
import NcActions from '@nextcloud/vue/components/NcActions'
import NcButton from '@nextcloud/vue/components/NcButton'
import NcIconSvgWrapper from '@nextcloud/vue/components/NcIconSvgWrapper'
import NcLoadingIcon from '@nextcloud/vue/components/NcLoadingIcon'
import ConfirmDialog from './ConfirmDialog.vue'
import { attachmentUrl } from '../api/attachments.ts'
import { useSyncStore } from '../store/sync.ts'
import { addFiles, canPreview, mimeIconUrl, openInViewer, sizeText } from './attachments.ts'

/**
 * The files of a task in the sidebar, with a button to add more (docs/spec.md#attachments).
 * Clicking a file opens it in Nextcloud's Viewer when it can show it, and downloads it otherwise.
 * Its menu downloads or deletes it. A file on its way to the server shows with a spinner.
 */
const props = defineProps<{
	taskId: string
}>()

const store = useSyncStore()
const attachments = computed(() => store.attachmentsOf(props.taskId))
const uploads = computed(() => store.uploadsOf(props.taskId))
const input = ref<HTMLInputElement | null>(null)
const deleting = ref<Attachment | null>(null)

/**
 * Opens a file in the Viewer instead of downloading it, when the Viewer can show it.
 *
 * @param event the click on the file's link
 * @param attachment the file
 */
function open(event: MouseEvent, attachment: Attachment): void {
	if (canPreview(attachment.mimeType)) {
		event.preventDefault()
		openInViewer(attachment, attachments.value)
	}
}

/**
 * Adds the files chosen in the browser's file picker.
 */
function picked(): void {
	const files = Array.from(input.value?.files ?? [])
	if (input.value !== null) {
		// Choosing the same file again is a change too.
		input.value.value = ''
	}
	void addFiles(store, props.taskId, files)
}

/**
 * Deletes a file, after asking when the setting Confirm before deleting is on.
 *
 * @param attachment the file
 */
function askToDelete(attachment: Attachment): void {
	if (store.settings.confirmDelete) {
		deleting.value = attachment
	} else {
		store.deleteAttachment(attachment.id)
	}
}
</script>

<template>
	<section class="attachments" :aria-label="t('minnodo', 'Files')">
		<ul v-if="attachments.length > 0 || uploads.length > 0" class="attachments__list">
			<li v-for="attachment in attachments" :key="attachment.id" class="attachment">
				<a
					class="attachment__link"
					:href="attachmentUrl(attachment.id)"
					:download="attachment.name"
					@click="open($event, attachment)">
					<img class="attachment__icon" :src="mimeIconUrl(attachment.mimeType)" alt="">
					<span class="attachment__text">
						<span class="attachment__name">{{ attachment.name }}</span>
						<span class="attachment__size">{{ sizeText(attachment.size) }}</span>
					</span>
				</a>
				<NcActions class="attachment__actions">
					<NcActionLink :href="attachmentUrl(attachment.id)" :download="attachment.name" closeAfterClick>
						<template #icon>
							<NcIconSvgWrapper :path="mdiDownload" />
						</template>
						{{ t('minnodo', 'Download') }}
					</NcActionLink>
					<NcActionButton closeAfterClick @click="askToDelete(attachment)">
						<template #icon>
							<NcIconSvgWrapper :path="mdiDelete" />
						</template>
						{{ t('minnodo', 'Delete file') }}
					</NcActionButton>
				</NcActions>
			</li>
			<li v-for="upload in uploads" :key="upload.id" class="attachment">
				<span class="attachment__link attachment__link--uploading">
					<NcLoadingIcon class="attachment__icon" :size="20" />
					<span class="attachment__text">
						<span class="attachment__name">{{ upload.name }}</span>
						<span class="attachment__size">{{ t('minnodo', 'Adding…') }}</span>
					</span>
				</span>
			</li>
		</ul>
		<NcButton variant="tertiary" class="attachments__add" @click="input?.click()">
			<template #icon>
				<NcIconSvgWrapper :path="mdiPaperclip" />
			</template>
			{{ t('minnodo', 'Add file') }}
		</NcButton>
		<input
			ref="input"
			class="hidden-visually"
			type="file"
			multiple
			tabindex="-1"
			aria-hidden="true"
			@change="picked">
		<ConfirmDialog
			v-if="deleting !== null"
			:name="t('minnodo', 'Delete file')"
			:message="t('minnodo', '“{title}” will be permanently deleted.', { title: deleting.name }, undefined, { escape: false, sanitize: false })"
			:confirmLabel="t('minnodo', 'Delete file')"
			@confirm="store.deleteAttachment(deleting.id)"
			@close="deleting = null" />
	</section>
</template>

<style scoped>
.attachments {
	display: flex;
	flex-direction: column;
	align-items: flex-start;
}

.attachments__list {
	align-self: stretch;
}

.attachment {
	display: flex;
	align-items: center;
	gap: var(--default-grid-baseline);
}

.attachment__link {
	display: flex;
	flex: 1;
	align-items: center;
	gap: calc(var(--default-grid-baseline) * 2);
	min-width: 0;
	min-height: var(--default-clickable-area);
	padding-inline: calc(var(--default-grid-baseline) * 2);
	border-radius: var(--border-radius-element);
}

.attachment__link:not(.attachment__link--uploading):hover,
.attachment__link:focus-visible {
	background-color: var(--color-background-hover);
}

.attachment__icon {
	flex-shrink: 0;
	width: 32px;
	height: 32px;
}

.attachment__text {
	display: flex;
	flex-direction: column;
	min-width: 0;
}

.attachment__name {
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.attachment__size {
	color: var(--color-text-maxcontrast);
	font-size: var(--font-size-small, 13px);
}

/* With a mouse, the menu shows on the file under it, as in Nextcloud's own lists. */
@media (hover: hover) {
	.attachment:not(:hover, :focus-within) .attachment__actions {
		opacity: 0;
	}
}
</style>
