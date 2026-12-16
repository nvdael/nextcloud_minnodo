<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCA\Minnodo\Sync\Rejected;

/**
 * The users' settings and their defaults (docs/data-model.md, Setting). A setting without a row
 * has its default. The defaults and the sort orders of the smart lists are the same as in
 * testdata/settings.json, which the clients test against.
 */
final class Settings {
	/** @var array<string, bool|string> */
	public const DEFAULTS = [
		'confirmDelete' => true,
		'addToTop' => false,
		'starredToTop' => true,
		'completionSound' => true,
		'dueTodayInMyDay' => false,
		'showImportant' => true,
		'showPlanned' => true,
		'showAssignedToMe' => true,
		'showAll' => false,
		'showCompleted' => false,
		'autoHideEmptySmartLists' => false,
		'remindersEnabled' => true,
		'sharedListActivity' => true,
		'nextcloudNotifications' => true,
		'rightClickMenus' => true,
		'myDaySortBy' => 'manual',
		'myDaySortReversed' => false,
		'importantSortBy' => 'manual',
		'importantSortReversed' => false,
		'assignedToMeSortBy' => 'manual',
		'assignedToMeSortReversed' => false,
		'allSortBy' => 'manual',
		'allSortReversed' => false,
	];

	/**
	 * The sort orders each smart list offers (docs/spec.md#showing-a-list): not the one it is made
	 * of, such as importance in Important.
	 *
	 * @var array<string, list<string>>
	 */
	public const SORT_ORDERS = [
		'myDaySortBy' => ['manual', 'importance', 'dueDate', 'title', 'createdAt'],
		'importantSortBy' => ['manual', 'dueDate', 'myDay', 'title', 'createdAt'],
		'assignedToMeSortBy' => Kind::SORT_ORDERS,
		'allSortBy' => Kind::SORT_ORDERS,
	];

	/**
	 * Checks the fields of a mutation of a setting: only its value, of the setting's kind.
	 *
	 * @param array<string, mixed> $fields
	 * @throws Rejected
	 */
	public static function check(string $key, array $fields): void {
		if (!array_key_exists($key, self::DEFAULTS)) {
			throw Rejected::invalid("$key is not a setting");
		}
		/** @psalm-suppress MixedAssignment checked here */
		foreach ($fields as $name => $value) {
			if ($name !== 'value') {
				throw Rejected::invalid("$name is not a field of a setting");
			}
			$orders = self::SORT_ORDERS[$key] ?? null;
			if ($orders !== null) {
				if (!in_array($value, $orders, true)) {
					throw Rejected::invalid("$key must be one of " . implode(', ', $orders));
				}
			} elseif (!is_bool($value)) {
				throw Rejected::invalid("$key must be true or false");
			}
		}
	}

	/**
	 * The value of a setting as stored, for the API.
	 *
	 * @return bool|'manual'|'importance'|'dueDate'|'myDay'|'title'|'createdAt'
	 */
	public static function fromJson(string $key, string $json): bool|string {
		$orders = self::SORT_ORDERS[$key] ?? null;
		if ($orders !== null) {
			// A sort order is stored as a JSON string of letters only, such as "dueDate".
			$order = trim($json, '"');
			return Kind::sortBy(in_array($order, $orders, true) ? $order : 'manual');
		}
		return match ($json) {
			'true' => true,
			'false' => false,
			default => (self::DEFAULTS[$key] ?? false) === true,
		};
	}
}
