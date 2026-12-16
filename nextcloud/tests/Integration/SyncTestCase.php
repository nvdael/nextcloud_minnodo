<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Service\MutationService;
use OCA\Minnodo\Service\SyncService;
use OCA\Minnodo\Sync\Uuid;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;
use OCP\IUserManager;
use OCP\Server;
use PHPUnit\Framework\TestCase;

/**
 * Runs the sync services against the real database, with two test users. Each test starts and
 * ends without Minnodo data of those users.
 *
 * @psalm-import-type MinnodoChanges from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoMutationResult from \OCA\Minnodo\ResponseDefinitions
 */
abstract class SyncTestCase extends TestCase {
	protected const ANNA = 'minnodo-test-anna';
	protected const BRAM = 'minnodo-test-bram';
	protected const DEVICE_A = '00000000-0000-4000-8000-00000000000a';
	protected const DEVICE_B = '00000000-0000-4000-8000-00000000000b';
	/** 14 December 2025, 09:30:00 UTC: a base for the clocks of the tests. */
	protected const T = 1765704600000;

	protected SyncService $sync;
	protected MutationService $mutations;

	public static function setUpBeforeClass(): void {
		$users = Server::get(IUserManager::class);
		foreach ([self::ANNA, self::BRAM] as $userId) {
			if (!$users->userExists($userId)) {
				$users->createUser($userId, 'minnodo-test-password-' . $userId);
			}
		}
	}

	public static function tearDownAfterClass(): void {
		$users = Server::get(IUserManager::class);
		foreach ([self::ANNA, self::BRAM] as $userId) {
			$users->get($userId)?->delete();
		}
	}

	protected function setUp(): void {
		$this->removeTestData();
		$this->sync = Server::get(SyncService::class);
		$this->mutations = Server::get(MutationService::class);
	}

	protected function tearDown(): void {
		$this->removeTestData();
	}

	/**
	 * @return MinnodoChanges
	 */
	protected function syncAs(string $userId, string $cursor = '', int $limit = 1000): array {
		return $this->sync->changes($userId, $cursor, $limit);
	}

	/**
	 * Sends one mutation and returns its result.
	 *
	 * @param 'list'|'listPref'|'listGroup'|'task'|'step'|'taskPref'|'category'|'setting'|string $type
	 * @param array<string, mixed> $fields
	 * @return MinnodoMutationResult
	 */
	protected function send(string $userId, string $type, string $op, string $id, int $clock, array $fields = [], string $device = self::DEVICE_A): array {
		$results = $this->mutations->apply($userId, $device, [
			['type' => $type, 'op' => $op, 'id' => $id, 'clock' => $clock, 'fields' => $fields],
		]);
		$this->assertCount(1, $results);
		return $results[0];
	}

	protected function assertApplied(array $result): void {
		$this->assertSame(['status' => 'applied'], $result);
	}

	protected function assertIgnored(array $result): void {
		$this->assertSame(['status' => 'ignored'], $result);
	}

	protected function assertRejected(string $reason, array $result): void {
		$this->assertSame(['status' => 'rejected', 'reason' => $reason], $result);
	}

	protected static function newId(): string {
		return Uuid::v7((int)(microtime(true) * 1000));
	}

	/**
	 * Makes a list of the user and returns its ID.
	 */
	protected function makeList(string $userId, string $name = 'Groceries', int $clock = self::T): string {
		$id = self::newId();
		$this->assertApplied($this->send($userId, 'list', 'upsert', $id, $clock, ['name' => $name]));
		return $id;
	}

	/**
	 * Makes a task in a list and returns its ID.
	 *
	 * @param array<string, mixed> $fields
	 */
	protected function makeTask(string $userId, string $listId, string $title = 'Milk', array $fields = [], int $clock = self::T): string {
		$id = self::newId();
		$this->assertApplied($this->send($userId, 'task', 'upsert', $id, $clock, [
			'listId' => $listId,
			'title' => $title,
			'position' => 'a0',
		] + $fields));
		return $id;
	}

