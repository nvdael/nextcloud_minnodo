<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/**
 * The change counter (minnodo_counter): one row with the last change number handed out, and the
 * number up to which the clean-up removes tombstones. See docs/sync.md#change-numbers.
 *
 * Taking a number updates the row, which locks it until the transaction ends. Writes therefore
 * take their numbers one transaction at a time and commit in that order, so every number up to
 * the committed counter belongs to a committed write.
 */
final class ChangeCounter {
	public const TABLE = 'minnodo_counter';
	private const ID = 1;

	public function __construct(
		private readonly IDBConnection $db,
	) {
	}

	/**
	 * Takes the next change number. Only inside a transaction: the lock must last until it ends.
	 */
	public function next(): int {
		if (!$this->db->inTransaction()) {
			throw new \LogicException('Change numbers are taken inside a transaction');
		}
		$qb = $this->db->getQueryBuilder();
		$qb->update(self::TABLE)
			->set('last_seq', $qb->func()->add('last_seq', $qb->createNamedParameter(1, IQueryBuilder::PARAM_INT)))
			->where($qb->expr()->eq('id', $qb->createNamedParameter(self::ID, IQueryBuilder::PARAM_INT)));
		if ($qb->executeStatement() === 0) {
			// The first write ever. The row is made here and not by the migration, because
			// Nextcloud skips a migration's data steps when it installs an app. Should two first
			// writes meet, the second fails on the primary key and its client sends it again.
			$insert = $this->db->getQueryBuilder();
			$insert->insert(self::TABLE)
				->setValue('id', $insert->createNamedParameter(self::ID, IQueryBuilder::PARAM_INT))
				->setValue('last_seq', $insert->createNamedParameter(1, IQueryBuilder::PARAM_INT))
				->setValue('removed_seq', $insert->createNamedParameter(0, IQueryBuilder::PARAM_INT));
			$insert->executeStatement();
		}
		return $this->read('last_seq');
	}

	/**
	 * The last change number handed out that was committed.
	 */
	public function current(): int {
		return $this->read('last_seq');
	}

	/**
	 * The change number up to which the clean-up removes tombstones: a client whose copy is older
	 * must sync anew.
	 */
	public function removed(): int {
		return $this->read('removed_seq');
	}

	/**
	 * Raises the number up to which the clean-up removes tombstones. It never goes down. Before
	 * anything is written there is nothing to remove, and this does nothing.
	 */
	public function raiseRemoved(int $seq): void {
		$qb = $this->db->getQueryBuilder();
		$qb->update(self::TABLE)
			->set('removed_seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT))
			->where($qb->expr()->eq('id', $qb->createNamedParameter(self::ID, IQueryBuilder::PARAM_INT)))
			->andWhere($qb->expr()->lt('removed_seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT)));
		$qb->executeStatement();
	}

	private function read(string $column): int {
		$qb = $this->db->getQueryBuilder();
		$qb->select($column)
			->from(self::TABLE)
			->where($qb->expr()->eq('id', $qb->createNamedParameter(self::ID, IQueryBuilder::PARAM_INT)));
		$result = $qb->executeQuery();
		$value = Kind::cell($result->fetchOne());
		$result->closeCursor();
		// No row yet: nothing was ever written.
		return $value === false ? 0 : Kind::int($value);
	}
}
