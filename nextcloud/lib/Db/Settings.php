<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCA\Minnodo\Sync\Rejected;

/**
 * The users' settings and their defaults (docs/data-model.md, Setting). A setting without a row
 * has its default. The defaults are the same as in testdata/settings.json, which the clients test
 * against.
 */
final class Settings {
	/** @var array<string, bool> */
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
			if (!is_bool($value)) {
				throw Rejected::invalid("$key must be true or false");
			}
		}
	}

	/**
	 * The value of a setting as stored, for the API.
	 */
	public static function fromJson(string $key, string $json): bool {
		return match ($json) {
			'true' => true,
			'false' => false,
			default => self::DEFAULTS[$key] ?? false,
		};
	}
}
