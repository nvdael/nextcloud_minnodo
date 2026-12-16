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
 * Mutations of type taskPref: the caller's own settings for a task, such as whether it is in their
 * My Day and their reminder. The ID is the task's. The caller needs access to the task's list.
 * Preferences are never deleted: a client sets their fields to null (docs/sync.md#sending-changes).
 * A changed reminder is posted anew when it comes due, and its old notification is withdrawn.
 */
final class TaskPrefMutations implements MutationHandler {
	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ChangeCounter $counter,
		private readonly ReminderService $reminders,
	) {
	}

	#[\Override]
	public function upsert(string $userId, Mutation $mutation): bool {
		$prefs = Tables::taskPrefs();
		$changes = $prefs->check($mutation->fields);

		$task = $this->rows->find(Tables::tasks(), $mutation->id);
		if ($task === null) {
			throw Rejected::notFound('The task does not exist');
		}
		if ($task->isDeleted()) {
			return false;
		}
		if ($this->access->role($task->string('listId'), $userId) === null) {
			throw Rejected::forbidden('No access to the list of this task');
		}

		$row = $this->rows->find($prefs, $mutation->id, $userId);
		if ($row === null) {
			if ($changes === []) {
				return false;
			}
			$this->rows->insert(
				$prefs,
				$mutation->id,
				$prefs->newRow([], $changes),
				$this->counter->next(),
				FieldClocks::none()->with(array_keys($changes), $mutation->clock),
				$userId,
			);
			return true;
		}
		$winners = $row->clocks->winners($changes, $mutation->clock);
		if ($winners === []) {
			return false;
		}
		$this->rows->update($prefs, $row, $winners, $mutation->clock, $this->counter->next());
		if (array_key_exists('reminderAt', $winners) && $winners['reminderAt'] !== $row->nullableInt('reminderAt')) {
			$this->reminders->reminderChanged($row->id, $userId);
		}
		return true;
	}

	#[\Override]
	public function delete(string $userId, Mutation $mutation): bool {
		throw Rejected::invalid('Task preferences are not deleted: set their fields to null');
	}
}
