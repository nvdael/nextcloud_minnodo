<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Notification\Notifier;
use OCA\Minnodo\Service\ReminderService;
use OCA\Minnodo\Service\ShareService;
use OCA\Minnodo\Service\TaskService;
use OCA\Minnodo\Sync\Rejected;
use OCA\Minnodo\Sync\Repeat;
use OCA\Minnodo\Sync\Timestamp;
use OCP\Notification\AlreadyProcessedException;
use OCP\Notification\IManager;
use OCP\Notification\INotification;
use OCP\Server;

/**
 * Reminders: the fields in the sync, their Nextcloud notifications and when those are withdrawn,
 * and completing a task from the notification's button (docs/spec.md#reminders-and-notifications).
 */
final class ReminderTest extends SyncTestCase {
	private const ZONE = 'Europe/Amsterdam';

	private ReminderService $reminders;
	private IManager $notifications;

	protected function setUp(): void {
		parent::setUp();
		$this->reminders = Server::get(ReminderService::class);
		$this->notifications = Server::get(IManager::class);
	}

	public function testTheReminderComesBackInTheSync(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$this->remind(self::ANNA, $taskId, self::T);

		$pref = $this->syncAs(self::ANNA)['taskPrefs'][0];
		$this->assertSame(Timestamp::toIso(self::T), $pref['reminderAt']);
		$this->assertSame(self::ZONE, $pref['reminderTimeZone']);

		$this->assertRejected('invalid', $this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 20, ['reminderTimeZone' => 'Europe/Nowhere']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 20, ['reminderAt' => 'tomorrow']));
		$this->assertApplied($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 30, ['reminderAt' => null, 'reminderTimeZone' => null]));
		$this->assertNull($this->syncAs(self::ANNA)['taskPrefs'][0]['reminderAt']);
	}

	public function testADueReminderIsPostedOnce(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$this->remind(self::ANNA, $taskId, self::T + 60_000);

		$this->assertSame(0, $this->reminders->postDue(self::T));
		$this->assertSame(1, $this->reminders->postDue(self::T + 60_000));
		$this->assertSame(1, $this->notificationCount(self::ANNA, $taskId));
		$this->assertSame(0, $this->reminders->postDue(self::T + 120_000));
		$this->assertSame(1, $this->notificationCount(self::ANNA, $taskId));
	}

	public function testRemindersThatNoLongerApplyAreNotPosted(): void {
		$listId = $this->makeList(self::ANNA);
		$completed = $this->makeTask(self::ANNA, $listId, 'Completed', ['completedAt' => Timestamp::toIso(self::T)]);
		$old = $this->makeTask(self::ANNA, $listId, 'Old');
		$this->remind(self::ANNA, $completed, self::T);
		$this->remind(self::ANNA, $old, self::T - ReminderService::MAX_AGE - 1);
		$bramsTask = $this->makeTask(self::BRAM, $this->makeList(self::BRAM));
		$this->remind(self::BRAM, $bramsTask, self::T);
		$this->assertApplied($this->send(self::BRAM, 'setting', 'upsert', 'nextcloudNotifications', self::T, ['value' => false]));

		$this->assertSame(0, $this->reminders->postDue(self::T));
		$this->assertSame(0, $this->notificationCount(self::ANNA) + $this->notificationCount(self::BRAM));
	}

	public function testAChangedReminderIsWithdrawnAndPostedAnew(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$this->remind(self::ANNA, $taskId, self::T);
		$this->reminders->postDue(self::T);

		// The same moment again changes nothing.
		$this->remind(self::ANNA, $taskId, self::T, self::T + 10);
		$this->assertSame(1, $this->notificationCount(self::ANNA, $taskId));

		$this->remind(self::ANNA, $taskId, self::T + 60_000, self::T + 20);
		$this->assertSame(0, $this->notificationCount(self::ANNA, $taskId));
		$this->assertSame(1, $this->reminders->postDue(self::T + 60_000));
		$this->assertSame(1, $this->notificationCount(self::ANNA, $taskId));
	}

	public function testCompletingOrDeletingATaskWithdrawsEveryonesReminder(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$milk = $this->makeTask(self::ANNA, $listId);
		$bread = $this->makeTask(self::ANNA, $listId, 'Bread');
		foreach ([self::ANNA, self::BRAM] as $userId) {
			$this->remind($userId, $milk, self::T);
			$this->remind($userId, $bread, self::T);
		}
		$this->assertSame(4, $this->reminders->postDue(self::T));

		$this->assertApplied($this->send(self::BRAM, 'task', 'upsert', $milk, self::T + 10, ['completedAt' => Timestamp::toIso(self::T + 10)]));
		$this->assertSame(0, $this->notificationCount(self::ANNA, $milk) + $this->notificationCount(self::BRAM, $milk));
		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $bread, self::T + 20));
		$this->assertSame(0, $this->notificationCount(self::ANNA) + $this->notificationCount(self::BRAM));
	}

	public function testLosingTheListOrMovingTheTaskAwayWithdrawsTheReminder(): void {
		$listId = $this->makeList(self::ANNA);
		$memberId = $this->share($listId, self::BRAM);
		$otherList = $this->makeList(self::ANNA, 'Mine');
		$milk = $this->makeTask(self::ANNA, $listId);
		$bread = $this->makeTask(self::ANNA, $listId, 'Bread');
		$this->remind(self::ANNA, $milk, self::T);
		$this->remind(self::BRAM, $milk, self::T);
		$this->remind(self::BRAM, $bread, self::T);
		$this->assertSame(3, $this->reminders->postDue(self::T));

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $milk, self::T + 10, ['listId' => $otherList]));
		$this->assertSame(1, $this->notificationCount(self::ANNA, $milk));
		$this->assertSame(0, $this->notificationCount(self::BRAM, $milk));

		Server::get(ShareService::class)->removeMember(self::ANNA, $listId, $memberId);
		$this->assertSame(0, $this->notificationCount(self::BRAM));
	}

	public function testTurningRemindersOffWithdrawsThem(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$this->remind(self::ANNA, $taskId, self::T);
		$this->reminders->postDue(self::T);

		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'remindersEnabled', self::T + 10, ['value' => false]));
		$this->assertSame(0, $this->notificationCount(self::ANNA));
	}

	public function testOpeningTheTaskFromTheNotificationWithdrawsIt(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$this->remind(self::ANNA, $taskId, self::T);
		$this->reminders->postDue(self::T);

		$this->reminders->withdraw($taskId, self::ANNA);
		$this->assertSame(0, $this->notificationCount(self::ANNA));
	}

	public function testTheNotificationShowsTheTaskInTheUsersLanguage(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$this->remind(self::ANNA, $taskId, self::T);
		$notifier = Server::get(Notifier::class);

		$english = $notifier->prepare($this->notification($taskId, self::T), 'en');
		$this->assertSame('Reminder: Milk', $english->getParsedSubject());
		$this->assertSame('Groceries', $english->getParsedMessage());
		$this->assertStringEndsWith("/apps/minnodo/lists/$listId/tasks/$taskId?from=notification", $english->getLink());
		$actions = $english->getParsedActions();
		$this->assertCount(1, $actions);
		$this->assertSame('Mark as completed', $actions[0]->getParsedLabel());
		$this->assertSame('POST', $actions[0]->getRequestType());
		$this->assertStringEndsWith("/ocs/v2.php/apps/minnodo/api/v1/tasks/$taskId/complete", $actions[0]->getLink());

		$dutch = $notifier->prepare($this->notification($taskId, self::T), 'nl');
		$this->assertSame('Herinnering: Milk', $dutch->getParsedSubject());
		$this->assertSame('Markeren als voltooid', $dutch->getParsedActions()[0]->getParsedLabel());
	}

	public function testANotificationThatNoLongerAppliesIsDropped(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$this->remind(self::ANNA, $taskId, self::T + 60_000);
		$notifier = Server::get(Notifier::class);

		// The reminder was changed after this notification was posted.
		$this->assertDropped(fn () => $notifier->prepare($this->notification($taskId, self::T), 'en'));
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 10, ['completedAt' => Timestamp::toIso(self::T + 10)]));
		$this->assertDropped(fn () => $notifier->prepare($this->notification($taskId, self::T + 60_000), 'en'));
	}

	public function testCompletingFromTheNotificationCreatesTheNextTask(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$taskId = $this->makeTask(self::ANNA, $listId, 'Water the plants', [
			'dueDate' => '2025-12-14',
			'repeat' => ['frequency' => 'weekly', 'interval' => 1],
			'important' => true,
			'categories' => ['Home'],
		]);
		$stepId = $this->makeStep(self::ANNA, $taskId, 'Ferns', ['done' => true]);
		$this->remind(self::ANNA, $taskId, self::T);
		$this->remind(self::BRAM, $taskId, self::T + 3_600_000);
		$this->reminders->postDue(self::T + 3_600_000);

		Server::get(TaskService::class)->complete(self::BRAM, $taskId);

		$rows = Server::get(RowStore::class);
		$task = $rows->find(Tables::tasks(), $taskId) ?? $this->fail('The task is gone');
		$this->assertNotNull($task->nullableInt('completedAt'));
		$this->assertSame(self::BRAM, $task->nullableString('completedBy'));
		$this->assertSame(0, $this->notificationCount(self::ANNA) + $this->notificationCount(self::BRAM));

		$nextId = Repeat::nextTaskId($taskId);
		$changes = $this->syncAs(self::ANNA);
		$next = $this->rowWithId($changes['tasks'], $nextId);
		$this->assertSame('2025-12-21', $next['dueDate']);
		$this->assertSame($taskId, $next['previousId']);
		$this->assertSame(['Water the plants', true, ['Home'], null], [$next['title'], $next['important'], $next['categories'], $next['completedAt']]);
		$step = $this->rowWithId($changes['steps'], Repeat::nextStepId($nextId, $stepId));
		$this->assertSame(['Ferns', false, $nextId], [$step['title'], $step['done'], $step['taskId']]);

		// Everyone's reminder moved a week, the caller's too.
		$this->assertSame(Timestamp::toIso(self::T + 7 * 86_400_000), $this->reminderOf(self::ANNA, $nextId));
		$this->assertSame(Timestamp::toIso(self::T + 3_600_000 + 7 * 86_400_000), $this->reminderOf(self::BRAM, $nextId));

		// Completing it again changes nothing.
		$cursor = $changes['cursor'];
		Server::get(TaskService::class)->complete(self::ANNA, $taskId);
		$this->assertSame([], $this->syncAs(self::ANNA, $cursor)['tasks']);
	}

	public function testCompletingFromTheNotificationNeedsTheList(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$tasks = Server::get(TaskService::class);

		$this->assertRejectedWith('forbidden', fn () => $tasks->complete(self::BRAM, $taskId));
		$this->assertRejectedWith('notFound', fn () => $tasks->complete(self::ANNA, self::newId()));
	}

	public function testTheNextTaskFromADeviceMovesTheOthersReminders(): void {
		$listId = $this->makeList(self::ANNA);
		$this->share($listId, self::BRAM);
		$taskId = $this->makeTask(self::ANNA, $listId, 'Bins', ['dueDate' => '2025-12-14', 'repeat' => ['frequency' => 'daily', 'interval' => 3]]);
		$this->remind(self::ANNA, $taskId, self::T);
		$this->remind(self::BRAM, $taskId, self::T);

		$nextId = Repeat::nextTaskId($taskId);
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $nextId, self::T + 10, [
			'listId' => $listId,
			'title' => 'Bins',
			'position' => 'a0',
			'dueDate' => '2025-12-17',
			'repeat' => ['frequency' => 'daily', 'interval' => 3],
			'previousId' => $taskId,
		]));

		// Anna's device moves her own reminder; the server moves Bram's.
		$this->assertNull($this->reminderOf(self::ANNA, $nextId));
		$this->assertSame(Timestamp::toIso(self::T + 3 * 86_400_000), $this->reminderOf(self::BRAM, $nextId));
	}

	private function remind(string $userId, string $taskId, int $at, int $clock = self::T): void {
		$result = $this->send($userId, 'taskPref', 'upsert', $taskId, $clock, ['reminderAt' => Timestamp::toIso($at), 'reminderTimeZone' => self::ZONE]);
		$this->assertContains($result['status'], ['applied', 'ignored']);
	}

	private function notificationCount(string $userId, ?string $taskId = null): int {
		// Only reminders: changes in a shared list also notify, of activity.
		$filter = $this->notifications->createNotification()->setApp('minnodo')->setUser($userId)->setSubject(ReminderService::SUBJECT);
		if ($taskId !== null) {
			$filter->setObject('task', $taskId);
		}
		return $this->notifications->getCount($filter);
	}

	/**
	 * A reminder's notification as Nextcloud stores it.
	 */
	private function notification(string $taskId, int $at): INotification {
		return $this->notifications->createNotification()
			->setApp('minnodo')
			->setUser(self::ANNA)
			->setObject('task', $taskId)
			->setSubject(ReminderService::SUBJECT)
			->setDateTime((new \DateTime())->setTimestamp(intdiv($at, 1000)));
	}

	private function reminderOf(string $userId, string $taskId): ?string {
		foreach ($this->syncAs($userId)['taskPrefs'] as $pref) {
			if ($pref['taskId'] === $taskId) {
				return $pref['reminderAt'];
			}
		}
		return null;
	}

	/**
	 * @param callable(): mixed $call
	 */
	private function assertDropped(callable $call): void {
		try {
			$call();
			$this->fail('The notification was shown');
		} catch (AlreadyProcessedException) {
			$this->addToAssertionCount(1);
		}
	}

	/**
	 * @param callable(): mixed $call
	 */
	private function assertRejectedWith(string $reason, callable $call): void {
		try {
			$call();
			$this->fail('The call was not rejected');
		} catch (Rejected $e) {
			$this->assertSame($reason, $e->reason);
		}
	}
}
