<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCA\Minnodo\Sync\Rejected;

/**
 * A synced table: its fields, and the column that says which list a row belongs to, which decides
 * who may see it. Besides its fields every synced table has id, seq, field_clock, deleted_at and
 * deleted_by (docs/data-model.md#columns-every-synced-table-has).
 */
final class Table {
	/** @var array<string, Field> */
	private readonly array $fields;

	/**
	 * @param string $type the type of its mutations and of its rows in GET /sync
	 * @param list<Field> $fields
	 */
	public function __construct(
		public readonly string $type,
		public readonly string $name,
		public readonly string $listColumn,
		array $fields,
	) {
		$byName = [];
		foreach ($fields as $field) {
			$byName[$field->name] = $field;
		}
		$this->fields = $byName;
	}

	/**
	 * @return array<string, Field>
	 */
	public function fields(): array {
		return $this->fields;
	}

	public function field(string $name): Field {
		return $this->fields[$name] ?? throw new \LogicException("$this->name has no field $name");
	}

	/**
	 * Checks the fields of a mutation and returns them as database values.
	 *
	 * @param array<string, mixed> $values
	 * @return array<string, string|int|bool|null>
	 * @throws Rejected
	 */
	public function check(array $values): array {
		$checked = [];
		/** @psalm-suppress MixedAssignment the kind of each field checks its value */
		foreach ($values as $name => $value) {
			$field = $this->fields[$name] ?? null;
			if ($field === null || !$field->writable) {
				throw Rejected::invalid("$name is not a field a client can set on a $this->type");
			}
			$checked[$name] = $field->kind->fromApi($value, $field);
		}
		return $checked;
	}

	/**
	 * The values of a new row: the defaults, the server's values, then the client's.
	 *
	 * @param array<string, string|int|bool|null> $server
	 * @param array<string, string|int|bool|null> $client
	 * @return array<string, string|int|bool|null>
	 * @throws Rejected when a required field has no value
	 */
	public function newRow(array $server, array $client): array {
		$values = [];
		foreach ($this->fields as $name => $field) {
			if ($field->required && !array_key_exists($name, $client) && !array_key_exists($name, $server)) {
				throw Rejected::invalid("A new $this->type needs $name");
			}
			$values[$name] = $field->default;
		}
		return array_merge($values, $server, $client);
	}
}
