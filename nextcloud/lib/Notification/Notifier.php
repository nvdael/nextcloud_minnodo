<?php

declare(strict_types=1);

namespace OCA\Minnodo\Notification;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Service\EventService;
use OCA\Minnodo\Service\ReminderService;
use OCP\IL10N;
use OCP\IURLGenerator;
use OCP\IUserManager;
use OCP\L10N\IFactory;
use OCP\Notification\AlreadyProcessedException;
use OCP\Notification\IAction;
use OCP\Notification\INotification;
use OCP\Notification\INotifier;
use OCP\Notification\UnknownNotificationException;

/**
 * Shows Minnodo's Nextcloud notifications in the recipient's language (docs/nextcloud-app.md#notifications):
 *
 * - a reminder: "Reminder: Milk" with the name of the list, a link that opens the task, and the
 *   button Mark as completed;
 * - activity in a shared list: "Anna added “Milk” to Groceries", or combined, "Anna added 3 tasks
 *   to Groceries" with their titles below, and a link that opens the list;
 * - a task assigned to the recipient, with a link that opens the task;
 * - a list shared with the recipient, with a link that opens the list.
 *
 * A notification that no longer applies is dropped: Nextcloud then removes it.
 */
final class Notifier implements INotifier {
	public function __construct(
		private readonly IFactory $l10n,
		private readonly IURLGenerator $urls,
		private readonly IUserManager $users,
		private readonly RowStore $rows,
		private readonly ReminderService $reminders,
		private readonly EventService $events,
	) {
	}

	#[\Override]
	public function getID(): string {
		return Application::APP_ID;
	}

	#[\Override]
	public function getName(): string {
		return 'Minnodo';
	}

	#[\Override]
	public function prepare(INotification $notification, string $languageCode): INotification {
		if ($notification->getApp() !== Application::APP_ID) {
			throw new UnknownNotificationException();
		}
		$l = $this->l10n->get(Application::APP_ID, $languageCode);
		switch ($notification->getSubject()) {
			case ReminderService::SUBJECT:
				$this->prepareReminder($notification, $l);
				break;
			case EventService::ACTIVITY:
				$this->prepareActivity($notification, $l);
				break;
			case EventService::ASSIGNED:
				$this->prepareAssigned($notification, $l);
				break;
			case EventService::SHARED:
				$this->prepareShared($notification, $l);
				break;
			default:
				throw new UnknownNotificationException();
		}
		$notification->setIcon($this->urls->getAbsoluteURL($this->urls->imagePath(Application::APP_ID, 'app-dark.svg')));
		return $notification;
	}

	/**
	 * @throws AlreadyProcessedException
	 */
	private function prepareReminder(INotification $notification, IL10N $l): void {
		$taskId = $notification->getObjectId();
		$userId = $notification->getUser();
		$task = $this->rows->find(Tables::tasks(), $taskId);
		if ($task === null || !$this->reminders->applies($taskId, $userId)) {
			throw new AlreadyProcessedException();
		}
		// The user changed the reminder after the notification was posted.
		$reminderAt = $this->rows->find(Tables::taskPrefs(), $taskId, $userId)?->nullableInt('reminderAt');
		if ($reminderAt === null || intdiv($reminderAt, 1000) !== $notification->getDateTime()->getTimestamp()) {
			throw new AlreadyProcessedException();
		}

		$listId = $task->string('listId');
		self::setSubject($notification, $l->t('Reminder: {task}'), [
			'task' => self::highlight($taskId, $task->string('title')),
		]);
		$notification
			->setParsedMessage($this->listName($listId, $l))
			->setLink($this->taskLink($listId, $taskId));

		$complete = $notification->createAction();
		$complete->setLabel('complete')
			->setParsedLabel($l->t('Mark as completed'))
			->setLink($this->urls->linkToOCSRouteAbsolute('minnodo.task.complete', ['taskId' => $taskId]), IAction::TYPE_POST)
			->setPrimary(true);
		$notification->addParsedAction($complete);
	}

