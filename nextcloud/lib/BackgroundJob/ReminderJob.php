<?php

declare(strict_types=1);

namespace OCA\Minnodo\BackgroundJob;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\ReminderService;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\BackgroundJob\TimedJob;
use Psr\Log\LoggerInterface;

/**
 * Posts the reminders that came due as Nextcloud notifications, every five minutes or as often as
 * Nextcloud's background jobs run (docs/nextcloud-app.md#background-jobs).
 *
 * @psalm-suppress UnusedClass Nextcloud runs the job, registered in appinfo/info.xml.
 */
final class ReminderJob extends TimedJob {
	public function __construct(
		ITimeFactory $time,
		private readonly ReminderService $reminders,
		private readonly LoggerInterface $logger,
	) {
		parent::__construct($time);
		$this->setInterval(5 * 60);
		$this->setTimeSensitivity(self::TIME_SENSITIVE);
	}

	/**
	 * @param mixed $argument
	 */
	#[\Override]
	protected function run($argument): void {
		$posted = $this->reminders->postDue(Timestamp::now($this->time));
		if ($posted > 0) {
			$this->logger->debug('Posted {count} reminders', ['count' => $posted, 'app' => Application::APP_ID]);
		}
	}
}
