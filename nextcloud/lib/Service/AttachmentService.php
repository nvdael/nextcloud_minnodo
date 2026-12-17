<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Capabilities;
use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\AttachmentStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Rejected;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Sync\Uuid;
use OCP\AppFramework\Db\TTransactional;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\Files\IAppData;
use OCP\Files\IMimeTypeDetector;
use OCP\Files\NotFoundException;
use OCP\Files\NotPermittedException;
use OCP\Files\SimpleFS\ISimpleFile;
use OCP\Files\SimpleFS\ISimpleFolder;
use OCP\IAppConfig;
use OCP\IDBConnection;
use Psr\Log\LoggerInterface;

/**
 * The files of tasks (docs/spec.md#attachments). They are stored in the app's data folder, in the
 * folder attachments, each named after its row's ID; not in anyone's Files. Everyone with access to
 * a task's list may add, open and delete its files. A new file is checked against the largest
 * attachment and the uploader's attachment quota, which the administrator sets. Deleting a task
 * deletes its files at once; CleanupJob removes any file left without a row.
 *
 * @psalm-import-type MinnodoAttachment from \OCA\Minnodo\ResponseDefinitions
 */
final class AttachmentService {
	use TTransactional;

	public const FOLDER = 'attachments';
	/** The app setting with the largest attachment, in bytes. */
	public const MAX_SIZE_KEY = 'max_attachment_size';
	/** The app setting with the bytes a user's attachments may take in total. Without it there is no limit. */
	public const QUOTA_KEY = 'attachment_quota';

	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly AttachmentStore $attachments,
		private readonly ChangeCounter $counter,
		private readonly IAppData $appData,
		private readonly IMimeTypeDetector $mimeTypes,
		private readonly IAppConfig $config,
		private readonly ITimeFactory $time,
		private readonly IDBConnection $db,
		private readonly LoggerInterface $logger,
	) {
	}

	/**
	 * The largest attachment, in bytes (docs/data-model.md#limits).
	 */
	public function maxSize(): int {
		return $this->config->getValueInt(Application::APP_ID, self::MAX_SIZE_KEY, Capabilities::DEFAULT_MAX_ATTACHMENT_SIZE);
	}

	/**
	 * The bytes a user's attachments may take in total, or null for no limit.
	 */
	public function quota(): ?int {
		return $this->config->hasKey(Application::APP_ID, self::QUOTA_KEY)
			? max(0, $this->config->getValueInt(Application::APP_ID, self::QUOTA_KEY))
			: null;
	}

	/**
	 * Adds a file to a task. Sending the same ID again returns the attachment it made.
	 *
	 * @param string $name the file's name as the client gave it
	 * @param string $path where the file is now, such as PHP's temporary file of an upload
	 * @throws AttachmentError
	 */
	public function upload(string $userId, string $taskId, string $id, string $name, string $path): Row {
		$attachments = Tables::attachments();
		if (!Uuid::isValid($id)) {
			throw AttachmentError::invalid('id must be a UUID in lower case');
		}
		$name = self::cleanName($name);
		$existing = $this->rows->find($attachments, $id);
		if ($existing !== null) {
			if ($existing->string('taskId') !== $taskId) {
				throw AttachmentError::invalid('The ID is in use by another attachment');
			}
			$this->assertTask($userId, $taskId);
			if ($existing->isDeleted()) {
				throw AttachmentError::notFound('The attachment was deleted');
			}
			return $existing;
		}
		$this->assertTask($userId, $taskId);
		try {
			$this->rows->assertIdUnused($id);
		} catch (Rejected $e) {
			throw AttachmentError::invalid($e->getMessage());
		}

		$size = filesize($path);
		if ($size === false) {
			throw new \RuntimeException('The uploaded file cannot be read');
		}
		if ($size > $this->maxSize()) {
			throw AttachmentError::tooLarge('The file is larger than ' . $this->maxSize() . ' bytes');
		}
		$this->assertFits($userId, $size);

		$this->store($id, $path);
		try {
			return $this->atomic(function () use ($attachments, $userId, $taskId, $id, $name, $size): Row {
				// Taking a number first locks the counter, so two uploads of one user cannot both
				// pass the quota.
				$this->counter->next();
				$this->assertFits($userId, $size);
				$this->rows->insert($attachments, $id, $attachments->newRow([
					'taskId' => $taskId,
					'name' => $name,
					'mimeType' => $this->mimeTypes->detectPath($name),
					'size' => $size,
					'uploadedBy' => $userId,
					'createdAt' => Timestamp::now($this->time),
				], []), $this->counter->next(), FieldClocks::none());
				return $this->rows->find($attachments, $id) ?? throw new \LogicException('The new attachment is gone');
			}, $this->db);
		} catch (\Throwable $e) {
			// Unless a second upload with the same ID made the row, the file has no row.
			if ($this->rows->find($attachments, $id) === null) {
				$this->removeFile($id);
			}
			throw $e;
		}
	}

	/**
	 * An attachment and its file, for downloading.
	 *
	 * @return array{Row, ISimpleFile}
	 * @throws AttachmentError
	 */
	public function open(string $userId, string $attachmentId): array {
		$row = $this->rows->find(Tables::attachments(), $attachmentId);
		if ($row === null || $row->isDeleted()) {
			throw AttachmentError::notFound('The attachment does not exist');
		}
		$this->assertTask($userId, $row->string('taskId'));
		try {
			return [$row, $this->folder()->getFile($row->id)];
		} catch (NotFoundException) {
			throw AttachmentError::notFound('The file of the attachment is missing');
		}
	}

	/**
	 * Deletes an attachment: the row becomes a tombstone, and the file goes at once.
	 *
	 * @param string $userId who deletes it
	 */
	public function delete(Row $attachment, string $userId, int $at): void {
		$this->rows->markDeleted(Tables::attachments(), $attachment->id, $userId, $at, $this->counter->next());
		$this->removeFile($attachment->id);
	}

	/**
	 * Deletes the attachments of a task that is deleted.
	 *
	 * @param string $userId who deletes the task
	 */
	public function deleteOfTask(string $taskId, string $userId, int $at): void {
		foreach ($this->rows->liveRowsWhere(Tables::attachments(), ['task_id' => $taskId]) as $attachment) {
			$this->delete($attachment, $userId, $at);
		}
	}

	/**
	 * Removes the files that have no attachment, or only a deleted one: those of an upload that
	 * failed halfway, or of a deletion whose file could not be removed. Files changed after the
	 * moment given are kept, as their upload may still be going on.
	 *
	 * @return int how many files were removed
	 */
	public function removeOrphans(int $before): int {
		$folder = $this->existingFolder();
		if ($folder === null) {
			return 0;
		}
		$files = [];
		foreach ($folder->getDirectoryListing() as $file) {
			if ($file->getMTime() * 1000 < $before) {
				$files[$file->getName()] = $file;
			}
		}
		foreach (array_chunk(array_keys($files), 500) as $chunk) {
			foreach ($this->rows->liveRowsWhere(Tables::attachments(), ['id' => array_map('strval', $chunk)]) as $live) {
				unset($files[$live->id]);
			}
		}
		$removed = 0;
		foreach ($files as $file) {
			try {
				$file->delete();
				$removed++;
			} catch (NotPermittedException $e) {
				$this->logger->warning('A file without an attachment could not be removed', ['exception' => $e, 'app' => Application::APP_ID]);
			}
		}
		return $removed;
	}

	/**
	 * @return MinnodoAttachment
	 */
	public static function toApi(Row $row): array {
		return [
			'id' => $row->id,
			'taskId' => $row->string('taskId'),
			'name' => $row->string('name'),
			'mimeType' => $row->string('mimeType'),
			'size' => $row->int('size'),
			'uploadedBy' => $row->string('uploadedBy'),
			'createdAt' => Timestamp::toIso($row->int('createdAt')),
			'seq' => $row->seq,
			'deletedAt' => $row->deletedAt === null ? null : Timestamp::toIso($row->deletedAt),
		];
	}

	/**
	 * @throws AttachmentError when the task does not exist, is deleted, or is in a list the user does not have
	 */
	private function assertTask(string $userId, string $taskId): void {
		$task = $this->rows->find(Tables::tasks(), $taskId);
		if ($task === null || $task->isDeleted()) {
			throw AttachmentError::notFound('The task does not exist');
		}
		if ($this->access->role($task->string('listId'), $userId) === null) {
			throw AttachmentError::forbidden('No access to the list of this task');
		}
	}

	/**
	 * @throws AttachmentError when the file does not fit in the user's attachment quota
	 */
	private function assertFits(string $userId, int $size): void {
		$quota = $this->quota();
		if ($quota !== null && $this->attachments->spaceUsedBy($userId) + $size > $quota) {
			throw AttachmentError::quotaExceeded('The file does not fit in the attachment quota of ' . $quota . ' bytes');
		}
	}

	/**
	 * The file's name without any folders, as it is stored and shown.
	 *
	 * @throws AttachmentError
	 */
	private static function cleanName(string $name): string {
		// Browsers send only the name; other clients may send a path.
		$parts = explode('/', str_replace('\\', '/', $name));
		$name = trim(preg_replace('/[\x00-\x1F\x7F]/', '', $parts[count($parts) - 1]) ?? '');
		if ($name === '' || $name === '.' || $name === '..') {
			throw AttachmentError::invalid('The file needs a name');
		}
		if (preg_match('//u', $name) !== 1) {
			throw AttachmentError::invalid('The file name is not UTF-8');
		}
		if (mb_strlen($name) > Tables::ATTACHMENT_NAME_LENGTH) {
			throw AttachmentError::invalid('The file name is longer than ' . Tables::ATTACHMENT_NAME_LENGTH . ' characters');
		}
		return $name;
	}

	private function store(string $id, string $path): void {
		$handle = fopen($path, 'rb');
		if ($handle === false) {
			throw new \RuntimeException('The uploaded file cannot be read');
		}
		try {
			$this->folder()->newFile($id, $handle);
		} finally {
			// Nextcloud may close the handle itself, which Psalm cannot know.
			/** @psalm-suppress RedundantCondition */
			if (is_resource($handle)) {
				fclose($handle);
			}
		}
	}

	private function removeFile(string $id): void {
		try {
			$this->existingFolder()?->getFile($id)->delete();
		} catch (NotFoundException) {
			// Gone already.
		} catch (NotPermittedException $e) {
			// CleanupJob tries again.
			$this->logger->warning('The file of an attachment could not be removed', ['exception' => $e, 'app' => Application::APP_ID]);
		}
	}

	private function folder(): ISimpleFolder {
		return $this->existingFolder() ?? $this->appData->newFolder(self::FOLDER);
	}

	private function existingFolder(): ?ISimpleFolder {
		try {
			return $this->appData->getFolder(self::FOLDER);
		} catch (NotFoundException) {
			return null;
		}
	}
}
