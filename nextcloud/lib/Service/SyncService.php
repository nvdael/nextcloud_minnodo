<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\Categories;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\EventStore;
use OCA\Minnodo\Db\Kind;
use OCA\Minnodo\Db\RepeatRule;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Settings;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Db\TaskMoveStore;
use OCA\Minnodo\Sync\Cursor;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\Config\IUserConfig;

/**
 * Reads the changes for GET /sync. See docs/sync.md#reading-changes.
 *
 * @psalm-import-type MinnodoChanges from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoList from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoListPref from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoListGroup from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoTask from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoStep from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoTaskPref from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoCategory from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoSetting from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoPerson from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoSnapshot from \OCA\Minnodo\ResponseDefinitions
 */
final class SyncService {
	public const DEFAULT_LIMIT = 1000;
	public const MAX_LIMIT = 5000;

	public function __construct(
		private readonly ChangeCounter $counter,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly TaskMoveStore $moves,
		private readonly EventStore $events,
		private readonly NewUserService $newUser,
		private readonly People $people,
		private readonly ITimeFactory $time,
		private readonly IUserConfig $userConfig,
		private readonly UserL10n $l10n,
	) {
	}

	/**
	 * @return MinnodoChanges
	 * @throws \InvalidArgumentException when the cursor is not valid
	 */
	public function changes(string $userId, string $cursor, int $limit): array {
		$in = Cursor::read($cursor);
		$after = $in->seq;
		$this->newUser->ensure($userId);

		// Every change number up to the committed counter belongs to a committed write (see
		// ChangeCounter), so reading up to it misses nothing, even while others write.
		$upTo = $this->counter->current();
		$serverTime = Timestamp::toIso(Timestamp::now($this->time));
		if ($after > $upTo || $this->missedCleanup($in)) {
			return $this->resync($userId, $serverTime);
		}

		// Each table gives at most limit + 1 rows; together they tell whether there is more.
		$lists = $this->rows->changedForUser(Tables::lists(), $userId, $after, $upTo, $limit + 1);
		$members = $this->rows->changedForUser(Tables::members(), $userId, $after, $upTo, $limit + 1);
		$access = $this->access->changedForUser($userId, $after, $upTo, $limit + 1);
		$listPrefs = $this->rows->changedForUser(Tables::listPrefs(), $userId, $after, $upTo, $limit + 1);
		$listGroups = $this->rows->changedForUser(Tables::listGroups(), $userId, $after, $upTo, $limit + 1);
		$tasks = $this->rows->changedForUser(Tables::tasks(), $userId, $after, $upTo, $limit + 1);
		$steps = $this->rows->changedForUser(Tables::steps(), $userId, $after, $upTo, $limit + 1);
		$attachments = $this->rows->changedForUser(Tables::attachments(), $userId, $after, $upTo, $limit + 1);
		$taskPrefs = $this->rows->changedForUser(Tables::taskPrefs(), $userId, $after, $upTo, $limit + 1);
		$categories = $this->rows->changedForUser(Tables::categories(), $userId, $after, $upTo, $limit + 1);
		$settings = $this->rows->changedForUser(Tables::settings(), $userId, $after, $upTo, $limit + 1);
		$events = $this->events->changedForUser($userId, $after, $upTo, $limit + 1);
		$taskMoves = $this->moves->changedForUser($userId, $after, $upTo, $limit + 1);

		$seqs = array_merge(
			array_map(fn (Row $row): int => $row->seq, $lists),
			array_map(fn (Row $row): int => $row->seq, $members),
			array_column($access, 'seq'),
			array_map(fn (Row $row): int => $row->seq, $listPrefs),
			array_map(fn (Row $row): int => $row->seq, $listGroups),
			array_map(fn (Row $row): int => $row->seq, $tasks),
			array_map(fn (Row $row): int => $row->seq, $steps),
			array_map(fn (Row $row): int => $row->seq, $attachments),
			array_map(fn (Row $row): int => $row->seq, $taskPrefs),
			array_map(fn (Row $row): int => $row->seq, $categories),
			array_map(fn (Row $row): int => $row->seq, $settings),
			array_column($events, 'seq'),
			array_column($taskMoves, 'seq'),
		);
		sort($seqs);
		$hasMore = count($seqs) > $limit;
		$last = $hasMore ? $seqs[$limit - 1] : $upTo;
		if ($hasMore) {
			$lists = array_values(array_filter($lists, fn (Row $row): bool => $row->seq <= $last));
			$members = array_values(array_filter($members, fn (Row $row): bool => $row->seq <= $last));
			$access = array_values(array_filter($access, fn (array $row): bool => $row['seq'] <= $last));
			$listPrefs = array_values(array_filter($listPrefs, fn (Row $row): bool => $row->seq <= $last));
			$listGroups = array_values(array_filter($listGroups, fn (Row $row): bool => $row->seq <= $last));
			$tasks = array_values(array_filter($tasks, fn (Row $row): bool => $row->seq <= $last));
			$steps = array_values(array_filter($steps, fn (Row $row): bool => $row->seq <= $last));
			$attachments = array_values(array_filter($attachments, fn (Row $row): bool => $row->seq <= $last));
			$taskPrefs = array_values(array_filter($taskPrefs, fn (Row $row): bool => $row->seq <= $last));
			$categories = array_values(array_filter($categories, fn (Row $row): bool => $row->seq <= $last));
			$settings = array_values(array_filter($settings, fn (Row $row): bool => $row->seq <= $last));
			$events = array_values(array_filter($events, fn (array $row): bool => $row['seq'] <= $last));
			$taskMoves = array_values(array_filter($taskMoves, fn (array $row): bool => $row['seq'] <= $last));
		}
		// The clean-up may have removed rows while they were read. It raises its number before it
		// removes anything, so asking again now catches that.
		if ($this->missedCleanup($in)) {
			return $this->resync($userId, $serverTime);
		}

		return [
			// A client that is not done yet keeps where it started.
			'cursor' => $hasMore ? Cursor::encode($last, $in->since) : Cursor::encode($last),
			'hasMore' => $hasMore,
			'resyncRequired' => false,
			'serverTime' => $serverTime,
			'firstDayOfWeek' => $this->firstDayOfWeek($userId),
			'lists' => array_map(fn (Row $row): array => $this->listToApi($row, $userId), $lists),
			'members' => array_map(fn (Row $row): array => $this->people->memberToApi($row, $userId), $members),
			'access' => $access,
			'listPrefs' => array_map(fn (Row $row): array => $this->listPrefToApi($row), $listPrefs),
			'listGroups' => array_map(fn (Row $row): array => $this->listGroupToApi($row), $listGroups),
			'tasks' => array_map(fn (Row $row): array => $this->taskToApi($row), $tasks),
			'steps' => array_map(fn (Row $row): array => $this->stepToApi($row), $steps),
			'attachments' => array_map(fn (Row $row): array => AttachmentService::toApi($row), $attachments),
			'taskPrefs' => array_map(fn (Row $row): array => $this->taskPrefToApi($row), $taskPrefs),
			'categories' => array_map(fn (Row $row): array => $this->categoryToApi($row), $categories),
			'settings' => array_map(fn (Row $row): array => $this->settingToApi($row), $settings),
			'events' => $events,
			'taskMoves' => $taskMoves,
			'people' => $this->people($lists, $members, $tasks, $userId, [
				...array_column($events, 'actorId'),
				...array_map(fn (Row $row): string => $row->string('uploadedBy'), $attachments),
			]),
		];
	}

