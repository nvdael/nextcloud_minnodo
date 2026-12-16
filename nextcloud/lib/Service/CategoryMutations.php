<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Rejected;

/**
 * Mutations of type category: the caller's own categories (docs/spec.md#categories). A category
 * belongs to the user who made it; its ID is its own, so no other row, of any user, may have it.
 * Two of a user's categories that are not deleted never have the same name, ignoring case: tasks
 * hold names, so the name is what a category is known by. Deleting a category leaves the tasks
 * alone.
 */
final class CategoryMutations implements MutationHandler {
	public function __construct(
		private readonly RowStore $rows,
		private readonly ChangeCounter $counter,
	) {
	}

	#[\Override]
	public function upsert(string $userId, Mutation $mutation): bool {
		$categories = Tables::categories();
		$changes = $categories->check($mutation->fields);

		$row = $this->rows->find($categories, $mutation->id, $userId);
		if ($row === null) {
			$this->rows->assertIdUnused($mutation->id);
			$this->assertNameFree($userId, $mutation->id, $changes['name'] ?? null);
			$this->rows->insert(
				$categories,
				$mutation->id,
				$categories->newRow([], $changes),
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
		$this->assertNameFree($userId, $row->id, $winners['name'] ?? null);
		$this->rows->update($categories, $row, $winners, $mutation->clock, $this->counter->next());
		return true;
	}

	#[\Override]
	public function delete(string $userId, Mutation $mutation): bool {
		$row = $this->rows->find(Tables::categories(), $mutation->id, $userId);
		if ($row === null || $row->isDeleted()) {
			return false;
		}
		$this->rows->markDeleted(Tables::categories(), $row->id, $userId, $mutation->clock->millis, $this->counter->next());
		return true;
	}

	/**
	 * Rejects a name that another of the user's categories has, ignoring case.
	 *
	 * @param string $id the category that gets the name
	 * @param string|int|bool|null $name the new name, or null when it does not change
	 * @throws Rejected
	 */
	private function assertNameFree(string $userId, string $id, string|int|bool|null $name): void {
		if (!is_string($name)) {
			return;
		}
		$key = mb_strtolower($name);
		foreach ($this->rows->liveRowsOfUser(Tables::categories(), $userId) as $other) {
			if ($other->id !== $id && mb_strtolower($other->string('name')) === $key) {
				throw Rejected::invalid('Another category has this name');
			}
		}
	}
}
