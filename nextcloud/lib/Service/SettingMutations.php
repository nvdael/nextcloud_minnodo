<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Settings;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Rejected;

/**
 * Mutations of type setting: the caller's own settings. The ID is the setting's key. Settings are
 * never deleted: a client sets their value (docs/sync.md#sending-changes).
 */
final class SettingMutations implements MutationHandler {
	public function __construct(
		private readonly RowStore $rows,
		private readonly ChangeCounter $counter,
	) {
	}

	#[\Override]
	public function upsert(string $userId, Mutation $mutation): bool {
		Settings::check($mutation->id, $mutation->fields);
		$settings = Tables::settings();
		$changes = $settings->check($mutation->fields);

		$row = $this->rows->find($settings, $mutation->id, $userId);
		if ($row === null) {
			if ($changes === []) {
				return false;
			}
			$this->rows->insert(
				$settings,
				$mutation->id,
				$settings->newRow([], $changes),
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
		$this->rows->update($settings, $row, $winners, $mutation->clock, $this->counter->next());
		return true;
	}

	#[\Override]
	public function delete(string $userId, Mutation $mutation): bool {
		throw Rejected::invalid('Settings are not deleted: set their value');
	}
}
