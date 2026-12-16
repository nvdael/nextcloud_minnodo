<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Sync\Uuid;
use OCP\AppFramework\Db\TTransactional;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\Collaboration\Collaborators\ISearch;
use OCP\IDBConnection;
use OCP\IGroupManager;
use OCP\IURLGenerator;
use OCP\IUser;
use OCP\IUserManager;
use OCP\Security\ISecureRandom;
use OCP\Share\IManager;
use OCP\Share\IShare;

/**
 * Sharing a list: members, leaving, the invite link and joining with it (docs/spec.md#sharing-and-assigning).
 * These need the server there and then, so they are endpoints and not mutations; their effects
 * reach every client through /sync. Sharing follows the server's sharing settings, as Nextcloud's
 * own shares do.
 *
 * @psalm-import-type MinnodoInvite from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoInviteLink from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoListUser from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoMember from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoSharee from \OCA\Minnodo\ResponseDefinitions
 */
final class ShareService {
	use TTransactional;

	public const TOKEN_LENGTH = 32;
	private const SHAREE_LIMIT = 25;

	public function __construct(
		private readonly IDBConnection $db,
		private readonly ChangeCounter $counter,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly AccessService $accessService,
		private readonly People $people,
		private readonly IManager $shareManager,
		private readonly ISearch $search,
		private readonly IGroupManager $groups,
		private readonly IUserManager $users,
		private readonly ISecureRandom $random,
		private readonly IURLGenerator $urls,
		private readonly ITimeFactory $time,
	) {
	}

	/**
	 * Users and groups to share with, found with Nextcloud's search for sharing, which follows the
	 * server's sharing settings. Not the caller themselves.
	 *
	 * @return list<MinnodoSharee>
	 */
	public function sharees(string $userId, string $search): array {
		if (!$this->canShare($userId)) {
			return [];
		}
		/** @var mixed $found */
		[$found] = $this->search->search($search, [IShare::TYPE_USER, IShare::TYPE_GROUP], false, self::SHAREE_LIMIT, 0);
		if (!is_array($found)) {
			return [];
		}
		$exact = isset($found['exact']) && is_array($found['exact']) ? $found['exact'] : [];
		$items = [];
		foreach (['users', 'groups'] as $kind) {
			if (isset($exact[$kind]) && is_array($exact[$kind])) {
				$items = array_merge($items, array_values($exact[$kind]));
			}
			if (isset($found[$kind]) && is_array($found[$kind])) {
				$items = array_merge($items, array_values($found[$kind]));
			}
		}

		$sharees = [];
		$seen = [];
		/** @psalm-suppress MixedAssignment each item is checked below */
		foreach ($items as $item) {
			$sharee = self::sharee($item);
			if ($sharee === null || ($sharee['type'] === 'user' && $sharee['id'] === $userId)
				|| ($sharee['type'] === 'group' && !$this->shareManager->allowGroupSharing())) {
				continue;
			}
			$key = $sharee['type'] . ':' . $sharee['id'];
			if (!array_key_exists($key, $seen)) {
				$seen[$key] = true;
				$sharees[] = $sharee;
			}
		}
		return $sharees;
	}

	/**
	 * Adds a user or a group as a member. Adding one that is a member already changes nothing.
	 *
	 * @return MinnodoMember
	 * @throws ShareError
	 */
	public function addMember(string $userId, string $listId, string $type, string $principal): array {
		if ($type !== 'user' && $type !== 'group') {
			throw ShareError::invalid('type must be user or group');
		}
		return $this->atomic(function () use ($userId, $listId, $type, $principal): array {
			$this->counter->next();
			$list = $this->ownedList($userId, $listId);
			$this->assertCanShare($userId, $list);
			if ($type === 'user') {
				$this->assertCanShareWithUser($userId, $principal);
			} else {
				$this->assertCanShareWithGroup($userId, $principal);
			}

			$members = Tables::members();
			foreach ($this->rows->liveRowsInList($members, $listId) as $member) {
				if ($member->string('type') !== $type || $member->string('principal') !== $principal) {
					continue;
				}
				if ($member->string('state') === 'member') {
					return $this->people->memberToApi($member, $userId);
				}
				// A user who left a list they had through a group is added in their own right now.
				$this->rows->markDeleted($members, $member->id, $userId, $this->now(), $this->counter->next());
			}
			$member = $this->insertMember($listId, $type, $principal, 'member', $userId);
			$this->accessService->rebuildList($listId);
			return $this->people->memberToApi($member, $userId);
		}, $this->db);
	}

