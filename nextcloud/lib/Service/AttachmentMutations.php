<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Rejected;

/**
 * Mutations of type attachment: only deleting (docs/sync.md#attachments). A file is added by
 * uploading it, outside the batch. Everyone with access to a task's list may delete its files;
 * once the task is deleted, its files are gone and a deletion is ignored.
 */
final class AttachmentMutations implements MutationHandler {
	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly AttachmentService $attachments,
	) {
	}

	#[\Override]
	public function upsert(string $userId, Mutation $mutation): bool {
		throw Rejected::invalid('An attachment is added by uploading it');
	}

	#[\Override]
	public function delete(string $userId, Mutation $mutation): bool {
		$row = $this->rows->find(Tables::attachments(), $mutation->id);
		if ($row === null || $row->isDeleted()) {
			return false;
		}
		$task = $this->rows->find(Tables::tasks(), $row->string('taskId'));
		if ($task === null || $task->isDeleted()) {
			return false;
		}
		if ($this->access->role($task->string('listId'), $userId) === null) {
			throw Rejected::forbidden('No access to the list of this task');
		}
		$this->attachments->delete($row, $userId, $mutation->clock->millis);
		return true;
	}
}