	/**
	 * Whether the clean-up removed deletions that a client reading from this cursor has yet to hear
	 * of (docs/sync.md#tombstones-and-full-resync). A first sync never missed any: it started with
	 * nothing, so it has no copy of a removed row to keep.
	 */
	private function missedCleanup(Cursor $cursor): bool {
		return $cursor->since > 0 && $cursor->since < $this->counter->removed();
	}

	/**
	 * Tells the client to throw away its copy and sync from the start.
	 *
	 * @return MinnodoChanges
	 */
	private function resync(string $userId, string $serverTime): array {
		return [
			'cursor' => '',
			'hasMore' => false,
			'resyncRequired' => true,
			'serverTime' => $serverTime,
			'firstDayOfWeek' => $this->firstDayOfWeek($userId),
			'lists' => [],
			'members' => [],
			'access' => [],
			'listPrefs' => [],
			'listGroups' => [],
			'tasks' => [],
			'steps' => [],
			'attachments' => [],
			'taskPrefs' => [],
			'categories' => [],
			'settings' => [],
			'events' => [],
			'taskMoves' => [],
			'people' => [],
		];
	}

	/**
	 * Everything of one list the user may see, for a list they were just given (docs/sync.md#access-that-changes):
	 * the list, its members, tasks, steps and attachments, the user's preferences for it and its
	 * tasks, and the people. Deleted rows are left out.
	 *
	 * @return ?MinnodoSnapshot null when the user has no access to the list
	 */
	public function snapshot(string $userId, string $listId): ?array {
		$list = $this->access->role($listId, $userId) === null ? null : $this->rows->find(Tables::lists(), $listId);
		if ($list === null) {
			return null;
		}
		$members = $this->rows->liveRowsInList(Tables::members(), $listId);
		$tasks = $this->rows->liveRowsInList(Tables::tasks(), $listId);
		$taskIds = array_map(fn (Row $row): string => $row->id, $tasks);
		$steps = [];
		$attachments = [];
		$taskPrefs = [];
		foreach (array_chunk($taskIds, 500) as $chunk) {
			$steps = array_merge($steps, $this->rows->liveRowsWhere(Tables::steps(), ['task_id' => $chunk]));
			$attachments = array_merge($attachments, $this->rows->liveRowsWhere(Tables::attachments(), ['task_id' => $chunk]));
			$taskPrefs = array_merge($taskPrefs, $this->rows->rowsWhere(Tables::taskPrefs(), ['task_id' => $chunk, 'user_id' => $userId]));
		}
		$listPref = $this->rows->find(Tables::listPrefs(), $listId, $userId);
		return [
			'serverTime' => Timestamp::toIso(Timestamp::now($this->time)),
			'lists' => [$this->listToApi($list, $userId)],
			'members' => array_map(fn (Row $row): array => $this->people->memberToApi($row, $userId), $members),
			'listPrefs' => $listPref === null ? [] : [$this->listPrefToApi($listPref)],
			'tasks' => array_map(fn (Row $row): array => $this->taskToApi($row), $tasks),
			'steps' => array_map(fn (Row $row): array => $this->stepToApi($row), $steps),
			'attachments' => array_map(fn (Row $row): array => AttachmentService::toApi($row), $attachments),
			'taskPrefs' => array_map(fn (Row $row): array => $this->taskPrefToApi($row), $taskPrefs),
			'people' => $this->people([$list], $members, $tasks, $userId, array_map(fn (Row $row): string => $row->string('uploadedBy'), $attachments)),
		];
	}

