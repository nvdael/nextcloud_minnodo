<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Mutation;

/**
 * Mutations of type listGroup: the caller's own groups of lists. A group belongs to the user who
 * made it; its ID is its own, so no other row, of any user, may have it. Deleting a group leaves
 * its lists alone: clients move them out of it first (docs/sync.md#merging-changes).
 */
final class ListGroupMutations implements MutationHandler {
	public function __construct(
		private readonly RowStore $rows,
		private readonly ChangeCounter $counter,
	) {
	}

	#[\Override]
	public function upsert(string $userId, Mutation $mutation): bool {
		$groups = Tables::listGroups();
		$changes = $groups->check($mutation->fields);

		$row = $this->rows->find($groups, $mutation->id, $userId);
		if ($row === null) {
			$this->rows->assertIdUnused($mutation->id);
			$this->rows->insert(
				$groups,
				$mutation->id,
				$groups->newRow([], $changes),
				$this->counter->next(),
				FieldClocks::none()->with(array_keys($changes), $mutation->clock),
				$userId,
			);
			return true;
		}
		if ($row->isDeleted()) {
			return false;
		}
		$winners = $row->clocks->winners($changes, $mutation->clock);
		if ($winners === []) {
			return false;
		}
		$this->rows->update($groups, $row, $winners, $mutation->clock, $this->counter->next());
		return true;
	}

	#[\Override]
	public function delete(string $userId, Mutation $mutation): bool {
		$row = $this->rows->find(Tables::listGroups(), $mutation->id, $userId);
		if ($row === null || $row->isDeleted()) {
			return false;
		}
		$this->rows->markDeleted(Tables::listGroups(), $row->id, $userId, $mutation->clock->millis, $this->counter->next());
		return true;
	}
}
