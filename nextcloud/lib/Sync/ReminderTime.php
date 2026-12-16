<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

use OCA\Minnodo\Db\Kind;

/**
 * Moving a reminder along with a repeating task (docs/sync.md#repeating-tasks): by whole days in
 * the time zone it was set in, so it keeps its time of day across a change to or from summer
 * time. A time that does not exist on the new day, in the hour skipped in spring, moves on by
 * that hour; a time that exists twice, in autumn, is the first of the two. The cases, shared with
 * the clients, are in testdata/reminders.json.
 */
final class ReminderTime {
	/**
	 * @param int $millis the reminder, in milliseconds since 1970
	 * @param ?string $timeZone the zone it was set in; UTC when it has none
	 * @param int $days how many days to move it, back for a negative number
	 */
	public static function move(int $millis, ?string $timeZone, int $days): int {
		$zone = new \DateTimeZone($timeZone !== null && Kind::isTimeZone($timeZone) ? $timeZone : 'UTC');
		$seconds = intdiv($millis, 1000);
		$at = (new \DateTimeImmutable('@' . $seconds))->setTimezone($zone);
		$moved = $at->modify(sprintf('%+d days', $days));
		return $moved->getTimestamp() * 1000 + ($millis - $seconds * 1000);
	}
}