	/**
	 * Makes a step of a task and returns its ID.
	 *
	 * @param array<string, mixed> $fields
	 */
	protected function makeStep(string $userId, string $taskId, string $title = 'Oat', array $fields = [], int $clock = self::T): string {
		$id = self::newId();
		$this->assertApplied($this->send($userId, 'step', 'upsert', $id, $clock, $fields + [
			'taskId' => $taskId,
			'title' => $title,
			'position' => 'a0',
		]));
		return $id;
	}

	/**
	 * Gives a user access to a list as a member. Until sharing is built, the tests do it directly.
	 */
	protected function share(string $listId, string $userId): void {
		$db = Server::get(IDBConnection::class);
		$db->beginTransaction();
		try {
			Server::get(AccessStore::class)->grant($listId, $userId, 'member', Server::get(ChangeCounter::class)->next());
			$db->commit();
		} catch (\Throwable $e) {
			$db->rollBack();
			throw $e;
		}
	}

	/**
	 * The row with this ID among the rows of a sync response.
	 *
	 * @template T of array{id: string}
	 * @param list<T> $rows
	 * @return T
	 */
	protected function rowWithId(array $rows, string $id): array {
		foreach ($rows as $row) {
			if ($row['id'] === $id) {
				return $row;
			}
		}
		$this->fail("No row with ID $id");
	}

	private function removeTestData(): void {
		$db = Server::get(IDBConnection::class);
		$users = [self::ANNA, self::BRAM];

		$qb = $db->getQueryBuilder();
		$qb->select('id')->from(Tables::lists()->name)
			->where($qb->expr()->in('owner_id', $qb->createNamedParameter($users, IQueryBuilder::PARAM_STR_ARRAY)));
		$listIds = $qb->executeQuery()->fetchAll(\PDO::FETCH_COLUMN);

		if ($listIds !== []) {
			$qb = $db->getQueryBuilder();
			$qb->select('id')->from(Tables::tasks()->name)
				->where($qb->expr()->in('list_id', $qb->createNamedParameter($listIds, IQueryBuilder::PARAM_STR_ARRAY)));
			$taskIds = $qb->executeQuery()->fetchAll(\PDO::FETCH_COLUMN);
			foreach (array_chunk($taskIds, 500) as $chunk) {
				$qb = $db->getQueryBuilder();
				$qb->delete(Tables::steps()->name)
					->where($qb->expr()->in('task_id', $qb->createNamedParameter($chunk, IQueryBuilder::PARAM_STR_ARRAY)));
				$qb->executeStatement();
			}

			$qb = $db->getQueryBuilder();
			$qb->delete(Tables::tasks()->name)
				->where($qb->expr()->in('list_id', $qb->createNamedParameter($listIds, IQueryBuilder::PARAM_STR_ARRAY)));
			$qb->executeStatement();
		}
		$qb = $db->getQueryBuilder();
		$qb->delete(Tables::lists()->name)
			->where($qb->expr()->in('owner_id', $qb->createNamedParameter($users, IQueryBuilder::PARAM_STR_ARRAY)));
		$qb->executeStatement();
		foreach ([Tables::listPrefs(), Tables::listGroups(), Tables::taskPrefs(), Tables::categories(), Tables::settings()] as $personal) {
			$qb = $db->getQueryBuilder();
			$qb->delete($personal->name)
				->where($qb->expr()->in('user_id', $qb->createNamedParameter($users, IQueryBuilder::PARAM_STR_ARRAY)));
			$qb->executeStatement();
		}
		$qb = $db->getQueryBuilder();
		$qb->delete(AccessStore::TABLE)
			->where($qb->expr()->in('user_id', $qb->createNamedParameter($users, IQueryBuilder::PARAM_STR_ARRAY)));
		$qb->executeStatement();
	}
}