	/**
	 * Removes a member. Removing one that is gone already changes nothing.
	 *
	 * @throws ShareError
	 */
	public function removeMember(string $userId, string $listId, string $memberId): void {
		$this->atomic(function () use ($userId, $listId, $memberId): void {
			$this->counter->next();
			$this->ownedList($userId, $listId);
			$members = Tables::members();
			$member = $this->rows->find($members, $memberId);
			if ($member === null || $member->string('listId') !== $listId) {
				throw ShareError::notFound('The list has no such member');
			}
			if ($member->isDeleted()) {
				return;
			}
			$this->rows->markDeleted($members, $member->id, $userId, $this->now(), $this->counter->next());
			$this->accessService->rebuildList($listId);
		}, $this->db);
	}

	/**
	 * The caller leaves a list, also one they have through a group: that is recorded as a member
	 * row of theirs with the state left. The owner cannot leave.
	 *
	 * @throws ShareError
	 */
	public function leave(string $userId, string $listId): void {
		$this->atomic(function () use ($userId, $listId): void {
			$this->counter->next();
			$role = $this->access->role($listId, $userId);
			if ($role === null) {
				throw ShareError::notFound('The list does not exist');
			}
			if ($role === 'owner') {
				throw ShareError::invalid('The owner cannot leave a list');
			}
			$members = Tables::members();
			$hasLeftRow = false;
			foreach ($this->rows->liveRowsWhere($members, ['list_id' => $listId, 'type' => 'user', 'principal' => $userId]) as $member) {
				if ($member->string('state') === 'left') {
					$hasLeftRow = true;
				} else {
					$this->rows->markDeleted($members, $member->id, $userId, $this->now(), $this->counter->next());
				}
			}
			if (!$hasLeftRow && $this->accessService->hasThroughGroup($listId, $userId)) {
				$this->insertMember($listId, 'user', $userId, 'left', $userId);
			}
			$this->accessService->rebuildList($listId);
		}, $this->db);
	}

	/**
	 * Removes every member, and turns the invite link off.
	 *
	 * @throws ShareError
	 */
	public function stopSharing(string $userId, string $listId): void {
		$this->atomic(function () use ($userId, $listId): void {
			$this->counter->next();
			$list = $this->ownedList($userId, $listId);
			$members = Tables::members();
			foreach ($this->rows->liveRowsInList($members, $listId) as $member) {
				$this->rows->markDeleted($members, $member->id, $userId, $this->now(), $this->counter->next());
			}
			$this->setToken($list, null);
			$this->accessService->rebuildList($listId);
		}, $this->db);
	}

	/**
	 * Turns the invite link on, or makes a new one: the old one stops working.
	 *
	 * @return MinnodoInviteLink
	 * @throws ShareError
	 */
	public function enableInvite(string $userId, string $listId): array {
		return $this->atomic(function () use ($userId, $listId): array {
			$this->counter->next();
			$list = $this->ownedList($userId, $listId);
			$this->assertCanShare($userId, $list);
			$token = $this->random->generate(self::TOKEN_LENGTH, ISecureRandom::CHAR_ALPHANUMERIC);
			$this->setToken($list, $token);
			return ['token' => $token, 'url' => $this->inviteUrl($token)];
		}, $this->db);
	}

	/**
	 * Turns the invite link off.
	 *
	 * @throws ShareError
	 */
	public function disableInvite(string $userId, string $listId): void {
		$this->atomic(function () use ($userId, $listId): void {
			$this->counter->next();
			$this->setToken($this->ownedList($userId, $listId), null);
		}, $this->db);
	}

