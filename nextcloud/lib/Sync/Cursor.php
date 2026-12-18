<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * The cursor of GET /sync: the highest change number a client has processed. Clients treat it as
 * an opaque string (docs/sync.md#change-numbers); it is "seq:<number>" in base64url.
 *
 * While a client pages through changes, its cursor also holds where it started: the number up to
 * which its copy was complete, or 0 for a first sync. That start, not the page, tells whether the
 * clean-up removed a deletion the client had yet to hear of (docs/sync.md#tombstones-and-full-resync).
 * Such a cursor is "seq:<number>,since:<number>".
 */
final class Cursor {
	private const NUMBER = '(0|[1-9][0-9]{0,17})';

	private function __construct(
		/** The highest change number the client has processed. */
		public readonly int $seq,
		/** The number up to which the client's copy was complete when it started reading. */
		public readonly int $since,
	) {
	}

	/**
	 * @param ?int $since for a page in the middle of the changes: the start of the client's
	 *                    reading. Leave it out when the client's copy is complete up to $seq.
	 */
	public static function encode(int $seq, ?int $since = null): string {
		$raw = 'seq:' . $seq . ($since === null || $since === $seq ? '' : ',since:' . $since);
		return rtrim(strtr(base64_encode($raw), '+/', '-_'), '=');
	}

	/**
	 * The empty cursor of a first sync reads as 0, from 0.
	 *
	 * @throws \InvalidArgumentException when the cursor was not made by encode()
	 */
	public static function read(string $cursor): self {
		if ($cursor === '') {
			return new self(0, 0);
		}
		$raw = base64_decode(strtr($cursor, '-_', '+/'), true);
		if ($raw === false || preg_match('/^seq:' . self::NUMBER . '(?:,since:' . self::NUMBER . ')?$/', $raw, $match) !== 1) {
			throw new \InvalidArgumentException('The cursor is not valid');
		}
		$seq = (int)$match[1];
		$since = isset($match[2]) ? (int)$match[2] : $seq;
		if ($since > $seq) {
			throw new \InvalidArgumentException('The cursor is not valid');
		}
		return new self($seq, $since);
	}
}
