<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

/**
 * A file of a task of another task app.
 */
final class ImportedFile {
	/**
	 * @param int $size bytes, as the other app says
	 */
	public function __construct(
		public readonly string $id,
		public readonly string $name,
		public readonly int $size,
	) {
	}
}
