<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/**
 * The moves of tasks out of a list (minnodo_task_moves): they tell whoever has the list a task left,
 * but not the list it went to, that the task is gone. See docs/sync.md#tasks-that-leave-your-sight.
 *
 * @psalm-import-type MinnodoTaskMove from \OCA\Minnodo\ResponseDefinitions
 */
final class TaskMoveStore {
	public const TABLE = 'minnodo_task_moves';

	public function __construct(
		private readonly IDBConnection $db,
	) {
	}

	/**
	 * Records that a task left a list. A task that leaves the same list again gets a new number.
	 */
	public function record(string $taskId, string $fromListId, int $seq): void {
		$qb = $this->db->getQueryBuilder();
		$qb->update(self::TABLE)
			->set('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT))
			->where($qb->expr()->eq('task_id', $qb->createNamedParameter($taskId)))
			->andWhere($qb->expr()->eq('from_list_id', $qb->createNamedParameter($fromListId)));
		if ($qb->executeStatement() > 0) {
			return;
		}
		$insert = $this->db->getQueryBuilder();
		$insert->insert(self::TABLE)
			->setValue('task_id', $insert->createNamedParameter($taskId))
			->setValue('from_list_id', $insert->createNamedParameter($fromListId))
			->setValue('seq', $insert->createNamedParameter($seq, IQueryBuilder::PARAM_INT));
		$insert->executeStatement();
	}

	/**
	 * The moves with a change number in (after, upTo] that the user must hear of: out of a list they
	 * have, of a task whose list they do not have.
	 *
	 * @return list<MinnodoTaskMove>
	 */
	public function changedForUser(string $userId, int $after, int $upTo, int $limit): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('m.task_id', 'm.from_list_id', 'm.seq')
			->from(self::TABLE, 'm')
			->innerJoin('m', AccessStore::TABLE, 'a', $qb->expr()->andX(
				$qb->expr()->eq('a.list_id', 'm.from_list_id'),
				$qb->expr()->eq('a.user_id', $qb->createNamedParameter($userId)),
				$qb->expr()->eq('a.granted', $qb->createNamedParameter(true, IQueryBuilder::PARAM_BOOL)),
			))
			->innerJoin('m', Tables::tasks()->name, 't', $qb->expr()->eq('t.id', 'm.task_id'))
			->leftJoin('t', AccessStore::TABLE, 'b', $qb->expr()->andX(
				$qb->expr()->eq('b.list_id', 't.list_id'),
				$qb->expr()->eq('b.user_id', $qb->createNamedParameter($userId)),
				$qb->expr()->eq('b.granted', $qb->createNamedParameter(true, IQueryBuilder::PARAM_BOOL)),
			))
			->where($qb->expr()->isNull('b.list_id'))
			->andWhere($qb->expr()->gt('m.seq', $qb->createNamedParameter($after, IQueryBuilder::PARAM_INT)))
			->andWhere($qb->expr()->lte('m.seq', $qb->createNamedParameter($upTo, IQueryBuilder::PARAM_INT)))
			->orderBy('m.seq')
			->setMaxResults($limit);
		$result = $qb->executeQuery();
		$moves = [];
		foreach ($result->fetchAll() as $raw) {
			$moves[] = [
				'taskId' => Kind::string($raw['task_id'] ?? null),
				'fromListId' => Kind::string($raw['from_list_id'] ?? null),
				'seq' => Kind::int($raw['seq'] ?? null),
			];
		}
		$result->closeCursor();
		return $moves;
	}
}
