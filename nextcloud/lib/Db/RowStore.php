<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Rejected;
use OCP\DB\QueryBuilder\IParameter;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;

/**
 * Reads and writes the rows of the synced tables.
 */
final class RowStore {
	public function __construct(
		private readonly IDBConnection $db,
	) {
	}

	public function find(Table $table, string $id): ?Row {
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')
			->from($table->name)
			->where($qb->expr()->eq('id', $qb->createNamedParameter($id)));
		$result = $qb->executeQuery();
		$raw = $result->fetch();
		$result->closeCursor();
		return is_array($raw) ? $this->toRow($table, $raw) : null;
	}

	/**
	 * Rejects an ID that a row of any synced table already has. Used before creating a row, after
	 * the table of that row was found not to have it.
	 *
	 * @throws Rejected
	 */
	public function assertIdUnused(string $id): void {
		foreach (Tables::all() as $table) {
			$qb = $this->db->getQueryBuilder();
			$qb->select('id')
				->from($table->name)
				->where($qb->expr()->eq('id', $qb->createNamedParameter($id)));
			$result = $qb->executeQuery();
			$found = Kind::cell($result->fetchOne()) !== false;
			$result->closeCursor();
			if ($found) {
				throw Rejected::invalid("The ID is in use by a $table->type");
			}
		}
	}

	/**
	 * @param array<string, string|int|bool|null> $values a value for every field
	 */
	public function insert(Table $table, string $id, array $values, int $seq, FieldClocks $clocks): void {
		$qb = $this->db->getQueryBuilder();
		$qb->insert($table->name)
			->setValue('id', $qb->createNamedParameter($id))
			->setValue('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT))
			->setValue('field_clock', $qb->createNamedParameter($clocks->toJson()));
		foreach ($table->fields() as $name => $field) {
			$qb->setValue($field->column, $this->parameter($qb, $values[$name] ?? null));
		}
		$qb->executeStatement();
	}

	/**
	 * Writes changed fields with the clock that set them.
	 *
	 * @param array<string, string|int|bool|null> $changes
	 */
	public function update(Table $table, Row $row, array $changes, Clock $clock, int $seq): void {
		$qb = $this->db->getQueryBuilder();
		$qb->update($table->name)
			->set('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT))
			->set('field_clock', $qb->createNamedParameter($row->clocks->with(array_keys($changes), $clock)->toJson()))
			->where($qb->expr()->eq('id', $qb->createNamedParameter($row->id)));
		foreach ($changes as $name => $value) {
			$qb->set($table->field($name)->column, $this->parameter($qb, $value));
		}
		$qb->executeStatement();
	}

	/**
	 * Turns a row into a tombstone (docs/data-model.md#columns-every-synced-table-has).
	 */
	public function markDeleted(Table $table, string $id, string $userId, int $at, int $seq): void {
		$qb = $this->db->getQueryBuilder();
		$qb->update($table->name)
			->set('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT))
			->set('deleted_at', $qb->createNamedParameter($at, IQueryBuilder::PARAM_INT))
			->set('deleted_by', $qb->createNamedParameter($userId))
			->where($qb->expr()->eq('id', $qb->createNamedParameter($id)));
		$qb->executeStatement();
	}

	/**
	 * The IDs of the rows of a list that are not deleted.
	 *
	 * @return list<string>
	 */
	public function liveIdsInList(Table $table, string $listId): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('id')
			->from($table->name)
			->where($qb->expr()->eq($table->listColumn, $qb->createNamedParameter($listId)))
			->andWhere($qb->expr()->isNull('deleted_at'))
			->orderBy('seq');
		$result = $qb->executeQuery();
		$ids = [];
		while (($id = Kind::cell($result->fetchOne())) !== false) {
			$ids[] = Kind::string($id);
		}
		$result->closeCursor();
		return $ids;
	}

	/**
	 * The rows with a change number in (after, upTo] in the lists the user has access to, in order
	 * of their change number. Deleted rows are included.
	 *
	 * @return list<Row>
	 */
	public function changedForUser(Table $table, string $userId, int $after, int $upTo, int $limit): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('t.*')
			->from($table->name, 't')
			->innerJoin('t', AccessStore::TABLE, 'a', $qb->expr()->andX(
				$qb->expr()->eq('a.list_id', 't.' . $table->listColumn),
				$qb->expr()->eq('a.user_id', $qb->createNamedParameter($userId)),
				$qb->expr()->eq('a.granted', $qb->createNamedParameter(true, IQueryBuilder::PARAM_BOOL)),
			))
			->where($qb->expr()->gt('t.seq', $qb->createNamedParameter($after, IQueryBuilder::PARAM_INT)))
			->andWhere($qb->expr()->lte('t.seq', $qb->createNamedParameter($upTo, IQueryBuilder::PARAM_INT)))
			->orderBy('t.seq')
			->setMaxResults($limit);
		$result = $qb->executeQuery();
		$rows = [];
		foreach ($result->fetchAll() as $raw) {
			$rows[] = $this->toRow($table, $raw);
		}
		$result->closeCursor();
		return $rows;
	}

	private function parameter(IQueryBuilder $qb, string|int|bool|null $value): IParameter {
		return match (true) {
			$value === null => $qb->createNamedParameter(null, IQueryBuilder::PARAM_NULL),
			is_bool($value) => $qb->createNamedParameter($value, IQueryBuilder::PARAM_BOOL),
			is_int($value) => $qb->createNamedParameter($value, IQueryBuilder::PARAM_INT),
			default => $qb->createNamedParameter($value),
		};
	}

	/**
	 * @param array<array-key, mixed> $raw
	 */
	private function toRow(Table $table, array $raw): Row {
		$values = [];
		foreach ($table->fields() as $name => $field) {
			$values[$name] = $field->kind->fromDb($raw[$field->column] ?? null);
		}
		return new Row(
			Kind::string($raw['id'] ?? null),
			$values,
			Kind::int($raw['seq'] ?? null),
			Kind::nullableInt($raw['deleted_at'] ?? null),
			FieldClocks::fromJson(Kind::string($raw['field_clock'] ?? null)),
		);
	}
}
