<?php

declare(strict_types=1);

namespace OCA\Minnodo;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\AdminSettings;
use OCP\App\IAppManager;
use OCP\Capabilities\ICapability;

/**
 * Minnodo's entry in Nextcloud's capabilities (docs/api.md#capabilities). Clients learn from it
 * that Minnodo is there, which API version it offers and the administrator's settings.
 *
 * @psalm-import-type MinnodoCapabilities from ResponseDefinitions
 */
final class Capabilities implements ICapability {
	/** The highest version of the API, the v1 in /api/v1. */
	public const API_VERSION = 1;

	public function __construct(
		private readonly IAppManager $apps,
		private readonly AdminSettings $settings,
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
				'pollInterval' => $this->settings->pollInterval(),
				'maxAttachmentSize' => $this->settings->maxAttachmentSize(),
			],
		];
	}
}
