<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Sync\Cursor;

/**
 * A user's own settings for a task, so far My Day (docs/sync.md, type taskPref).
 */
final class TaskPrefTest extends SyncTestCase {
	public function testMyDayComesBackToItsUserAlone(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$cursor = $this->syncAs(self::ANNA)['cursor'];

		$this->assertApplied($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 10, [
			'myDayDate' => '2025-12-14',
			'myDayPosition' => 'a0',
		]));

		$changes = $this->syncAs(self::ANNA, $cursor);
		$this->assertSame([], $changes['tasks']);
		$this->assertCount(1, $changes['taskPrefs']);
		$pref = $changes['taskPrefs'][0];
		$this->assertSame([
			'taskId' => $taskId,
			'myDayDate' => '2025-12-14',
			'myDayPosition' => 'a0',
			'reminderAt' => null,
			'reminderTimeZone' => null,
		], array_diff_key($pref, ['seq' => true]));
		$this->assertGreaterThan(Cursor::read($cursor)->seq, $pref['seq']);

		$this->assertSame([], $this->syncAs(self::BRAM)['taskPrefs']);
		$this->assertSame([], $this->syncAs(self::ANNA, $changes['cursor'])['taskPrefs']);
	}

	public function testFieldsMergeByTheirClocks(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$this->assertApplied($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 20, ['myDayDate' => '2025-12-14']));

		// An older change loses, a newer one wins, each field on its own.
		$this->assertIgnored($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 10, ['myDayDate' => '2025-12-13'], self::DEVICE_B));
		$this->assertApplied($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 15, ['myDayDate' => '2025-12-13', 'myDayPosition' => 'b00'], self::DEVICE_B));
		$pref = $this->syncAs(self::ANNA)['taskPrefs'][0];
		$this->assertSame('2025-12-14', $pref['myDayDate']);
		$this->assertSame('b00', $pref['myDayPosition']);

		$this->assertApplied($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 30, ['myDayDate' => null]));
		$pref = $this->syncAs(self::ANNA)['taskPrefs'][0];
		$this->assertNull($pref['myDayDate']);
		$this->assertSame('b00', $pref['myDayPosition']);
	}

	public function testOnlyTasksInTheUsersListsCanHaveThem(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));

		$this->assertRejected('forbidden', $this->send(self::BRAM, 'taskPref', 'upsert', $taskId, self::T + 10, ['myDayDate' => '2025-12-14']));
		$this->assertRejected('notFound', $this->send(self::ANNA, 'taskPref', 'upsert', self::newId(), self::T + 10, ['myDayDate' => '2025-12-14']));

		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $taskId, self::T + 20));
		$this->assertIgnored($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 30, ['myDayDate' => '2025-12-14']));
		$this->assertSame([], $this->syncAs(self::ANNA)['taskPrefs']);
	}

	public function testValuesAreChecked(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));

		$this->assertRejected('invalid', $this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 10, ['myDayDate' => '2025-02-30']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 10, ['myDayPosition' => 'a-0']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 10, ['title' => 'Milk']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'taskPref', 'delete', $taskId, self::T + 10));
		$this->assertIgnored($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 10));
		$this->assertSame([], $this->syncAs(self::ANNA)['taskPrefs']);
	}

	public function testTheyCountTowardsAPage(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$cursor = $this->syncAs(self::ANNA)['cursor'];
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 10, ['title' => 'Oat milk']));
		$this->assertApplied($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 20, ['myDayDate' => '2025-12-14']));

		$first = $this->syncAs(self::ANNA, $cursor, 1);
		$this->assertTrue($first['hasMore']);
		$this->assertCount(1, $first['tasks']);
		$this->assertSame([], $first['taskPrefs']);

		$second = $this->syncAs(self::ANNA, $first['cursor'], 1);
		$this->assertFalse($second['hasMore']);
		$this->assertSame([], $second['tasks']);
		$this->assertCount(1, $second['taskPrefs']);
	}
}
