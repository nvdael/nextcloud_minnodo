<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\TombstoneStore;
use OCP\IAppConfig;

/**
 * Removes tombstones once every client has had 90 days to hear of them
 * (docs/sync.md#tombstones-and-full-resync).
 *
 * The moment in a tombstone cannot tell that: a client that was offline sends the moment it deleted
 * something, which may be long ago, and its deletion gets a new change number. So every run notes the
 * change counter, and removes the tombstones up to the number it noted at least 90 days before. A
 * client that synced in those 90 days has a cursor at least that high.
 */
final class TombstoneService {
	/** How long a tombstone is kept at least, in milliseconds. */
	public const AGE = 90 * 86_400_000;
	/** The counter as earlier runs noted it: a list of [moment, change number]. */
	public const NOTES_KEY = 'tombstone_counter_notes';

	public function __construct(
		private readonly IAppConfig $config,
		private readonly ChangeCounter $counter,
		private readonly TombstoneStore $tombstones,
	) {
	}

	/**
	 * Notes the counter, and removes the tombstones that are old enough.
	 *
	 * @param int $now the moment of this run, in milliseconds
	 * @return int how many rows it removed
	 */
	public function removeOld(int $now): int {
		$upTo = 0;
		$kept = [];
		foreach ([...$this->notes(), [$now, $this->counter->current()]] as [$at, $seq]) {
			if ($at <= $now - self::AGE) {
				$upTo = max($upTo, $seq);
			} else {
				$kept[] = [$at, $seq];
			}
		}
		$this->config->setValueArray(Application::APP_ID, self::NOTES_KEY, $kept, lazy: true);
		if ($upTo <= $this->counter->removed()) {
			return 0;
		}
		// First the number, then the rows: a client that reads in between is told to sync anew
		// rather than miss a deletion.
		$this->counter->raiseRemoved($upTo);
		return $this->tombstones->removeUpTo($upTo);
	}

	/**
	 * The notes of earlier runs. One that is not [moment, change number] is left out.
	 *
	 * @return list<array{int, int}>
	 */
	private function notes(): array {
		$notes = [];
		/** @psalm-suppress MixedAssignment each note is checked here */
		foreach ($this->config->getValueArray(Application::APP_ID, self::NOTES_KEY, [], lazy: true) as $note) {
			if (is_array($note) && isset($note[0], $note[1]) && is_int($note[0]) && is_int($note[1])) {
				$notes[] = [$note[0], $note[1]];
			}
		}
		return $notes;
	}
}
