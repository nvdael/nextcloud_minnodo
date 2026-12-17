<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\AppInfo\Application;
use OCP\Exceptions\AppConfigTypeConflictException;
use OCP\IAppConfig;
use OCP\Util;

/**
 * The administrator's settings (docs/spec.md#administrator-settings), in the app's configuration:
 * the sync interval while an app is open, the largest attachment and the space a user's
 * attachments may take in total. Set on the administration page or with occ.
 */
final class AdminSettings {
	public const POLL_INTERVAL_KEY = 'poll_interval';
	public const MAX_ATTACHMENT_SIZE_KEY = 'max_attachment_size';
	/** Without it there is no limit. */
	public const ATTACHMENT_QUOTA_KEY = 'attachment_quota';

	public const DEFAULT_POLL_INTERVAL = 5;
	public const MIN_POLL_INTERVAL = 2;
	public const MAX_POLL_INTERVAL = 60;
	public const DEFAULT_MAX_ATTACHMENT_SIZE = 25 * 1024 * 1024;

	public function __construct(
		private readonly IAppConfig $config,
	) {
	}

	/**
	 * Seconds between syncs while an app is open.
	 */
	public function pollInterval(): int {
		$seconds = $this->number(self::POLL_INTERVAL_KEY, self::DEFAULT_POLL_INTERVAL);
		return min(self::MAX_POLL_INTERVAL, max(self::MIN_POLL_INTERVAL, $seconds));
	}

	/**
	 * The largest attachment, in bytes (docs/data-model.md#limits).
	 */
	public function maxAttachmentSize(): int {
		return max(0, $this->number(self::MAX_ATTACHMENT_SIZE_KEY, self::DEFAULT_MAX_ATTACHMENT_SIZE));
	}

	/**
	 * The bytes a user's attachments may take in total, or null for no limit.
	 */
	public function attachmentQuota(): ?int {
		return $this->config->hasKey(Application::APP_ID, self::ATTACHMENT_QUOTA_KEY)
			? max(0, $this->number(self::ATTACHMENT_QUOTA_KEY, 0))
			: null;
	}

	/**
	 * The largest file PHP accepts in an upload, in bytes, or null when PHP sets no limit. A web
	 * server in front of Nextcloud may allow less, which PHP cannot see.
	 */
	public function phpUploadLimit(): ?int {
		$limit = Util::uploadLimit();
		return is_infinite($limit) ? null : (int)$limit;
	}

	/**
	 * How Nextcloud runs background jobs: ajax, webcron or cron. Reminders are on time only with
	 * cron.
	 */
	public function backgroundJobsMode(): string {
		return $this->config->getValueString('core', 'backgroundjobs_mode', 'ajax');
	}

	/**
	 * @throws \InvalidArgumentException when it is not from 2 to 60
	 */
	public static function assertPollInterval(int $seconds): void {
		if ($seconds < self::MIN_POLL_INTERVAL || $seconds > self::MAX_POLL_INTERVAL) {
			throw new \InvalidArgumentException('pollInterval must be from ' . self::MIN_POLL_INTERVAL . ' to ' . self::MAX_POLL_INTERVAL . ' seconds');
		}
	}

	/**
	 * @throws \InvalidArgumentException when it is not at least one byte
	 */
	public static function assertMaxAttachmentSize(int $bytes): void {
		if ($bytes < 1) {
			throw new \InvalidArgumentException('maxAttachmentSize must be at least 1 byte');
		}
	}

	/**
	 * @throws \InvalidArgumentException when it is below zero
	 */
	public static function assertAttachmentQuota(?int $bytes): void {
		if ($bytes !== null && $bytes < 0) {
			throw new \InvalidArgumentException('attachmentQuota must not be below zero');
		}
	}

	/**
	 * @throws \InvalidArgumentException when it is not from 2 to 60
	 */
	public function setPollInterval(int $seconds): void {
		self::assertPollInterval($seconds);
		$this->store(self::POLL_INTERVAL_KEY, $seconds);
	}

	/**
	 * @throws \InvalidArgumentException when it is not at least one byte
	 */
	public function setMaxAttachmentSize(int $bytes): void {
		self::assertMaxAttachmentSize($bytes);
		$this->store(self::MAX_ATTACHMENT_SIZE_KEY, $bytes);
	}

	/**
	 * @param ?int $bytes null for no limit
	 * @throws \InvalidArgumentException when it is below zero
	 */
	public function setAttachmentQuota(?int $bytes): void {
		self::assertAttachmentQuota($bytes);
		if ($bytes === null) {
			$this->config->deleteKey(Application::APP_ID, self::ATTACHMENT_QUOTA_KEY);
			return;
		}
		$this->store(self::ATTACHMENT_QUOTA_KEY, $bytes);
	}

	/**
	 * A number from the app's configuration. One set with occ as text is read as a number, so a
	 * wrong type never breaks the capabilities.
	 */
	private function number(string $key, int $default): int {
		try {
			return $this->config->getValueInt(Application::APP_ID, $key, $default);
		} catch (AppConfigTypeConflictException) {
			try {
				$text = $this->config->getValueString(Application::APP_ID, $key);
			} catch (AppConfigTypeConflictException) {
				return $default;
			}
			return is_numeric($text) ? (int)$text : $default;
		}
	}

	private function store(string $key, int $value): void {
		try {
			$this->config->setValueInt(Application::APP_ID, $key, $value);
		} catch (AppConfigTypeConflictException) {
			// Set with occ as another type: it becomes a number.
			$this->config->deleteKey(Application::APP_ID, $key);
			$this->config->setValueInt(Application::APP_ID, $key, $value);
		}
	}
}
