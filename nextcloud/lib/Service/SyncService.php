<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\Categories;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\RepeatRule;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Cursor;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\IUserManager;

/**
 * Reads the changes for GET /sync. See docs/sync.md#reading-changes.
 *
 * @psalm-import-type MinnodoChanges from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoList from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoTask from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoPerson from \OCA\Minnodo\ResponseDefinitions
 */
final class SyncService {
	public const DEFAULT_LIMIT = 1000;
	public const MAX_LIMIT = 5000;

	public function __construct(
		private readonly ChangeCounter $counter,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly DefaultListService $defaultList,
		private readonly IUserManager $users,
		private readonly ITimeFactory $time,
	) {
	}

	/**
	 * @return MinnodoChanges
	 * @throws \InvalidArgumentException when the cursor is not valid
	 */
	public function changes(string $userId, string $cursor, int $limit): array {
		$after = Cursor::decode($cursor);
		$this->defaultList->ensure($userId);

		// Every change number up to the committed counter belongs to a committed write (see
		// ChangeCounter), so reading up to it misses nothing, even while others write.
		$upTo = $this->counter->current();
		$serverTime = Timestamp::toIso(Timestamp::now($this->time));
		if ($after > $upTo || ($after > 0 && $after < $this->counter->removed())) {
			return [
				'cursor' => '',
				'hasMore' => false,
				'resyncRequired' => true,
				'serverTime' => $serverTime,
				'lists' => [],
				'access' => [],
				'tasks' => [],
				'people' => [],
			];
		}

		// Each table gives at most limit + 1 rows; together they tell whether there is more.
		$lists = $this->rows->changedForUser(Tables::lists(), $userId, $after, $upTo, $limit + 1);
		$access = $this->access->changedForUser($userId, $after, $upTo, $limit + 1);
		$tasks = $this->rows->changedForUser(Tables::tasks(), $userId, $after, $upTo, $limit + 1);

		$seqs = array_merge(
			array_map(fn (Row $row): int => $row->seq, $lists),
			array_column($access, 'seq'),
			array_map(fn (Row $row): int => $row->seq, $tasks),
		);
		sort($seqs);
		$hasMore = count($seqs) > $limit;
		$last = $hasMore ? $seqs[$limit - 1] : $upTo;
		if ($hasMore) {
			$lists = array_values(array_filter($lists, fn (Row $row): bool => $row->seq <= $last));
			$access = array_values(array_filter($access, fn (array $row): bool => $row['seq'] <= $last));
			$tasks = array_values(array_filter($tasks, fn (Row $row): bool => $row->seq <= $last));
		}

		return [
			'cursor' => Cursor::encode($last),
			'hasMore' => $hasMore,
			'resyncRequired' => false,
			'serverTime' => $serverTime,
			'lists' => array_map(fn (Row $row): array => $this->listToApi($row, $userId), $lists),
			'access' => $access,
			'tasks' => array_map(fn (Row $row): array => $this->taskToApi($row), $tasks),
			'people' => $this->people($lists, $tasks),
		];
	}

	/**
	 * @return MinnodoList
	 */
	private function listToApi(Row $row, string $userId): array {
		$ownerId = $row->string('ownerId');
		return [
			'id' => $row->id,
			'ownerId' => $ownerId,
			'name' => $row->string('name'),
			'theme' => $row->string('theme'),
			'isDefault' => $row->bool('isDefault'),
			// Only the owner sees the invite token (docs/sync.md#reading-changes).
			'inviteToken' => $ownerId === $userId ? $row->nullableString('inviteToken') : null,
			'createdAt' => Timestamp::toIso($row->int('createdAt')),
			'seq' => $row->seq,
			'deletedAt' => self::isoOrNull($row->deletedAt),
		];
	}

	/**
	 * @return MinnodoTask
	 */
	private function taskToApi(Row $row): array {
		return [
			'id' => $row->id,
			'listId' => $row->string('listId'),
			'title' => $row->string('title'),
			'note' => $row->string('note'),
			'important' => $row->bool('important'),
			'dueDate' => $row->nullableString('dueDate'),
			'repeat' => RepeatRule::fromJson($row->nullableString('repeat')),
			'categories' => Categories::fromJson($row->string('categories')),
			'assigneeId' => $row->nullableString('assigneeId'),
			'position' => $row->string('position'),
			'completedAt' => self::isoOrNull($row->nullableInt('completedAt')),
			'completedBy' => $row->nullableString('completedBy'),
			'previousId' => $row->nullableString('previousId'),
			'createdAt' => Timestamp::toIso($row->int('createdAt')),
			'createdBy' => $row->string('createdBy'),
			'seq' => $row->seq,
			'deletedAt' => self::isoOrNull($row->deletedAt),
		];
	}

	/**
	 * The display names of the users the rows mention. A user that no longer exists keeps their
	 * user ID as name.
	 *
	 * @param list<Row> $lists
	 * @param list<Row> $tasks
	 * @return list<MinnodoPerson>
	 */
	private function people(array $lists, array $tasks): array {
		$ids = [];
		foreach ($lists as $row) {
			$ids[] = $row->string('ownerId');
		}
		foreach ($tasks as $row) {
			$ids[] = $row->string('createdBy');
			$ids[] = $row->nullableString('completedBy');
			$ids[] = $row->nullableString('assigneeId');
		}
		$people = [];
		foreach (array_unique(array_filter($ids, 'is_string')) as $id) {
			$people[] = ['id' => $id, 'displayName' => $this->users->getDisplayName($id) ?? $id];
		}
		return $people;
	}

	private static function isoOrNull(?int $millis): ?string {
		return $millis === null ? null : Timestamp::toIso($millis);
	}
}
