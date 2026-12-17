<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Search\TaskSearchProvider;
use OCA\Minnodo\Service\ShareService;
use OCA\Minnodo\Sync\Timestamp;
use OCP\IURLGenerator;
use OCP\IUser;
use OCP\IUserManager;
use OCP\L10N\IFactory;
use OCP\Search\ISearchQuery;
use OCP\Server;

/**
 * Minnodo in Nextcloud's search bar (docs/nextcloud-app.md#unified-search).
 */
final class SearchTest extends SyncTestCase {
	public function testItFindsTasksInTheUsersListsWithOpenOnesFirst(): void {
		$listId = $this->makeList(self::ANNA);
		$this->makeTask(self::ANNA, $listId, 'Buy milk', ['dueDate' => '2025-12-20']);
		$soon = $this->makeTask(self::ANNA, $listId, 'Oat milk', ['dueDate' => '2025-12-16']);
		$this->makeTask(self::ANNA, $listId, 'Milk powder');
		$bread = $this->makeTask(self::ANNA, $listId, 'Bread');
		$this->makeStep(self::ANNA, $bread, 'Milk');
		$this->makeTask(self::ANNA, $listId, 'Cheese', ['note' => 'Made from goat’s milk']);
		$this->makeTask(self::ANNA, $listId, 'Old milk', ['completedAt' => Timestamp::toIso(self::T)]);
		$this->makeTask(self::ANNA, $listId, 'Sour milk', ['completedAt' => Timestamp::toIso(self::T + 1000)]);
		$this->makeTask(self::ANNA, $listId, 'Butter');
		$this->makeTask(self::BRAM, $this->makeList(self::BRAM), 'Milk for Bram');
		$shared = $this->makeList(self::BRAM, 'Shared');
		$this->share($shared, self::ANNA);
		$sharedTask = $this->makeTask(self::BRAM, $shared, 'Almond milk');

		$entries = $this->search(self::ANNA, 'MILK')['entries'];
		$this->assertSame(
			['Oat milk', 'Buy milk', 'Almond milk', 'Bread', 'Cheese', 'Milk powder', 'Sour milk', 'Old milk'],
			array_column($entries, 'title'),
		);
		$this->assertSame('Groceries · Due Dec 16, 2025', $entries[0]['subline']);
		$this->assertSame('Shared', $entries[2]['subline']);
		$this->assertSame('Groceries · Completed', $entries[6]['subline']);
		$this->assertStringEndsWith("/apps/minnodo/lists/$listId/tasks/$soon", $entries[0]['resourceUrl']);
		$this->assertStringEndsWith("/apps/minnodo/lists/$shared/tasks/$sharedTask", $entries[2]['resourceUrl']);
		$this->assertStringEndsWith('/img/task.svg', $entries[0]['icon']);
		$this->assertStringEndsWith('/img/task-completed.svg', $entries[6]['icon']);
	}

	public function testItSearchesAsTheApp(): void {
		$listId = $this->makeList(self::ANNA);
		$this->makeTask(self::ANNA, $listId, 'Crème brûlée');

		$this->assertSame(['Crème brûlée'], array_column($this->search(self::ANNA, 'creme BRULEE')['entries'], 'title'));
		$this->assertSame([], $this->search(self::ANNA, 'creme cheese')['entries']);
		$this->assertSame([], $this->search(self::ANNA, '   ')['entries']);
	}

	public function testItPagesThroughTheResults(): void {
		$listId = $this->makeList(self::ANNA);
		foreach (['2025-12-16', '2025-12-17', '2025-12-18', '2025-12-19', '2025-12-20'] as $i => $date) {
			$this->makeTask(self::ANNA, $listId, "Milk $i", ['dueDate' => $date]);
		}

		$first = $this->search(self::ANNA, 'milk', 2);
		$this->assertTrue($first['isPaginated']);
		$this->assertSame(['Milk 0', 'Milk 1'], array_column($first['entries'], 'title'));
		$second = $this->search(self::ANNA, 'milk', 2, $first['cursor']);
		$this->assertSame(['Milk 2', 'Milk 3'], array_column($second['entries'], 'title'));
		$last = $this->search(self::ANNA, 'milk', 2, $second['cursor']);
		$this->assertSame(['Milk 4'], array_column($last['entries'], 'title'));
		$this->assertSame([], $this->search(self::ANNA, 'milk', 2, $last['cursor'])['entries']);
	}

	public function testATaskInAListTheUserLeftIsNotFound(): void {
		$listId = $this->makeList(self::BRAM, 'Shared');
		$memberId = $this->share($listId, self::ANNA);
		$this->makeTask(self::BRAM, $listId, 'Paint the fence');
		$this->assertCount(1, $this->search(self::ANNA, 'fence')['entries']);

		Server::get(ShareService::class)->removeMember(self::BRAM, $listId, $memberId);
		$this->assertSame([], $this->search(self::ANNA, 'fence')['entries']);
	}

	public function testItComesFirstInsideMinnodo(): void {
		$provider = $this->provider();

		$this->assertSame('minnodo', $provider->getId());
		$this->assertSame('Minnodo', $provider->getName());
		$this->assertSame(-1, $provider->getOrder('minnodo.page.index', []));
		$this->assertSame(40, $provider->getOrder('files.view.index', []));
	}

	/**
	 * @return array{name: string, isPaginated: bool, entries: list<array<string, mixed>>, cursor: int|string|null}
	 */
	private function search(string $userId, string $term, int $limit = 20, int|string|null $cursor = null): array {
		$query = $this->createStub(ISearchQuery::class);
		$query->method('getTerm')->willReturn($term);
		$query->method('getLimit')->willReturn($limit);
		$query->method('getCursor')->willReturn($cursor);
		$user = Server::get(IUserManager::class)->get($userId);
		$this->assertInstanceOf(IUser::class, $user);

		/** @var array{name: string, isPaginated: bool, entries: list<\JsonSerializable>, cursor: int|string|null} $result */
		$result = $this->provider()->search($user, $query)->jsonSerialize();
		$result['entries'] = array_map(static function (\JsonSerializable $entry): array {
			/** @var array<string, mixed> */
			return $entry->jsonSerialize();
		}, $result['entries']);
		return $result;
	}

	private function provider(): TaskSearchProvider {
		return new TaskSearchProvider(
			Server::get(IFactory::class)->get('minnodo', 'en', 'en_US'),
			Server::get(IURLGenerator::class),
			Server::get(RowStore::class),
			Server::get(AccessStore::class),
		);
	}
}
