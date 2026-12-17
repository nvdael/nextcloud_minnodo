<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\MyDay;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\IDateTimeZone;

/**
 * A user's My Day on the server, for the dashboard widget: the same tasks in the same order as the
 * clients show (docs/spec.md#my-day). "Today" is the date in the user's time zone in Nextcloud.
 */
final class MyDayService {
	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly UserSettings $settings,
		private readonly IDateTimeZone $timeZone,
		private readonly ITimeFactory $time,
	) {
	}

	/**
	 * The user's date today.
	 */
	public function today(string $userId): string {
		$now = $this->time->getTime();
		return (new \DateTimeImmutable('@' . $now))->setTimezone($this->timeZone->getTimeZone($now, $userId))->format('Y-m-d');
	}

	/**
	 * The open tasks in the user's My Day, in its order.
	 *
	 * @return list<Row>
	 */
	public function openTasks(string $userId): array {
		$today = $this->today($userId);
		$prefs = [];
		foreach ($this->rows->rowsWhere(Tables::taskPrefs(), ['user_id' => $userId, 'my_day_date' => $today]) as $pref) {
			$prefs[$pref->id] = ['myDayDate' => $today, 'myDayPosition' => $pref->nullableString('myDayPosition')];
		}
		$dueToday = $this->settings->allOn($userId, ['dueTodayInMyDay']);
		$listIds = array_flip($this->access->grantedListIdsOfUser($userId));

		/** @var array<string, Row> $tasks */
		$tasks = [];
		foreach (array_chunk(array_keys($prefs), 500) as $chunk) {
			foreach ($this->rows->liveRowsWhere(Tables::tasks(), ['id' => array_map('strval', $chunk)]) as $task) {
				$tasks[$task->id] = $task;
			}
		}
		if ($dueToday) {
			foreach (array_chunk(array_keys($listIds), 500) as $chunk) {
				foreach ($this->rows->liveRowsWhere(Tables::tasks(), ['list_id' => array_map('strval', $chunk), 'due_date' => $today]) as $task) {
					$tasks[$task->id] = $task;
				}
			}
		}
		// A task the user added to My Day may be in a list they no longer have.
		$tasks = array_filter($tasks, static fn (Row $task): bool => isset($listIds[$task->string('listId')]));

		$order = MyDay::open(
			array_values(array_map(static fn (Row $task): array => [
				'id' => $task->id,
				'important' => $task->bool('important'),
				'dueDate' => $task->nullableString('dueDate'),
				'completed' => $task->nullableInt('completedAt') !== null,
			], $tasks)),
			$prefs,
			$today,
			$this->settings->allOn($userId, ['starredToTop']),
			$dueToday,
		);
		return array_map(static fn (string $id): Row => $tasks[$id], $order);
	}
}
