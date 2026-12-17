<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Dashboard\MyDayWidget;
use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Service\MyDayService;
use OCA\Minnodo\Service\ShareService;
use OCA\Minnodo\Service\UserSettings;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\Config\IUserConfig;
use OCP\Dashboard\Model\WidgetButton;
use OCP\Dashboard\Model\WidgetItem;
use OCP\IDateTimeZone;
use OCP\IURLGenerator;
use OCP\L10N\IFactory;
use OCP\Server;

/**
 * The dashboard widget My Day (docs/nextcloud-app.md#dashboard-widget), at 14 December 2025 12:00
 * UTC, which is already 15 December for Anna in Auckland.
 */
final class DashboardTest extends SyncTestCase {
	private const NOW = 1765713600;
	private const TODAY = '2025-12-15';
	private const YESTERDAY = '2025-12-14';

	protected function setUp(): void {
		parent::setUp();
		Server::get(IUserConfig::class)->setValueString(self::ANNA, 'core', 'timezone', 'Pacific/Auckland');
	}

	protected function tearDown(): void {
		Server::get(IUserConfig::class)->deleteUserConfig(self::ANNA, 'core', 'timezone');
		parent::tearDown();
	}

	public function testTodayIsTheDateInTheUsersTimeZone(): void {
		$this->assertSame(self::TODAY, $this->myDay()->today(self::ANNA));
		$this->assertSame(self::YESTERDAY, $this->myDay()->today(self::BRAM));
	}