	/**
	 * @throws AlreadyProcessedException
	 */
	private function prepareActivity(INotification $notification, IL10N $l): void {
		$events = $this->events->activityToShow($notification->getUser(), $notification->getObjectId());
		if ($events === null) {
			throw new AlreadyProcessedException();
		}
		$first = $events[0];
		$listId = $first['listId'];
		$parameters = [
			'actor' => $this->user($first['actorId'], $l),
			'list' => self::highlight($listId, $this->listName($listId, $l)),
		];
		$count = count($events);
		$types = array_values(array_unique(array_column($events, 'type')));
		if ($count === 1) {
			$parameters['task'] = self::highlight($first['taskId'] ?? $listId, $first['taskTitle'] ?? '');
			$subject = match ($first['type']) {
				'taskAdded' => $l->t('{actor} added “{task}” to {list}'),
				'taskCompleted' => $l->t('{actor} completed “{task}” in {list}'),
				'taskUncompleted' => $l->t('{actor} marked “{task}” as not completed in {list}'),
				'taskDeleted' => $l->t('{actor} deleted “{task}” from {list}'),
				default => $l->t('{actor} joined {list}'),
			};
		} else {
			$subject = match (count($types) === 1 ? $types[0] : 'mixed') {
				'taskAdded' => $l->n('{actor} added %n task to {list}', '{actor} added %n tasks to {list}', $count),
				'taskCompleted' => $l->n('{actor} completed %n task in {list}', '{actor} completed %n tasks in {list}', $count),
				'taskUncompleted' => $l->n('{actor} marked %n task as not completed in {list}', '{actor} marked %n tasks as not completed in {list}', $count),
				'taskDeleted' => $l->n('{actor} deleted %n task from {list}', '{actor} deleted %n tasks from {list}', $count),
				default => $l->n('{actor} made %n change in {list}', '{actor} made %n changes in {list}', $count),
			};
			$titles = array_values(array_unique(array_filter(array_column($events, 'taskTitle'), 'is_string')));
			if ($titles !== []) {
				$notification->setParsedMessage(implode(', ', $titles));
			}
		}
		self::setSubject($notification, $subject, $parameters);
		$notification->setLink($this->listLink($listId));
	}

	/**
	 * @throws AlreadyProcessedException
	 */
	private function prepareAssigned(INotification $notification, IL10N $l): void {
		$taskId = $notification->getObjectId();
		$task = $this->rows->find(Tables::tasks(), $taskId);
		if ($task === null || !$this->events->assignedApplies($taskId, $notification->getUser())) {
			throw new AlreadyProcessedException();
		}
		$listId = $task->string('listId');
		self::setSubject($notification, $l->t('{actor} assigned “{task}” to you'), [
			'actor' => $this->user(self::actor($notification), $l),
			'task' => self::highlight($taskId, $task->string('title')),
		]);
		$notification
			->setParsedMessage($this->listName($listId, $l))
			->setLink($this->taskLink($listId, $taskId));
	}

	/**
	 * @throws AlreadyProcessedException
	 */
	private function prepareShared(INotification $notification, IL10N $l): void {
		$listId = $notification->getObjectId();
		if (!$this->events->sharedApplies($listId, $notification->getUser())) {
			throw new AlreadyProcessedException();
		}
		self::setSubject($notification, $l->t('{actor} shared {list} with you'), [
			'actor' => $this->user(self::actor($notification), $l),
			'list' => self::highlight($listId, $this->listName($listId, $l)),
		]);
		$notification->setLink($this->listLink($listId));
	}

	/**
	 * Sets the subject with its parameters, and as plain text with their names, for push
	 * notifications and Nextcloud's apps. Nextcloud would otherwise make the plain text itself, with
	 * an @ before every user.
	 *
	 * @param array<string, array{type: string, id: string, name: string}> $parameters
	 */
	private static function setSubject(INotification $notification, string $subject, array $parameters): void {
		$names = [];
		foreach ($parameters as $key => $parameter) {
			$names['{' . $key . '}'] = $parameter['name'];
		}
		$notification
			->setParsedSubject(strtr($subject, $names))
			->setRichSubject($subject, $parameters);
	}

	/**
	 * A list's name as the user sees it: the default list is Tasks in their language.
	 */
	private function listName(string $listId, IL10N $l): string {
		$list = $this->rows->find(Tables::lists(), $listId);
		return $list === null || $list->bool('isDefault') ? $l->t('Tasks') : $list->string('name');
	}

	// The web client withdraws a notification when it opens the list or the task from it.
	private function listLink(string $listId): string {
		return $this->urls->getAbsoluteURL($this->urls->linkToRoute('minnodo.page.index') . "lists/$listId?from=notification");
	}

	private function taskLink(string $listId, string $taskId): string {
		return $this->urls->getAbsoluteURL($this->urls->linkToRoute('minnodo.page.index') . "lists/$listId/tasks/$taskId?from=notification");
	}

	/**
	 * A user as a rich parameter, with their avatar; one that no longer exists as plain text.
	 *
	 * @return array{type: string, id: string, name: string}
	 */
	private function user(string $userId, IL10N $l): array {
		$name = $this->users->getDisplayName($userId);
		return $name === null
			? self::highlight($userId, $l->t('Deleted user'))
			: ['type' => 'user', 'id' => $userId, 'name' => $name];
	}

	/**
	 * @return array{type: string, id: string, name: string}
	 */
	private static function highlight(string $id, string $name): array {
		return ['type' => 'highlight', 'id' => $id, 'name' => $name];
	}

	private static function actor(INotification $notification): string {
		$parameters = $notification->getSubjectParameters();
		return isset($parameters['actor']) && is_string($parameters['actor']) ? $parameters['actor'] : '';
	}
}
