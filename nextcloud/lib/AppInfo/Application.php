<?php

declare(strict_types=1);

namespace OCA\Minnodo\AppInfo;

use OCA\Minnodo\Capabilities;
use OCP\AppFramework\App;
use OCP\AppFramework\Bootstrap\IBootContext;
use OCP\AppFramework\Bootstrap\IBootstrap;
use OCP\AppFramework\Bootstrap\IRegistrationContext;

final class Application extends App implements IBootstrap {
	public const APP_ID = 'minnodo';

	/** @psalm-suppress PossiblyUnusedMethod Nextcloud creates the app. */
	public function __construct() {
		parent::__construct(self::APP_ID);
	}

	#[\Override]
	public function register(IRegistrationContext $context): void {
		$context->registerCapability(Capabilities::class);
	}

	#[\Override]
	public function boot(IBootContext $context): void {
	}
}
