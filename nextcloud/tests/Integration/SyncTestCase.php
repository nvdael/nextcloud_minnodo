<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\EventStore;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Db\TaskMoveStore;
use OCA\Minnodo\Service\AttachmentService;
use OCA\Minnodo\Service\MutationService;
use OCA\Minnodo\Service\ShareService;
use OCA\Minnodo\Service\SyncService;
use OCA\Minnodo\Sync\Uuid;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\Files\AppData\IAppDataFactory;
use OCP\Files\IAppData;
use OCP\Files\NotFoundException;
use OCP\IDBConnection;
use OCP\IGroupManager;
use OCP\IUserManager;
use OCP\Notification\IManager;
use OCP\Server;
use PHPUnit\Framework\TestCase;

/**
 * Runs the sync services against the real database, with three test users and a test group that
 * has Bram and Carl. Each test starts and ends without Minnodo data of those users.
 *
 * @psalm-import-type MinnodoChanges from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoMutationResult from \OCA\Minnodo\ResponseDefinitions
 */
abstract class SyncTestCase extends TestCase {
	protected const ANNA = 'minnodo-test-anna';
	protected const BRAM = 'minnodo-test-bram';
	protected const CARL = 'minnodo-test-carl';
	protected const USERS = [self::ANNA, self::BRAM, self::CARL];
	/** A group with Bram and Carl. */
	protected const GROUP = 'minnodo-test-group';
	/** A user that a test makes and deletes. */
	protected const DORA = 'minnodo-test-dora';
	protected const DEVICE_A = '00000000-0000-4000-8000-00000000000a';
	protected const DEVICE_B = '00000000-0000-4000-8000-00000000000b';
	/** 14 December 2025, 09:30:00 UTC: a base for the clocks of the tests. */
	protected const T = 1765704600000;

	protected SyncService $sync;
	protected MutationService $mutations;

	public static function setUpBeforeClass(): void {
		$users = Server::get(IUserManager::class);
		foreach (self::USERS as $userId) {
			if (!$users->userExists($userId)) {
				$users->createUser($userId, 'minnodo-test-password-' . $userId);
			}
		}
		$groups = Server::get(IGroupManager::class);
		$groups->get(self::GROUP)?->delete();
		$group = $groups->createGroup(self::GROUP) ?? throw new \RuntimeException('The test group could not be made');
		foreach ([self::BRAM, self::CARL] as $userId) {
			$group->addUser($users->get($userId) ?? throw new \RuntimeException("No test user $userId"));
		}
	}

	public static function tearDownAfterClass(): void {
		Server::get(IGroupManager::class)->get(self::GROUP)?->delete();
		$users = Server::get(IUserManager::class);
		foreach ([...self::USERS, self::DORA] as $userId) {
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
	 * The list's owner adds a user as a member of it, and returns the ID of the member row.
	 */
	protected function share(string $listId, string $userId): string {
		$list = Server::get(RowStore::class)->find(Tables::lists(), $listId) ?? throw new \RuntimeException("No list $listId");
		return Server::get(ShareService::class)->addMember($list->string('ownerId'), $listId, 'user', $userId)['id'];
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

	/**
	 * Removes these files from the app's folder of attachments, if they are there.
	 *
	 * @param array<array-key, mixed> $ids
	 */
	protected function removeAttachmentFiles(array $ids): void {
		try {
			$folder = self::appData()->getFolder(AttachmentService::FOLDER);
		} catch (NotFoundException) {
			return;
		}
		foreach ($ids as $id) {
			if (is_string($id) && $folder->fileExists($id)) {
				$folder->getFile($id)->delete();
			}
		}
	}

	/**
	 * The app's data folder, where the files of attachments are.
	 */
	protected static function appData(): IAppData {
		return Server::get(IAppDataFactory::class)->get('minnodo');
	}

	private function removeTestData(): void {
		$db = Server::get(IDBConnection::class);
		$users = [...self::USERS, self::DORA];

		$qb = $db->getQueryBuilder();
		$qb->select('id')->from(Tables::lists()->name)
			->where($qb->expr()->in('owner_id', $qb->createNamedParameter($users, IQueryBuilder::PARAM_STR_ARRAY)));
		$listIds = $qb->executeQuery()->fetchAll(\PDO::FETCH_COLUMN);

		if ($listIds !== []) {
			foreach ([[Tables::members()->name, 'list_id'], [AccessStore::TABLE, 'list_id'], [TaskMoveStore::TABLE, 'from_list_id']] as [$table, $column]) {
				$qb = $db->getQueryBuilder();
				$qb->delete($table)
					->where($qb->expr()->in($column, $qb->createNamedParameter($listIds, IQueryBuilder::PARAM_STR_ARRAY)));
				$qb->executeStatement();
			}

			$qb = $db->getQueryBuilder();
			$qb->select('id')->from(Tables::tasks()->name)
				->where($qb->expr()->in('list_id', $qb->createNamedParameter($listIds, IQueryBuilder::PARAM_STR_ARRAY)));
			$taskIds = $qb->executeQuery()->fetchAll(\PDO::FETCH_COLUMN);
			foreach (array_chunk($taskIds, 500) as $chunk) {
				$qb = $db->getQueryBuilder();
				$qb->select('id')->from(Tables::attachments()->name)
					->where($qb->expr()->in('task_id', $qb->createNamedParameter($chunk, IQueryBuilder::PARAM_STR_ARRAY)));
				$this->removeAttachmentFiles($qb->executeQuery()->fetchAll(\PDO::FETCH_COLUMN));
				foreach ([Tables::steps(), Tables::attachments()] as $children) {
					$qb = $db->getQueryBuilder();
					$qb->delete($children->name)
						->where($qb->expr()->in('task_id', $qb->createNamedParameter($chunk, IQueryBuilder::PARAM_STR_ARRAY)));
					$qb->executeStatement();
				}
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
		foreach ([AccessStore::TABLE, EventStore::TABLE] as $table) {
			$qb = $db->getQueryBuilder();
			$qb->delete($table)
				->where($qb->expr()->in('user_id', $qb->createNamedParameter($users, IQueryBuilder::PARAM_STR_ARRAY)));
			$qb->executeStatement();
		}
		$notifications = Server::get(IManager::class);
		foreach ($users as $userId) {
			$notifications->markProcessed($notifications->createNotification()->setApp('minnodo')->setUser($userId));
		}
	}
}
