<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCA\Minnodo\Sync\FieldClocks;

/**
 * A row of a synced table as it is stored, with its values by field name.
 */
final class Row {
	/**
	 * @param array<string, string|int|bool|null> $values
	 * @param ?string $userId the user of a row of a personal table
	 */
	public function __construct(
		public readonly string $id,
		public readonly array $values,
		public readonly int $seq,
		public readonly ?int $deletedAt,
		public readonly FieldClocks $clocks,
		public readonly ?string $userId = null,
	) {
	}

	public function isDeleted(): bool {
		return $this->deletedAt !== null;
	}

	public function string(string $name): string {
		$value = $this->values[$name] ?? null;
		return is_string($value) ? $value : throw new \UnexpectedValueException("$name is not text");
	}

	public function nullableString(string $name): ?string {
		$value = $this->values[$name] ?? null;
		return $value === null || is_string($value) ? $value : throw new \UnexpectedValueException("$name is not text");
	}

	public function bool(string $name): bool {
		$value = $this->values[$name] ?? null;
		return is_bool($value) ? $value : throw new \UnexpectedValueException("$name is not a boolean");
	}

	public function int(string $name): int {
		$value = $this->values[$name] ?? null;
		return is_int($value) ? $value : throw new \UnexpectedValueException("$name is not an integer");
	}

	public function nullableInt(string $name): ?int {
		$value = $this->values[$name] ?? null;
		return $value === null || is_int($value) ? $value : throw new \UnexpectedValueException("$name is not an integer");
	}
}
