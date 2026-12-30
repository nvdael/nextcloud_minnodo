<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

/**
 * A step of a task of another task app.
 */
final class ImportedStep {
	public function __construct(
		public readonly string $id,
		public readonly string $title,
		public readonly bool $done,
	) {
	}
}
