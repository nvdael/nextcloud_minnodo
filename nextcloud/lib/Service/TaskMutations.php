<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Db\TaskMoveStore;
use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Rejected;

/**
 * Mutations of type task. Everyone with access to a task's list may change it. The server's own
 * rules (docs/sync.md#merging-changes):
 *
 * - moving a task to another list clears its assignment, with the mutation's clock, and gives its
 *   steps and attachments new change numbers, so that the members of that list receive them; a
 *   task move row tells the members of the old list that the task is gone;
 * - deleting a task deletes its attachments, and their files at once;
 * - an assignee must have access to the task's list, otherwise that field is rejected;
 * - completing or reopening a task records who did it in completedBy;
 * - the first creation of the next task of a repeating task moves the reminders of the others who
 *   had one on the task before it; when the server creates it, everyone's
 *   (docs/sync.md#repeating-tasks);
 * - completing or deleting a task withdraws the Nextcloud notifications of its reminders, and
 *   moving it those of the users who do not have the new list;
 * - adding, completing, reopening, deleting and assigning a task, and moving it to another list,
 *   are activity for the other members (docs/spec.md#activity-in-shared-lists). The next task of a
 *   repeating task is not.
 */
final class TaskMutations implements MutationHandler {
	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ChangeCounter $counter,
		private readonly TaskMoveStore $moves,
		private readonly RepeatService $repeats,
		private readonly ReminderService $reminders,
		private readonly EventService $events,
		private readonly AttachmentService $attachments,
	) {
	}

	#[\Override]
	public function upsert(string $userId, Mutation $mutation): bool {
		$tasks = Tables::tasks();
		$changes = $tasks->check($mutation->fields);
		$row = $this->rows->find($tasks, $mutation->id);

		if ($row === null) {
			$this->create($userId, $mutation, $changes);
			return true;
		}
		if ($row->isDeleted()) {
			return false;
		}
		return $this->change($userId, $mutation, $row, $changes);
	}

	#[\Override]
	public function delete(string $userId, Mutation $mutation): bool {
		$tasks = Tables::tasks();
		$row = $this->rows->find($tasks, $mutation->id);
		if ($row === null || $row->isDeleted()) {
			return false;
		}
		if ($this->access->role($row->string('listId'), $userId) === null) {
			throw Rejected::forbidden('No access to the list of this task');
		}
		$this->rows->markDeleted($tasks, $row->id, $userId, $mutation->clock->millis, $this->counter->next());
		$this->attachments->deleteOfTask($row->id, $userId, $mutation->clock->millis);
		$this->reminders->withdrawTask($row->id);
		$this->events->withdrawTask($row->id);
		$this->events->taskDeleted($userId, $row->string('listId'), $row->id, $row->string('title'));
		return true;
	}

	/**
	 * @param array<string, string|int|bool|null> $changes
	 * @throws Rejected
	 */
	private function create(string $userId, Mutation $mutation, array $changes): void {
		$tasks = Tables::tasks();
		$listId = $changes['listId'] ?? null;
		if (!is_string($listId)) {
			throw Rejected::invalid('A new task needs listId');
		}
		if ($this->access->role($listId, $userId) === null) {
			throw Rejected::notFound('The list of the new task does not exist');
		}
		$this->rows->assertIdUnused($mutation->id);

		$assignee = $changes['assigneeId'] ?? null;
		if (is_string($assignee) && $this->access->role($listId, $assignee) === null) {
			unset($changes['assigneeId']);
		}
		$completedAt = $changes['completedAt'] ?? null;
		$server = [
			'completedBy' => $completedAt === null ? null : $userId,
			'createdAt' => $mutation->clock->millis,
			'createdBy' => $userId,
		];
		$clocked = array_keys($changes);
		if ($completedAt !== null) {
			$clocked[] = 'completedBy';
		}
		$this->rows->insert(
			$tasks,
			$mutation->id,
			$tasks->newRow($server, $changes),
			$this->counter->next(),
			FieldClocks::none()->with($clocked, $mutation->clock),
		);
		$previousId = $changes['previousId'] ?? null;
		$title = $changes['title'] ?? null;
		$title = is_string($title) ? $title : '';
		if (is_string($previousId)) {
			$this->repeats->moveReminders($previousId, $mutation->id, $mutation->clock->device === Clock::SERVER_DEVICE ? null : $userId);
		} else {
			$this->events->taskAdded($userId, $listId, $mutation->id, $title);
		}
		$assignee = $changes['assigneeId'] ?? null;
		if (is_string($assignee)) {
			$this->events->taskAssigned($userId, $listId, $mutation->id, $title, $assignee);
		}
	}

	/**
	 * @param array<string, string|int|bool|null> $changes
	 * @throws Rejected
	 */
	private function change(string $userId, Mutation $mutation, Row $row, array $changes): bool {
		$currentList = $row->string('listId');
		if ($this->access->role($currentList, $userId) === null) {
			throw Rejected::forbidden('No access to the list of this task');
		}

		$clock = $mutation->clock;
		$winners = $row->clocks->winners($changes, $clock);
		$rejection = null;

		$newList = $winners['listId'] ?? $currentList;
		if (is_string($newList) && $newList !== $currentList) {
			if ($this->access->role($newList, $userId) === null) {
				unset($winners['listId']);
				$newList = $currentList;
				$rejection = Rejected::notFound('The list to move the task to does not exist');
			} elseif (!array_key_exists('assigneeId', $changes) && $row->clocks->isWonBy('assigneeId', $clock)) {
				$winners['assigneeId'] = null;
			}
		}

		$assignee = $winners['assigneeId'] ?? null;
		if (is_string($assignee) && is_string($newList) && $this->access->role($newList, $assignee) === null) {
			unset($winners['assigneeId']);
			$rejection = Rejected::invalid('The assignee has no access to the list');
		}

		if (array_key_exists('completedAt', $winners)) {
			$winners['completedBy'] = $winners['completedAt'] === null ? null : $userId;
		}

		if ($winners === []) {
			if ($rejection !== null) {
				throw $rejection;
			}
			return false;
		}
		$this->rows->update(Tables::tasks(), $row, $winners, $clock, $this->counter->next());
		$listId = is_string($newList) ? $newList : $currentList;
		$title = $winners['title'] ?? null;
		$title = is_string($title) ? $title : $row->string('title');
		if ($listId !== $currentList) {
			$this->events->taskAdded($userId, $listId, $row->id, $title);
		}
		if (array_key_exists('completedAt', $winners) && ($winners['completedAt'] === null) !== ($row->nullableInt('completedAt') === null)) {
			if ($winners['completedAt'] === null) {
				$this->events->taskUncompleted($userId, $listId, $row->id, $title);
			} else {
				$this->events->taskCompleted($userId, $listId, $row->id, $title);
			}
		}
		$oldAssignee = $row->nullableString('assigneeId');
		$newAssignee = array_key_exists('assigneeId', $winners) ? $winners['assigneeId'] : $oldAssignee;
		if ($newAssignee !== $oldAssignee) {
			if ($oldAssignee !== null) {
				$this->events->withdrawAssigned($row->id, $oldAssignee);
			}
			if (is_string($newAssignee)) {
				$this->events->taskAssigned($userId, $listId, $row->id, $title, $newAssignee);
			}
		}
		if (is_string($newList) && $newList !== $currentList) {
			$this->moves->record($row->id, $currentList, $this->counter->next());
			foreach ([Tables::steps(), Tables::attachments()] as $children) {
				foreach ($this->rows->liveIdsOfTask($children, $row->id) as $childId) {
					$this->rows->renumber($children, $childId, $this->counter->next());
				}
			}
			$this->reminders->withdrawWithoutAccess($row->id, $newList);
		}
		if (($winners['completedAt'] ?? null) !== null) {
			$this->reminders->withdrawTask($row->id);
			$this->events->withdrawTask($row->id);
		}
		return true;
	}
}
