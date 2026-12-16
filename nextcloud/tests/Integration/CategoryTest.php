<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCP\Config\IUserConfig;
use OCP\Server;

/**
 * A user's own categories (docs/sync.md, type category).
 */
final class CategoryTest extends SyncTestCase {
	public function testANewUserStartsWithToDosSixCategoriesOnce(): void {
		$first = $this->syncAs(self::ANNA);

		$this->assertSame([
			['name' => 'Blue category', 'color' => 'blue', 'deletedAt' => null],
			['name' => 'Green category', 'color' => 'green', 'deletedAt' => null],
			['name' => 'Orange category', 'color' => 'orange', 'deletedAt' => null],
			['name' => 'Purple category', 'color' => 'purple', 'deletedAt' => null],
			['name' => 'Red category', 'color' => 'red', 'deletedAt' => null],
			['name' => 'Yellow category', 'color' => 'yellow', 'deletedAt' => null],
		], array_map(fn (array $category): array => array_diff_key($category, ['id' => true, 'seq' => true]), $first['categories']));
		$this->assertSame([], $this->syncAs(self::ANNA, $first['cursor'])['categories']);

		// Deleted, they do not come back.
		foreach ($first['categories'] as $category) {
			$this->assertApplied($this->send(self::ANNA, 'category', 'delete', $category['id'], self::T + 10));
		}
		$this->assertCount(6, $this->syncAs(self::ANNA, $first['cursor'])['categories']);
		$this->assertSame([], $this->liveCategories(self::ANNA));
	}

	public function testTheyAreNamedInTheUsersLanguage(): void {
		$config = Server::get(IUserConfig::class);
		try {
			// German: a language no other test uses, as Nextcloud keeps the first translation object
			// per language and app.
			$config->setValueString(self::BRAM, 'core', 'lang', 'de');
			$this->assertSame(
				['Blaue Kategorie', 'Grüne Kategorie', 'Orange Kategorie', 'Lila Kategorie', 'Rote Kategorie', 'Gelbe Kategorie'],
				array_column($this->syncAs(self::BRAM)['categories'], 'name'),
			);
		} finally {
			$config->deleteUserConfig(self::BRAM, 'core', 'lang');
		}
	}

	public function testACategoryComesBackToItsUserAlone(): void {
		$cursor = $this->syncAs(self::ANNA)['cursor'];
		$this->syncAs(self::BRAM);
		$id = self::newId();

		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['name' => 'Work', 'color' => 'teal']));

		$changes = $this->syncAs(self::ANNA, $cursor);
		$this->assertCount(1, $changes['categories']);
		$this->assertSame(
			['id' => $id, 'name' => 'Work', 'color' => 'teal', 'deletedAt' => null],
			array_diff_key($changes['categories'][0], ['seq' => true]),
		);
		$this->assertNotContains('Work', array_column($this->liveCategories(self::BRAM), 'name'));
	}

	public function testItIsRenamedRecolouredAndDeletedLikeAnyRow(): void {
		$id = self::newId();
		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['name' => 'Work']));
		$this->assertSame('blue', $this->rowWithId($this->syncAs(self::ANNA)['categories'], $id)['color']);

		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $id, self::T + 30, ['name' => 'Job']));
		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $id, self::T + 20, ['name' => 'Office', 'color' => 'gray'], self::DEVICE_B));
		$category = $this->rowWithId($this->syncAs(self::ANNA)['categories'], $id);
		$this->assertSame('Job', $category['name']);
		$this->assertSame('gray', $category['color']);

		$this->assertApplied($this->send(self::ANNA, 'category', 'delete', $id, self::T + 40));
		$this->assertSame('2025-12-14T09:30:00.040Z', $this->rowWithId($this->syncAs(self::ANNA)['categories'], $id)['deletedAt']);

		// Deleting wins.
		$this->assertIgnored($this->send(self::ANNA, 'category', 'upsert', $id, self::T + 50, ['name' => 'Back']));
		$this->assertIgnored($this->send(self::ANNA, 'category', 'delete', $id, self::T + 60));
	}

	public function testNamesAreUniquePerUserIgnoringCase(): void {
		$this->syncAs(self::ANNA);
		$work = self::newId();
		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $work, self::T + 10, ['name' => 'Work']));

		$this->assertRejected('invalid', $this->send(self::ANNA, 'category', 'upsert', self::newId(), self::T + 20, ['name' => 'WORK']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'category', 'upsert', self::newId(), self::T + 20, ['name' => 'blue CATEGORY']));
		$home = self::newId();
		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $home, self::T + 20, ['name' => 'Home']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'category', 'upsert', $home, self::T + 30, ['name' => 'work']));

		// A category may change the case of its own name, another user may have the same name, and
		// the name of a deleted category is free again.
		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $work, self::T + 30, ['name' => 'WORK']));
		$this->assertApplied($this->send(self::BRAM, 'category', 'upsert', self::newId(), self::T + 30, ['name' => 'Work']));
		$this->assertApplied($this->send(self::ANNA, 'category', 'delete', $work, self::T + 40));
		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $home, self::T + 50, ['name' => 'Work']));
		$this->assertSame('Work', $this->rowWithId($this->syncAs(self::ANNA)['categories'], $home)['name']);
	}

	public function testNobodyElseCanUseOrDeleteIt(): void {
		$id = self::newId();
		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['name' => 'Work']));

		$this->assertRejected('invalid', $this->send(self::BRAM, 'category', 'upsert', $id, self::T + 20, ['name' => 'Mine']));
		$this->assertIgnored($this->send(self::BRAM, 'category', 'delete', $id, self::T + 20));
		$this->assertSame('Work', $this->rowWithId($this->syncAs(self::ANNA)['categories'], $id)['name']);

		// Nor can a category take the ID of another row.
		$listId = $this->makeList(self::ANNA);
		$this->assertRejected('invalid', $this->send(self::ANNA, 'category', 'upsert', $listId, self::T + 20, ['name' => 'Home']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'list', 'upsert', $id, self::T + 20, ['name' => 'Groceries']));
	}

	public function testValuesAreChecked(): void {
		$this->syncAs(self::ANNA);
		$id = self::newId();

		$this->assertRejected('invalid', $this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['color' => 'red']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['name' => ' ']));
		$this->assertRejected('limit', $this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['name' => str_repeat('x', 101)]));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['name' => 'Work', 'color' => 'Red']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['name' => 'Work', 'color' => 'color:red']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['name' => 'Work', 'position' => 'a0']));
		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $id, self::T + 10, ['name' => str_repeat('é', 100), 'color' => 'sky-blue']));
	}

	/**
	 * The user's categories that are not deleted.
	 *
	 * @return list<array{id: string, name: string, color: string, seq: int, deletedAt: ?string}>
	 */
	private function liveCategories(string $userId): array {
		return array_values(array_filter(
			$this->syncAs($userId)['categories'],
			fn (array $category): bool => $category['deletedAt'] === null,
		));
	}
}
