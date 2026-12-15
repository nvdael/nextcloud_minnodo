<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Sync\Cursor;
use OCA\Minnodo\Sync\Timestamp;
use OCP\Config\IUserConfig;
use OCP\Server;

/**
 * The behaviour of docs/sync.md for lists and tasks.
 */
final class SyncTest extends SyncTestCase {
	public function testTheFirstSyncMakesTheDefaultListOnce(): void {
		$first = $this->syncAs(self::ANNA);

		$this->assertFalse($first['resyncRequired']);
		$this->assertFalse($first['hasMore']);
		$this->assertCount(1, $first['lists']);
		$list = $first['lists'][0];
		$this->assertTrue($list['isDefault']);
		$this->assertSame('Tasks', $list['name']);
		$this->assertSame('color:blue', $list['theme']);
		$this->assertSame(self::ANNA, $list['ownerId']);
		$this->assertNull($list['deletedAt']);
		$this->assertSame([['listId' => $list['id'], 'role' => 'owner', 'granted' => true, 'seq' => $first['access'][0]['seq']]], $first['access']);
		$this->assertSame([['id' => self::ANNA, 'displayName' => self::ANNA]], $first['people']);

		$again = $this->syncAs(self::ANNA);
		$this->assertSame([$list['id']], array_column($again['lists'], 'id'));

		$nothingNew = $this->syncAs(self::ANNA, $first['cursor']);
		$this->assertSame([], $nothingNew['lists']);
		$this->assertSame([], $nothingNew['access']);
		$this->assertSame([], $nothingNew['tasks']);
	}

	public function testListsAndTasksComeBackWithTheirFields(): void {
		$cursor = $this->syncAs(self::ANNA)['cursor'];
		$listId = self::newId();
		$taskId = self::newId();

		$results = $this->mutations->apply(self::ANNA, self::DEVICE_A, [
			['type' => 'list', 'op' => 'upsert', 'id' => $listId, 'clock' => self::T,
				'fields' => ['name' => '🛒 Groceries', 'theme' => 'color:green']],
			['type' => 'task', 'op' => 'upsert', 'id' => $taskId, 'clock' => self::T + 1, 'fields' => [
				'listId' => $listId,
				'title' => 'Milk',
				'note' => 'The organic one',
				'important' => true,
				'dueDate' => '2025-12-19',
				'repeat' => ['frequency' => 'weekly', 'interval' => 2, 'weekdays' => ['fr', 'mo'], 'weekStart' => 'su'],
				'categories' => ['Shop'],
				'assigneeId' => self::ANNA,
				'position' => 'a0',
			]],
		]);
		$this->assertSame([['status' => 'applied'], ['status' => 'applied']], $results);

		$changes = $this->syncAs(self::ANNA, $cursor);
		$list = $this->rowWithId($changes['lists'], $listId);
		$this->assertSame('🛒 Groceries', $list['name']);
		$this->assertSame('color:green', $list['theme']);
		$this->assertFalse($list['isDefault']);
		$this->assertSame(Timestamp::toIso(self::T), $list['createdAt']);
		$this->assertSame(['listId' => $listId, 'role' => 'owner', 'granted' => true], array_diff_key($changes['access'][0], ['seq' => true]));

		$task = $this->rowWithId($changes['tasks'], $taskId);
		$this->assertSame([
			'id' => $taskId,
			'listId' => $listId,
			'title' => 'Milk',
			'note' => 'The organic one',
			'important' => true,
			'dueDate' => '2025-12-19',
			'repeat' => ['frequency' => 'weekly', 'interval' => 2, 'weekdays' => ['mo', 'fr'], 'weekStart' => 'su'],
			'categories' => ['Shop'],
			'assigneeId' => self::ANNA,
			'position' => 'a0',
			'completedAt' => null,
			'completedBy' => null,
			'previousId' => null,
			'createdAt' => Timestamp::toIso(self::T + 1),
			'createdBy' => self::ANNA,
			'deletedAt' => null,
		], array_diff_key($task, ['seq' => true]));
		$this->assertGreaterThan($list['seq'], $task['seq']);
	}

