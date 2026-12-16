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
 * Mutations of type step. Everyone with access to a task's list may change its steps. The server's
 * own rules (docs/sync.md#merging-changes):
 *
 * - a step stays with the task it was made in;
 * - a task has at most Tables::STEPS_PER_TASK steps that are not deleted;
 * - once its task is deleted, mutations of a step are ignored.
 */
final class StepMutations implements MutationHandler {
	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ChangeCounter $counter,
	) {
	}

	#[\Override]
	public function upsert(string $userId, Mutation $mutation): bool {
		$steps = Tables::steps();
		$changes = $steps->check($mutation->fields);
		$row = $this->rows->find($steps, $mutation->id);

		if ($row === null) {
			$taskId = $changes['taskId'] ?? null;
			if (!is_string($taskId)) {
				throw Rejected::invalid('A new step needs taskId');
			}
			if (!$this->taskIsLive($taskId, $userId)) {
				return false;
			}
			$this->rows->assertIdUnused($mutation->id);
			if (count($this->rows->liveIdsOfTask($steps, $taskId)) >= Tables::STEPS_PER_TASK) {
				throw Rejected::limit('A task has at most ' . Tables::STEPS_PER_TASK . ' steps');
			}
			$this->rows->insert(
				$steps,
				$mutation->id,
				$steps->newRow([], $changes),
				$this->counter->next(),
				FieldClocks::none()->with(array_keys($changes), $mutation->clock),
			);
			return true;
		}

		if ($row->isDeleted()) {
			return false;
		}
		$taskId = $row->string('taskId');
		if (array_key_exists('taskId', $changes)) {
			// A second creation of the same step, such as one with a derived ID, names its task
			// again; any other task is a move, which steps cannot make.
			if ($changes['taskId'] !== $taskId) {
				throw Rejected::invalid('A step stays with its task');
			}
			unset($changes['taskId']);
		}
		if (!$this->taskIsLive($taskId, $userId)) {
			return false;
		}
		$winners = $row->clocks->winners($changes, $mutation->clock);
		if ($winners === []) {
			return false;
		}
		$this->rows->update($steps, $row, $winners, $mutation->clock, $this->counter->next());
		return true;
	}

	#[\Override]
	public function delete(string $userId, Mutation $mutation): bool {
		$steps = Tables::steps();
		$row = $this->rows->find($steps, $mutation->id);
		if ($row === null || $row->isDeleted()) {
			return false;
		}
		if (!$this->taskIsLive($row->string('taskId'), $userId)) {
			return false;
		}
		$this->rows->markDeleted($steps, $row->id, $userId, $mutation->clock->millis, $this->counter->next());
		return true;
	}

	/**
	 * Whether the task of a step is not deleted; a mutation of a step of a deleted task is ignored.
	 *
	 * @throws Rejected when the task does not exist or the user has no access to its list
	 */
	private function taskIsLive(string $taskId, string $userId): bool {
		$task = $this->rows->find(Tables::tasks(), $taskId);
		if ($task === null) {
			throw Rejected::notFound('The task does not exist');
		}
		if ($task->isDeleted()) {
			return false;
		}
		if ($this->access->role($task->string('listId'), $userId) === null) {
			throw Rejected::forbidden('No access to the list of this task');
		}
		return true;
	}
}
