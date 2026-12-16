<?php

declare(strict_types=1);

namespace OCA\Minnodo\BackgroundJob;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\EventStore;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\BackgroundJob\TimedJob;
use Psr\Log\LoggerInterface;

/**
 * Daily clean-up: deletes the events of activity older than 30 days (docs/nextcloud-app.md#background-jobs).
 * Clients ignore older events themselves, so a client that misses the deletion loses nothing, and
 * no client has to sync anew because of it.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the job, registered in appinfo/info.xml.
 */
final class CleanupJob extends TimedJob {
	/** How long events are kept, in milliseconds. */
	public const EVENT_AGE = 30 * 86_400_000;

	public function __construct(
		ITimeFactory $time,
		private readonly EventStore $events,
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
		$deleted = $this->events->deleteBefore(Timestamp::now($this->time) - self::EVENT_AGE);
		if ($deleted > 0) {
			$this->logger->debug('Deleted {count} old events', ['count' => $deleted, 'app' => Application::APP_ID]);
		}
	}
}
