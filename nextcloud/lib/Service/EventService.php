<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\EventStore;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Sync\Uuid;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\Notification\IManager;
use OCP\Notification\INotification;
use Psr\Log\LoggerInterface;

/**
 * Activity in shared lists (docs/spec.md#activity-in-shared-lists). For a change by one member it
 * writes an event for each other member who has Shared list activity on, and posts it as a
 * Nextcloud notification when they also have Also via Nextcloud notifications on. Activity of one
 * person in one list within ten minutes is one notification, as long as the recipient did not open
 * or dismiss it: the events share its object ID. Assigning a task and sharing a list notify only
 * the assignee and the new member. The notifications are withdrawn when they no longer apply
 * (docs/nextcloud-app.md#notifications).
 *
 * @psalm-import-type EventType from EventStore
 */
final class EventService {
	/** The subject of combined activity in a list; its object is the first event of it. */
	public const ACTIVITY = 'activity';
	/** The subject of a task assigned to the recipient; its object is the task. */
	public const ASSIGNED = 'assigned';
	/** The subject of a list shared with the recipient; its object is the list. */
	public const SHARED = 'shared';
	/** The setting without which a user gets no events. */
	public const ACTIVITY_SETTING = 'sharedListActivity';
	/** The settings that turn the Nextcloud notifications of activity off (docs/spec.md#your-settings). */
	public const SETTINGS = ['sharedListActivity', 'nextcloudNotifications'];
	/** Activity of one person in one list within this many milliseconds is one notification. */
	public const COMBINE_WITHIN = 600_000;
	/** The events that are combined. */
	private const COMBINED = ['memberJoined', 'taskAdded', 'taskCompleted', 'taskUncompleted', 'taskDeleted'];

	public function __construct(
		private readonly EventStore $events,
		private readonly AccessStore $access,
		private readonly RowStore $rows,
		private readonly ChangeCounter $counter,
		private readonly UserSettings $settings,
		private readonly IManager $notifications,
		private readonly ITimeFactory $time,
		private readonly LoggerInterface $logger,
	) {
	}

	public function taskAdded(string $actorId, string $listId, string $taskId, string $title): void {
		$this->activity('taskAdded', $actorId, $listId, $taskId, $title);
	}

	public function taskCompleted(string $actorId, string $listId, string $taskId, string $title): void {
		$this->activity('taskCompleted', $actorId, $listId, $taskId, $title);
	}

	public function taskUncompleted(string $actorId, string $listId, string $taskId, string $title): void {
		$this->activity('taskUncompleted', $actorId, $listId, $taskId, $title);
	}

	public function taskDeleted(string $actorId, string $listId, string $taskId, string $title): void {
		$this->activity('taskDeleted', $actorId, $listId, $taskId, $title);
	}

	/**
	 * Someone joined a list by its invite link: the other members hear of it.
	 */
	public function memberJoined(string $actorId, string $listId): void {
		$this->activity('memberJoined', $actorId, $listId, null, null);
	}

	/**
	 * A task was assigned to someone other than the one who assigned it.
	 */
	public function taskAssigned(string $actorId, string $listId, string $taskId, string $title, string $assigneeId): void {
		if ($assigneeId === $actorId || !$this->settings->allOn($assigneeId, [self::ACTIVITY_SETTING])) {
			return;
		}
		$this->record($assigneeId, 'taskAssigned', $listId, $taskId, $title, $actorId, null);
		$this->post($assigneeId, 'task', $taskId, self::ASSIGNED, ['actor' => $actorId]);
	}

	/**
	 * Someone was given access to a list by someone else: as a user, or through a group.
	 */
	public function listShared(string $actorId, string $listId, string $userId): void {
		if ($userId === $actorId || !$this->settings->allOn($userId, [self::ACTIVITY_SETTING])) {
			return;
		}
		$this->record($userId, 'listShared', $listId, null, null, $actorId, null);
		$this->post($userId, 'list', $listId, self::SHARED, ['actor' => $actorId]);
	}

	/**
	 * The events of a combined notification, the earliest first, while the user may still see
	 * them: they have the list and the settings are on. Null when the notification no longer
	 * applies.
	 *
	 * @return ?non-empty-list<array{type: EventType, listId: string, taskId: ?string, taskTitle: ?string, actorId: string, createdAt: int}>
	 */
	public function activityToShow(string $userId, string $notification): ?array {
		$events = $this->events->ofNotification($userId, $notification);
		if ($events === [] || !$this->hasList($events[0]['listId'], $userId)) {
			return null;
		}
		return $this->settings->allOn($userId, self::SETTINGS) ? $events : null;
	}

	/**
	 * Whether the notification that a task was assigned to the user still applies: the task is
	 * open and still theirs, and the settings are on.
	 */
	public function assignedApplies(string $taskId, string $userId): bool {
		$task = $this->rows->find(Tables::tasks(), $taskId);
		if ($task === null || $task->isDeleted() || $task->nullableInt('completedAt') !== null || $task->nullableString('assigneeId') !== $userId) {
			return false;
		}
		return $this->hasList($task->string('listId'), $userId) && $this->settings->allOn($userId, self::SETTINGS);
	}

