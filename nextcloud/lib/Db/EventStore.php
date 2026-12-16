<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCA\Minnodo\Sync\Timestamp;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/**
 * Activity in shared lists (minnodo_events): one row per recipient, written by the server only and
 * kept for 30 days. Each row is its recipient's own, and comes with their sync. The column
 * notification ties together the events of one combined Nextcloud notification; clients never see
 * it. See docs/data-model.md#event-minnodo_events-personal.
 *
 * @psalm-import-type MinnodoEvent from \OCA\Minnodo\ResponseDefinitions
 * @psalm-type EventType = 'memberJoined'|'listShared'|'taskAdded'|'taskCompleted'|'taskUncompleted'|'taskDeleted'|'taskAssigned'
 */
final class EventStore {
	public const TABLE = 'minnodo_events';
	public const TYPES = ['memberJoined', 'listShared', 'taskAdded', 'taskCompleted', 'taskUncompleted', 'taskDeleted', 'taskAssigned'];

	public function __construct(
		private readonly IDBConnection $db,
	) {
	}

	/**
	 * @param EventType $type
	 */
	public function insert(string $id, string $userId, string $type, string $listId, ?string $taskId, ?string $taskTitle, string $actorId, int $createdAt, ?string $notification, int $seq): void {
		$qb = $this->db->getQueryBuilder();
		$qb->insert(self::TABLE)
			->setValue('id', $qb->createNamedParameter($id))
			->setValue('user_id', $qb->createNamedParameter($userId))
			->setValue('type', $qb->createNamedParameter($type))
			->setValue('list_id', $qb->createNamedParameter($listId))
			->setValue('task_id', $qb->createNamedParameter($taskId))
			->setValue('task_title', $qb->createNamedParameter($taskTitle))
			->setValue('actor_id', $qb->createNamedParameter($actorId))
			->setValue('created_at', $qb->createNamedParameter($createdAt, IQueryBuilder::PARAM_INT))
			->setValue('notification', $qb->createNamedParameter($notification))
			->setValue('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT));
		$qb->executeStatement();
	}

	/**
	 * The notification of the user's latest event by one person in one list since a moment, among
	 * events of the given types; null when there is none.
	 *
	 * @param list<EventType> $types
	 */
	public function latestNotification(string $userId, string $listId, string $actorId, int $since, array $types): ?string {
		$qb = $this->db->getQueryBuilder();
		$qb->select('notification')
			->from(self::TABLE)
			->where($qb->expr()->eq('user_id', $qb->createNamedParameter($userId)))
			->andWhere($qb->expr()->eq('list_id', $qb->createNamedParameter($listId)))
			->andWhere($qb->expr()->eq('actor_id', $qb->createNamedParameter($actorId)))
			->andWhere($qb->expr()->gte('created_at', $qb->createNamedParameter($since, IQueryBuilder::PARAM_INT)))
			->andWhere($qb->expr()->in('type', $qb->createNamedParameter($types, IQueryBuilder::PARAM_STR_ARRAY)))
			->andWhere($qb->expr()->isNotNull('notification'))
			->orderBy('created_at', 'DESC')
			->addOrderBy('seq', 'DESC')
			->setMaxResults(1);
		$result = $qb->executeQuery();
		$raw = $result->fetch();
		$result->closeCursor();
		return is_array($raw) && isset($raw['notification']) ? Kind::string($raw['notification']) : null;
	}

	/**
	 * The user's events of one notification, the earliest first.
	 *
	 * @return list<array{type: EventType, listId: string, taskId: ?string, taskTitle: ?string, actorId: string, createdAt: int}>
	 */
	public function ofNotification(string $userId, string $notification): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('type', 'list_id', 'task_id', 'task_title', 'actor_id', 'created_at')
			->from(self::TABLE)
			->where($qb->expr()->eq('notification', $qb->createNamedParameter($notification)))
			->andWhere($qb->expr()->eq('user_id', $qb->createNamedParameter($userId)))
			->orderBy('created_at')
			->addOrderBy('seq');
		$result = $qb->executeQuery();
		$events = [];
		foreach ($result->fetchAll() as $raw) {
			$events[] = [
				'type' => self::toType($raw['type'] ?? null),
				'listId' => Kind::string($raw['list_id'] ?? null),
				'taskId' => self::nullableString($raw['task_id'] ?? null),
				'taskTitle' => self::nullableString($raw['task_title'] ?? null),
				'actorId' => Kind::string($raw['actor_id'] ?? null),
				'createdAt' => Kind::int($raw['created_at'] ?? null),
			];
		}
		$result->closeCursor();
		return $events;
	}

