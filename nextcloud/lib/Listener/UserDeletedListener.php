<?php

declare(strict_types=1);

namespace OCA\Minnodo\Listener;

use OCA\Minnodo\Service\DirectoryService;
use OCP\EventDispatcher\Event;
use OCP\EventDispatcher\IEventListener;
use OCP\User\Events\UserDeletedEvent;

/**
 * Removes the data of a user who is deleted from Nextcloud, and hands over the lists they owned
 * (docs/spec.md#users-that-are-deleted).
 *
 * @template-implements IEventListener<UserDeletedEvent>
 */
final class UserDeletedListener implements IEventListener {
	public function __construct(
		private readonly DirectoryService $service,
	) {
	}

	#[\Override]
	public function handle(Event $event): void {
		$this->service->userDeleted($event->getUid());
	}
}
