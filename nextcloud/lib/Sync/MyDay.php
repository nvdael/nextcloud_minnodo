<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * Which open tasks My Day shows, and in which order (docs/spec.md#my-day), as the clients work it
 * out: those added to it today, and with the setting Show "Due today" tasks in My Day those due
 * today; starred first with the setting Move starred tasks to top, then in My Day order, those
 * without a place in it last. The cases are in testdata/smart-lists.json.
 *
 * @psalm-type MyDayTask = array{id: string, important: bool, dueDate: ?string, completed: bool}
 */
final class MyDay {
	/**
	 * @param list<MyDayTask> $tasks the tasks of the user's lists
	 * @param array<string, array{myDayDate: ?string, myDayPosition: ?string}> $prefs the user's preferences, by task
	 * @param string $today the user's date today
	 * @return list<string> the IDs of the open tasks in My Day, in order
	 */
	public static function open(array $tasks, array $prefs, string $today, bool $starredToTop, bool $dueTodayInMyDay): array {
		$position = static function (string $id) use ($prefs, $today): ?string {
			$pref = $prefs[$id] ?? null;
			return $pref !== null && $pref['myDayDate'] === $today ? $pref['myDayPosition'] : null;
		};
		$shown = array_values(array_filter(
			$tasks,
			/** @param MyDayTask $task */
			static fn (array $task): bool => !$task['completed']
				&& (($prefs[$task['id']]['myDayDate'] ?? null) === $today || ($dueTodayInMyDay && $task['dueDate'] === $today)),
		));
		usort($shown, /**
		 * @param MyDayTask $a
		 * @param MyDayTask $b
		 */ static function (array $a, array $b) use ($starredToTop, $position): int {
			if ($starredToTop && $a['important'] !== $b['important']) {
				return $a['important'] ? -1 : 1;
			}
			$pa = $position($a['id']);
			$pb = $position($b['id']);
			if ($pa !== $pb) {
				return $pa === null ? 1 : ($pb === null ? -1 : strcmp($pa, $pb));
			}
			return strcmp($a['id'], $b['id']);
		});
		return array_map(
			/** @param MyDayTask $task */
			static fn (array $task): string => $task['id'],
			$shown,
		);
	}
}
