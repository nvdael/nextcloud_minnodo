<?php

declare(strict_types=1);

namespace OCA\Minnodo\Controller;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\AttachmentError;
use OCA\Minnodo\Service\AttachmentService;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\ApiRoute;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\Attribute\NoCSRFRequired;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\Http\FileDisplayResponse;
use OCP\AppFramework\OCSController;
use OCP\IRequest;
use OCP\Util;

/**
 * Uploading and downloading the files of tasks (docs/api.md#attachments). Deleting one is a
 * mutation.
 *
 * @psalm-import-type MinnodoAttachment from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoError from \OCA\Minnodo\ResponseDefinitions
 * @psalm-suppress UnusedClass Nextcloud creates the controller for its routes.
 */
final class AttachmentController extends OCSController {
	public function __construct(
		IRequest $request,
		private readonly AttachmentService $attachments,
		private readonly ?string $userId,
	) {
		parent::__construct(Application::APP_ID, $request);
	}

	/**
	 * Add a file to a task
	 *
	 * multipart/form-data with the new attachment's ID and the file. Sending the same ID again
	 * returns the attachment it made.
	 *
	 * @param string $taskId The task
	 * @param string $id The new attachment's ID, a UUID the client made
	 * @return DataResponse<Http::STATUS_OK, MinnodoAttachment, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND|Http::STATUS_REQUEST_ENTITY_TOO_LARGE|Http::STATUS_INSUFFICIENT_STORAGE, MinnodoError, array{}>
	 *
	 * 200: The attachment
	 * 400: The ID or the file is not valid
	 * 403: No access to the task's list
	 * 404: The task does not exist, or the attachment with this ID was deleted
	 * 413: The file is larger than the largest attachment
	 * 507: The file does not fit in the caller's attachment quota
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/tasks/{taskId}/attachments')]
	public function upload(string $taskId, string $id = ''): DataResponse {
		try {
			[$name, $path] = $this->uploadedFile();
			return new DataResponse(AttachmentService::toApi($this->attachments->upload($this->user(), $taskId, $id, $name, $path)));
		} catch (AttachmentError $e) {
			return self::error($e);
		}
	}

	/**
	 * Download the file of an attachment
	 *
	 * Always as a download (Content-Disposition: attachment), so it never runs as a page. Not
	 * wrapped in the OCS envelope. Clients may keep it: an attachment's file never changes.
	 *
	 * @param string $attachmentId The attachment
	 * @return FileDisplayResponse<Http::STATUS_OK, array{Content-Type: string, Content-Disposition: string}>|DataResponse<Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The file
	 * 403: No access to the task's list
	 * 404: The attachment does not exist
	 */
	#[NoAdminRequired]
	#[NoCSRFRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/attachments/{attachmentId}/content')]
	public function content(string $attachmentId): FileDisplayResponse|DataResponse {
		try {
			[$row, $file] = $this->attachments->open($this->user(), $attachmentId);
		} catch (AttachmentError $e) {
			return $e->error === 'forbidden'
				? new DataResponse(['error' => 'forbidden', 'message' => $e->getMessage()], Http::STATUS_FORBIDDEN)
				: new DataResponse(['error' => 'notFound', 'message' => $e->getMessage()], Http::STATUS_NOT_FOUND);
		}
		$response = new FileDisplayResponse($file, Http::STATUS_OK, [
			'Content-Type' => $row->string('mimeType'),
			'Content-Disposition' => self::disposition($row->string('name')),
		]);
		// FileDisplayResponse sets its own disposition, inline; this one wins.
		$response->addHeader('Content-Disposition', self::disposition($row->string('name')));
		$response->cacheFor(86_400, false, true);
		return $response;
	}

	/**
	 * The uploaded file's name and where PHP put it.
	 *
	 * @return array{string, string}
	 * @throws AttachmentError
	 */
	private function uploadedFile(): array {
		// Null when the request has no file, though IRequest says it is always an array.
		$file = $this->request->getUploadedFile('file');
		if (!isset($file['error'], $file['name'], $file['tmp_name']) || !is_int($file['error'])) {
			// PHP drops the whole request when it is above post_max_size.
			$length = (int)$this->request->getHeader('Content-Length');
			if ($length > Util::uploadLimit()) {
				throw AttachmentError::tooLarge('The file is larger than the server accepts');
			}
			throw AttachmentError::invalid('The request has no file');
		}
		if (in_array($file['error'], [UPLOAD_ERR_INI_SIZE, UPLOAD_ERR_FORM_SIZE], true)) {
			throw AttachmentError::tooLarge('The file is larger than the server accepts');
		}
		if ($file['error'] !== UPLOAD_ERR_OK || !is_string($file['name']) || !is_string($file['tmp_name'])) {
			throw AttachmentError::invalid('The file did not arrive whole');
		}
		return [$file['name'], $file['tmp_name']];
	}

	/**
	 * Content-Disposition for downloading a file with this name: an ASCII name for old clients and
	 * the real one for the others (RFC 6266).
	 */
	private static function disposition(string $name): string {
		$ascii = preg_replace('/[^\x20-\x7E]|["\\\\]/u', '_', $name) ?? 'file';
		return 'attachment; filename="' . $ascii . '"; filename*=UTF-8\'\'' . rawurlencode($name);
	}

	/**
	 * @return DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND|Http::STATUS_REQUEST_ENTITY_TOO_LARGE|Http::STATUS_INSUFFICIENT_STORAGE, MinnodoError, array{}>
	 */
	private static function error(AttachmentError $e): DataResponse {
		return new DataResponse(['error' => $e->error, 'message' => $e->getMessage()], $e->status());
	}

	private function user(): string {
		// Nextcloud lets only logged-in users reach these routes.
		return $this->userId ?? throw new \LogicException('No user is logged in');
	}
}
