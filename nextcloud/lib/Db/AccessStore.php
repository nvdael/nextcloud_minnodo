<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/**
 * Which users can see which list (minnodo_access): derived by the server, never sent by clients.
 * Sync and every permission check read it. See docs/data-model.md#access-minnodo_access.
 *
 * @psalm-import-type MinnodoAccess from \OCA\Minnodo\ResponseDefinitions
 */
final class AccessStore {
	public const TABLE = 'minnodo_access';

	public function __construct(
		private readonly IDBConnection $db,
	) {
	}

	/**
	 * @param 'owner'|'member' $role
	 */
	public function grant(string $listId, string $userId, string $role, int $seq): void {
		$qb = $this->db->getQueryBuilder();
		$qb->insert(self::TABLE)
			->setValue('list_id', $qb->createNamedParameter($listId))
			->setValue('user_id', $qb->createNamedParameter($userId))
			->setValue('role', $qb->createNamedParameter($role))
			->setValue('granted', $qb->createNamedParameter(true, IQueryBuilder::PARAM_BOOL))
			->setValue('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT));
		$qb->executeStatement();
	}

	/**
	 * The user's role in a list that exists and is not deleted; null when they have no access.
	 *
	 * @return 'owner'|'member'|null
	 */
	public function role(string $listId, string $userId): ?string {
		$qb = $this->db->getQueryBuilder();
		$qb->select('a.role')
			->from(self::TABLE, 'a')
			->innerJoin('a', Tables::lists()->name, 'l', $qb->expr()->eq('l.id', 'a.list_id'))
			->where($qb->expr()->eq('a.list_id', $qb->createNamedParameter($listId)))
			->andWhere($qb->expr()->eq('a.user_id', $qb->createNamedParameter($userId)))
			->andWhere($qb->expr()->eq('a.granted', $qb->createNamedParameter(true, IQueryBuilder::PARAM_BOOL)))
			->andWhere($qb->expr()->isNull('l.deleted_at'));
		$result = $qb->executeQuery();
		$role = Kind::cell($result->fetchOne());
		$result->closeCursor();
		return $role === false ? null : self::toRole($role);
	}

	/**
	 * The user's own access rows with a change number in (after, upTo], in order.
	 *
	 * @return list<MinnodoAccess>
	 */
	public function changedForUser(string $userId, int $after, int $upTo, int $limit): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('list_id', 'role', 'granted', 'seq')
			->from(self::TABLE)
			->where($qb->expr()->eq('user_id', $qb->createNamedParameter($userId)))
			->andWhere($qb->expr()->gt('seq', $qb->createNamedParameter($after, IQueryBuilder::PARAM_INT)))
			->andWhere($qb->expr()->lte('seq', $qb->createNamedParameter($upTo, IQueryBuilder::PARAM_INT)))
			->orderBy('seq')
			->setMaxResults($limit);
		$result = $qb->executeQuery();
		$rows = [];
		foreach ($result->fetchAll() as $raw) {
			$rows[] = [
				'listId' => Kind::string($raw['list_id'] ?? null),
				'role' => self::toRole($raw['role'] ?? null),
				'granted' => Kind::Bool->fromDb($raw['granted'] ?? null) === true,
				'seq' => Kind::int($raw['seq'] ?? null),
			];
		}
		$result->closeCursor();
		return $rows;
	}

	/**
	 * @return 'owner'|'member'
	 */
	private static function toRole(mixed $value): string {
		return match ($value) {
			'owner' => 'owner',
			'member' => 'member',
			default => throw new \UnexpectedValueException('An access row has an unknown role'),
		};
	}
}