	public function testEachFieldKeepsTheChangeWithTheLatestClock(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 300, ['title' => 'Oat milk'], self::DEVICE_A));
		// Older for the title, newer for the star: only the star changes.
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 200, ['title' => 'Soy milk', 'important' => true], self::DEVICE_B));
		// The same millisecond: the higher device ID wins.
		$this->assertIgnored($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 300, ['title' => 'Rice milk'], '00000000-0000-4000-8000-000000000001'));
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 300, ['title' => 'Almond milk'], self::DEVICE_B));
		// Sending the same mutation again changes nothing.
		$this->assertIgnored($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 300, ['title' => 'Almond milk'], self::DEVICE_B));

		$task = $this->rowWithId($this->syncAs(self::ANNA)['tasks'], $taskId);
		$this->assertSame('Almond milk', $task['title']);
		$this->assertTrue($task['important']);
	}

	public function testDeletingWinsOverEveryLaterChange(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);

		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $taskId, self::T + 100));
		$this->assertIgnored($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 900, ['title' => 'Still here?']));
		$this->assertIgnored($this->send(self::ANNA, 'task', 'delete', $taskId, self::T + 901));
		$this->assertIgnored($this->send(self::ANNA, 'task', 'delete', self::newId(), self::T + 902));

		$task = $this->rowWithId($this->syncAs(self::ANNA)['tasks'], $taskId);
		$this->assertSame(Timestamp::toIso(self::T + 100), $task['deletedAt']);
		$this->assertSame('Milk', $task['title']);
	}

	public function testDeletingAListDeletesItsTasks(): void {
		$listId = $this->makeList(self::ANNA);
		$milk = $this->makeTask(self::ANNA, $listId, 'Milk');
		$bread = $this->makeTask(self::ANNA, $listId, 'Bread');
		$cursor = $this->syncAs(self::ANNA)['cursor'];

		$this->assertApplied($this->send(self::ANNA, 'list', 'delete', $listId, self::T + 100));

		$changes = $this->syncAs(self::ANNA, $cursor);
		$this->assertNotNull($this->rowWithId($changes['lists'], $listId)['deletedAt']);
		$this->assertNotNull($this->rowWithId($changes['tasks'], $milk)['deletedAt']);
		$this->assertNotNull($this->rowWithId($changes['tasks'], $bread)['deletedAt']);
		$this->assertRejected('notFound', $this->send(self::ANNA, 'task', 'upsert', self::newId(), self::T + 200, [
			'listId' => $listId, 'title' => 'Eggs', 'position' => 'a1',
		]));
	}

	public function testTheDefaultListCannotBeRenamedOrDeleted(): void {
		$defaultId = $this->syncAs(self::ANNA)['lists'][0]['id'];

		$this->assertRejected('forbidden', $this->send(self::ANNA, 'list', 'upsert', $defaultId, self::T, ['name' => 'Chores']));
		$this->assertRejected('forbidden', $this->send(self::ANNA, 'list', 'delete', $defaultId, self::T));
		$this->assertApplied($this->send(self::ANNA, 'list', 'upsert', $defaultId, self::T, ['theme' => 'color:teal']));
	}

	public function testOthersCanNeitherSeeNorChangeYourLists(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);

		$bram = $this->syncAs(self::BRAM);
		$this->assertSame([], array_values(array_filter($bram['lists'], fn (array $list): bool => $list['id'] === $listId)));
		$this->assertSame([], $bram['tasks']);

		$this->assertRejected('forbidden', $this->send(self::BRAM, 'task', 'upsert', $taskId, self::T + 100, ['title' => 'Mine now']));
		$this->assertRejected('forbidden', $this->send(self::BRAM, 'task', 'delete', $taskId, self::T + 100));
		$this->assertRejected('forbidden', $this->send(self::BRAM, 'list', 'upsert', $listId, self::T + 100, ['name' => 'Mine now']));
		$this->assertRejected('forbidden', $this->send(self::BRAM, 'list', 'delete', $listId, self::T + 100));
		$this->assertRejected('notFound', $this->send(self::BRAM, 'task', 'upsert', self::newId(), self::T + 100, [
			'listId' => $listId, 'title' => 'Sneaky', 'position' => 'a1',
		]));
	}

	public function testMovingATaskClearsItsAssignment(): void {
		$groceries = $this->makeList(self::ANNA, 'Groceries');
		$chores = $this->makeList(self::ANNA, 'Chores');
		$taskId = $this->makeTask(self::ANNA, $groceries, 'Milk', ['assigneeId' => self::ANNA]);

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 100, ['listId' => $chores]));
		$task = $this->rowWithId($this->syncAs(self::ANNA)['tasks'], $taskId);
		$this->assertSame($chores, $task['listId']);
		$this->assertNull($task['assigneeId']);

		// Bram has no access to the list, so he cannot be its assignee.
		$this->assertRejected('invalid', $this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 200, ['assigneeId' => self::BRAM]));
		// Bram's lists are unknown to Anna.
		$bramsList = $this->makeList(self::BRAM);
		$this->assertRejected('notFound', $this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 300, ['listId' => $bramsList]));
	}

	public function testCompletingATaskRecordsWhoDidIt(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 100, ['completedAt' => '2025-12-14T09:31:00.000Z']));
		$task = $this->rowWithId($this->syncAs(self::ANNA)['tasks'], $taskId);
		$this->assertSame('2025-12-14T09:31:00.000Z', $task['completedAt']);
		$this->assertSame(self::ANNA, $task['completedBy']);

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 200, ['completedAt' => null]));
		$task = $this->rowWithId($this->syncAs(self::ANNA)['tasks'], $taskId);
		$this->assertNull($task['completedAt']);
		$this->assertNull($task['completedBy']);
	}

	public function testMutationsThatAreNotValidAreRejected(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);

		$this->assertRejected('invalid', $this->send(self::ANNA, 'step', 'upsert', self::newId(), self::T, ['title' => 'Later']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'task', 'upsert', self::newId(), self::T, ['listId' => $listId, 'position' => 'a1']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 1, ['createdBy' => self::BRAM]));
		$this->assertRejected('limit', $this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 1, ['title' => str_repeat('a', 1001)]));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'list', 'upsert', self::newId(), self::T, ['theme' => 'color:red']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 1, [
			'repeat' => ['frequency' => 'weekly', 'interval' => 2, 'weekStart' => 'sunday'],
		]));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 1, [
			'repeat' => ['frequency' => 'monthly', 'interval' => 1, 'weekStart' => 'su'],
		]));
		// An ID belongs to one row: a task cannot take the ID of a list.
		$this->assertRejected('invalid', $this->send(self::ANNA, 'task', 'upsert', $listId, self::T, [
			'listId' => $listId, 'title' => 'Eggs', 'position' => 'a1',
		]));
		$results = $this->mutations->apply(self::ANNA, self::DEVICE_A, ['not a mutation', ['type' => 'task']]);
		$this->assertSame([['status' => 'rejected', 'reason' => 'invalid'], ['status' => 'rejected', 'reason' => 'invalid']], $results);
	}

	public function testPagesTogetherHoldEveryChangeOnce(): void {
		$cursor = $this->syncAs(self::ANNA)['cursor'];
		$listId = $this->makeList(self::ANNA);
		$taskIds = [];
		for ($i = 0; $i < 5; $i++) {
			$taskIds[] = $this->makeTask(self::ANNA, $listId, "Task $i");
		}

		$seen = [];
		$pages = 0;
		do {
			$page = $this->syncAs(self::ANNA, $cursor, 2);
			$this->assertLessThanOrEqual(2, count($page['lists']) + count($page['access']) + count($page['tasks']));
			$seen = array_merge($seen, array_column($page['lists'], 'id'), array_column($page['tasks'], 'id'));
			$cursor = $page['cursor'];
			$pages++;
		} while ($page['hasMore'] && $pages < 10);

		$this->assertFalse($page['hasMore']);
		$this->assertSame(4, $pages);
		$this->assertSame(array_merge([$listId], $taskIds), $seen);
	}

	public function testTheFirstDayOfTheWeekIsTheUsersOwnInNextcloud(): void {
		$config = Server::get(IUserConfig::class);
		try {
			$config->setValueString(self::ANNA, 'core', 'first_day_of_week', '0');
			$this->assertSame(0, $this->syncAs(self::ANNA)['firstDayOfWeek']);
			$config->setValueString(self::ANNA, 'core', 'first_day_of_week', '6');
			$this->assertSame(6, $this->syncAs(self::ANNA)['firstDayOfWeek']);

			// Without a choice of their own, the one of their locale. Each with a language no other
			// test uses: Nextcloud keeps the first translation object per language and app.
			$config->deleteUserConfig(self::ANNA, 'core', 'first_day_of_week');
			$config->setValueString(self::ANNA, 'core', 'lang', 'nl');
			$config->setValueString(self::ANNA, 'core', 'locale', 'nl_NL');
			$this->assertSame(1, $this->syncAs(self::ANNA)['firstDayOfWeek']);
			$config->setValueString(self::ANNA, 'core', 'lang', 'pt_BR');
			$config->setValueString(self::ANNA, 'core', 'locale', 'pt_BR');
			$this->assertSame(0, $this->syncAs(self::ANNA)['firstDayOfWeek']);
		} finally {
			foreach (['first_day_of_week', 'lang', 'locale'] as $key) {
				$config->deleteUserConfig(self::ANNA, 'core', $key);
			}
		}
	}

	public function testACursorAheadOfTheServerAsksForAResync(): void {
		$current = Server::get(ChangeCounter::class)->current();
		$changes = $this->syncAs(self::ANNA, Cursor::encode($current + 1000));

		$this->assertTrue($changes['resyncRequired']);
		$this->assertSame('', $changes['cursor']);
	}
}