	/**
	 * Whether the notification that a list was shared with the user still applies.
	 */
	public function sharedApplies(string $listId, string $userId): bool {
		return $this->hasList($listId, $userId) && $this->settings->allOn($userId, self::SETTINGS);
	}

	/**
	 * Withdraws the notifications about a list: the activity in it and its sharing, of one user,
	 * or of everyone when the list is deleted.
	 */
	public function withdrawList(string $listId, ?string $userId): void {
		foreach ($this->events->notificationsInList($listId, $userId) as $posted) {
			$this->notifications->markProcessed($this->filter($posted['userId'], 'activity', $posted['notification'], self::ACTIVITY));
		}
		$this->notifications->markProcessed($this->filter($userId, 'list', $listId, self::SHARED));
	}

	/**
	 * Withdraws the notification that a task was assigned, of everyone: the task was completed or
	 * deleted.
	 */
	public function withdrawTask(string $taskId): void {
		$this->notifications->markProcessed($this->filter(null, 'task', $taskId, self::ASSIGNED));
	}

	/**
	 * Withdraws the notification that a task was assigned to a user: it no longer is, or they
	 * opened it.
	 */
	public function withdrawAssigned(string $taskId, string $userId): void {
		$this->notifications->markProcessed($this->filter($userId, 'task', $taskId, self::ASSIGNED));
	}

	/**
	 * Withdraws all of a user's notifications of activity: they turned them off.
	 */
	public function withdrawUser(string $userId): void {
		foreach ([self::ACTIVITY, self::ASSIGNED, self::SHARED] as $subject) {
			$this->notifications->markProcessed($this->filter($userId, null, null, $subject));
		}
	}

	/**
	 * Writes an event for each member of the list but the one who acted, and adds it to their
	 * notification of that person's recent activity there, or starts a new one.
	 *
	 * @param EventType $type
	 */
	private function activity(string $type, string $actorId, string $listId, ?string $taskId, ?string $title): void {
		$since = $this->now() - self::COMBINE_WITHIN;
		foreach ($this->access->usersOfList($listId) as $user) {
			$userId = $user['userId'];
			if ($userId === $actorId || !$this->settings->allOn($userId, [self::ACTIVITY_SETTING])) {
				continue;
			}
			$latest = $this->events->latestNotification($userId, $listId, $actorId, $since, self::COMBINED);
			$notification = $latest !== null && $this->isPosted($userId, 'activity', $latest, self::ACTIVITY) ? $latest : null;
			$id = $this->record($userId, $type, $listId, $taskId, $title, $actorId, $notification);
			$this->post($userId, 'activity', $notification ?? $id, self::ACTIVITY, []);
		}
	}

	/**
	 * Writes one event. An event of activity is its own notification unless it joins another.
	 *
	 * @param EventType $type
	 * @return string the event's ID
	 */
	private function record(string $userId, string $type, string $listId, ?string $taskId, ?string $title, string $actorId, ?string $notification): string {
		$now = $this->now();
		$id = Uuid::v7($now);
		$combined = in_array($type, self::COMBINED, true) ? ($notification ?? $id) : null;
		$this->events->insert($id, $userId, $type, $listId, $taskId, $title, $actorId, $now, $combined, $this->counter->next());
		return $id;
	}

	/**
	 * Posts a Nextcloud notification, in place of the one with the same object, when the user has
	 * the notifications on.
	 *
	 * @param array<string, string> $parameters
	 */
	private function post(string $userId, string $objectType, string $objectId, string $subject, array $parameters): void {
		if (!$this->settings->allOn($userId, self::SETTINGS)) {
			return;
		}
		$this->notifications->markProcessed($this->filter($userId, $objectType, $objectId, $subject));
		$notification = $this->filter($userId, $objectType, $objectId, $subject)
			->setSubject($subject, $parameters)
			->setDateTime($this->time->getDateTime());
		try {
			$this->notifications->notify($notification);
		} catch (\InvalidArgumentException $e) {
			$this->logger->error('A notification of activity could not be posted', ['exception' => $e, 'app' => Application::APP_ID]);
		}
	}

	/**
	 * Whether the user still has a notification: they did not open or dismiss it.
	 */
	private function isPosted(string $userId, string $objectType, string $objectId, string $subject): bool {
		return $this->notifications->getCount($this->filter($userId, $objectType, $objectId, $subject)) > 0;
	}

	/**
	 * A notification, or with null for the user or the object a filter for those of every user
	 * or object.
	 */
	private function filter(?string $userId, ?string $objectType, ?string $objectId, string $subject): INotification {
		$notification = $this->notifications->createNotification()
			->setApp(Application::APP_ID)
			->setSubject($subject);
		if ($userId !== null) {
			$notification->setUser($userId);
		}
		if ($objectType !== null && $objectId !== null) {
			$notification->setObject($objectType, $objectId);
		}
		return $notification;
	}

	private function hasList(string $listId, string $userId): bool {
		$list = $this->rows->find(Tables::lists(), $listId);
		return $list !== null && !$list->isDeleted() && $this->access->role($listId, $userId) !== null;
	}

	private function now(): int {
		return Timestamp::now($this->time);
	}
}
