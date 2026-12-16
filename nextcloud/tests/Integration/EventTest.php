<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Controller\ListController;
use OCA\Minnodo\Controller\TaskController;
use OCA\Minnodo\Db\EventStore;
use OCA\Minnodo\Notification\Notifier;
use OCA\Minnodo\Service\EventService;
use OCA\Minnodo\Service\ReminderService;
use OCA\Minnodo\Service\ShareService;
use OCA\Minnodo\Service\TaskService;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;
use OCP\IRequest;
use OCP\Notification\AlreadyProcessedException;
use OCP\Notification\IManager;
use OCP\Notification\INotification;
use OCP\Server;

/**
 * Activity in shared lists: the events in the sync, their Nextcloud notifications, combining them,
 * and withdrawing them (docs/spec.md#activity-in-shared-lists).
 */
final class EventTest extends SyncTestCase {
	private IManager $notifications;
	private Notifier $notifier;
	private ShareService $shares;

	protected function setUp(): void {
		parent::setUp();
		$this->notifications = Server::get(IManager::class);
		$this->notifier = Server::get(Notifier::class);
		$this->shares = Server::get(ShareService::class);
	}

	public function testTheOtherMembersHearOfChangesToTasks(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$taskId = $this->makeTask(self::ANNA, $listId);

		$events = $this->eventsOf(self::BRAM, 'taskAdded');
		$this->assertCount(1, $events);
		$this->assertSame($listId, $events[0]['listId']);
		$this->assertSame($taskId, $events[0]['taskId']);
		$this->assertSame('Milk', $events[0]['taskTitle']);
		$this->assertSame(self::ANNA, $events[0]['actorId']);
		$this->assertContains(self::ANNA, array_column($this->syncAs(self::BRAM)['people'], 'id'));
		// Your own changes never notify you.
		$this->assertSame([], $this->syncAs(self::ANNA)['events']);

		$activity = $this->prepare(self::BRAM, $events[0]['id'], 'en');
		$this->assertSame(self::ANNA . ' added “Milk” to Groceries', $activity->getParsedSubject());
		$this->assertSame('', $activity->getParsedMessage());
		$this->assertStringEndsWith("/apps/minnodo/lists/$listId?from=notification", $activity->getLink());
		$this->assertSame(self::ANNA . ' heeft “Milk” toegevoegd aan Groceries', $this->prepare(self::BRAM, $events[0]['id'], 'nl')->getParsedSubject());

		$this->assertApplied($this->send(self::BRAM, 'task', 'upsert', $taskId, self::T + 10, ['completedAt' => Timestamp::toIso(self::T + 10)]));
		$this->assertApplied($this->send(self::BRAM, 'task', 'upsert', $taskId, self::T + 20, ['completedAt' => null]));
		$this->assertApplied($this->send(self::BRAM, 'task', 'delete', $taskId, self::T + 30));
		$this->assertSame(['taskCompleted', 'taskUncompleted', 'taskDeleted'], array_column($this->syncAs(self::ANNA)['events'], 'type'));
	}

