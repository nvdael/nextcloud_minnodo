<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\EventStore;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Db\TTransactional;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\IDBConnection;
use OCP\IUserManager;

/**
 * Follows changes to Nextcloud's users and groups: access to lists shared with a group follows
 * the group, and a user who is deleted leaves no data behind (docs/spec.md#users-that-are-deleted).
 */
final class DirectoryService {
	use TTransactional;

	public function __construct(
		private readonly IDBConnection $db,
		private readonly ChangeCounter $counter,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly AccessService $accessService,
		private readonly EventStore $events,
		private readonly AttachmentService $attachments,
		private readonly IUserManager $users,
		private readonly ITimeFactory $time,
	) {
	}

	/**
	 * A user joined or left a group.
	 */
	public function groupsChanged(string $userId): void {
		$this->atomic(function () use ($userId): void {
			$this->counter->next();
			$this->accessService->rebuildUser($userId);
		}, $this->db);
	}

	/**
	 * A group was deleted: it is no longer a member of any list.
	 */
	public function groupDeleted(string $groupId): void {
		$this->atomic(function () use ($groupId): void {
			$this->counter->next();
			$members = Tables::members();
			$listIds = [];
			foreach ($this->rows->liveRowsWhere($members, ['type' => 'group', 'principal' => $groupId]) as $member) {
				$this->rows->markDeleted($members, $member->id, $member->string('addedBy'), $this->now(), $this->counter->next());
				$listIds[] = $member->string('listId');
			}
			foreach (array_unique($listIds) as $listId) {
				$this->accessService->rebuildList($listId);
			}
		}, $this->db);
	}

	/**
	 * A user was deleted. Each list they owned goes to the member who was added to it first as a
	 * user, not through a group; a list without one is deleted, and so is their default list. They
	 * stop being a member anywhere, and their personal data goes. Tasks they created or completed
	 * keep their user ID, which clients show as "Deleted user".
	 */
	public function userDeleted(string $userId): void {
		$this->atomic(function () use ($userId): void {
			$this->counter->next();
			$lists = Tables::lists();
			$members = Tables::members();

			foreach ($this->rows->liveRowsWhere($lists, ['owner_id' => $userId]) as $list) {
				$heir = $list->bool('isDefault') ? null : $this->heir($list);
				if ($heir === null) {
					$this->deleteList($list, $userId);
				} else {
					$this->rows->markDeleted($members, $heir->id, $userId, $this->now(), $this->counter->next());
					$this->rows->update($lists, $list, ['ownerId' => $heir->string('principal')], $this->clock(), $this->counter->next());
					$this->accessService->rebuildList($list->id);
				}
			}

			$listIds = [];
			foreach ($this->rows->liveRowsWhere($members, ['type' => 'user', 'principal' => $userId]) as $member) {
				$this->rows->markDeleted($members, $member->id, $userId, $this->now(), $this->counter->next());
				$listIds[] = $member->string('listId');
			}
			foreach (array_unique(array_merge($listIds, $this->access->listIdsOfUser($userId))) as $listId) {
				$this->accessService->rebuildList($listId);
			}

			$this->access->removeUser($userId);
			foreach ([Tables::listPrefs(), Tables::listGroups(), Tables::taskPrefs(), Tables::categories(), Tables::settings()] as $personal) {
				$this->rows->removeRowsOfUser($personal, $userId);
			}
			$this->events->removeUser($userId);
		}, $this->db);
	}

	/**
	 * The member who gets a list when its owner is deleted: the first one added as a user who
	 * still exists.
	 */
	private function heir(Row $list): ?Row {
		$candidates = array_filter(
			$this->rows->liveRowsWhere(Tables::members(), ['list_id' => $list->id, 'type' => 'user', 'state' => 'member']),
			fn (Row $member): bool => $this->users->userExists($member->string('principal')),
		);
		usort($candidates, fn (Row $a, Row $b): int => [$a->int('createdAt'), $a->seq] <=> [$b->int('createdAt'), $b->seq]);
		return $candidates[0] ?? null;
	}

	/**
	 * Deletes a list and its tasks, with their attachments, as the owner would.
	 */
	private function deleteList(Row $list, string $userId): void {
		$tasks = Tables::tasks();
		foreach ($this->rows->liveIdsInList($tasks, $list->id) as $taskId) {
			$this->rows->markDeleted($tasks, $taskId, $userId, $this->now(), $this->counter->next());
			$this->attachments->deleteOfTask($taskId, $userId, $this->now());
		}
		$this->rows->markDeleted(Tables::lists(), $list->id, $userId, $this->now(), $this->counter->next());
	}

	private function clock(): Clock {
		return new Clock($this->now(), Clock::SERVER_DEVICE);
	}

	private function now(): int {
		return Timestamp::now($this->time);
	}
}
