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

	/**
	 * @param ?string $userId for a personal table: whose row
	 */
	public function find(Table $table, string $id, ?string $userId = null): ?Row {
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')->from($table->name);
		$this->whereKey($qb, $table, $id, $userId);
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
		foreach (Tables::withOwnIds() as $table) {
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
	 * @param ?string $userId for a personal table: whose row
	 */
	public function insert(Table $table, string $id, array $values, int $seq, FieldClocks $clocks, ?string $userId = null): void {
		$qb = $this->db->getQueryBuilder();
		$qb->insert($table->name)
			->setValue($table->idColumn, $qb->createNamedParameter($id))
			->setValue('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT))
			->setValue('field_clock', $qb->createNamedParameter($clocks->toJson()));
		if ($table->userColumn !== null) {
			$qb->setValue($table->userColumn, $qb->createNamedParameter($userId ?? throw new \LogicException("A row of $table->name needs a user")));
		}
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
			->set('field_clock', $qb->createNamedParameter($row->clocks->with(array_keys($changes), $clock)->toJson()));
		$this->whereKey($qb, $table, $row->id, $row->userId);
		foreach ($changes as $name => $value) {
			$qb->set($table->field($name)->column, $this->parameter($qb, $value));
		}
		$qb->executeStatement();
	}

	/**
	 * Turns a row into a tombstone (docs/data-model.md#columns-every-synced-table-has). Of a personal
	 * table only rows with an ID of their own are deleted, such as list groups, and only by their
	 * user.
	 *
	 * @param string $userId who deletes it
	 */
	public function markDeleted(Table $table, string $id, string $userId, int $at, int $seq): void {
		if (!in_array($table, Tables::withOwnIds(), true)) {
			throw new \LogicException("Rows of $table->name are not deleted");
		}
		$qb = $this->db->getQueryBuilder();
		$qb->update($table->name)
			->set('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT))
			->set('deleted_at', $qb->createNamedParameter($at, IQueryBuilder::PARAM_INT))
			->set('deleted_by', $qb->createNamedParameter($userId));
		$this->whereKey($qb, $table, $id, $userId);
		$qb->executeStatement();
	}

	/**
	 * Gives a row a new change number and changes nothing else, so that users who see it now and
	 * did not before receive it.
	 */
	public function renumber(Table $table, string $id, int $seq): void {
		$qb = $this->db->getQueryBuilder();
		$qb->update($table->name)->set('seq', $qb->createNamedParameter($seq, IQueryBuilder::PARAM_INT));
		$this->whereKey($qb, $table, $id, null);
		$qb->executeStatement();
	}

	/**
	 * The IDs of the rows of a list that are not deleted.
	 *
	 * @return list<string>
	 */
	public function liveIdsInList(Table $table, string $listId): array {
		return $this->liveIdsWhere($table, $table->listColumn ?? throw new \LogicException("$table->name has no list column"), $listId);
	}

	/**
	 * The IDs of the rows of a task that are not deleted.
	 *
	 * @return list<string>
	 */
	public function liveIdsOfTask(Table $table, string $taskId): array {
		return $this->liveIdsWhere($table, $table->taskColumn ?? throw new \LogicException("$table->name has no task column"), $taskId);
	}

	/**
	 * The rows of a personal table that belong to the user and are not deleted.
	 *
	 * @return list<Row>
	 */
	public function liveRowsOfUser(Table $table, string $userId): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')
			->from($table->name)
			->where($qb->expr()->eq($table->userColumn ?? throw new \LogicException("$table->name is not personal"), $qb->createNamedParameter($userId)))
			->andWhere($qb->expr()->isNull('deleted_at'))
			->orderBy('seq');
		$result = $qb->executeQuery();
		$rows = [];
		foreach ($result->fetchAll() as $raw) {
			$rows[] = $this->toRow($table, $raw);
		}
		$result->closeCursor();
		return $rows;
	}

	/**
	 * The rows of a list that are not deleted, such as its members, in order of their change number.
	 *
	 * @return list<Row>
	 */
	public function liveRowsInList(Table $table, string $listId): array {
		return $this->liveRowsWhere($table, [$table->listColumn ?? throw new \LogicException("$table->name has no list column") => $listId]);
	}

	/**
	 * The rows that are not deleted and have these values in these columns, in order of their
	 * change number.
	 *
	 * @param array<string, string|list<string>> $where a value, or one of several, per column
	 * @return list<Row>
	 */
	public function liveRowsWhere(Table $table, array $where): array {
		return $this->rowsWhere($table, $where, true);
	}

	/**
	 * The rows that have these values in these columns, in order of their change number: also the
	 * deleted ones, unless asked otherwise. For tables whose rows are never deleted.
	 *
	 * @param array<string, string|list<string>> $where a value, or one of several, per column
	 * @return list<Row>
	 */
	public function rowsWhere(Table $table, array $where, bool $liveOnly = false): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('*')->from($table->name);
		if ($liveOnly) {
			$qb->where($qb->expr()->isNull('deleted_at'));
		}
		foreach ($where as $column => $value) {
			if (is_array($value)) {
				if ($value === []) {
					return [];
				}
				$qb->andWhere($qb->expr()->in($column, $qb->createNamedParameter($value, IQueryBuilder::PARAM_STR_ARRAY)));
			} else {
				$qb->andWhere($qb->expr()->eq($column, $qb->createNamedParameter($value)));
			}
		}
		$qb->orderBy('seq');
		$result = $qb->executeQuery();
		$rows = [];
		foreach ($result->fetchAll() as $raw) {
			$rows[] = $this->toRow($table, $raw);
		}
		$result->closeCursor();
		return $rows;
	}

	/**
	 * Removes every row of a personal table that belongs to the user, once the user no longer
	 * exists. Nobody else sees those rows, so no tombstones are needed.
	 */
	public function removeRowsOfUser(Table $table, string $userId): void {
		$qb = $this->db->getQueryBuilder();
		$qb->delete($table->name)
			->where($qb->expr()->eq($table->userColumn ?? throw new \LogicException("$table->name is not personal"), $qb->createNamedParameter($userId)));
		$qb->executeStatement();
	}

	/**
	 * @return list<string>
	 */
	private function liveIdsWhere(Table $table, string $column, string $value): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('id')
			->from($table->name)
			->where($qb->expr()->eq($column, $qb->createNamedParameter($value)))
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
	 * The rows with a change number in (after, upTo] that the user may see, in order of their
	 * change number: of a shared table those in the lists the user has access to, or whose task is
	 * in such a list; of a personal table the user's own. Deleted rows are included.
	 *
	 * @return list<Row>
	 */
	public function changedForUser(Table $table, string $userId, int $after, int $upTo, int $limit): array {
		$qb = $this->db->getQueryBuilder();
		$qb->select('t.*')->from($table->name, 't');
		if ($table->userColumn !== null) {
			$qb->andWhere($qb->expr()->eq('t.' . $table->userColumn, $qb->createNamedParameter($userId)));
		} else {
			if ($table->taskColumn !== null) {
				$qb->innerJoin('t', Tables::tasks()->name, 'p', $qb->expr()->eq('p.id', 't.' . $table->taskColumn));
				$list = 'p.list_id';
			} else {
				$list = 't.' . ($table->listColumn ?? throw new \LogicException("$table->name has no list column"));
			}
			$qb->innerJoin('t', AccessStore::TABLE, 'a', $qb->expr()->andX(
				$qb->expr()->eq('a.list_id', $list),
				$qb->expr()->eq('a.user_id', $qb->createNamedParameter($userId)),
				$qb->expr()->eq('a.granted', $qb->createNamedParameter(true, IQueryBuilder::PARAM_BOOL)),
			));
		}
		$qb->andWhere($qb->expr()->gt('t.seq', $qb->createNamedParameter($after, IQueryBuilder::PARAM_INT)))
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

	/**
	 * Selects the row with this key: its ID, and for a personal table its user.
	 */
	private function whereKey(IQueryBuilder $qb, Table $table, string $id, ?string $userId): void {
		$qb->andWhere($qb->expr()->eq($table->idColumn, $qb->createNamedParameter($id)));
		if ($table->userColumn !== null) {
			$user = $userId ?? throw new \LogicException("A row of $table->name needs a user");
			$qb->andWhere($qb->expr()->eq($table->userColumn, $qb->createNamedParameter($user)));
		}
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
			Kind::string($raw[$table->idColumn] ?? null),
			$values,
			Kind::int($raw['seq'] ?? null),
			Kind::nullableInt($raw['deleted_at'] ?? null),
			FieldClocks::fromJson(Kind::string($raw['field_clock'] ?? null)),
			$table->userColumn === null ? null : Kind::string($raw[$table->userColumn] ?? null),
		);
	}
}
