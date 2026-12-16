<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Sync\Timestamp;
use OCP\IGroupManager;
use OCP\IUserManager;

/**
 * The names of users and groups as the API gives them, and member rows. A user that no longer
 * exists is "Deleted user" in the language of whoever asks (docs/spec.md#users-that-are-deleted).
 *
 * @psalm-import-type MinnodoMember from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoPerson from \OCA\Minnodo\ResponseDefinitions
 */
final class People {
	public function __construct(
		private readonly IUserManager $users,
		private readonly IGroupManager $groups,
		private readonly UserL10n $l10n,
	) {
	}

	/**
	 * A user's display name, for the viewer.
	 */
	public function userName(string $userId, string $viewerId): string {
		return $this->users->getDisplayName($userId) ?? $this->l10n->get($viewerId)->t('Deleted user');
	}

	/**
	 * A group's display name; a group that no longer exists keeps its ID.
	 */
	public function groupName(string $groupId): string {
		return $this->groups->get($groupId)?->getDisplayName() ?? $groupId;
	}

	/**
	 * The people of a sync response or a snapshot: each user ID once, with their name.
	 *
	 * @param list<?string> $userIds
	 * @return list<MinnodoPerson>
	 */
	public function people(array $userIds, string $viewerId): array {
		$people = [];
		foreach (array_unique(array_filter($userIds, 'is_string')) as $id) {
			$people[] = ['id' => $id, 'displayName' => $this->userName($id, $viewerId)];
		}
		return $people;
	}

	/**
	 * @return MinnodoMember
	 */
	public function memberToApi(Row $row, string $viewerId): array {
		$type = $row->string('type') === 'group' ? 'group' : 'user';
		$principal = $row->string('principal');
		return [
			'id' => $row->id,
			'listId' => $row->string('listId'),
			'type' => $type,
			'principal' => $principal,
			'displayName' => $type === 'group' ? $this->groupName($principal) : $this->userName($principal, $viewerId),
			'state' => $row->string('state') === 'left' ? 'left' : 'member',
			'addedBy' => $row->string('addedBy'),
			'createdAt' => Timestamp::toIso($row->int('createdAt')),
			'seq' => $row->seq,
			'deletedAt' => $row->deletedAt === null ? null : Timestamp::toIso($row->deletedAt),
		];
	}
}
