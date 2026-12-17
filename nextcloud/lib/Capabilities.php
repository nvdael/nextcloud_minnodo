<?php

declare(strict_types=1);

namespace OCA\Minnodo;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\AttachmentService;
use OCP\App\IAppManager;
use OCP\Capabilities\ICapability;
use OCP\IAppConfig;

/**
 * Minnodo's entry in Nextcloud's capabilities (docs/api.md#capabilities). Clients learn from it
 * that Minnodo is there, which API version it offers and the administrator's settings.
 *
 * @psalm-import-type MinnodoCapabilities from ResponseDefinitions
 */
final class Capabilities implements ICapability {
	/** The highest version of the API, the v1 in /api/v1. */
	public const API_VERSION = 1;
	public const DEFAULT_POLL_INTERVAL = 5;
	public const DEFAULT_MAX_ATTACHMENT_SIZE = 25 * 1024 * 1024;

	public function __construct(
		private readonly IAppManager $apps,
		private readonly IAppConfig $config,
	) {
	}

	/**
	 * @return array{minnodo: MinnodoCapabilities}
	 */
	#[\Override]
	public function getCapabilities(): array {
		return [
			Application::APP_ID => [
				'version' => $this->apps->getAppVersion(Application::APP_ID),
				'apiVersion' => self::API_VERSION,
				'pollInterval' => $this->config->getValueInt(Application::APP_ID, 'poll_interval', self::DEFAULT_POLL_INTERVAL),
				'maxAttachmentSize' => $this->config->getValueInt(Application::APP_ID, AttachmentService::MAX_SIZE_KEY, self::DEFAULT_MAX_ATTACHMENT_SIZE),
			],
		];
	}
}
