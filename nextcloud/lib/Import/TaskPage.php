<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

/**
 * Some of the tasks of a list of another task app.
 */
final class TaskPage {
	/**
	 * @param list<ImportedTask> $tasks
	 * @param ?string $cursor for the next page, or null when this is the last
	 */
	public function __construct(
		public readonly array $tasks,
		public readonly ?string $cursor,
	) {
	}
}