	/**
	 * The notifications of the events in a list: of one user, or of everyone.
	 *
	 * @return list<array{userId: string, notification: string}>
	 */
	public function notificationsInList(string $listId, ?string $userId): array {
		$qb = $this->db->getQueryBuilder();
		$qb->selectDistinct(['user_id', 'notification'])
			->from(self::TABLE)
			->where($qb->expr()->eq('list_id', $qb->createNamedParameter($listId)))
			->andWhere($qb->expr()->isNotNull('notification'));
		if ($userId !== null) {
			$qb->andWhere($qb->expr()->eq('user_id', $qb->createNamedParameter($userId)));
		}
		$result = $qb->executeQuery();
		$notifications = [];
		foreach ($result->fetchAll() as $raw) {
			$notifications[] = ['userId' => Kind::string($raw['user_id'] ?? null), 'notification' => Kind::string($raw['notification'] ?? null)];
		}
		$result->closeCursor();
		return $notifications;
	}

	/**
	 * The user's events with a change number in (after, upTo].
	 *
	 * @return list<MinnodoEvent>
	 */
	public function changedForUser(string $userId, int $after, int $upTo, int $limit): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('id', 'type', 'list_id', 'task_id', 'task_title', 'actor_id', 'created_at', 'seq')
			->from(self::TABLE)
			->where($qb->expr()->eq('user_id', $qb->createNamedParameter($userId)))
			->andWhere($qb->expr()->gt('seq', $qb->createNamedParameter($after, IQueryBuilder::PARAM_INT)))
			->andWhere($qb->expr()->lte('seq', $qb->createNamedParameter($upTo, IQueryBuilder::PARAM_INT)))
			->orderBy('seq')
			->setMaxResults($limit);
		$result = $qb->executeQuery();
		$events = [];
		foreach ($result->fetchAll() as $raw) {
			$events[] = [
				'id' => Kind::string($raw['id'] ?? null),
				'type' => self::toType($raw['type'] ?? null),
				'listId' => Kind::string($raw['list_id'] ?? null),
				'taskId' => self::nullableString($raw['task_id'] ?? null),
				'taskTitle' => self::nullableString($raw['task_title'] ?? null),
				'actorId' => Kind::string($raw['actor_id'] ?? null),
				'createdAt' => Timestamp::toIso(Kind::int($raw['created_at'] ?? null)),
				'seq' => Kind::int($raw['seq'] ?? null),
			];
		}
		$result->closeCursor();
		return $events;
	}

	/**
	 * Deletes the events from before a moment.
	 *
	 * @return int how many it deleted
	 */
	public function deleteBefore(int $before): int {
		$qb = $this->db->getQueryBuilder();
		$qb->delete(self::TABLE)
			->where($qb->expr()->lt('created_at', $qb->createNamedParameter($before, IQueryBuilder::PARAM_INT)));
		return $qb->executeStatement();
	}

	/**
	 * Deletes the events of a user who no longer exists. Events they caused stay with the others.
	 */
	public function removeUser(string $userId): void {
		$qb = $this->db->getQueryBuilder();
		$qb->delete(self::TABLE)
			->where($qb->expr()->eq('user_id', $qb->createNamedParameter($userId)));
		$qb->executeStatement();
	}

	/**
	 * @return EventType
	 */
	private static function toType(mixed $value): string {
		$type = Kind::string($value);
		foreach (self::TYPES as $known) {
			if ($known === $type) {
				return $known;
			}
		}
		throw new \UnexpectedValueException("Unknown event type $type");
	}

	private static function nullableString(mixed $value): ?string {
		return $value === null ? null : Kind::string($value);
	}
}
