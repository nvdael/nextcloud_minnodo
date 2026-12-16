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
 * Mutations of type listPref: the caller's own settings for a list: its group and place in their
 * navigation, and how they sort and show it. The ID is the list's. The caller needs access to the
 * list. Preferences are never deleted: a client sets their fields (docs/sync.md#sending-changes).
 */
final class ListPrefMutations implements MutationHandler {
	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ChangeCounter $counter,
	) {
	}

	#[\Override]
	public function upsert(string $userId, Mutation $mutation): bool {
		$prefs = Tables::listPrefs();
		$changes = $prefs->check($mutation->fields);

		$list = $this->rows->find(Tables::lists(), $mutation->id);
		if ($list === null) {
			throw Rejected::notFound('The list does not exist');
		}
		if ($list->isDeleted()) {
			return false;
		}
		if ($this->access->role($list->id, $userId) === null) {
			throw Rejected::forbidden('No access to this list');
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
		return true;
	}

	#[\Override]
	public function delete(string $userId, Mutation $mutation): bool {
		throw Rejected::invalid('List preferences are not deleted: set their fields');
	}
}