	/**
	 * The user's first day of the week, 0 for Sunday to 6 for Saturday, as Nextcloud's own pages
	 * have it: the day the user chose in Nextcloud, or else the one of their locale. Minnodo has no
	 * setting of its own for it (docs/spec.md#smart-lists).
	 *
	 * @return int<0, 6>
	 */
	private function firstDayOfWeek(string $userId): int {
		$chosen = $this->userConfig->getValueString($userId, 'core', 'first_day_of_week');
		if (preg_match('/^[0-6]$/', $chosen) === 1) {
			return self::weekday((int)$chosen);
		}
		return self::weekday((int)$this->l10n->get($userId)->l('firstday', null));
	}

	/**
	 * @return int<0, 6>
	 */
	private static function weekday(int $day): int {
		return $day < 0 || $day > 6 ? 1 : $day;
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
	 * @return MinnodoListPref
	 */
	private function listPrefToApi(Row $row): array {
		return [
			'listId' => $row->id,
			'groupId' => $row->nullableString('groupId'),
			'position' => $row->nullableString('position'),
			'sortBy' => Kind::sortBy($row->string('sortBy')),
			'sortReversed' => $row->bool('sortReversed'),
			'showCompleted' => $row->bool('showCompleted'),
			'seq' => $row->seq,
		];
	}

	/**
	 * @return MinnodoListGroup
	 */
	private function listGroupToApi(Row $row): array {
		return [
			'id' => $row->id,
			'name' => $row->string('name'),
			'position' => $row->string('position'),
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
	 * @return MinnodoStep
	 */
	private function stepToApi(Row $row): array {
		return [
			'id' => $row->id,
			'taskId' => $row->string('taskId'),
			'title' => $row->string('title'),
			'done' => $row->bool('done'),
			'position' => $row->string('position'),
			'seq' => $row->seq,
			'deletedAt' => self::isoOrNull($row->deletedAt),
		];
	}

	/**
	 * @return MinnodoTaskPref
	 */
	private function taskPrefToApi(Row $row): array {
		return [
			'taskId' => $row->id,
			'myDayDate' => $row->nullableString('myDayDate'),
			'myDayPosition' => $row->nullableString('myDayPosition'),
			'reminderAt' => self::isoOrNull($row->nullableInt('reminderAt')),
			'reminderTimeZone' => $row->nullableString('reminderTimeZone'),
			'seq' => $row->seq,
		];
	}

	/**
	 * @return MinnodoCategory
	 */
	private function categoryToApi(Row $row): array {
		return [
			'id' => $row->id,
			'name' => $row->string('name'),
			'color' => $row->string('color'),
			'seq' => $row->seq,
			'deletedAt' => self::isoOrNull($row->deletedAt),
		];
	}

	/**
	 * @return MinnodoSetting
	 */
	private function settingToApi(Row $row): array {
		return [
			'key' => $row->id,
			'value' => Settings::fromJson($row->id, $row->string('value')),
			'seq' => $row->seq,
		];
	}

	/**
	 * The display names of the users the rows mention. A user that no longer exists is "Deleted
	 * user", in the language of the user who asks.
	 *
	 * @param list<Row> $lists
	 * @param list<Row> $members
	 * @param list<Row> $tasks
	 * @param list<string> $others more users the response mentions, such as those who caused events
	 *                             or added attachments
	 * @return list<MinnodoPerson>
	 */
	private function people(array $lists, array $members, array $tasks, string $userId, array $others = []): array {
		$ids = $others;
		foreach ($lists as $row) {
			$ids[] = $row->string('ownerId');
		}
		foreach ($members as $row) {
			$ids[] = $row->string('addedBy');
			if ($row->string('type') === 'user') {
				$ids[] = $row->string('principal');
			}
		}
		foreach ($tasks as $row) {
			$ids[] = $row->string('createdBy');
			$ids[] = $row->nullableString('completedBy');
			$ids[] = $row->nullableString('assigneeId');
		}
		return $this->people->people($ids, $userId);
	}

	private static function isoOrNull(?int $millis): ?string {
		return $millis === null ? null : Timestamp::toIso($millis);
	}
}
