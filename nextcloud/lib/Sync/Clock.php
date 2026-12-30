<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * The clock of a change: milliseconds since 1970 and the ID of the device that made it. The later
 * clock wins; in the same millisecond the higher device ID wins. See docs/sync.md#clocks.
 */
final class Clock {
	/** The device ID of changes the server makes itself. */
	public const SERVER_DEVICE = 'server';
	/** The device ID of what an import writes. */
	public const IMPORT_DEVICE = 'import';

	public function __construct(
		public readonly int $millis,
		public readonly string $device,
	) {
	}

	public function isAfter(self $other): bool {
		if ($this->millis !== $other->millis) {
			return $this->millis > $other->millis;
		}
		return strcmp($this->device, $other->device) > 0;
	}
}
