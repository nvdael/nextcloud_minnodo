<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Import\ImportedTask;
use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;

/**
 * Cleans up after version 1.1.0, whose import added every task again each time it ran. When a task
 * is imported now, the copies that version made of it are deleted: the new one takes their place.
 *
 * Only a copy nobody touched goes. Anything a user changed, added or removed on it keeps it.
 */
final class DoubleImports {
	public function __construct(
		private readonly RowStore $rows,
		private readonly MutationService $mutations,
		private readonly ITimeFactory $time,
	) {
	}

	/**
	 * The tasks in a list that may be such copies, for remove().
	 *
	 * @param list<ImportedTask> $tasks the tasks being imported
	 * @return list<Row>
	 */
	public function find(string $listId, array $tasks): array {
		$moments = array_map(static fn (ImportedTask $task): string => (string)$task->createdAt, $tasks);
		$rows = $this->rows->liveRowsWhere(Tables::tasks(), ['list_id' => $listId, 'created_at' => array_values(array_unique($moments))]);
		return array_values(array_filter($rows, static fn (Row $row): bool => self::isUntouched($row, self::clockOf($row))));
	}

	/**
	 * Deletes the untouched copies of a task that was imported just now.
	 *
	 * @param list<Row> $candidates from find()
	 * @param string $title the title it was imported with
	 */
	public function remove(string $userId, array $candidates, ImportedTask $task, string $title): void {
		foreach ($candidates as $row) {
			if ($row->int('createdAt') === $task->createdAt
				&& $row->string('title') === $title
				&& $row->nullableInt('completedAt') === $task->completedAt
				&& $this->hasOnlyWhatWasImported($row)) {
				$clock = new Clock(Timestamp::now($this->time), Clock::SERVER_DEVICE);
				$this->mutations->applyServer($userId, Mutation::serverDelete('task', $row->id, $clock));
			}
		}
	}

	private function hasOnlyWhatWasImported(Row $task): bool {
		$clock = self::clockOf($task);
		$where = ['task_id' => $task->id];
		foreach ([Tables::steps(), Tables::attachments()] as $table) {
			foreach ($this->rows->rowsWhere($table, $where) as $row) {
				// The import derived its IDs (version 5); what a client adds has a random one.
				if ($row->isDeleted() || $row->id[14] !== '5' || !self::isUntouched($row, $clock)) {
					return false;
				}
			}
		}
		// Of every member: someone may have it in My Day.
		foreach ($this->rows->rowsWhere(Tables::taskPrefs(), $where) as $row) {
			if (!self::isUntouched($row, $clock)) {
				return false;
			}
		}
		return true;
	}

	/** Version 1.1.0 wrote a task as the server, at the moment the task was created. */
	private static function clockOf(Row $task): Clock {
		return new Clock(max(1, $task->int('createdAt')), Clock::SERVER_DEVICE);
	}

	private static function isUntouched(Row $row, Clock $clock): bool {
		return $row->clocks->areAll($clock);
	}
}
