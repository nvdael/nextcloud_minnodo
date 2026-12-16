<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ReminderStore;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Settings;
use OCA\Minnodo\Db\Tables;
use OCP\Notification\IManager;
use OCP\Notification\INotification;
use Psr\Log\LoggerInterface;

/**
 * Posts reminders as Nextcloud notifications, and withdraws them when they no longer apply
 * (docs/nextcloud-app.md#notifications). A notification is withdrawn on all of its user's
 * devices: when the task is completed or deleted, when the user changes or removes the reminder,
 * opens the task from the notification, loses access to the list, or turns the notifications off.
 * The Notifier also drops a notification that no longer applies when it is shown.
 */
final class ReminderService {
	/** The subject of a reminder's notification. */
	public const SUBJECT = 'reminder';
	/** A reminder older than this when the server gets to it gives no notification (docs/spec.md#reminders). */
	public const MAX_AGE = 86_400_000;
	/** The settings that turn reminders off (docs/spec.md#your-settings). */
	public const SETTINGS = ['remindersEnabled', 'nextcloudNotifications'];
	private const BATCH = 500;

	public function __construct(
		private readonly ReminderStore $reminders,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly IManager $notifications,
		private readonly LoggerInterface $logger,
	) {
	}

	/**
	 * Posts a notification for every reminder that came due and that the server has not dealt
	 * with yet, and records that it dealt with each, also those it skips: on a completed or deleted
	 * task, in a list the user no longer has, or with the user's notifications turned off.
	 *
	 * @param int $now the current time, in milliseconds since 1970
	 * @return int how many notifications it posted
	 */
	public function postDue(int $now): int {
		$posted = 0;
		do {
			$due = $this->reminders->due($now - self::MAX_AGE, $now, self::BATCH);
			foreach ($due as $reminder) {
				if ($this->applies($reminder['taskId'], $reminder['userId'])) {
					$posted += $this->notify($reminder['taskId'], $reminder['userId'], $reminder['reminderAt']) ? 1 : 0;
				}
				$this->reminders->markHandled($reminder['taskId'], $reminder['userId'], $now);
			}
		} while (count($due) === self::BATCH);
		return $posted;
	}

	/**
	 * A user changed or removed their reminder on a task: the server deals with it anew.
	 */
	public function reminderChanged(string $taskId, string $userId): void {
		$this->reminders->reset($taskId, $userId);
		$this->withdraw($taskId, $userId);
	}

	/**
	 * Withdraws everyone's reminder on a task, which was completed or deleted.
	 */
	public function withdrawTask(string $taskId): void {
		$this->markProcessed(null, $taskId);
	}

	/**
	 * Withdraws a user's reminder on a task.
	 */
	public function withdraw(string $taskId, string $userId): void {
		$this->markProcessed($userId, $taskId);
	}

	/**
	 * Withdraws a user's reminders on the tasks of a list they lost.
	 */
	public function withdrawList(string $listId, string $userId): void {
		foreach ($this->reminders->handledInList($listId, $userId) as $taskId) {
			$this->withdraw($taskId, $userId);
		}
	}

	/**
	 * Withdraws the reminders on a task of those who do not have the list it moved to.
	 */
	public function withdrawWithoutAccess(string $taskId, string $listId): void {
		foreach ($this->reminders->handledUsers($taskId) as $userId) {
			if ($this->access->role($listId, $userId) === null) {
				$this->withdraw($taskId, $userId);
			}
		}
	}

	/**
	 * Withdraws all reminders of a user, who turned them off.
	 */
	public function withdrawUser(string $userId): void {
		$this->markProcessed($userId, null);
	}

	/**
	 * Whether a reminder still applies: its task is open, the user has its list and wants reminders
	 * as Nextcloud notifications.
	 */
	public function applies(string $taskId, string $userId): bool {
		$task = $this->rows->find(Tables::tasks(), $taskId);
		if ($task === null || $task->isDeleted() || $task->nullableInt('completedAt') !== null) {
			return false;
		}
		if ($this->access->role($task->string('listId'), $userId) === null) {
			return false;
		}
		foreach (self::SETTINGS as $key) {
			if (!$this->isOn($userId, $key)) {
				return false;
			}
		}
		return true;
	}

	private function notify(string $taskId, string $userId, int $reminderAt): bool {
		$notification = $this->notification($userId, $taskId)
			->setDateTime((new \DateTime())->setTimestamp(intdiv($reminderAt, 1000)));
		try {
			$this->notifications->notify($notification);
			return true;
		} catch (\InvalidArgumentException $e) {
			$this->logger->error('A reminder could not be posted', ['exception' => $e, 'app' => Application::APP_ID]);
			return false;
		}
	}

	private function markProcessed(?string $userId, ?string $taskId): void {
		$this->notifications->markProcessed($this->notification($userId, $taskId));
	}

	/**
	 * A reminder's notification, or with null for the user or the task a filter for those of
	 * every user or task.
	 */
	private function notification(?string $userId, ?string $taskId): INotification {
		$notification = $this->notifications->createNotification()
			->setApp(Application::APP_ID)
			->setSubject(self::SUBJECT);
		if ($userId !== null) {
			$notification->setUser($userId);
		}
		if ($taskId !== null) {
			$notification->setObject('task', $taskId);
		}
		return $notification;
	}

	/**
	 * Whether one of the user's settings that are switches is on.
	 */
	private function isOn(string $userId, string $key): bool {
		$row = $this->rows->find(Tables::settings(), $key, $userId);
		return $row === null ? (Settings::DEFAULTS[$key] ?? false) === true : Settings::fromJson($key, $row->string('value')) === true;
	}
}