	/**
	 * What an invite link is for.
	 *
	 * @return MinnodoInvite
	 * @throws ShareError
	 */
	public function invite(string $userId, string $token): array {
		$list = $this->listOfToken($token);
		$ownerId = $list->string('ownerId');
		$users = $this->access->usersOfList($list->id);
		return [
			'listId' => $list->id,
			'name' => $list->string('name'),
			'ownerId' => $ownerId,
			'ownerName' => $this->people->userName($ownerId, $userId),
			'memberCount' => count(array_filter($users, fn (array $user): bool => $user['role'] === 'member')),
			'isMember' => $this->access->role($list->id, $userId) !== null,
		];
	}

	/**
	 * The caller joins the list of an invite link, and returns its ID. Joining a list one has
	 * already changes nothing.
	 *
	 * @throws ShareError
	 */
	public function join(string $userId, string $token): string {
		return $this->atomic(function () use ($userId, $token): string {
			$this->counter->next();
			$list = $this->listOfToken($token);
			if ($this->access->role($list->id, $userId) !== null) {
				return $list->id;
			}
			$members = Tables::members();
			foreach ($this->rows->liveRowsWhere($members, ['list_id' => $list->id, 'type' => 'user', 'principal' => $userId]) as $member) {
				$this->rows->markDeleted($members, $member->id, $userId, $this->now(), $this->counter->next());
			}
			$this->insertMember($list->id, 'user', $userId, 'member', $userId);
			$this->accessService->rebuildList($list->id);
			return $list->id;
		}, $this->db);
	}

	/**
	 * Everyone who has access to a list, the owner first: whom a task can be assigned to.
	 *
	 * @return list<MinnodoListUser>
	 * @throws ShareError
	 */
	public function users(string $userId, string $listId): array {
		if ($this->access->role($listId, $userId) === null) {
			throw ShareError::notFound('The list does not exist');
		}
		$users = [];
		foreach ($this->access->usersOfList($listId) as $user) {
			$users[] = ['id' => $user['userId'], 'displayName' => $this->people->userName($user['userId'], $userId), 'role' => $user['role']];
		}
		usort($users, fn (array $a, array $b): int => [$a['role'] === 'owner' ? 0 : 1, $a['displayName']] <=> [$b['role'] === 'owner' ? 0 : 1, $b['displayName']]);
		return $users;
	}

	/**
	 * A list the caller owns.
	 *
	 * @throws ShareError
	 */
	private function ownedList(string $userId, string $listId): Row {
		$role = $this->access->role($listId, $userId);
		$list = $role === null ? null : $this->rows->find(Tables::lists(), $listId);
		if ($list === null) {
			throw ShareError::notFound('The list does not exist');
		}
		if ($role !== 'owner') {
			throw ShareError::forbidden('Only the owner can manage who has access');
		}
		return $list;
	}

	/**
	 * @throws ShareError
	 */
	private function assertCanShare(string $userId, Row $list): void {
		if ($list->bool('isDefault')) {
			throw ShareError::defaultList();
		}
		if (!$this->canShare($userId)) {
			throw ShareError::forbidden('Sharing is turned off for this user');
		}
	}

	/**
	 * Whether the server lets a user share: sharing is on, and not turned off for their groups.
	 */
	private function canShare(string $userId): bool {
		return $this->shareManager->shareApiEnabled() && !$this->shareManager->sharingDisabledForUser($userId);
	}

	/**
	 * Follows "Restrict users to only share with users in their groups", as Nextcloud's own shares
	 * do: the two must have a group in common that is not ignored for that check.
	 *
	 * @throws ShareError
	 */
	private function assertCanShareWithUser(string $userId, string $principal): void {
		$user = $this->users->get($principal);
		if ($user === null) {
			throw ShareError::invalid('No such user');
		}
		if ($principal === $userId) {
			throw ShareError::invalid('The owner has the list already');
		}
		if ($this->shareManager->shareWithGroupMembersOnly()) {
			$common = array_diff(
				array_intersect($this->groupIds($userId), $this->groups->getUserGroupIds($user)),
				$this->shareManager->shareWithGroupMembersOnlyExcludeGroupsList(),
			);
			if ($common === []) {
				throw ShareError::forbidden('Sharing is only allowed with users in your own groups');
			}
		}
	}

