<?php

declare(strict_types=1);

namespace OCA\Minnodo\BackgroundJob;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\EventStore;
use OCA\Minnodo\Service\AttachmentService;
use OCA\Minnodo\Service\TombstoneService;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\BackgroundJob\TimedJob;
use Psr\Log\LoggerInterface;

/**
 * Daily clean-up (docs/nextcloud-app.md#background-jobs):
 *
 * - removes tombstones once every client has had 90 days to hear of them (TombstoneService);
 * - deletes the events of activity older than 30 days. Clients ignore older events themselves, so
 *   a client that misses the deletion loses nothing, and no client has to sync anew because of it;
 * - removes the files of attachments that have no row, or a deleted one, and are older than a day.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the job, registered in appinfo/info.xml.
 */
final class CleanupJob extends TimedJob {
	/** How long events are kept, in milliseconds. */
	public const EVENT_AGE = 30 * 86_400_000;
	/** How old a file without an attachment must be before it goes, in milliseconds: its upload is over. */
	public const ORPHAN_AGE = 86_400_000;

	public function __construct(
		ITimeFactory $time,
		private readonly TombstoneService $tombstones,
		private readonly EventStore $events,
		private readonly AttachmentService $attachments,
		private readonly LoggerInterface $logger,
	) {
		parent::__construct($time);
		$this->setInterval(24 * 60 * 60);
		$this->setTimeSensitivity(self::TIME_INSENSITIVE);
	}

	/**
	 * @param mixed $argument
	 */
	#[\Override]
	protected function run($argument): void {
		$now = Timestamp::now($this->time);
		$gone = $this->tombstones->removeOld($now);
		if ($gone > 0) {
			$this->logger->info('Removed {count} deleted rows for good', ['count' => $gone, 'app' => Application::APP_ID]);
		}
		$deleted = $this->events->deleteBefore($now - self::EVENT_AGE);
		if ($deleted > 0) {
			$this->logger->debug('Deleted {count} old events', ['count' => $deleted, 'app' => Application::APP_ID]);
		}
		// After the tombstones, so that a file whose attachment just went goes too.
		$removed = $this->attachments->removeOrphans($now - self::ORPHAN_AGE);
		if ($removed > 0) {
			$this->logger->info('Removed {count} files without an attachment', ['count' => $removed, 'app' => Application::APP_ID]);
		}
	}
}
