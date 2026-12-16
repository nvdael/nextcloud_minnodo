<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Controller\ShareController;
use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Service\ShareError;
use OCA\Minnodo\Service\ShareService;
use OCP\AppFramework\Http;
use OCP\IConfig;
use OCP\IDBConnection;
use OCP\IGroupManager;
use OCP\IRequest;
use OCP\IUser;
use OCP\IUserManager;
use OCP\IUserSession;
use OCP\Server;

/**
 * Sharing a list: members, groups, leaving, the invite link, the server's sharing settings, and
 * users and groups that are deleted (docs/spec.md#sharing-and-assigning, docs/api.md#sharing).
 */
final class ShareTest extends SyncTestCase {
	private const OTHER_GROUP = 'minnodo-test-group-2';

	private ShareService $shares;
	private RowStore $rows;
	private AccessStore $access;
	/** @var array<string, ?string> the sharing settings a test changed, as they were */
	private array $savedSettings = [];

	protected function setUp(): void {
		parent::setUp();
		$this->shares = Server::get(ShareService::class);
		$this->rows = Server::get(RowStore::class);
		$this->access = Server::get(AccessStore::class);
	}

	protected function tearDown(): void {
		$config = Server::get(IConfig::class);
		foreach ($this->savedSettings as $key => $value) {
			if ($value === null) {
				$config->deleteAppValue('core', $key);
			} else {
				$config->setAppValue('core', $key, $value);
			}
		}
		Server::get(IUserSession::class)->setUser(null);
		Server::get(IGroupManager::class)->get(self::OTHER_GROUP)?->delete();
		Server::get(IUserManager::class)->get(self::DORA)?->delete();
		$this->setGroupMembers(self::GROUP, [self::BRAM, self::CARL]);
		parent::tearDown();
	}

	public function testAddingAUserGivesThemTheListItsTasksAndMembers(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);

		$member = $this->shares->addMember(self::ANNA, $listId, 'user', self::BRAM);
		$this->assertSame([
			'listId' => $listId,
			'type' => 'user',
			'principal' => self::BRAM,
			'displayName' => self::BRAM,
			'state' => 'member',
			'addedBy' => self::ANNA,
			'deletedAt' => null,
		], array_diff_key($member, ['id' => true, 'createdAt' => true, 'seq' => true]));
		// Adding them again changes nothing.
		$this->assertSame($member['id'], $this->shares->addMember(self::ANNA, $listId, 'user', self::BRAM)['id']);

		$bram = $this->syncAs(self::BRAM);
		$this->assertSame(self::ANNA, $this->rowWithId($bram['lists'], $listId)['ownerId']);
		$this->assertSame($taskId, $this->rowWithId($bram['tasks'], $taskId)['id']);
		$this->assertSame([$member['id']], array_column($bram['members'], 'id'));
		$this->assertContains(['listId' => $listId, 'role' => 'member', 'granted' => true], array_map(
			fn (array $access): array => array_diff_key($access, ['seq' => true]),
			$bram['access'],
		));
		$this->assertContains(['id' => self::ANNA, 'displayName' => self::ANNA], $bram['people']);
		$this->assertSame([$member['id']], array_column($this->syncAs(self::ANNA)['members'], 'id'));

