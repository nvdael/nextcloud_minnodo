<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

/**
 * A user's own groups of lists (docs/sync.md, type listGroup).
 */
final class ListGroupTest extends SyncTestCase {
	public function testAGroupComesBackToItsUserAlone(): void {
		$cursor = $this->syncAs(self::ANNA)['cursor'];
		$groupId = self::newId();

		$this->assertApplied($this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 10, ['name' => 'Home', 'position' => 'a0']));

		$changes = $this->syncAs(self::ANNA, $cursor);
		$this->assertCount(1, $changes['listGroups']);
		$this->assertSame(
			['id' => $groupId, 'name' => 'Home', 'position' => 'a0', 'deletedAt' => null],
			array_diff_key($changes['listGroups'][0], ['seq' => true]),
		);
		$this->assertSame([], $this->syncAs(self::BRAM)['listGroups']);
		$this->assertSame([], $this->syncAs(self::ANNA, $changes['cursor'])['listGroups']);
	}

	public function testItIsRenamedMovedAndDeletedLikeAnyRow(): void {
		$groupId = self::newId();
		$this->assertApplied($this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 10, ['name' => 'Home', 'position' => 'a0']));
		$this->assertApplied($this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 30, ['name' => 'House']));
		$this->assertApplied($this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 20, ['name' => 'Flat', 'position' => 'a5'], self::DEVICE_B));
		$group = $this->syncAs(self::ANNA)['listGroups'][0];
		$this->assertSame('House', $group['name']);
		$this->assertSame('a5', $group['position']);

		$cursor = $this->syncAs(self::ANNA)['cursor'];
		$this->assertApplied($this->send(self::ANNA, 'listGroup', 'delete', $groupId, self::T + 40));
		$deleted = $this->syncAs(self::ANNA, $cursor)['listGroups'];
		$this->assertCount(1, $deleted);
		$this->assertSame('2025-12-14T09:30:00.040Z', $deleted[0]['deletedAt']);

		// Deleting wins.
		$this->assertIgnored($this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 50, ['name' => 'Back']));
		$this->assertIgnored($this->send(self::ANNA, 'listGroup', 'delete', $groupId, self::T + 60));
	}

	public function testNobodyElseCanUseOrDeleteIt(): void {
		$groupId = self::newId();
		$this->assertApplied($this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 10, ['name' => 'Home', 'position' => 'a0']));

		$this->assertRejected('invalid', $this->send(self::BRAM, 'listGroup', 'upsert', $groupId, self::T + 20, ['name' => 'Mine', 'position' => 'a0']));
		$this->assertIgnored($this->send(self::BRAM, 'listGroup', 'delete', $groupId, self::T + 20));
		$this->assertSame('Home', $this->syncAs(self::ANNA)['listGroups'][0]['name']);
		$this->assertSame([], $this->syncAs(self::BRAM)['listGroups']);

		// Nor can a group take the ID of another row.
		$listId = $this->makeList(self::ANNA);
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listGroup', 'upsert', $listId, self::T + 20, ['name' => 'Home', 'position' => 'a0']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'list', 'upsert', $groupId, self::T + 20, ['name' => 'Groceries']));
	}

	public function testValuesAreChecked(): void {
		$groupId = self::newId();

		$this->assertRejected('invalid', $this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 10, ['name' => 'Home']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 10, ['position' => 'a0']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 10, ['name' => ' ', 'position' => 'a0']));
		$this->assertRejected('limit', $this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 10, ['name' => str_repeat('x', 256), 'position' => 'a0']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'listGroup', 'upsert', $groupId, self::T + 10, ['name' => 'Home', 'position' => 'a0', 'collapsed' => true]));
		$this->assertSame([], $this->syncAs(self::ANNA)['listGroups']);
	}
}
