<?php

declare(strict_types=1);

namespace OCA\Minnodo\Listener;

use OCA\Minnodo\Service\DirectoryService;
use OCP\EventDispatcher\Event;
use OCP\EventDispatcher\IEventListener;
use OCP\Group\Events\GroupDeletedEvent;
use OCP\Group\Events\UserAddedEvent;
use OCP\Group\Events\UserRemovedEvent;

/**
 * Keeps access to lists shared with a group in line with the group: a user added to it gets the
 * lists, a user removed from it loses them, and a group that is deleted is no longer a member
 * (docs/sync.md#access-that-changes).
 *
 * @template-implements IEventListener<UserAddedEvent|UserRemovedEvent|GroupDeletedEvent>
 */
final class GroupListener implements IEventListener {
	public function __construct(
		private readonly DirectoryService $service,
	) {
	}

	#[\Override]
	public function handle(Event $event): void {
		if ($event instanceof GroupDeletedEvent) {
			$this->service->groupDeleted($event->getGroup()->getGID());
		} else {
			$this->service->groupsChanged($event->getUser()->getUID());
		}
	}
}
