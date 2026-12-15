<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * IDs are UUIDs in lower case, mostly made by the clients (docs/data-model.md#identifiers).
 */
final class Uuid {
	private const PATTERN = '/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/';

	public static function isValid(string $value): bool {
		return preg_match(self::PATTERN, $value) === 1;
	}

	/**
	 * A new version 7 UUID: the time in milliseconds, then random bits.
	 */
	public static function v7(int $millis): string {
		$bytes = substr(pack('J', $millis), 2, 6) . random_bytes(10);
		$bytes[6] = chr((ord($bytes[6]) & 0x0f) | 0x70);
		$bytes[8] = chr((ord($bytes[8]) & 0x3f) | 0x80);
		$hex = bin2hex($bytes);
		return substr($hex, 0, 8) . '-' . substr($hex, 8, 4) . '-' . substr($hex, 12, 4) . '-'
			. substr($hex, 16, 4) . '-' . substr($hex, 20, 12);
	}
}