	/**
	 * Follows "Allow sharing with groups" and "Restrict users to only share with users in their
	 * groups", as Nextcloud's own shares do.
	 *
	 * @throws ShareError
	 */
	private function assertCanShareWithGroup(string $userId, string $groupId): void {
		if (!$this->shareManager->allowGroupSharing()) {
			throw ShareError::forbidden('Sharing with groups is turned off');
		}
		if (!$this->groups->groupExists($groupId)) {
			throw ShareError::invalid('No such group');
		}
		if ($this->shareManager->shareWithGroupMembersOnly()
			&& (!in_array($groupId, $this->groupIds($userId), true)
				|| in_array($groupId, $this->shareManager->shareWithGroupMembersOnlyExcludeGroupsList(), true))) {
			throw ShareError::forbidden('Sharing is only allowed with your own groups');
		}
	}

	/**
	 * @return list<string>
	 */
	private function groupIds(string $userId): array {
		$user = $this->users->get($userId);
		return $user instanceof IUser ? $this->groups->getUserGroupIds($user) : [];
	}

	/**
	 * The list of an invite link that is on, and that its owner may still share.
	 *
	 * @throws ShareError
	 */
	private function listOfToken(string $token): Row {
		if (preg_match('/^[0-9A-Za-z]{' . self::TOKEN_LENGTH . '}$/', $token) !== 1) {
			throw ShareError::notFound('No such invite');
		}
		$list = $this->rows->liveRowsWhere(Tables::lists(), ['invite_token' => $token])[0] ?? null;
		if ($list === null || !$this->canShare($list->string('ownerId'))) {
			throw ShareError::notFound('No such invite');
		}
		return $list;
	}

	private function setToken(Row $list, ?string $token): void {
		if ($list->nullableString('inviteToken') === $token) {
			return;
		}
		$clock = new Clock($this->now(), Clock::SERVER_DEVICE);
		$this->rows->update(Tables::lists(), $list, ['inviteToken' => $token], $clock, $this->counter->next());
	}

	/**
	 * @param 'user'|'group' $type
	 * @param 'member'|'left' $state
	 */
	private function insertMember(string $listId, string $type, string $principal, string $state, string $addedBy): Row {
		$members = Tables::members();
		$id = Uuid::v7($this->now());
		$this->rows->insert($members, $id, [
			'listId' => $listId,
			'type' => $type,
			'principal' => $principal,
			'state' => $state,
			'addedBy' => $addedBy,
			'createdAt' => $this->now(),
		], $this->counter->next(), FieldClocks::none());
		return $this->rows->find($members, $id) ?? throw new \LogicException('The new member is missing');
	}

	private function inviteUrl(string $token): string {
		return $this->urls->getAbsoluteURL($this->urls->linkToRoute('minnodo.page.index') . 'invite/' . $token);
	}

	private function now(): int {
		return Timestamp::now($this->time);
	}

	/**
	 * A user or group from Nextcloud's search for sharing.
	 *
	 * @return ?MinnodoSharee
	 */
	private static function sharee(mixed $item): ?array {
		if (!is_array($item) || !isset($item['value']) || !is_array($item['value'])) {
			return null;
		}
		$value = $item['value'];
		if (!isset($value['shareWith']) || (!is_string($value['shareWith']) && !is_int($value['shareWith']))) {
			return null;
		}
		$id = (string)$value['shareWith'];
		$name = isset($item['label']) && is_string($item['label']) && $item['label'] !== '' ? $item['label'] : $id;
		if (($value['shareType'] ?? null) === IShare::TYPE_USER) {
			return ['type' => 'user', 'id' => $id, 'displayName' => $name];
		}
		if (($value['shareType'] ?? null) === IShare::TYPE_GROUP) {
			return ['type' => 'group', 'id' => $id, 'displayName' => $name];
		}
		return null;
	}
}
