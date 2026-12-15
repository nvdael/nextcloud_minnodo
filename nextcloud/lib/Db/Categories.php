<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCA\Minnodo\Sync\Rejected;

/**
 * The category names of a task, stored as a JSON list. See docs/data-model.md#task-minnodo_tasks.
 */
final class Categories {
	public const MAX_COUNT = 25;
	public const MAX_NAME_LENGTH = 100;

	/**
	 * @param array<array-key, mixed> $names
	 * @throws Rejected
	 */
	public static function toJson(array $names): string {
		if (!array_is_list($names)) {
			throw Rejected::invalid('categories must be a list');
		}
		if (count($names) > self::MAX_COUNT) {
			throw Rejected::limit('A task has at most ' . self::MAX_COUNT . ' categories');
		}
		$seen = [];
		$checked = [];
		foreach ($names as $name) {
			if (!is_string($name) || trim($name) === '' || !mb_check_encoding($name, 'UTF-8')) {
				throw Rejected::invalid('A category is a name that is not empty');
			}
			if (mb_strlen($name) > self::MAX_NAME_LENGTH) {
				throw Rejected::limit('A category name has at most ' . self::MAX_NAME_LENGTH . ' characters');
			}
			$key = mb_strtolower($name);
			if (isset($seen[$key])) {
				throw Rejected::invalid('A task has each category once');
			}
			$seen[$key] = true;
			$checked[] = $name;
		}
		return json_encode($checked, JSON_THROW_ON_ERROR);
	}

	/**
	 * @return list<string>
	 */
	public static function fromJson(string $json): array {
		$names = json_decode($json, true);
		if (!is_array($names)) {
			throw new \UnexpectedValueException('Stored categories are not a JSON list');
		}
		return array_values(array_filter($names, 'is_string'));
	}
}
