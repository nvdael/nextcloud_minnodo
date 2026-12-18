<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/**
 * Removes tombstones for good, with everything under them (docs/sync.md#tombstones-and-full-resync).
 *
 * Only rows with a change number up to the one given go. A client whose copy is complete up to that
 * number has heard of them, and has removed whatever was under them already; every other client
 * must sync anew. What lies under a row goes before the row itself, so the next run finishes a run
 * that broke off.
 */
final class TombstoneStore {
	private const CHUNK = 500;

	public function __construct(
		private readonly IDBConnection $db,
	) {
	}

	/**
	 * @return int how many rows it removed
	 */
	public function removeUpTo(int $seq): int {
		$removed = 0;
		// A list, with its tasks, members, access, task moves and everyone's settings for it.
		while (($listIds = $this->tombstoneIds(Tables::lists(), $seq)) !== []) {
			foreach (array_chunk($this->idsWhere(Tables::tasks()->name, 'list_id', $listIds), self::CHUNK) as $taskIds) {
				$removed += $this->removeTasks($taskIds);
			}
			$removed += $this->deleteWhere(Tables::members()->name, 'list_id', $listIds);
			$removed += $this->deleteWhere(AccessStore::TABLE, 'list_id', $listIds);
			$removed += $this->deleteWhere(Tables::listPrefs()->name, 'list_id', $listIds);
			$removed += $this->deleteWhere(TaskMoveStore::TABLE, 'from_list_id', $listIds);
			$removed += $this->deleteWhere(Tables::lists()->name, 'id', $listIds);
		}
		while (($taskIds = $this->tombstoneIds(Tables::tasks(), $seq)) !== []) {
			$removed += $this->removeTasks($taskIds);
		}
		foreach ([Tables::steps(), Tables::attachments(), Tables::members(), Tables::listGroups(), Tables::categories()] as $table) {
			$qb = $this->db->getQueryBuilder();
			$qb->delete($table->name)
				->where($qb->expr()->isNotNull('deleted_at'))
				->andWhere($qb->expr()->lte('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT)));
			$removed += $qb->executeStatement();
		}
		// Access that was taken away, and tasks that left a list, tell a client what to remove from
		// its copy. Only a client that must sync anew could still need these.
		$qb = $this->db->getQueryBuilder();
		$qb->delete(AccessStore::TABLE)
			->where($qb->expr()->eq('granted', $qb->createNamedParameter(false, IQueryBuilder::PARAM_BOOL)))
			->andWhere($qb->expr()->lte('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT)));
		$removed += $qb->executeStatement();
		$qb = $this->db->getQueryBuilder();
		$qb->delete(TaskMoveStore::TABLE)
			->where($qb->expr()->lte('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT)));
		$removed += $qb->executeStatement();
		return $removed;
	}

	/**
	 * Removes tasks with their steps, attachments, task moves and everyone's settings for them. The
	 * files of the attachments went when the task was deleted, or go with CleanupJob's next run.
	 *
	 * @param list<string> $taskIds
	 * @return int how many rows it removed
	 */
	private function removeTasks(array $taskIds): int {
		return $this->deleteWhere(Tables::steps()->name, 'task_id', $taskIds)
			+ $this->deleteWhere(Tables::attachments()->name, 'task_id', $taskIds)
			+ $this->deleteWhere(Tables::taskPrefs()->name, 'task_id', $taskIds)
			+ $this->deleteWhere(TaskMoveStore::TABLE, 'task_id', $taskIds)
			+ $this->deleteWhere(Tables::tasks()->name, 'id', $taskIds);
	}

	/**
	 * The IDs of at most CHUNK tombstones of a table with a change number up to $seq.
	 *
	 * @return list<string>
	 */
	private function tombstoneIds(Table $table, int $seq): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('id')
			->from($table->name)
			->where($qb->expr()->isNotNull('deleted_at'))
			->andWhere($qb->expr()->lte('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT)))
			->setMaxResults(self::CHUNK);
		return $this->column($qb);
	}

	/**
	 * The IDs of the rows with one of these values in a column, deleted or not.
	 *
	 * @param list<string> $values
	 * @return list<string>
	 */
	private function idsWhere(string $table, string $column, array $values): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('id')
			->from($table)
			->where($qb->expr()->in($column, $qb->createNamedParameter($values, IQueryBuilder::PARAM_STR_ARRAY)));
		return $this->column($qb);
	}

	/**
	 * @param list<string> $values at most CHUNK
	 * @return int how many rows it deleted
	 */
	private function deleteWhere(string $table, string $column, array $values): int {
		$qb = $this->db->getQueryBuilder();
		$qb->delete($table)
			->where($qb->expr()->in($column, $qb->createNamedParameter($values, IQueryBuilder::PARAM_STR_ARRAY)));
		return $qb->executeStatement();
	}

	/**
	 * @return list<string>
	 */
	private function column(IQueryBuilder $qb): array {
		$result = $qb->executeQuery();
		$ids = [];
		while (($id = Kind::cell($result->fetchOne())) !== false) {
			$ids[] = Kind::string($id);
		}
		$result->closeCursor();
		return $ids;
	}
}
