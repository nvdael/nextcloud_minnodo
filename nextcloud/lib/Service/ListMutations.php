<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Rejected;

/**
 * Mutations of type list. Only the owner changes or deletes a list; the default list cannot be
 * renamed or deleted. Deleting a list deletes its tasks with their attachments, and withdraws
 * everyone's Nextcloud notifications about the list and its tasks.
 */
final class ListMutations implements MutationHandler {
	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ChangeCounter $counter,
		private readonly ReminderService $reminders,
		private readonly EventService $events,
		private readonly AttachmentService $attachments,
	) {
	}

	#[\Override]
	public function upsert(string $userId, Mutation $mutation): bool {
		$lists = Tables::lists();
		$changes = $lists->check($mutation->fields);
		$row = $this->rows->find($lists, $mutation->id);

		if ($row === null) {
			$this->rows->assertIdUnused($mutation->id);
			$this->rows->insert($lists, $mutation->id, $lists->newRow([
				'ownerId' => $userId,
				'isDefault' => false,
				'createdAt' => $mutation->clock->millis,
			], $changes), $this->counter->next(), FieldClocks::none()->with(array_keys($changes), $mutation->clock));
			$this->access->grant($mutation->id, $userId, 'owner', $this->counter->next());
			return true;
		}

		if ($row->isDeleted()) {
			return false;
		}
		$this->assertOwner($row->id, $userId);
		if ($row->bool('isDefault') && array_key_exists('name', $changes)) {
			throw Rejected::forbidden('The default list cannot be renamed');
		}
		$winners = $row->clocks->winners($changes, $mutation->clock);
		if ($winners === []) {
			return false;
		}
		$this->rows->update($lists, $row, $winners, $mutation->clock, $this->counter->next());
		return true;
	}

	#[\Override]
	public function delete(string $userId, Mutation $mutation): bool {
		$row = $this->rows->find(Tables::lists(), $mutation->id);
		if ($row === null || $row->isDeleted()) {
			return false;
		}
		$this->assertOwner($row->id, $userId);
		if ($row->bool('isDefault')) {
			throw Rejected::forbidden('The default list cannot be deleted');
		}

		$at = $mutation->clock->millis;
		$tasks = Tables::tasks();
		foreach ($this->rows->liveIdsInList($tasks, $row->id) as $taskId) {
			$this->rows->markDeleted($tasks, $taskId, $userId, $at, $this->counter->next());
			$this->attachments->deleteOfTask($taskId, $userId, $at);
			$this->reminders->withdrawTask($taskId);
			$this->events->withdrawTask($taskId);
		}
		$this->rows->markDeleted(Tables::lists(), $row->id, $userId, $at, $this->counter->next());
		$this->events->withdrawList($row->id, null);
		return true;
	}

	/**
	 * @throws Rejected
	 */
	private function assertOwner(string $listId, string $userId): void {
		$role = $this->access->role($listId, $userId);
		if ($role === null) {
			throw Rejected::forbidden('No access to this list');
		}
		if ($role !== 'owner') {
			throw Rejected::forbidden('Only the owner can change or delete a list');
		}
	}
}
