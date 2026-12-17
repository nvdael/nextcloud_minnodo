<?php

declare(strict_types=1);

namespace OCA\Minnodo\Dashboard;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Service\ListName;
use OCA\Minnodo\Service\MyDayService;
use OCP\Dashboard\IAPIWidgetV2;
use OCP\Dashboard\IButtonWidget;
use OCP\Dashboard\IIconWidget;
use OCP\Dashboard\IReloadableWidget;
use OCP\Dashboard\Model\WidgetButton;
use OCP\Dashboard\Model\WidgetItem;
use OCP\Dashboard\Model\WidgetItems;
use OCP\IL10N;
use OCP\IURLGenerator;

/**
 * The user's My Day on Nextcloud's dashboard (docs/nextcloud-app.md#dashboard-widget). Nextcloud
 * shows it itself from the items, on the web and in its mobile apps, and reloads it every minute.
 */
final class MyDayWidget implements IAPIWidgetV2, IReloadableWidget, IButtonWidget, IIconWidget {
	public function __construct(
		private readonly IL10N $l,
		private readonly IURLGenerator $urls,
		private readonly MyDayService $myDay,
		private readonly RowStore $rows,
	) {
	}

	#[\Override]
	public function getId(): string {
		return 'minnodo-my-day';
	}

	#[\Override]
	public function getTitle(): string {
		return $this->l->t('My Day');
	}

	#[\Override]
	public function getOrder(): int {
		return 20;
	}

	#[\Override]
	public function getIconClass(): string {
		return '';
	}

	#[\Override]
	public function getIconUrl(): string {
		return $this->image('app-dark.svg');
	}

	#[\Override]
	public function getUrl(): ?string {
		return $this->urls->linkToRouteAbsolute('minnodo.page.index');
	}

	#[\Override]
	public function load(): void {
	}

	#[\Override]
	public function getItemsV2(string $userId, ?string $since = null, int $limit = 7): WidgetItems {
		$tasks = array_slice($this->myDay->openTasks($userId), 0, max(0, $limit));
		$lists = [];
		foreach (array_unique(array_map(static fn (Row $task): string => $task->string('listId'), $tasks)) as $listId) {
			$lists[$listId] = ListName::of($this->rows->find(Tables::lists(), $listId), $this->l);
		}
		$items = array_map(fn (Row $task): WidgetItem => new WidgetItem(
			$task->string('title'),
			$lists[$task->string('listId')],
			$this->taskLink($task),
			$this->image('task.svg'),
			$task->id,
			$task->bool('important') ? $this->image('important.svg') : '',
		), $tasks);
		return new WidgetItems($items, $this->l->t('Focus on your day'));
	}

	#[\Override]
	public function getWidgetButtons(string $userId): array {
		return [
			new WidgetButton(WidgetButton::TYPE_MORE, $this->urls->linkToRouteAbsolute('minnodo.page.index'), $this->l->t('Open Minnodo')),
		];
	}

	#[\Override]
	public function getReloadInterval(): int {
		return 60;
	}

	private function taskLink(Row $task): string {
		return $this->urls->getAbsoluteURL($this->urls->linkToRoute('minnodo.page.index') . 'lists/' . $task->string('listId') . '/tasks/' . $task->id);
	}

	private function image(string $file): string {
		return $this->urls->getAbsoluteURL($this->urls->imagePath(Application::APP_ID, $file));
	}
}