	public function testActivityOfOnePersonWithinTenMinutesIsOneNotification(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$milk = $this->makeTask(self::ANNA, $listId, 'Milk');
		$this->makeTask(self::ANNA, $listId, 'Bread');
		$first = $this->eventsOf(self::BRAM, 'taskAdded')[0]['id'];

		$this->assertSame(1, $this->notificationCount(self::BRAM, EventService::ACTIVITY));
		$combined = $this->prepare(self::BRAM, $first, 'en');
		$this->assertSame(self::ANNA . ' added 2 tasks to Groceries', $combined->getParsedSubject());
		$this->assertSame('Milk, Bread', $combined->getParsedMessage());

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $milk, self::T + 10, ['completedAt' => Timestamp::toIso(self::T + 10)]));
		$this->assertSame(1, $this->notificationCount(self::BRAM, EventService::ACTIVITY));
		$this->assertSame(self::ANNA . ' made 3 changes in Groceries', $this->prepare(self::BRAM, $first, 'en')->getParsedSubject());
		$this->assertSame(self::ANNA . ' heeft 3 wijzigingen gedaan in Groceries', $this->prepare(self::BRAM, $first, 'nl')->getParsedSubject());

		// Opened: the next change starts a new notification.
		$this->listController(self::BRAM)->withdrawNotifications($listId);
		$this->assertSame(0, $this->notificationCount(self::BRAM, EventService::ACTIVITY));
		$this->makeTask(self::ANNA, $listId, 'Eggs');
		$this->assertSame(1, $this->notificationCount(self::BRAM, EventService::ACTIVITY));
		$eggs = $this->eventsOf(self::BRAM, 'taskAdded')[2]['id'];
		$this->assertSame(self::ANNA . ' added “Eggs” to Groceries', $this->prepare(self::BRAM, $eggs, 'en')->getParsedSubject());

		// More than ten minutes later: a new one as well.
		$this->ageEvents(self::BRAM, EventService::COMBINE_WITHIN + 1000);
		$this->makeTask(self::ANNA, $listId, 'Jam');
		$this->assertSame(2, $this->notificationCount(self::BRAM, EventService::ACTIVITY));

		// Someone else's activity is a notification of its own.
		$this->share($listId, self::CARL);
		$this->makeTask(self::CARL, $listId, 'Tea');
		$this->assertSame(3, $this->notificationCount(self::BRAM, EventService::ACTIVITY));
	}

	public function testTheNextTaskOfARepeatingTaskIsNotAdded(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$taskId = $this->makeTask(self::ANNA, $listId, 'Bins', ['dueDate' => '2025-12-14', 'repeat' => ['frequency' => 'weekly', 'interval' => 1]]);
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 10, ['completedAt' => Timestamp::toIso(self::T + 10)]));
		$this->makeTask(self::ANNA, $listId, 'Bins', ['dueDate' => '2025-12-21', 'previousId' => $taskId]);

		$this->assertSame(['listShared', 'taskAdded', 'taskCompleted'], array_column($this->eventsOf(self::BRAM), 'type'));
	}

	public function testATaskMovedIntoASharedListCountsAsAdded(): void {
		$shared = $this->makeList(self::ANNA, 'Shared');
		$this->share($shared, self::BRAM);
		$private = $this->makeList(self::ANNA, 'Private');
		$taskId = $this->makeTask(self::ANNA, $private);
		$this->assertSame([], $this->eventsOf(self::BRAM, 'taskAdded'));

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 10, ['listId' => $shared]));
		$added = $this->eventsOf(self::BRAM, 'taskAdded');
		$this->assertCount(1, $added);
		$this->assertSame($shared, $added[0]['listId']);

		// Moving it out again tells the list it left nothing.
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 20, ['listId' => $private]));
		$this->assertSame(['listShared', 'taskAdded'], array_column($this->eventsOf(self::BRAM), 'type'));
	}

	public function testTheAssigneeHearsOfTheAssignment(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$this->share($listId, self::CARL);
		$taskId = $this->makeTask(self::ANNA, $listId);

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 10, ['assigneeId' => self::BRAM]));
		$assigned = $this->eventsOf(self::BRAM, 'taskAssigned');
		$this->assertCount(1, $assigned);
		$this->assertSame($taskId, $assigned[0]['taskId']);
		$this->assertSame([], $this->eventsOf(self::CARL, 'taskAssigned'));
		$this->assertSame(1, $this->notificationCount(self::BRAM, EventService::ASSIGNED));
		$notification = $this->notifier->prepare($this->stored(self::BRAM, 'task', $taskId, EventService::ASSIGNED, ['actor' => self::ANNA]), 'en');
		$this->assertSame(self::ANNA . ' assigned “Milk” to you', $notification->getParsedSubject());
		$this->assertSame('Groceries', $notification->getParsedMessage());
		$this->assertStringEndsWith("/apps/minnodo/lists/$listId/tasks/$taskId?from=notification", $notification->getLink());

		// Assigned to someone else: Bram's goes, Carl's comes.
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 20, ['assigneeId' => self::CARL]));
		$this->assertSame(0, $this->notificationCount(self::BRAM, EventService::ASSIGNED));
		$this->assertSame(1, $this->notificationCount(self::CARL, EventService::ASSIGNED));
		$this->assertDropped(fn () => $this->notifier->prepare($this->stored(self::BRAM, 'task', $taskId, EventService::ASSIGNED, ['actor' => self::ANNA]), 'en'));

		// Opened from the notification.
		$this->taskController(self::CARL)->withdrawNotifications($taskId);
		$this->assertSame(0, $this->notificationCount(self::CARL, EventService::ASSIGNED));

		// Taking a task yourself notifies no one; completing it withdraws the notification.
		$this->assertApplied($this->send(self::BRAM, 'task', 'upsert', $taskId, self::T + 30, ['assigneeId' => self::BRAM]));
		$this->assertCount(1, $this->eventsOf(self::BRAM, 'taskAssigned'));
		$this->assertApplied($this->send(self::BRAM, 'task', 'upsert', $taskId, self::T + 40, ['assigneeId' => self::CARL]));
		$this->assertSame(1, $this->notificationCount(self::CARL, EventService::ASSIGNED));
		$this->assertApplied($this->send(self::BRAM, 'task', 'upsert', $taskId, self::T + 50, ['completedAt' => Timestamp::toIso(self::T + 50)]));
		$this->assertSame(0, $this->notificationCount(self::CARL, EventService::ASSIGNED));
	}

	public function testWhoeverIsGivenAListHearsOfIt(): void {
		$listId = $this->makeList(self::ANNA);
		$this->shares->addMember(self::ANNA, $listId, 'user', self::BRAM);
		$shared = $this->eventsOf(self::BRAM, 'listShared');
		$this->assertCount(1, $shared);
		$this->assertSame(self::ANNA, $shared[0]['actorId']);
		$notification = $this->notifier->prepare($this->stored(self::BRAM, 'list', $listId, EventService::SHARED, ['actor' => self::ANNA]), 'en');
		$this->assertSame(self::ANNA . ' shared Groceries with you', $notification->getParsedSubject());
		$this->assertStringEndsWith("/apps/minnodo/lists/$listId?from=notification", $notification->getLink());

		// Through a group: Carl gets it, Bram has the list already. Anna hears of no one.
		$this->shares->addMember(self::ANNA, $listId, 'group', self::GROUP);
		$this->assertCount(1, $this->eventsOf(self::BRAM));
		$this->assertCount(1, $this->eventsOf(self::CARL, 'listShared'));
		$this->assertSame([], $this->syncAs(self::ANNA)['events']);

		// Opening the list from the notification withdraws it.
		$this->listController(self::CARL)->withdrawNotifications($listId);
		$this->assertSame(0, $this->notificationCount(self::CARL, EventService::SHARED));
	}

	public function testJoiningByTheLinkTellsTheOthers(): void {
		$listId = $this->makeList(self::ANNA, 'Holiday');
		$this->share($listId, self::CARL);
		$link = $this->shares->enableInvite(self::ANNA, $listId);
		$this->shares->join(self::BRAM, $link['token']);
		$this->shares->join(self::BRAM, $link['token']);

		$this->assertSame([], $this->eventsOf(self::BRAM));
		foreach ([self::ANNA, self::CARL] as $userId) {
			$joined = $this->eventsOf($userId, 'memberJoined');
			$this->assertCount(1, $joined);
			$this->assertSame(self::BRAM, $joined[0]['actorId']);
			$this->assertNull($joined[0]['taskId']);
		}
		$id = $this->eventsOf(self::ANNA, 'memberJoined')[0]['id'];
		$this->assertSame(self::BRAM . ' joined Holiday', $this->prepare(self::ANNA, $id, 'en')->getParsedSubject());
		$this->assertSame(self::BRAM . ' ist Holiday beigetreten', $this->prepare(self::ANNA, $id, 'de')->getParsedSubject());
	}

	public function testTheSettingsTurnActivityOff(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$this->makeTask(self::ANNA, $listId, 'Milk');
		$this->assertSame(1, $this->notificationCount(self::BRAM, EventService::ACTIVITY));

		// Without Nextcloud notifications there are events, but no notifications.
		$this->assertApplied($this->send(self::BRAM, 'setting', 'upsert', 'nextcloudNotifications', self::T + 10, ['value' => false]));
		$this->assertSame(0, $this->notificationCount(self::BRAM));
		$this->makeTask(self::ANNA, $listId, 'Bread');
		$this->assertCount(2, $this->eventsOf(self::BRAM, 'taskAdded'));
		$this->assertSame(0, $this->notificationCount(self::BRAM));

		// Without Shared list activity there are no events either.
		$this->assertApplied($this->send(self::BRAM, 'setting', 'upsert', 'nextcloudNotifications', self::T + 20, ['value' => true]));
		$this->assertApplied($this->send(self::BRAM, 'setting', 'upsert', 'sharedListActivity', self::T + 20, ['value' => false]));
		$taskId = $this->makeTask(self::ANNA, $listId, 'Eggs');
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 30, ['assigneeId' => self::BRAM]));
		$this->assertSame(['listShared', 'taskAdded', 'taskAdded'], array_column($this->eventsOf(self::BRAM), 'type'));
		$this->assertSame(0, $this->notificationCount(self::BRAM));
		$milk = $this->eventsOf(self::BRAM, 'taskAdded')[0]['id'];
		$this->assertDropped(fn () => $this->prepare(self::BRAM, $milk, 'en'));
	}

	public function testLosingTheListOrItsDeletionWithdrawsTheNotifications(): void {
		$listId = $this->makeList(self::ANNA);
		$bram = $this->share($listId, self::BRAM);
		$this->share($listId, self::CARL);
		$this->makeTask(self::ANNA, $listId, 'Milk', ['assigneeId' => self::BRAM]);
		// Shared with him, the task added, and assigned to him.
		$this->assertSame(3, $this->notificationCount(self::BRAM));

		$this->shares->removeMember(self::ANNA, $listId, $bram);
		$this->assertSame(0, $this->notificationCount(self::BRAM));
		$this->assertDropped(fn () => $this->prepare(self::BRAM, $this->eventsOf(self::BRAM, 'taskAdded')[0]['id'], 'en'));

		$this->assertSame(2, $this->notificationCount(self::CARL));
		$this->assertApplied($this->send(self::ANNA, 'list', 'delete', $listId, self::T + 10));
		$this->assertSame(0, $this->notificationCount(self::CARL));
	}

	public function testOldEventsAreCleanedUp(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$this->makeTask(self::ANNA, $listId);
		$this->ageEvents(self::BRAM, 31 * 86_400_000);
		$this->makeTask(self::ANNA, $listId, 'Bread');

		$now = Timestamp::now(Server::get(ITimeFactory::class));
		$this->assertGreaterThanOrEqual(2, Server::get(EventStore::class)->deleteBefore($now - 30 * 86_400_000));
		$this->assertSame(['Bread'], array_column($this->eventsOf(self::BRAM), 'taskTitle'));
	}

	/**
	 * The user's events in their sync, of one type or of all.
	 *
	 * @return list<array{id: string, type: string, listId: string, taskId: ?string, taskTitle: ?string, actorId: string, createdAt: string, seq: int}>
	 */
	private function eventsOf(string $userId, ?string $type = null): array {
		$events = $this->syncAs($userId)['events'];
		return array_values(array_filter($events, fn (array $event): bool => $type === null || $event['type'] === $type));
	}

	/**
	 * How many Nextcloud notifications of Minnodo the user has, of one subject or of all.
	 */
	private function notificationCount(string $userId, ?string $subject = null): int {
		$filter = $this->notifications->createNotification()->setApp('minnodo')->setUser($userId);
		if ($subject !== null) {
			$filter->setSubject($subject);
		}
		return $this->notifications->getCount($filter);
	}

	/**
	 * The combined notification of activity whose first event this is, as the Notifier shows it.
	 */
	private function prepare(string $userId, string $firstEventId, string $language): INotification {
		return $this->notifier->prepare($this->stored($userId, 'activity', $firstEventId, EventService::ACTIVITY, []), $language);
	}

	/**
	 * A notification as Nextcloud stores it.
	 *
	 * @param array<string, string> $parameters
	 */
	private function stored(string $userId, string $objectType, string $objectId, string $subject, array $parameters): INotification {
		return $this->notifications->createNotification()
			->setApp('minnodo')
			->setUser($userId)
			->setObject($objectType, $objectId)
			->setSubject($subject, $parameters)
			->setDateTime(new \DateTime());
	}

	/**
	 * Moves the user's events back in time.
	 */
	private function ageEvents(string $userId, int $millis): void {
		$qb = Server::get(IDBConnection::class)->getQueryBuilder();
		$qb->update(EventStore::TABLE)
			->set('created_at', $qb->func()->subtract('created_at', $qb->createNamedParameter($millis, IQueryBuilder::PARAM_INT)))
			->where($qb->expr()->eq('user_id', $qb->createNamedParameter($userId)));
		$qb->executeStatement();
	}

	private function listController(string $userId): ListController {
		return new ListController(Server::get(IRequest::class), Server::get(EventService::class), $userId);
	}

	private function taskController(string $userId): TaskController {
		return new TaskController(
			Server::get(IRequest::class),
			Server::get(TaskService::class),
			Server::get(ReminderService::class),
			Server::get(EventService::class),
			$userId,
		);
	}

	private function assertDropped(callable $call): void {
		try {
			$call();
			$this->fail('The notification was shown');
		} catch (AlreadyProcessedException) {
			$this->addToAssertionCount(1);
		}
	}
}
