<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\IGroupManager;
use OCP\IUserManager;

/**
 * Works out who has access to a list (minnodo_access) from its owner, its member rows and
 * Nextcloud's groups, and writes the difference. See docs/data-model.md#access-minnodo_access.
 *
 * Whoever loses access to a list is no longer assigned its tasks: the server clears those
 * assignments with its own clock (docs/spec.md#assigning). Their reminders on its tasks are
 * withdrawn. Every method runs inside the caller's transaction, which holds the change counter.
 */
final class AccessService {
	public function __construct(
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ChangeCounter $counter,
		private readonly IGroupManager $groups,
		private readonly IUserManager $users,
		private readonly ITimeFactory $time,
		private readonly ReminderService $reminders,
	) {
	}

	/**
	 * Brings the access rows of a list in line with its owner and members.
	 */
	public function rebuildList(string $listId): void {
		$list = $this->rows->find(Tables::lists(), $listId);
		if ($list === null || $list->isDeleted()) {
			return;
		}
		$wanted = $this->wanted($list);
		$current = $this->access->rowsOfList($listId);

		foreach ($wanted as $want) {
			$row = $current[$want['userId']] ?? null;
			if ($row === null || !$row['granted'] || $row['role'] !== $want['role']) {
				$this->access->set($listId, $want['userId'], $want['role'], true, $this->counter->next());
			}
		}
		foreach ($current as $row) {
			if ($row['granted'] && !array_key_exists($row['userId'], $wanted)) {
				$this->access->set($listId, $row['userId'], $row['role'], false, $this->counter->next());
				$this->clearAssignments($listId, $row['userId']);
				$this->reminders->withdrawList($listId, $row['userId']);
			}
		}
	}

	/**
	 * Brings the access of a user in line with their groups: for every list they have or had, and
	 * every list shared with one of their groups.
	 */
	public function rebuildUser(string $userId): void {
		$listIds = $this->access->listIdsOfUser($userId);
		$user = $this->users->get($userId);
		$groupIds = $user === null ? [] : $this->groups->getUserGroupIds($user);
		foreach ($this->rows->liveRowsWhere(Tables::members(), ['type' => 'group', 'principal' => $groupIds]) as $member) {
			$listIds[] = $member->string('listId');
		}
		foreach (array_unique($listIds) as $listId) {
			$this->rebuildList($listId);
		}
	}

	/**
	 * Whether a user has access to a list through one of its group members.
	 */
	public function hasThroughGroup(string $listId, string $userId): bool {
		$user = $this->users->get($userId);
		if ($user === null) {
			return false;
		}
		$groupIds = $this->groups->getUserGroupIds($user);
		return $this->rows->liveRowsWhere(Tables::members(), ['list_id' => $listId, 'type' => 'group', 'principal' => $groupIds]) !== [];
	}

	/**
	 * Who should have access to a list: the owner, the users who are members, and the users of the
	 * groups that are members, except those who left. Keyed by user, with the user in each value
	 * too, because PHP turns a key such as "123" into a number.
	 *
	 * @return array<string, array{userId: string, role: 'owner'|'member'}>
	 */
	private function wanted(Row $list): array {
		$members = $this->rows->liveRowsInList(Tables::members(), $list->id);
		$left = [];
		foreach ($members as $member) {
			if ($member->string('type') === 'user' && $member->string('state') === 'left') {
				$left[$member->string('principal')] = true;
			}
		}

		$wanted = [];
		foreach ($members as $member) {
			if ($member->string('state') !== 'member') {
				continue;
			}
			$principal = $member->string('principal');
			if ($member->string('type') === 'user') {
				if ($this->users->userExists($principal)) {
					$wanted[$principal] = ['userId' => $principal, 'role' => 'member'];
				}
			} else {
				// searchUsers and not getUsers: a group keeps the users it loaded, and Nextcloud tells
				// that a user was removed from it before the group forgets them.
				foreach ($this->groups->get($principal)?->searchUsers('') ?? [] as $user) {
					$userId = $user->getUID();
					if (!array_key_exists($userId, $left)) {
						$wanted[$userId] = ['userId' => $userId, 'role' => 'member'];
					}
				}
			}
		}
		$ownerId = $list->string('ownerId');
		$wanted[$ownerId] = ['userId' => $ownerId, 'role' => 'owner'];
		return $wanted;
	}

	/**
	 * Clears the assignments to a user in a list, with the server's clock.
	 */
	private function clearAssignments(string $listId, string $userId): void {
		$tasks = Tables::tasks();
		$clock = new Clock(Timestamp::now($this->time), Clock::SERVER_DEVICE);
		foreach ($this->rows->liveRowsWhere($tasks, ['list_id' => $listId, 'assignee_id' => $userId]) as $task) {
			$this->rows->update($tasks, $task, ['assigneeId' => null], $clock, $this->counter->next());
		}
	}
}
