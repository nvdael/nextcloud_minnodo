<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * Repeating tasks: the next due date and the IDs of the next task and its steps, as the clients
 * work them out (docs/sync.md#repeating-tasks). The server needs them when it completes a task
 * itself, from the button of a reminder. The cases, shared with the clients, are in
 * testdata/repeat.json.
 *
 * @psalm-import-type MinnodoRepeat from \OCA\Minnodo\ResponseDefinitions
 */
final class Repeat {
	/** The namespace of derived IDs (docs/data-model.md#identifiers). */
	public const NAMESPACE = '79e4825a-290e-491e-b125-5d3824de561b';
	private const WEEKDAYS = ['mo', 'tu', 'we', 'th', 'fr', 'sa', 'su'];

	/**
	 * The due date of the next task: the first date after the current due date that fits the rule.
	 * Weekly with days: the next of those days in the same week, else in the week interval weeks
	 * after it; weeks start on weekStart, Monday when the rule has none. Monthly keeps the day of
	 * the month, or takes the last day of a shorter month.
	 *
	 * @param MinnodoRepeat $rule
	 * @param string $dueDate YYYY-MM-DD
	 */
	public static function nextDueDate(array $rule, string $dueDate): string {
		$date = new \DateTimeImmutable($dueDate . 'T00:00:00Z');
		$interval = $rule['interval'];
		return match ($rule['frequency']) {
			'daily' => $date->modify("+$interval days")->format('Y-m-d'),
			'monthly' => self::addMonths($date, $interval),
			'yearly' => self::addMonths($date, 12 * $interval),
			'weekly' => self::nextWeekly($date, $interval, $rule['weekdays'] ?? [], $rule['weekStart'] ?? 'mo'),
		};
	}

	/**
	 * The ID of the next task of a repeating task: the same on every device.
	 */
	public static function nextTaskId(string $taskId): string {
		return Uuid::v5(self::NAMESPACE, "$taskId/next");
	}

	/**
	 * The ID of the copy of a step in the next task: the same on every device.
	 */
	public static function nextStepId(string $nextTaskId, string $stepId): string {
		return Uuid::v5(self::NAMESPACE, "$nextTaskId/$stepId");
	}

	/**
	 * The number of days from one date to another: 1 for the day after.
	 */
	public static function daysBetween(string $from, string $to): int {
		$start = new \DateTimeImmutable($from . 'T00:00:00Z');
		$end = new \DateTimeImmutable($to . 'T00:00:00Z');
		return intdiv($end->getTimestamp() - $start->getTimestamp(), 86400);
	}

	/**
	 * @param list<'mo'|'tu'|'we'|'th'|'fr'|'sa'|'su'> $weekdays
	 * @param 'mo'|'tu'|'we'|'th'|'fr'|'sa'|'su' $weekStart
	 */
	private static function nextWeekly(\DateTimeImmutable $start, int $interval, array $weekdays, string $weekStart): string {
		$days = array_map(fn (string $day): int => (int)array_search($day, self::WEEKDAYS, true), $weekdays);
		if ($days === []) {
			$days = [self::weekday($start)];
		}
		$first = (int)array_search($weekStart, self::WEEKDAYS, true);
		$firstWeek = self::weekOf($start, $first);
		for ($date = $start->modify('+1 day'); ; $date = $date->modify('+1 day')) {
			$weeks = intdiv(self::weekOf($date, $first)->getTimestamp() - $firstWeek->getTimestamp(), 7 * 86400);
			if ($weeks % $interval === 0 && in_array(self::weekday($date), $days, true)) {
				return $date->format('Y-m-d');
			}
		}
	}

	/**
	 * The day of the week, 0 for Monday to 6 for Sunday.
	 */
	private static function weekday(\DateTimeImmutable $date): int {
		return (int)$date->format('N') - 1;
	}

	/**
	 * The first day of the week a date is in.
	 *
	 * @param int $first the day weeks start on, 0 for Monday
	 */
	private static function weekOf(\DateTimeImmutable $date, int $first): \DateTimeImmutable {
		$back = (self::weekday($date) - $first + 7) % 7;
		return $date->modify("-$back days");
	}

	/**
	 * A date some months later, on the same day or the last day of a shorter month.
	 */
	private static function addMonths(\DateTimeImmutable $date, int $months): string {
		$day = (int)$date->format('j');
		$first = $date->setDate((int)$date->format('Y'), (int)$date->format('n') + $months, 1);
		return $first->setDate((int)$first->format('Y'), (int)$first->format('n'), min($day, (int)$first->format('t')))->format('Y-m-d');
	}
}
