<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

use OCP\AppFramework\Utility\ITimeFactory;

/**
 * Timestamps: milliseconds since 1970 in the database, ISO 8601 in UTC with milliseconds in the
 * API ("2026-12-14T09:30:00.000Z"). See docs/data-model.md#time.
 */
final class Timestamp {
	private const PATTERN = '/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,9})?(?:Z|[+-]\d{2}:\d{2})$/';

	public static function now(ITimeFactory $time): int {
		return (int)$time->now()->format('Uv');
	}

	public static function toIso(int $millis): string {
		$seconds = intdiv($millis, 1000);
		$rest = $millis % 1000;
		if ($rest < 0) {
			$seconds--;
			$rest += 1000;
		}
		return gmdate('Y-m-d\TH:i:s', $seconds) . sprintf('.%03dZ', $rest);
	}

	/**
	 * The milliseconds of an ISO 8601 timestamp with a time zone, or null when it is not one.
	 */
	public static function fromIso(string $value): ?int {
		if (preg_match(self::PATTERN, $value) !== 1) {
			return null;
		}
		try {
			$parsed = new \DateTimeImmutable($value);
		} catch (\Exception) {
			return null;
		}
		// DateTimeImmutable turns 2026-02-30 into 2 March with a warning; such a date is not valid.
		if (\DateTimeImmutable::getLastErrors() !== false) {
			return null;
		}
		return (int)$parsed->format('Uv');
	}
}
