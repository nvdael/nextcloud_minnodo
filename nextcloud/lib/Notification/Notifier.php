<?php

declare(strict_types=1);

namespace OCA\Minnodo\Notification;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Service\ReminderService;
use OCP\IURLGenerator;
use OCP\L10N\IFactory;
use OCP\Notification\AlreadyProcessedException;
use OCP\Notification\IAction;
use OCP\Notification\INotification;
use OCP\Notification\INotifier;
use OCP\Notification\UnknownNotificationException;

/**
 * Shows Minnodo's Nextcloud notifications in the recipient's language (docs/nextcloud-app.md#notifications).
 * So far reminders: "Reminder: Milk" with the name of the list, a link that opens the task, and the
 * button Mark as completed. A notification that no longer applies is dropped: Nextcloud then
 * removes it.
 */
final class Notifier implements INotifier {
	public function __construct(
		private readonly IFactory $l10n,
		private readonly IURLGenerator $urls,
		private readonly RowStore $rows,
		private readonly ReminderService $reminders,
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
		if ($notification->getApp() !== Application::APP_ID || $notification->getSubject() !== ReminderService::SUBJECT) {
			throw new UnknownNotificationException();
		}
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

		$l = $this->l10n->get(Application::APP_ID, $languageCode);
		$listId = $task->string('listId');
		$list = $this->rows->find(Tables::lists(), $listId);
		$notification
			->setRichSubject($l->t('Reminder: {task}'), [
				'task' => ['type' => 'highlight', 'id' => $taskId, 'name' => $task->string('title')],
			])
			->setParsedMessage($list === null || $list->bool('isDefault') ? $l->t('Tasks') : $list->string('name'))
			// The web client withdraws the notification when it opens the task from it.
			->setLink($this->urls->getAbsoluteURL($this->urls->linkToRoute('minnodo.page.index') . "lists/$listId/tasks/$taskId?from=notification"))
			->setIcon($this->urls->getAbsoluteURL($this->urls->imagePath(Application::APP_ID, 'app-dark.svg')));

		$complete = $notification->createAction();
		$complete->setLabel('complete')
			->setParsedLabel($l->t('Mark as completed'))
			->setLink($this->urls->linkToOCSRouteAbsolute('minnodo.task.complete', ['taskId' => $taskId]), IAction::TYPE_POST)
			->setPrimary(true);
		$notification->addParsedAction($complete);
		return $notification;
	}
}