	public function testItShowsTheOpenTasksInMyDayInTheirOrder(): void {
		$listId = $this->makeList(self::ANNA);
		$first = $this->inMyDay($this->makeTask(self::ANNA, $listId, 'First'), 'a1');
		$zeroth = $this->inMyDay($this->makeTask(self::ANNA, $listId, 'Zeroth'), 'a0');
		$starred = $this->inMyDay($this->makeTask(self::ANNA, $listId, 'Starred', ['important' => true]), 'a2');
		$noPlace = $this->inMyDay($this->makeTask(self::ANNA, $listId, 'No place'), null);
		$this->inMyDay($this->makeTask(self::ANNA, $listId, 'Yesterday'), 'a0', self::YESTERDAY);
		$this->inMyDay($this->makeTask(self::ANNA, $listId, 'Done', ['completedAt' => Timestamp::toIso(self::T)]), 'a0');
		$due = $this->makeTask(self::ANNA, $listId, 'Due today', ['dueDate' => self::TODAY]);

		$items = $this->widget()->getItemsV2(self::ANNA)->getItems();
		$this->assertSame([$starred, $zeroth, $first, $noPlace], self::ids($items));
		$this->assertSame('Starred', $items[0]->getTitle());
		$this->assertSame('Groceries', $items[0]->getSubtitle());
		$this->assertStringEndsWith("/apps/minnodo/lists/$listId/tasks/$starred", $items[0]->getLink());
		$this->assertStringStartsWith('http', $items[0]->getLink());
		$this->assertStringEndsWith('/img/task.svg', $items[0]->getIconUrl());
		$this->assertStringEndsWith('/img/important.svg', $items[0]->getOverlayIconUrl());
		$this->assertSame('', $items[1]->getOverlayIconUrl());

		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'dueTodayInMyDay', self::T + 10, ['value' => true]));
		$this->assertSame([$starred, $zeroth, $first, $noPlace, $due], self::ids($this->widget()->getItemsV2(self::ANNA)->getItems()));

		$this->assertApplied($this->send(self::ANNA, 'setting', 'upsert', 'starredToTop', self::T + 10, ['value' => false]));
		$this->assertSame([$zeroth, $first, $starred, $noPlace, $due], self::ids($this->widget()->getItemsV2(self::ANNA)->getItems()));
	}

	public function testItShowsAtMostTheLimit(): void {
		$listId = $this->makeList(self::ANNA);
		$ids = [];
		for ($i = 0; $i < 9; $i++) {
			$ids[] = $this->inMyDay($this->makeTask(self::ANNA, $listId, "Task $i"), "a$i");
		}

		$this->assertSame(array_slice($ids, 0, 7), self::ids($this->widget()->getItemsV2(self::ANNA)->getItems()));
		$this->assertSame(array_slice($ids, 0, 3), self::ids($this->widget()->getItemsV2(self::ANNA, null, 3)->getItems()));
	}

	public function testTheDefaultListIsCalledTasksInTheUsersLanguage(): void {
		$defaultId = $this->defaultListId(self::ANNA);
		$this->inMyDay($this->makeTask(self::ANNA, $defaultId, 'Call mum'), 'a0');

		$this->assertSame('Tasks', $this->widget()->getItemsV2(self::ANNA)->getItems()[0]->getSubtitle());
		$this->assertSame('Taken', $this->widget('nl')->getItemsV2(self::ANNA)->getItems()[0]->getSubtitle());
	}

	public function testATaskInAListTheUserLeftIsNotShown(): void {
		$listId = $this->makeList(self::BRAM, 'Shared');
		$memberId = $this->share($listId, self::ANNA);
		$taskId = $this->inMyDay($this->makeTask(self::BRAM, $listId, 'Paint'), 'a0');
		$this->assertSame([$taskId], self::ids($this->widget()->getItemsV2(self::ANNA)->getItems()));
		$this->assertSame('Shared', $this->widget()->getItemsV2(self::ANNA)->getItems()[0]->getSubtitle());

		Server::get(ShareService::class)->removeMember(self::BRAM, $listId, $memberId);
		$this->assertSame([], $this->widget()->getItemsV2(self::ANNA)->getItems());
	}

	public function testAnEmptyMyDayAsksToFocusOnTheDay(): void {
		$items = $this->widget()->getItemsV2(self::CARL);

		$this->assertSame([], $items->getItems());
		$this->assertSame('Focus on your day', $items->getEmptyContentMessage());
	}

	public function testTheWidgetOpensMinnodoAndReloadsEveryMinute(): void {
		$widget = $this->widget();
		$app = Server::get(IURLGenerator::class)->linkToRouteAbsolute('minnodo.page.index');

		$this->assertSame('My Day', $widget->getTitle());
		$this->assertSame($app, $widget->getUrl());
		$this->assertSame(60, $widget->getReloadInterval());
		$buttons = $widget->getWidgetButtons(self::ANNA);
		$this->assertCount(1, $buttons);
		$this->assertSame(WidgetButton::TYPE_MORE, $buttons[0]->getType());
		$this->assertSame($app, $buttons[0]->getLink());
		$this->assertSame('Open Minnodo', $buttons[0]->getText());
	}

	/**
	 * Adds a task to Anna's My Day on a date, today by default, and returns its ID.
	 */
	private function inMyDay(string $taskId, ?string $position, string $date = self::TODAY): string {
		$this->assertApplied($this->send(self::ANNA, 'taskPref', 'upsert', $taskId, self::T + 5, ['myDayDate' => $date, 'myDayPosition' => $position]));
		return $taskId;
	}

	private function defaultListId(string $userId): string {
		foreach ($this->syncAs($userId)['lists'] as $list) {
			if ($list['isDefault']) {
				return $list['id'];
			}
		}
		$this->fail("$userId has no default list");
	}

	private function myDay(): MyDayService {
		$time = $this->createStub(ITimeFactory::class);
		$time->method('getTime')->willReturn(self::NOW);
		return new MyDayService(
			Server::get(RowStore::class),
			Server::get(AccessStore::class),
			Server::get(UserSettings::class),
			Server::get(IDateTimeZone::class),
			$time,
		);
	}

	private function widget(string $language = 'en'): MyDayWidget {
		return new MyDayWidget(
			Server::get(IFactory::class)->get('minnodo', $language),
			Server::get(IURLGenerator::class),
			$this->myDay(),
			Server::get(RowStore::class),
		);
	}

	/**
	 * @param list<WidgetItem> $items
	 * @return list<string>
	 */
	private static function ids(array $items): array {
		return array_map(static fn (WidgetItem $item): string => $item->getSinceId(), $items);
	}
}
