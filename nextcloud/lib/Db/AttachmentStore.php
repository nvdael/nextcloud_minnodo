<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCP\IDBConnection;

/**
 * The queries on attachments that the generic RowStore has no use for.
 */
final class AttachmentStore {
	public function __construct(
		private readonly IDBConnection $db,
	) {
	}

	/**
	 * The bytes the attachments take that the user added and that are not deleted, in every list:
	 * what counts towards their attachment quota (docs/data-model.md#limits).
	 */
	public function spaceUsedBy(string $userId): int {
		$qb = $this->db->getQueryBuilder();
		$qb->select($qb->func()->sum('size'))
			->from(Tables::attachments()->name)
			->where($qb->expr()->eq('uploaded_by', $qb->createNamedParameter($userId)))
			->andWhere($qb->expr()->isNull('deleted_at'));
		$result = $qb->executeQuery();
		// SUM gives NULL without rows, and some databases give it as text.
		$sum = Kind::cell($result->fetchOne() ?? false);
		$result->closeCursor();
		return $sum === false ? 0 : (int)$sum;
	}
}
