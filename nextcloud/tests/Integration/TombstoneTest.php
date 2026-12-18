<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\BackgroundJob\CleanupJob;
use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Db\TaskMoveStore;
use OCA\Minnodo\Db\TombstoneStore;
use OCA\Minnodo\Service\AttachmentService;
use OCA\Minnodo\Service\ShareService;
use OCA\Minnodo\Service\TombstoneService;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IAppConfig;
use OCP\IDBConnection;
use OCP\Server;

/**
 * Removing tombstones for good, and the full resync of a client that is older than that
 * (docs/sync.md#tombstones-and-full-resync).
 */
final class TombstoneTest extends SyncTestCase {
	private TombstoneStore $tombstones;
	private ChangeCounter $counter;
	private IAppConfig $config;
	/** The counter's notes from before the test, to put back. */
	private array $notes = [];
	/** @var list<string> */
	private array $tempFiles = [];

	protected function setUp(): void {
		parent::setUp();
		$this->tombstones = Server::get(TombstoneStore::class);
		$this->counter = Server::get(ChangeCounter::class);
		$this->config = Server::get(IAppConfig::class);
		$this->notes = $this->config->getValueArray(Application::APP_ID, TombstoneService::NOTES_KEY, [], lazy: true);
		$this->config->deleteKey(Application::APP_ID, TombstoneService::NOTES_KEY);
	}

	protected function tearDown(): void {
		$this->config->deleteKey(Application::APP_ID, TombstoneService::NOTES_KEY);
		if ($this->notes !== []) {
			$this->config->setValueArray(Application::APP_ID, TombstoneService::NOTES_KEY, $this->notes, lazy: true);
		}
		foreach ($this->tempFiles as $file) {
			if (is_file($file)) {
				unlink($file);
			}
		}
		parent::tearDown();
	}

	public function testADeletedListGoesWithEverythingInIt(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$stepId = $this->makeStep(self::ANNA, $taskId);
		$attachmentId = $this->upload(self::ANNA, $taskId);
		$this->assertApplied($this->send(self::BRAM, 'taskPref', 'upsert', $taskId, self::T + 10, ['myDayDate' => '2025-12-14', 'myDayPosition' => 'a0']));
		$this->assertApplied($this->send(self::BRAM, 'listPref', 'upsert', $listId, self::T + 10, ['showCompleted' => false]));
		$this->assertApplied($this->send(self::ANNA, 'list', 'delete', $listId, self::T + 100));
		$this->assertSame(1, $this->rowCount(Tables::steps()->name, 'id', $stepId));

		$this->assertGreaterThan(0, $this->tombstones->removeUpTo($this->counter->current()));

		foreach ([
			[Tables::lists()->name, 'id', $listId],
			[Tables::tasks()->name, 'id', $taskId],
			[Tables::steps()->name, 'id', $stepId],
			[Tables::attachments()->name, 'id', $attachmentId],
			[Tables::taskPrefs()->name, 'task_id', $taskId],
			[Tables::listPrefs()->name, 'list_id', $listId],
			[Tables::members()->name, 'list_id', $listId],
			[AccessStore::TABLE, 'list_id', $listId],
		] as [$table, $column, $value]) {
			$this->assertSame(0, $this->rowCount($table, $column, $value), "Left in $table");
		}
		// The attachment's file went when the task was deleted.
		$this->assertFalse(self::appData()->getFolder(AttachmentService::FOLDER)->fileExists($attachmentId));
	}

