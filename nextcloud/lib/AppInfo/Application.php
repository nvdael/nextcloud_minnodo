<?php

declare(strict_types=1);

namespace OCA\Minnodo\AppInfo;

use OCA\Minnodo\Capabilities;
use OCA\Minnodo\Dashboard\MyDayWidget;
use OCA\Minnodo\Listener\GroupListener;
use OCA\Minnodo\Listener\UserDeletedListener;
use OCA\Minnodo\Notification\Notifier;
use OCA\Minnodo\Search\TaskSearchProvider;
use OCP\AppFramework\App;
use OCP\AppFramework\Bootstrap\IBootContext;
use OCP\AppFramework\Bootstrap\IBootstrap;
use OCP\AppFramework\Bootstrap\IRegistrationContext;
use OCP\Group\Events\GroupDeletedEvent;
use OCP\Group\Events\UserAddedEvent;
use OCP\Group\Events\UserRemovedEvent;
use OCP\User\Events\UserDeletedEvent;

final class Application extends App implements IBootstrap {
	public const APP_ID = 'minnodo';

	/** @psalm-suppress PossiblyUnusedMethod Nextcloud creates the app. */
	public function __construct() {
		parent::__construct(self::APP_ID);
	}

	#[\Override]
	public function register(IRegistrationContext $context): void {
		$context->registerCapability(Capabilities::class);
		$context->registerEventListener(UserAddedEvent::class, GroupListener::class);
		$context->registerEventListener(UserRemovedEvent::class, GroupListener::class);
		$context->registerEventListener(GroupDeletedEvent::class, GroupListener::class);
		$context->registerEventListener(UserDeletedEvent::class, UserDeletedListener::class);
		$context->registerNotifierService(Notifier::class);
		$context->registerDashboardWidget(MyDayWidget::class);
		$context->registerSearchProvider(TaskSearchProvider::class);
	}

	#[\Override]
	public function boot(IBootContext $context): void {
	}
}
