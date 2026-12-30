<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

/**
 * A task of another task app, as far as Minnodo has the same. ImportService brings the texts within
 * Minnodo's limits, so a source passes them on as they are.
 *
 * @psalm-import-type MinnodoRepeat from \OCA\Minnodo\ResponseDefinitions
 */
final class ImportedTask {
	/**
	 * @param int $createdAt milliseconds since 1970
	 * @param ?string $dueDate YYYY-MM-DD
	 * @param MinnodoRepeat|null $repeat
	 * @param list<string> $categories names
	 * @param ?int $reminderAt milliseconds since 1970
	 * @param ?int $completedAt milliseconds since 1970, or null for an open task
	 * @param list<ImportedStep> $steps in their order
	 */
	public function __construct(
		public readonly string $id,
		public readonly string $title,
		public readonly int $createdAt,
		public readonly string $note = '',
		public readonly bool $important = false,
		public readonly ?string $dueDate = null,
		public readonly ?array $repeat = null,
		public readonly array $categories = [],
		public readonly ?int $reminderAt = null,
		public readonly ?int $completedAt = null,
		public readonly array $steps = [],
		public readonly bool $hasFiles = false,
	) {
	}
}
