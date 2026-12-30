<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

/**
 * A list of another task app.
 */
final class ImportedList {
	/**
	 * @param bool $isDefault whether its tasks go in the user's own list Tasks
	 */
	public function __construct(
		public readonly string $id,
		public readonly string $name,
		public readonly bool $isDefault = false,
	) {
	}
}