	public function testOnlyTombstonesUpToTheNumberGo(): void {
		$listId = $this->makeList(self::ANNA);
		$old = $this->makeTask(self::ANNA, $listId, 'Old');
		$oldStep = $this->makeStep(self::ANNA, $old);
		$new = $this->makeTask(self::ANNA, $listId, 'New');
		$live = $this->makeTask(self::ANNA, $listId, 'Live');
		$liveStep = $this->makeStep(self::ANNA, $live, 'Kept');
		$deletedStep = $this->makeStep(self::ANNA, $live, 'Gone');
		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $old, self::T + 100));
		$this->assertApplied($this->send(self::ANNA, 'step', 'delete', $deletedStep, self::T + 100));
		$upTo = $this->counter->current();
		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $new, self::T + 100));

		$this->tombstones->removeUpTo($upTo);

		$this->assertSame(0, $this->rowCount(Tables::tasks()->name, 'id', $old));
		$this->assertSame(0, $this->rowCount(Tables::steps()->name, 'id', $oldStep));
		$this->assertSame(0, $this->rowCount(Tables::steps()->name, 'id', $deletedStep));
		$this->assertSame(1, $this->rowCount(Tables::tasks()->name, 'id', $new));
		$this->assertSame(1, $this->rowCount(Tables::tasks()->name, 'id', $live));
		$this->assertSame(1, $this->rowCount(Tables::steps()->name, 'id', $liveStep));
		$this->assertSame(1, $this->rowCount(Tables::lists()->name, 'id', $listId));
	}

	public function testAccessTakenAwayAndTasksThatLeftAListGo(): void {
		$shared = $this->makeList(self::ANNA, 'Shared');
		$other = $this->makeList(self::ANNA, 'Other');
		$taskId = $this->makeTask(self::ANNA, $shared);
		$bram = $this->share($shared, self::BRAM);
		Server::get(ShareService::class)->removeMember(self::ANNA, $shared, $bram);
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 100, ['listId' => $other]));
		$this->assertSame(1, $this->rowCount(TaskMoveStore::TABLE, 'task_id', $taskId));

		$this->tombstones->removeUpTo($this->counter->current());

		$this->assertSame([self::ANNA], $this->column(AccessStore::TABLE, 'user_id', 'list_id', $shared));
		$this->assertSame(0, $this->rowCount(Tables::members()->name, 'id', $bram));
		$this->assertSame(0, $this->rowCount(TaskMoveStore::TABLE, 'task_id', $taskId));
		$this->assertSame(1, $this->rowCount(Tables::tasks()->name, 'id', $taskId));
	}

	public function testTheCleanUpWaitsNinetyDaysAfterItNotedTheCounter(): void {
		$service = Server::get(TombstoneService::class);
		$listId = $this->makeList(self::ANNA);
		$first = $this->makeTask(self::ANNA, $listId, 'First');
		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $first, self::T + 100));
		$now = (int)(microtime(true) * 1000);

		$this->assertSame(0, $service->removeOld($now));
		$noted = $this->counter->current();
		$second = $this->makeTask(self::ANNA, $listId, 'Second');
		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $second, self::T + 100));
		$this->assertSame(0, $service->removeOld($now + TombstoneService::AGE - 1));
		$this->assertSame(1, $this->rowCount(Tables::tasks()->name, 'id', $first));

		$this->assertGreaterThan(0, $service->removeOld($now + TombstoneService::AGE));
		$this->assertSame($noted, $this->counter->removed());
		$this->assertSame(0, $this->rowCount(Tables::tasks()->name, 'id', $first));
		$this->assertSame(1, $this->rowCount(Tables::tasks()->name, 'id', $second));
		// Used notes are dropped; the later ones stay.
		$this->assertSame(
			[$now + TombstoneService::AGE - 1, $now + TombstoneService::AGE],
			array_column($this->config->getValueArray(Application::APP_ID, TombstoneService::NOTES_KEY, [], lazy: true), 0),
		);
	}

	public function testTheDailyJobNotesTheCounter(): void {
		$job = Server::get(CleanupJob::class);
		(new \ReflectionMethod($job, 'run'))->invoke($job, null);

		$notes = $this->config->getValueArray(Application::APP_ID, TombstoneService::NOTES_KEY, [], lazy: true);
		$this->assertCount(1, $notes);
		$this->assertSame($this->counter->current(), $notes[0][1]);
	}

	public function testAClientWhoseCopyIsOlderThanTheCleanUpSyncsAnew(): void {
		$listId = $this->makeList(self::ANNA);
		$old = $this->syncAs(self::ANNA)['cursor'];
		foreach (['Milk', 'Bread', 'Eggs'] as $title) {
			$this->makeTask(self::ANNA, $listId, $title);
		}
		$page = $this->syncAs(self::ANNA, $old, 1);
		$this->assertTrue($page['hasMore']);

		$this->counter->raiseRemoved($this->counter->current());

		$this->assertTrue($this->syncAs(self::ANNA, $old)['resyncRequired']);
		// A client in the middle of its pages is no different: it started before the clean-up.
		$this->assertTrue($this->syncAs(self::ANNA, $page['cursor'])['resyncRequired']);

		// A first sync reads to the end, though its pages are older than the clean-up.
		$cursor = '';
		$titles = [];
		do {
			$page = $this->syncAs(self::ANNA, $cursor, 1);
			$this->assertFalse($page['resyncRequired']);
			$titles = [...$titles, ...array_column($page['tasks'], 'title')];
			$cursor = $page['cursor'];
		} while ($page['hasMore']);
		$this->assertEqualsCanonicalizing(['Milk', 'Bread', 'Eggs'], $titles);
		$this->assertFalse($this->syncAs(self::ANNA, $cursor)['resyncRequired']);
	}

	private function upload(string $userId, string $taskId): string {
		$path = tempnam(sys_get_temp_dir(), 'minnodo-test-');
		if ($path === false) {
			throw new \RuntimeException('No temporary file');
		}
		file_put_contents($path, 'Oat milk, not soy');
		$this->tempFiles[] = $path;
		return Server::get(AttachmentService::class)->upload($userId, $taskId, self::newId(), 'notes.txt', $path)->id;
	}

	private function rowCount(string $table, string $column, string $value): int {
		return count($this->column($table, $column, $column, $value));
	}

	/**
	 * @return list<string>
	 */
	private function column(string $table, string $select, string $column, string $value): array {
		$qb = Server::get(IDBConnection::class)->getQueryBuilder();
		$qb->select($select)
			->from($table)
			->where($qb->expr()->eq($column, $qb->createNamedParameter($value, IQueryBuilder::PARAM_STR)));
		$result = $qb->executeQuery();
		$values = array_map('strval', $result->fetchAll(\PDO::FETCH_COLUMN));
		$result->closeCursor();
		return $values;
	}
}
