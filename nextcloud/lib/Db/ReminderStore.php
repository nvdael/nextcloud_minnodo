<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/**
 * The server's own bookkeeping of reminders, in minnodo_task_prefs: when it dealt with a reminder
 * (reminder_handled_at), by posting its Nextcloud notification or by skipping it. Clients never see
 * that column; a new reminder clears it. See docs/nextcloud-app.md#notifications.
 */
final class ReminderStore {
	public function __construct(
		private readonly IDBConnection $db,
	) {
	}

	/**
	 * The reminders that came due in (from, to] and that the server has not dealt with, the
	 * earliest first.
	 *
	 * @return list<array{taskId: string, userId: string, reminderAt: int}>
	 */
	public function due(int $from, int $to, int $limit): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('task_id', 'user_id', 'reminder_at')
			->from(Tables::taskPrefs()->name)
			->where($qb->expr()->gt('reminder_at', $qb->createNamedParameter($from, IQueryBuilder::PARAM_INT)))
			->andWhere($qb->expr()->lte('reminder_at', $qb->createNamedParameter($to, IQueryBuilder::PARAM_INT)))
			->andWhere($qb->expr()->isNull('reminder_handled_at'))
			->orderBy('reminder_at')
			->setMaxResults($limit);
		$result = $qb->executeQuery();
		$due = [];
		foreach ($result->fetchAll() as $raw) {
			$due[] = [
				'taskId' => Kind::string($raw['task_id'] ?? null),
				'userId' => Kind::string($raw['user_id'] ?? null),
				'reminderAt' => Kind::int($raw['reminder_at'] ?? null),
			];
		}
		$result->closeCursor();
		return $due;
	}

	/**
	 * Records that the server dealt with a user's reminder on a task.
	 */
	public function markHandled(string $taskId, string $userId, int $at): void {
		$this->setHandled($taskId, $userId, $at);
	}

	/**
	 * Forgets that the server dealt with a user's reminder on a task, because the reminder changed.
	 */
	public function reset(string $taskId, string $userId): void {
		$this->setHandled($taskId, $userId, null);
	}

	/**
	 * The users whose reminder on a task the server dealt with.
	 *
	 * @return list<string>
	 */
	public function handledUsers(string $taskId): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('user_id')
			->from(Tables::taskPrefs()->name)
			->where($qb->expr()->eq('task_id', $qb->createNamedParameter($taskId)))
			->andWhere($qb->expr()->isNotNull('reminder_handled_at'));
		return $this->column($qb);
	}

	/**
	 * The tasks in a list whose reminder of a user the server dealt with.
	 *
	 * @return list<string>
	 */
	public function handledInList(string $listId, string $userId): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('p.task_id')
			->from(Tables::taskPrefs()->name, 'p')
			->innerJoin('p', Tables::tasks()->name, 't', $qb->expr()->eq('t.id', 'p.task_id'))
			->where($qb->expr()->eq('t.list_id', $qb->createNamedParameter($listId)))
			->andWhere($qb->expr()->eq('p.user_id', $qb->createNamedParameter($userId)))
			->andWhere($qb->expr()->isNotNull('p.reminder_handled_at'));
		return $this->column($qb);
	}

	private function setHandled(string $taskId, string $userId, ?int $at): void {
		$qb = $this->db->getQueryBuilder();
		$qb->update(Tables::taskPrefs()->name)
			->set('reminder_handled_at', $at === null
				? $qb->createNamedParameter(null, IQueryBuilder::PARAM_NULL)
				: $qb->createNamedParameter($at, IQueryBuilder::PARAM_INT))
			->where($qb->expr()->eq('task_id', $qb->createNamedParameter($taskId)))
			->andWhere($qb->expr()->eq('user_id', $qb->createNamedParameter($userId)));
		$qb->executeStatement();
	}

	/**
	 * @return list<string>
	 */
	private function column(IQueryBuilder $qb): array {
		$result = $qb->executeQuery();
		$values = [];
		while (($value = Kind::cell($result->fetchOne())) !== false) {
			$values[] = Kind::string($value);
		}
		$result->closeCursor();
		return $values;
	}
}
