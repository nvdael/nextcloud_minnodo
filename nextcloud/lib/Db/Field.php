<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

/**
 * A field of a synced table: its name in the API, its column, and the rules for clients.
 */
final class Field {
	/**
	 * @param bool $writable whether clients may set it; the server sets the others
	 * @param bool $required whether a client must give it when it creates a row
	 * @param string|int|bool|null $default the value of a new row when the client does not give it
	 */
	public function __construct(
		public readonly string $name,
		public readonly string $column,
		public readonly Kind $kind,
		public readonly bool $writable = true,
		public readonly bool $nullable = false,
		public readonly bool $required = false,
		public readonly int $maxLength = 0,
		public readonly string|int|bool|null $default = null,
	) {
	}
}
