<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\AppInfo\Application;
use OCP\Config\IUserConfig;
use OCP\IL10N;
use OCP\IUserManager;
use OCP\L10N\IFactory;

/**
 * Minnodo's translations for a user: in their language, with their locale.
 */
final class UserL10n {
	public function __construct(
		private readonly IFactory $factory,
		private readonly IUserManager $users,
		private readonly IUserConfig $userConfig,
	) {
	}

	/**
	 * Nextcloud keeps one translation object per language and app, made with the locale of the
	 * first caller, so every caller asks with the user's own locale. In a request that is always
	 * the user's.
	 */
	public function get(string $userId): IL10N {
		$language = $this->factory->getUserLanguage($this->users->get($userId));
		$locale = $this->userConfig->getValueString($userId, 'core', 'locale');
		return $this->factory->get(Application::APP_ID, $language, $locale === '' ? null : $locale);
	}
}
