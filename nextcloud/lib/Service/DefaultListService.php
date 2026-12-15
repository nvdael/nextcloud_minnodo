<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\Kind;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Sync\Uuid;
use OCP\AppFramework\Db\TTransactional;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/**
 * Creates the default list Tasks the first time a user syncs (docs/spec.md#the-default-list).
 * Clients show its name in the user's language; the stored name is the English one.
 */
final class DefaultListService {
	use TTransactional;

	public const NAME = 'Tasks';

	public function __construct(
		private readonly IDBConnection $db,
		private readonly ChangeCounter $counter,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ITimeFactory $time,
	) {
	}

	public function ensure(string $userId): void {
		if ($this->exists($userId)) {
			return;
		}
		$this->atomic(function () use ($userId): void {
			// The counter's lock makes a second request for the same user wait here, and then
			// find the list the first one made.
			$seq = $this->counter->next();
			if ($this->exists($userId)) {
				return;
			}
			$now = Timestamp::now($this->time);
			$id = Uuid::v7($now);
			$lists = Tables::lists();
			$this->rows->insert($lists, $id, $lists->newRow([
				'ownerId' => $userId,
				'name' => self::NAME,
				'isDefault' => true,
				'createdAt' => $now,
			], []), $seq, FieldClocks::none());
			$this->access->grant($id, $userId, 'owner', $this->counter->next());
		}, $this->db);
	}

	private function exists(string $userId): bool {
		$qb = $this->db->getQueryBuilder();
		$qb->select('id')
			->from(Tables::lists()->name)
			->where($qb->expr()->eq('owner_id', $qb->createNamedParameter($userId)))
			->andWhere($qb->expr()->eq('is_default', $qb->createNamedParameter(true, IQueryBuilder::PARAM_BOOL)))
			->setMaxResults(1);
		$result = $qb->executeQuery();
		$found = Kind::cell($result->fetchOne()) !== false;
		$result->closeCursor();
		return $found;
	}
}
