<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

/**
 * A user's own settings (docs/sync.md, type setting).
 */
final class SettingTest extends SyncTestCase {
	public function testASettingComesBackToItsUserAlone(): void {
		$cursor = $this->syncAs(self::ANNA)['cursor'];

		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'confirmDelete', self::T + 10, ['value' => false]));

		$changes = $this->syncAs(self::ANNA, $cursor);
		$this->assertCount(1, $changes['settings']);
		$this->assertSame(['key' => 'confirmDelete', 'value' => false], array_diff_key($changes['settings'][0], ['seq' => true]));
		$this->assertSame([], $this->syncAs(self::BRAM)['settings']);
		$this->assertSame([], $this->syncAs(self::ANNA, $changes['cursor'])['settings']);
	}

	public function testTheLatestChangeWins(): void {
		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'showAll', self::T + 20, ['value' => true]));
		$this->assertIgnored($this->send(self::ANNA, 'setting', 'upsert', 'showAll', self::T + 10, ['value' => false], self::DEVICE_B));
		$this->assertSame(true, $this->syncAs(self::ANNA)['settings'][0]['value']);

		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'showAll', self::T + 30, ['value' => false], self::DEVICE_B));
		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'addToTop', self::T + 30, ['value' => true]));
		$settings = array_column($this->syncAs(self::ANNA)['settings'], 'value', 'key');
		$this->assertSame(['showAll' => false, 'addToTop' => true], $settings);
	}

	public function testOnlyKnownSettingsWithValuesOfTheirKind(): void {
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'darkMode', self::T + 10, ['value' => true]));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'confirmDelete', self::T + 10, ['value' => 'no']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'confirmDelete', self::T + 10, ['value' => null]));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'confirmDelete', self::T + 10, ['value' => false, 'other' => true]));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'delete', 'confirmDelete', self::T + 10));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', self::newId(), self::T + 10, ['value' => true]));
		$this->assertIgnored($this->send(self::ANNA, 'setting', 'upsert', 'confirmDelete', self::T + 10));
		$this->assertSame([], $this->syncAs(self::ANNA)['settings']);
	}

	public function testTheSmartListsAreSortedByTheOrdersTheyOffer(): void {
		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'myDaySortBy', self::T + 10, ['value' => 'dueDate']));
		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'myDaySortReversed', self::T + 10, ['value' => true]));
		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'allSortBy', self::T + 10, ['value' => 'myDay']));
		$settings = array_column($this->syncAs(self::ANNA)['settings'], 'value', 'key');
		$this->assertSame(['myDaySortBy' => 'dueDate', 'myDaySortReversed' => true, 'allSortBy' => 'myDay'], $settings);

		// My Day is not sorted by being in My Day, nor Important by importance.
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'myDaySortBy', self::T + 20, ['value' => 'myDay']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'importantSortBy', self::T + 20, ['value' => 'importance']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'allSortBy', self::T + 20, ['value' => 'color']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'allSortBy', self::T + 20, ['value' => true]));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'allSortReversed', self::T + 20, ['value' => 'title']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'setting', 'upsert', 'plannedSortBy', self::T + 20, ['value' => 'title']));
	}
}
