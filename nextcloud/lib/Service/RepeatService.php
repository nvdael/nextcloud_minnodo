<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\ReminderTime;
use OCA\Minnodo\Sync\Repeat;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;

/**
 * When the next task of a repeating task arrives, moves the reminders of those who had one on the
 * task before it: by as many days as the due date moved, with the server's clock
 * (docs/sync.md#repeating-tasks). Runs inside the caller's transaction.
 */
final class RepeatService {
	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ChangeCounter $counter,
		private readonly ITimeFactory $time,
	) {
	}

	/**
	 * @param ?string $except the user whose device created the next task and moved their own
	 *                        reminder; null when the server created it
	 */
	public function moveReminders(string $previousId, string $nextId, ?string $except): void {
		$tasks = Tables::tasks();
		$previous = $this->rows->find($tasks, $previousId);
		$next = $this->rows->find($tasks, $nextId);
		if ($previous === null || $next === null) {
			return;
		}
		$from = $previous->nullableString('dueDate');
		$to = $next->nullableString('dueDate');
		$days = $from !== null && $to !== null ? Repeat::daysBetween($from, $to) : 0;
		$listId = $next->string('listId');
		$prefs = Tables::taskPrefs();
		$clock = new Clock(Timestamp::now($this->time), Clock::SERVER_DEVICE);

		foreach ($this->rows->rowsWhere($prefs, ['task_id' => $previousId]) as $pref) {
			$userId = $pref->userId;
			$reminderAt = $pref->nullableInt('reminderAt');
			if ($userId === null || $userId === $except || $reminderAt === null || $this->access->role($listId, $userId) === null) {
				continue;
			}
			$zone = $pref->nullableString('reminderTimeZone');
			$values = ['reminderAt' => ReminderTime::move($reminderAt, $zone, $days), 'reminderTimeZone' => $zone];
			$current = $this->rows->find($prefs, $nextId, $userId);
			if ($current === null) {
				$this->rows->insert($prefs, $nextId, $prefs->newRow([], $values), $this->counter->next(), FieldClocks::none()->with(array_keys($values), $clock), $userId);
				continue;
			}
			$winners = $current->clocks->winners($values, $clock);
			if ($winners !== []) {
				$this->rows->update($prefs, $current, $winners, $clock, $this->counter->next());
			}
		}
	}
}
