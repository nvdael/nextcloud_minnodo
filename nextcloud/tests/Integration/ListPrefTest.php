<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Sync\Cursor;

/**
 * A user's own settings for a list: its group and place in the navigation, and how it is sorted
 * and shown (docs/sync.md, type listPref).
 */
final class ListPrefTest extends SyncTestCase {
	public function testAPreferenceComesBackToItsUserAlone(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$cursor = $this->syncAs(self::ANNA)['cursor'];

		$this->assertApplied($this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 10, [
			'position' => 'a1',
			'sortBy' => 'dueDate',
		]));

		$changes = $this->syncAs(self::ANNA, $cursor);
		$this->assertSame([], $changes['lists']);
		$this->assertCount(1, $changes['listPrefs']);
		$pref = $changes['listPrefs'][0];
		$this->assertSame([
			'listId' => $listId,
			'groupId' => null,
			'position' => 'a1',
			'sortBy' => 'dueDate',
			'sortReversed' => false,
			'showCompleted' => true,
		], array_diff_key($pref, ['seq' => true]));
		$this->assertGreaterThan(Cursor::read($cursor)->seq, $pref['seq']);

		// A member of the list has preferences of their own.
		$this->assertSame([], $this->syncAs(self::BRAM)['listPrefs']);
		$this->assertApplied($this->send(self::BRAM, 'listPref', 'upsert', $listId, self::T + 20, ['showCompleted' => false]));
		$this->assertSame('a1', $this->syncAs(self::ANNA)['listPrefs'][0]['position']);
		$bram = $this->syncAs(self::BRAM)['listPrefs'][0];
		$this->assertNull($bram['position']);
		$this->assertFalse($bram['showCompleted']);
	}

	public function testFieldsMergeByTheirClocks(): void {
		$listId = $this->makeList(self::ANNA);
		$groupId = self::newId();
		$this->assertApplied($this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 20, ['sortBy' => 'title']));

		$this->assertIgnored($this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 10, ['sortBy' => 'importance'], self::DEVICE_B));
		$this->assertApplied($this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 15, [
			'sortBy' => 'importance',
			'sortReversed' => true,
			'groupId' => $groupId,
		], self::DEVICE_B));
		$pref = $this->syncAs(self::ANNA)['listPrefs'][0];
		$this->assertSame('title', $pref['sortBy']);
		$this->assertTrue($pref['sortReversed']);
		$this->assertSame($groupId, $pref['groupId']);

		$this->assertApplied($this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 30, ['groupId' => null, 'sortBy' => 'manual']));
		$pref = $this->syncAs(self::ANNA)['listPrefs'][0];
		$this->assertNull($pref['groupId']);
		$this->assertSame('manual', $pref['sortBy']);
	}

	public function testOnlyListsTheUserHasCanHaveThem(): void {
		$listId = $this->makeList(self::ANNA);

		$this->assertRejected('forbidden', $this->send(self::BRAM, 'listPref', 'upsert', $listId, self::T + 10, ['position' => 'a0']));
		$this->assertRejected('notFound', $this->send(self::ANNA, 'listPref', 'upsert', self::newId(), self::T + 10, ['position' => 'a0']));

		$this->assertApplied($this->send(self::ANNA, 'list', 'delete', $listId, self::T + 20));
		$this->assertIgnored($this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 30, ['position' => 'a0']));
		$this->assertSame([], $this->syncAs(self::ANNA)['listPrefs']);
	}

	public function testValuesAreChecked(): void {
		$listId = $this->makeList(self::ANNA);

		$this->assertRejected('invalid', $this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 10, ['sortBy' => 'color']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 10, ['sortBy' => null]));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 10, ['groupId' => 'Group']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 10, ['position' => 'a-0']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 10, ['showCompleted' => 'yes']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 10, ['theme' => 'color:red']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listPref', 'delete', $listId, self::T + 10));
		$this->assertIgnored($this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 10));
		$this->assertSame([], $this->syncAs(self::ANNA)['listPrefs']);
	}

	public function testTheyCountTowardsAPage(): void {
		$listId = $this->makeList(self::ANNA);
		$cursor = $this->syncAs(self::ANNA)['cursor'];
		$this->assertApplied($this->send(self::ANNA, 'list', 'upsert', $listId, self::T + 10, ['name' => 'Shopping']));
		$this->assertApplied($this->send(self::ANNA, 'listPref', 'upsert', $listId, self::T + 20, ['position' => 'a0']));

		$first = $this->syncAs(self::ANNA, $cursor, 1);
		$this->assertTrue($first['hasMore']);
		$this->assertCount(1, $first['lists']);
		$this->assertSame([], $first['listPrefs']);

		$second = $this->syncAs(self::ANNA, $first['cursor'], 1);
		$this->assertFalse($second['hasMore']);
		$this->assertCount(1, $second['listPrefs']);
	}
}
