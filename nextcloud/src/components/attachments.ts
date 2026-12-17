import type { Attachment } from '../api/types.ts'
import type { useSyncStore } from '../store/sync.ts'

import { showError } from '@nextcloud/dialogs'
import { getCanonicalLocale, t } from '@nextcloud/l10n'
import { imagePath } from '@nextcloud/router'
import { attachmentUrl, maxAttachmentSize } from '../api/attachments.ts'
import { formatSize } from '../model/files.ts'

/**
 * Opening, showing and adding the files of tasks in the web client (docs/spec.md#attachments).
 * Images, videos, audio and PDFs open in Nextcloud's Viewer, as files do in Files; the Mail app
 * opens its attachments the same way. Other files are downloaded.
 */

/** What Nextcloud's Viewer needs to know of a file that is not in Files. */
interface ViewerFile {
	filename: string
	source: string
	basename: string
	mime: string
	etag: string
	hasPreview: boolean
}

interface ViewerOptions {
	fileInfo: ViewerFile
	list: ViewerFile[]
}

/** The part of Nextcloud's Viewer (OCA.Viewer) that is used here. */
interface Viewer {
	mimetypes: string[]
	availableHandlers?: { id: string }[]
	open(options: ViewerOptions): void
	openWith?(handlerId: string, options: ViewerOptions): void
}

const PDF = 'application/pdf'
/** The PDF viewer's handler: the only one that opens a PDF from an address; office apps need a file in Files. */
const PDF_HANDLER = 'pdf'

/**
 * Nextcloud's Viewer, when its app is enabled.
 */
function viewer(): Viewer | null {
	return (window as { OCA?: { Viewer?: Viewer } }).OCA?.Viewer ?? null
}

/**
 * Whether a file of this type opens in Nextcloud's Viewer.
 *
 * @param mimeType the file's type
 */
export function canPreview(mimeType: string): boolean {
	const current = viewer()
	if (current === null || !current.mimetypes.includes(mimeType)) {
		return false
	}
	if (mimeType === PDF) {
		return (current.availableHandlers ?? []).some((handler) => handler.id === PDF_HANDLER)
	}
	return mimeType.startsWith('image/') || mimeType.startsWith('video/') || mimeType.startsWith('audio/')
}

/**
 * Opens a file in Nextcloud's Viewer, with the task's other files that open there to page through.
 *
 * @param attachment the file, of a type that opens there
 * @param all the task's files
 */
export function openInViewer(attachment: Attachment, all: Attachment[]): void {
	const current = viewer()
	if (current === null) {
		return
	}
	const previewable = all.filter((other) => canPreview(other.mimeType))
	const list = previewable.map((other): ViewerFile => {
		const url = attachmentUrl(other.id)
		return { filename: url, source: url, basename: other.name, mime: other.mimeType, etag: String(other.seq), hasPreview: false }
	})
	const fileInfo = list[previewable.findIndex((other) => other.id === attachment.id)]
	if (fileInfo === undefined) {
		return
	}
	if (attachment.mimeType === PDF && current.openWith !== undefined) {
		current.openWith(PDF_HANDLER, { fileInfo, list })
	} else {
		current.open({ fileInfo, list })
	}
}

/**
 * The address of Nextcloud's icon for a type of file, as Files shows it.
 *
 * @param mimeType the file's type
 */
export function mimeIconUrl(mimeType: string): string {
	const mimeTypes = (window as { OC?: { MimeType?: { getIconUrl?: (mime: string) => string | undefined } } }).OC?.MimeType
	return mimeTypes?.getIconUrl?.(mimeType) ?? imagePath('core', 'filetypes/file.svg')
}

/**
 * A file's size, as Nextcloud shows sizes.
 *
 * @param bytes the size
 */
export function sizeText(bytes: number): string {
	return formatSize(bytes, getCanonicalLocale())
}

/**
 * Adds files to a task, one after another, and says which could not be added and why.
 *
 * @param store the store
 * @param taskId the task
 * @param files the files
 */
export async function addFiles(store: ReturnType<typeof useSyncStore>, taskId: string, files: readonly File[]): Promise<void> {
	for (const file of files) {
		const problem = await store.addAttachment(taskId, file)
		const name = file.name
		if (problem === 'tooLarge') {
			showError(t('minnodo', '“{name}” is larger than {size}.', { name, size: sizeText(maxAttachmentSize()) }, undefined, { escape: false, sanitize: false }))
		} else if (problem === 'quotaExceeded') {
			showError(t('minnodo', '“{name}” does not fit in the space for your files.', { name }, undefined, { escape: false, sanitize: false }))
		} else if (problem === 'failed') {
			showError(t('minnodo', '“{name}” could not be added.', { name }, undefined, { escape: false, sanitize: false }))
		}
	}
}
