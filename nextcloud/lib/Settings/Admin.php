<?php

declare(strict_types=1);

namespace OCA\Minnodo\Settings;

use OCA\Minnodo\AppInfo\Application;
use OCP\AppFramework\Http\TemplateResponse;
use OCP\Settings\IDelegatedSettings;

/**
 * The administration page (docs/nextcloud-app.md#administration-settings). The web client's
 * admin script shows it and saves each change through the API (AdminController). An administrator
 * may hand the page to a group, as Nextcloud allows for its own pages.
 */
final class Admin implements IDelegatedSettings {
	#[\Override]
	public function getForm(): TemplateResponse {
		return new TemplateResponse(Application::APP_ID, 'admin', [], TemplateResponse::RENDER_AS_BLANK);
	}

	#[\Override]
	public function getSection(): string {
		return Application::APP_ID;
	}

	#[\Override]
	public function getPriority(): int {
		return 50;
	}

	#[\Override]
	public function getName(): ?string {
		return null;
	}

	/**
	 * None: the page saves through Minnodo's own API, which checks the values.
	 */
	#[\Override]
	public function getAuthorizedAppConfig(): array {
		return [];
	}
}
