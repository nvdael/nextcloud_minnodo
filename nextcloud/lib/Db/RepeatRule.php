<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCA\Minnodo\Sync\Rejected;

/**
 * A task's repeat rule, stored as JSON. See docs/data-model.md#repeat-rules.
 *
 * @psalm-import-type MinnodoRepeat from \OCA\Minnodo\ResponseDefinitions
 */
final class RepeatRule {
	private const FREQUENCIES = ['daily', 'weekly', 'monthly', 'yearly'];
	private const WEEKDAYS = ['mo', 'tu', 'we', 'th', 'fr', 'sa', 'su'];

	/**
	 * Checks a rule from a client and returns it as JSON, with the weekdays in their order. A weekly
	 * rule may say on which day its weeks start (`weekStart`); without it they start on Monday.
	 *
	 * @param array<array-key, mixed> $rule
	 * @throws Rejected
	 */
	public static function toJson(array $rule): string {
		foreach (array_keys($rule) as $key) {
			if (!in_array($key, ['frequency', 'interval', 'weekdays', 'weekStart'], true)) {
				throw Rejected::invalid('repeat has an unknown field');
			}
		}
		$frequency = $rule['frequency'] ?? null;
		if (!in_array($frequency, self::FREQUENCIES, true)) {
			throw Rejected::invalid('repeat.frequency must be daily, weekly, monthly or yearly');
		}
		$interval = $rule['interval'] ?? null;
		if (!is_int($interval) || $interval < 1 || $interval > 999) {
			throw Rejected::invalid('repeat.interval must be an integer from 1 to 999');
		}
		$weekdays = $rule['weekdays'] ?? [];
		if (!is_array($weekdays) || !array_is_list($weekdays)) {
			throw Rejected::invalid('repeat.weekdays must be a list');
		}
		foreach ($weekdays as $day) {
			if (!in_array($day, self::WEEKDAYS, true)) {
				throw Rejected::invalid('repeat.weekdays may only hold mo, tu, we, th, fr, sa and su');
			}
		}
		if (count(array_unique($weekdays)) !== count($weekdays)) {
			throw Rejected::invalid('repeat.weekdays has a day twice');
		}
		if ($frequency !== 'weekly' && $weekdays !== []) {
			throw Rejected::invalid('repeat.weekdays is only for a weekly repeat');
		}
		$weekStart = $rule['weekStart'] ?? null;
		if ($weekStart !== null && !in_array($weekStart, self::WEEKDAYS, true)) {
			throw Rejected::invalid('repeat.weekStart must be one of mo, tu, we, th, fr, sa and su');
		}
		if ($frequency !== 'weekly' && $weekStart !== null) {
			throw Rejected::invalid('repeat.weekStart is only for a weekly repeat');
		}

		$canonical = ['frequency' => $frequency, 'interval' => $interval];
		if ($frequency === 'weekly') {
			$canonical['weekdays'] = array_values(array_intersect(self::WEEKDAYS, $weekdays));
			if ($weekStart !== null) {
				$canonical['weekStart'] = $weekStart;
			}
		}
		return json_encode($canonical, JSON_THROW_ON_ERROR);
	}

	/**
	 * @return MinnodoRepeat|null
	 */
	public static function fromJson(?string $json): ?array {
		if ($json === null) {
			return null;
		}
		$rule = json_decode($json, true);
		if (!is_array($rule)) {
			throw new \UnexpectedValueException('A stored repeat rule is not JSON');
		}
		$frequency = $rule['frequency'] ?? null;
		$interval = $rule['interval'] ?? null;
		if (!in_array($frequency, self::FREQUENCIES, true) || !is_int($interval)) {
			throw new \UnexpectedValueException('A stored repeat rule is not valid');
		}
		$result = ['frequency' => $frequency, 'interval' => $interval];
		if (isset($rule['weekdays']) && is_array($rule['weekdays'])) {
			$weekdays = [];
			foreach (self::WEEKDAYS as $day) {
				if (in_array($day, $rule['weekdays'], true)) {
					$weekdays[] = $day;
				}
			}
			$result['weekdays'] = $weekdays;
		}
		if ($frequency === 'weekly') {
			foreach (self::WEEKDAYS as $day) {
				if (($rule['weekStart'] ?? null) === $day) {
					$result['weekStart'] = $day;
				}
			}
		}
		return $result;
	}
}
