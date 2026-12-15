<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * The cursor of GET /sync: the highest change number a client has processed. Clients treat it as
 * an opaque string (docs/sync.md#change-numbers); it is "seq:<number>" in base64url.
 */
final class Cursor {
	public static function encode(int $seq): string {
		return rtrim(strtr(base64_encode('seq:' . $seq), '+/', '-_'), '=');
	}

	/**
	 * The change number of a cursor; 0 for the empty cursor of a first sync.
	 *
	 * @throws \InvalidArgumentException when the cursor was not made by encode()
	 */
	public static function decode(string $cursor): int {
		if ($cursor === '') {
			return 0;
		}
		$raw = base64_decode(strtr($cursor, '-_', '+/'), true);
		if ($raw === false || preg_match('/^seq:(0|[1-9][0-9]{0,17})$/', $raw, $match) !== 1) {
			throw new \InvalidArgumentException('The cursor is not valid');
		}
		return (int)$match[1];
	}
}