		// A member changes tasks, but not the list itself.
		$this->makeTask(self::BRAM, $listId, 'Bread');
		$this->assertRejected('forbidden', $this->send(self::BRAM, 'list', 'upsert', $listId, self::T + 100, ['name' => 'Mine now']));
		$this->assertRejected('forbidden', $this->send(self::BRAM, 'list', 'delete', $listId, self::T + 100));
	}

	public function testOnlyTheOwnerManagesWhoHasAccess(): void {
		$listId = $this->makeList(self::ANNA);
		$memberId = $this->share($listId, self::BRAM);

		$this->assertShareError('forbidden', fn () => $this->shares->addMember(self::BRAM, $listId, 'user', self::CARL));
		$this->assertShareError('forbidden', fn () => $this->shares->removeMember(self::BRAM, $listId, $memberId));
		$this->assertShareError('forbidden', fn () => $this->shares->stopSharing(self::BRAM, $listId));
		$this->assertShareError('forbidden', fn () => $this->shares->enableInvite(self::BRAM, $listId));
		$this->assertShareError('forbidden', fn () => $this->shares->disableInvite(self::BRAM, $listId));
		$this->assertShareError('notFound', fn () => $this->shares->addMember(self::CARL, $listId, 'user', self::CARL));
		$this->assertShareError('notFound', fn () => $this->shares->addMember(self::ANNA, self::newId(), 'user', self::BRAM));

		$this->assertShareError('invalid', fn () => $this->shares->addMember(self::ANNA, $listId, 'circle', self::BRAM));
		$this->assertShareError('invalid', fn () => $this->shares->addMember(self::ANNA, $listId, 'user', self::ANNA));
		$this->assertShareError('invalid', fn () => $this->shares->addMember(self::ANNA, $listId, 'user', 'minnodo-test-nobody'));
		$this->assertShareError('invalid', fn () => $this->shares->addMember(self::ANNA, $listId, 'group', 'minnodo-test-no-group'));
		$this->assertShareError('notFound', fn () => $this->shares->removeMember(self::ANNA, $listId, self::newId()));

		$this->assertShareError('defaultList', fn () => $this->shares->addMember(self::ANNA, $this->defaultListId(self::ANNA), 'user', self::BRAM));
		$this->assertShareError('defaultList', fn () => $this->shares->enableInvite(self::ANNA, $this->defaultListId(self::ANNA)));
	}

	public function testAccessThroughAGroupFollowsTheGroup(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$member = $this->shares->addMember(self::ANNA, $listId, 'group', self::GROUP);
		$this->assertSame(self::GROUP, $member['displayName']);
		$this->assertSame('member', $this->access->role($listId, self::BRAM));
		$this->assertSame('member', $this->access->role($listId, self::CARL));
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 100, ['assigneeId' => self::CARL]));
		$cursor = $this->syncAs(self::ANNA)['cursor'];

		// Carl leaves the group: he loses the list, and is no longer assigned its task.
		$this->setGroupMembers(self::GROUP, [self::BRAM]);
		$this->assertNull($this->access->role($listId, self::CARL));
		$this->assertSame('member', $this->access->role($listId, self::BRAM));
		$this->assertNull($this->rowWithId($this->syncAs(self::ANNA, $cursor)['tasks'], $taskId)['assigneeId']);
		$this->assertContains(['listId' => $listId, 'role' => 'member', 'granted' => false], array_map(
			fn (array $access): array => array_diff_key($access, ['seq' => true]),
			$this->syncAs(self::CARL)['access'],
		));

		// Back in the group, he has it again.
		$this->setGroupMembers(self::GROUP, [self::BRAM, self::CARL]);
		$this->assertSame('member', $this->access->role($listId, self::CARL));
	}

	public function testADeletedGroupIsNoLongerAMember(): void {
		$listId = $this->makeList(self::ANNA);
		$this->setGroupMembers(self::OTHER_GROUP, [self::CARL]);
		$member = $this->shares->addMember(self::ANNA, $listId, 'group', self::OTHER_GROUP);
		$this->assertSame('member', $this->access->role($listId, self::CARL));

		Server::get(IGroupManager::class)->get(self::OTHER_GROUP)?->delete();
		$this->assertNull($this->access->role($listId, self::CARL));
		$qb = Server::get(IDBConnection::class)->getQueryBuilder();
		$qb->select('deleted_at', 'deleted_by')->from(Tables::members()->name)
			->where($qb->expr()->eq('id', $qb->createNamedParameter($member['id'])));
		$row = $qb->executeQuery()->fetch();
		$this->assertIsArray($row);
		$this->assertNotNull($row['deleted_at']);
		$this->assertSame(self::ANNA, $row['deleted_by']);
	}

	public function testAMemberLeaves(): void {
		$listId = $this->makeList(self::ANNA);
		$this->shares->addMember(self::ANNA, $listId, 'group', self::GROUP);
		$this->share($listId, self::BRAM);

		// Bram is a member in his own right and through the group; leaving ends both.
		$this->shares->leave(self::BRAM, $listId);
		$this->assertNull($this->access->role($listId, self::BRAM));
		$this->assertSame('member', $this->access->role($listId, self::CARL));
		$left = $this->rows->liveRowsWhere(Tables::members(), ['list_id' => $listId, 'type' => 'user']);
		$this->assertSame([[self::BRAM, 'left']], array_map(fn ($row): array => [$row->string('principal'), $row->string('state')], $left));
		// Carl leaves the list he has through the group; then he no longer has it to leave.
		$this->shares->leave(self::CARL, $listId);
		$this->assertNull($this->access->role($listId, self::CARL));
		$this->assertShareError('notFound', fn () => $this->shares->leave(self::CARL, $listId));

		$this->assertShareError('invalid', fn () => $this->shares->leave(self::ANNA, $listId));

		// The owner adds him back.
		$this->share($listId, self::BRAM);
		$this->assertSame('member', $this->access->role($listId, self::BRAM));
		$users = $this->rows->liveRowsWhere(Tables::members(), ['list_id' => $listId, 'type' => 'user', 'principal' => self::BRAM]);
		$this->assertSame(['member'], array_map(fn ($row): string => $row->string('state'), $users));
	}

	public function testRemovingMembersAndStoppingSharing(): void {
		$listId = $this->makeList(self::ANNA);
		$this->shares->addMember(self::ANNA, $listId, 'group', self::GROUP);
		$bramId = $this->share($listId, self::BRAM);
		$this->shares->enableInvite(self::ANNA, $listId);

		// Bram is still in the group.
		$this->shares->removeMember(self::ANNA, $listId, $bramId);
		$this->assertSame('member', $this->access->role($listId, self::BRAM));
		$this->shares->removeMember(self::ANNA, $listId, $bramId);

		$this->shares->stopSharing(self::ANNA, $listId);
		$this->assertNull($this->access->role($listId, self::BRAM));
		$this->assertNull($this->access->role($listId, self::CARL));
		$this->assertSame('owner', $this->access->role($listId, self::ANNA));
		$this->assertSame([], $this->rows->liveRowsInList(Tables::members(), $listId));
		$this->assertNull($this->rowWithId($this->syncAs(self::ANNA)['lists'], $listId)['inviteToken']);
	}

	public function testJoiningWithAnInviteLink(): void {
		$listId = $this->makeList(self::ANNA, 'Holiday');
		$link = $this->shares->enableInvite(self::ANNA, $listId);
		$this->assertMatchesRegularExpression('/^[0-9A-Za-z]{32}$/', $link['token']);
		$this->assertStringEndsWith('/apps/minnodo/invite/' . $link['token'], $link['url']);
		$this->assertSame($link['token'], $this->rowWithId($this->syncAs(self::ANNA)['lists'], $listId)['inviteToken']);

		$this->assertSame([
			'listId' => $listId,
			'name' => 'Holiday',
			'ownerId' => self::ANNA,
			'ownerName' => self::ANNA,
			'memberCount' => 0,
			'isMember' => false,
		], $this->shares->invite(self::CARL, $link['token']));

		$this->assertSame($listId, $this->shares->join(self::CARL, $link['token']));
		$this->assertSame($listId, $this->shares->join(self::CARL, $link['token']));
		$this->assertSame('member', $this->access->role($listId, self::CARL));
		$this->assertCount(1, $this->rows->liveRowsInList(Tables::members(), $listId));
		$invite = $this->shares->invite(self::CARL, $link['token']);
		$this->assertSame(1, $invite['memberCount']);
		$this->assertTrue($invite['isMember']);
		// Only the owner sees the link.
		$this->assertNull($this->rowWithId($this->syncAs(self::CARL)['lists'], $listId)['inviteToken']);

		// A new link: the old one stops working.
		$newLink = $this->shares->enableInvite(self::ANNA, $listId);
		$this->assertNotSame($link['token'], $newLink['token']);
		$this->assertShareError('notFound', fn () => $this->shares->invite(self::BRAM, $link['token']));
		$this->assertShareError('notFound', fn () => $this->shares->join(self::BRAM, $link['token']));

		// Off.
		$this->shares->disableInvite(self::ANNA, $listId);
		$this->assertShareError('notFound', fn () => $this->shares->join(self::BRAM, $newLink['token']));
		$this->assertShareError('notFound', fn () => $this->shares->join(self::BRAM, 'not-a-token'));
		$this->assertNull($this->access->role($listId, self::BRAM));
	}

	public function testAWrongInviteTokenCountsTowardsBruteForceProtection(): void {
		$controller = new ShareController(Server::get(IRequest::class), $this->shares, self::BRAM);
		$response = $controller->join(str_repeat('a', 32));
		$this->assertSame(Http::STATUS_NOT_FOUND, $response->getStatus());
		$this->assertSame('notFound', $response->getData()['error']);
		$this->assertTrue($response->isThrottled());
		$this->assertTrue($controller->invite('wrong')->isThrottled());
	}

	public function testSharingFollowsTheServersSettings(): void {
		$listId = $this->makeList(self::ANNA);
		$link = $this->shares->enableInvite(self::ANNA, $listId);

		$this->setShareSetting('shareapi_allow_group_sharing', 'no');
		$this->assertShareError('forbidden', fn () => $this->shares->addMember(self::ANNA, $listId, 'group', self::GROUP));
		$this->setShareSetting('shareapi_allow_group_sharing', 'yes');

		// Anna has no group in common with Bram.
		$this->setShareSetting('shareapi_only_share_with_group_members', 'yes');
		$this->assertShareError('forbidden', fn () => $this->shares->addMember(self::ANNA, $listId, 'user', self::BRAM));
		$this->assertShareError('forbidden', fn () => $this->shares->addMember(self::ANNA, $listId, 'group', self::GROUP));
		$this->setGroupMembers(self::GROUP, [self::ANNA, self::BRAM, self::CARL]);
		$this->share($listId, self::BRAM);
		$this->shares->addMember(self::ANNA, $listId, 'group', self::GROUP);
		$this->setShareSetting('shareapi_only_share_with_group_members', 'no');

		// Sharing turned off: no sharing, and the invite link stops working.
		$this->setShareSetting('shareapi_enabled', 'no');
		$this->assertShareError('forbidden', fn () => $this->shares->addMember(self::ANNA, $listId, 'user', self::CARL));
		$this->assertShareError('forbidden', fn () => $this->shares->enableInvite(self::ANNA, $listId));
		$this->assertShareError('notFound', fn () => $this->shares->join(self::CARL, $link['token']));
		$this->assertSame([], $this->shares->sharees(self::ANNA, 'minnodo-test'));
	}

	public function testFindingWhomToShareWith(): void {
		$this->logIn(self::ANNA);
		$found = $this->shares->sharees(self::ANNA, 'minnodo-test');
		$this->assertContains(['type' => 'user', 'id' => self::BRAM, 'displayName' => self::BRAM], $found);
		$this->assertContains(['type' => 'user', 'id' => self::CARL, 'displayName' => self::CARL], $found);
		$this->assertContains(['type' => 'group', 'id' => self::GROUP, 'displayName' => self::GROUP], $found);
		$this->assertNotContains(self::ANNA, array_column($found, 'id'));
		$this->assertSame(count($found), count(array_unique(array_map(fn (array $s): string => $s['type'] . ':' . $s['id'], $found))));

		$this->setShareSetting('shareapi_allow_group_sharing', 'no');
		$this->assertNotContains('group', array_column($this->shares->sharees(self::ANNA, 'minnodo-test'), 'type'));
	}

	public function testATaskMovedOutOfASharedListReachesItsMembers(): void {
		$shared = $this->makeList(self::ANNA, 'Shared');
		$private = $this->makeList(self::ANNA, 'Private');
		$taskId = $this->makeTask(self::ANNA, $shared);
		$this->share($shared, self::BRAM);
		$bramCursor = $this->syncAs(self::BRAM)['cursor'];
		$annaCursor = $this->syncAs(self::ANNA)['cursor'];

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 100, ['listId' => $private]));
		$bram = $this->syncAs(self::BRAM, $bramCursor);
		$this->assertSame([], $bram['tasks']);
		$this->assertSame([['taskId' => $taskId, 'fromListId' => $shared]], array_map(
			fn (array $move): array => array_diff_key($move, ['seq' => true]),
			$bram['taskMoves'],
		));
		$this->assertSame([], $this->syncAs(self::ANNA, $annaCursor)['taskMoves']);
		$this->assertSame([], $this->syncAs(self::CARL)['taskMoves']);

		// Moved back, the task is Bram's to see again.
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 200, ['listId' => $shared]));
		$this->assertSame($taskId, $this->rowWithId($this->syncAs(self::BRAM, $bramCursor)['tasks'], $taskId)['id']);
		$this->assertSame([], $this->syncAs(self::BRAM)['taskMoves']);
	}

	public function testASnapshotHasEverythingOfOneList(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$stepId = $this->makeStep(self::ANNA, $taskId);
		$deletedId = $this->makeTask(self::ANNA, $listId, 'Gone');
		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $deletedId, self::T + 100));
		$this->makeTask(self::ANNA, $this->makeList(self::ANNA, 'Other'));
		$memberId = $this->share($listId, self::BRAM);

		$snapshot = $this->sync->snapshot(self::BRAM, $listId);
		$this->assertNotNull($snapshot);
		$this->assertSame([$listId], array_column($snapshot['lists'], 'id'));
		$this->assertSame([$memberId], array_column($snapshot['members'], 'id'));
		$this->assertSame([$taskId], array_column($snapshot['tasks'], 'id'));
		$this->assertSame([$stepId], array_column($snapshot['steps'], 'id'));
		$this->assertSame([self::ANNA, self::BRAM], array_column($snapshot['people'], 'id'));
		$this->assertNull($this->sync->snapshot(self::CARL, $listId));
	}

	public function testTheUsersOfAListAreWhomTasksCanBeAssignedTo(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$bramId = $this->share($listId, self::BRAM);

		$this->assertSame([
			['id' => self::ANNA, 'displayName' => self::ANNA, 'role' => 'owner'],
			['id' => self::BRAM, 'displayName' => self::BRAM, 'role' => 'member'],
		], $this->shares->users(self::BRAM, $listId));
		$this->assertShareError('notFound', fn () => $this->shares->users(self::CARL, $listId));

		$this->assertRejected('invalid', $this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 100, ['assigneeId' => self::CARL]));
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 200, ['assigneeId' => self::BRAM]));
		$this->assertSame(self::BRAM, $this->rowWithId($this->syncAs(self::BRAM)['tasks'], $taskId)['assigneeId']);

		// Removed, Bram is no longer assigned the task.
		$this->shares->removeMember(self::ANNA, $listId, $bramId);
		$this->assertNull($this->rowWithId($this->syncAs(self::ANNA)['tasks'], $taskId)['assigneeId']);
	}

	public function testADeletedUsersListsGoToTheirFirstMemberOrAreDeleted(): void {
		$users = Server::get(IUserManager::class);
		$users->createUser(self::DORA, 'minnodo-test-password-' . self::DORA);
		$doraDefault = $this->defaultListId(self::DORA);

		// The group came first, but the first member added as a user gets the list.
		$handedOver = $this->makeList(self::DORA, 'Handed over');
		$this->shares->addMember(self::DORA, $handedOver, 'group', self::GROUP);
		$this->share($handedOver, self::ANNA);
		$this->share($handedOver, self::BRAM);
		$alone = $this->makeList(self::DORA, 'Alone');
		$aloneTask = $this->makeTask(self::DORA, $alone);

		// Dora is a member of Anna's list, made a task in it and is assigned it.
		$annas = $this->makeList(self::ANNA, 'Anna’s');
		$this->share($annas, self::DORA);
		$doraTask = $this->makeTask(self::DORA, $annas, 'Paint', ['assigneeId' => self::DORA]);

		$users->get(self::DORA)?->delete();

		$list = $this->rows->find(Tables::lists(), $handedOver);
		$this->assertNotNull($list);
		$this->assertSame(self::ANNA, $list->string('ownerId'));
		$this->assertSame('owner', $this->access->role($handedOver, self::ANNA));
		$this->assertSame('member', $this->access->role($handedOver, self::BRAM));
		$this->assertSame('member', $this->access->role($handedOver, self::CARL));
		$this->assertSame([], $this->rows->liveRowsWhere(Tables::members(), ['list_id' => $handedOver, 'principal' => self::ANNA]));

		foreach ([$alone, $doraDefault] as $deletedList) {
			$this->assertTrue($this->rows->find(Tables::lists(), $deletedList)?->isDeleted());
		}
		$this->assertTrue($this->rows->find(Tables::tasks(), $aloneTask)?->isDeleted());

		$anna = $this->syncAs(self::ANNA);
		$task = $this->rowWithId($anna['tasks'], $doraTask);
		$this->assertSame(self::DORA, $task['createdBy']);
		$this->assertNull($task['assigneeId']);
		$this->assertContains(['id' => self::DORA, 'displayName' => 'Deleted user'], $anna['people']);
		$this->assertSame([], $this->rows->liveRowsWhere(Tables::members(), ['list_id' => $annas, 'principal' => self::DORA]));
		$this->assertSame([], $this->access->listIdsOfUser(self::DORA));
		$this->assertSame([], $this->rows->rowsWhere(Tables::categories(), ['user_id' => self::DORA]));
	}

	/**
	 * @param callable(): mixed $call
	 */
	private function assertShareError(string $error, callable $call): void {
		try {
			$call();
		} catch (ShareError $e) {
			$this->assertSame($error, $e->error, $e->getMessage());
			return;
		}
		$this->fail("Expected the error $error");
	}

	private function defaultListId(string $userId): string {
		foreach ($this->syncAs($userId)['lists'] as $list) {
			if ($list['isDefault']) {
				return $list['id'];
			}
		}
		$this->fail("$userId has no default list");
	}

	/**
	 * Gives a group exactly these users, and makes it when it does not exist.
	 *
	 * @param list<string> $userIds
	 */
	private function setGroupMembers(string $groupId, array $userIds): void {
		$groups = Server::get(IGroupManager::class);
		$users = Server::get(IUserManager::class);
		$group = $groups->get($groupId) ?? $groups->createGroup($groupId) ?? throw new \RuntimeException("Cannot make $groupId");
		foreach ($group->getUsers() as $user) {
			if (!in_array($user->getUID(), $userIds, true)) {
				$group->removeUser($user);
			}
		}
		foreach ($userIds as $userId) {
			$user = $users->get($userId);
			if ($user instanceof IUser && !$group->inGroup($user)) {
				$group->addUser($user);
			}
		}
	}

	private function setShareSetting(string $key, string $value): void {
		$config = Server::get(IConfig::class);
		if (!array_key_exists($key, $this->savedSettings)) {
			$keys = $config->getAppKeys('core');
			$this->savedSettings[$key] = in_array($key, $keys, true) ? $config->getAppValue('core', $key) : null;
		}
		$config->setAppValue('core', $key, $value);
	}

	private function logIn(string $userId): void {
		Server::get(IUserSession::class)->setUser(Server::get(IUserManager::class)->get($userId));
	}
}
