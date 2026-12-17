<?php

declare(strict_types=1);

namespace OCA\Minnodo\Settings;

use OCA\Minnodo\AppInfo\Application;
use OCP\IURLGenerator;
use OCP\Settings\IIconSection;

/**
 * The section Minnodo under Administration settings, which holds the page `Admin`.
 *
 * @psalm-suppress UnusedClass Nextcloud creates it from appinfo/info.xml.
 */
final class AdminSection implements IIconSection {
	public function __construct(
		private readonly IURLGenerator $urls,
	) {
	}

	#[\Override]
	public function getID(): string {
		return Application::APP_ID;
	}

	#[\Override]
	public function getName(): string {
		return 'Minnodo';
	}

	#[\Override]
	public function getPriority(): int {
		return 80;
	}

	#[\Override]
	public function getIcon(): string {
		return $this->urls->imagePath(Application::APP_ID, 'app-dark.svg');
	}
}
