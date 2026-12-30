<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Controller\ImportController;
use OCA\Minnodo\Import\ImportSources;
use OCA\Minnodo\Import\MicrosoftTodo;
use OCA\Minnodo\Service\AdminSettings;
use OCA\Minnodo\Service\AttachmentService;
use OCA\Minnodo\Service\ImportService;
use OCA\Minnodo\Service\MutationService;
use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Repeat;
use OCA\Minnodo\Sync\Uuid;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\Http\Client\IClient;
use OCP\Http\Client\IClientService;
use OCP\Http\Client\IResponse;
use OCP\IAppConfig;
use OCP\IRequest;
use OCP\ISession;
use OCP\Server;
use Psr\Log\AbstractLogger;
use Psr\Log\LoggerInterface;

/**
 * Importing from Microsoft To Do, with a stand-in for Microsoft's servers
 * (docs/spec.md#importing).
 */
final class ImportTest extends SyncTestCase {
	private const CLIENT_ID = '11111111-2222-4333-8444-555555555555';
	private const GRAPH = 'https://graph.microsoft.com/v1.0/me/todo/lists';
	private const LOGIN = 'https://login.microsoftonline.com/common/oauth2/v2.0';

	/** @var array<string, array{int, mixed}> what Microsoft answers, by address without its query */
	private array $answers = [];
	/** @var list<array{string, array<string, mixed>}> the requests Microsoft got */
	private array $requests = [];
	/** @var array<string, mixed> */
	private array $session = [];
	private ImportController $controller;
	private LoggerInterface $logger;
	/** @var list<array<array-key, mixed>> the context of what was logged */
	private array $logged = [];

	protected function setUp(): void {
		parent::setUp();
		$this->resetConfig();
		Server::get(AdminSettings::class)->setMicrosoftClientId(self::CLIENT_ID);
		$this->answers = [
			self::LOGIN . '/devicecode' => [200, ['device_code' => 'secret-device-code', 'user_code' => 'ABCD1234', 'verification_uri' => 'https://www.microsoft.com/link', 'interval' => 5]],
			self::LOGIN . '/token' => [200, ['access_token' => 'secret-token', 'expires_in' => 3600]],
			self::GRAPH => [200, ['value' => [
				['id' => 'LT=', 'displayName' => 'Tasks', 'wellknownListName' => 'defaultList'],
				['id' => 'LF=', 'displayName' => 'Flagged email', 'wellknownListName' => 'flaggedEmails'],
				['id' => 'LG=', 'displayName' => '🛒 Groceries', 'wellknownListName' => 'none'],
			]]],
		];
		$this->logger = new class(function (array $context): void {
			$this->logged[] = $context;
		}) extends AbstractLogger {
			public function __construct(
				private readonly \Closure $log,
			) {
			}

			#[\Override]
			public function log($level, string|\Stringable $message, array $context = []): void {
				($this->log)($context);
			}
		};
		$this->controller = $this->controller();
	}

	protected function tearDown(): void {
		$this->resetConfig();
		parent::tearDown();
	}

	public function testWithoutAClientIdThereIsNothingToImportFrom(): void {
		$this->assertSame([['id' => 'microsoftTodo', 'name' => 'Microsoft To Do']], $this->controller->sources()->getData());

		Server::get(AdminSettings::class)->setMicrosoftClientId(null);
		$this->assertSame([], $this->controller->sources()->getData());
		$this->assertError(Http::STATUS_NOT_FOUND, 'notFound', $this->controller->signIn(MicrosoftTodo::ID));
		$this->assertSame([], $this->requests);
	}

	public function testSigningInWithACode(): void {
		$this->assertError(Http::STATUS_CONFLICT, 'notSignedIn', $this->controller->checkSignIn(MicrosoftTodo::ID));
		$this->assertSame(['code' => 'ABCD1234', 'url' => 'https://www.microsoft.com/link', 'interval' => 5], $this->controller->signIn(MicrosoftTodo::ID)->getData());

		$this->answers[self::LOGIN . '/token'] = [400, ['error' => 'authorization_pending']];
		$this->assertSame(['status' => 'waiting', 'interval' => 5], $this->controller->checkSignIn(MicrosoftTodo::ID)->getData());
		$this->answers[self::LOGIN . '/token'] = [400, ['error' => 'slow_down']];
		$this->assertSame(['status' => 'waiting', 'interval' => 10], $this->controller->checkSignIn(MicrosoftTodo::ID)->getData());
		$this->assertError(Http::STATUS_CONFLICT, 'notSignedIn', $this->controller->lists(MicrosoftTodo::ID));

		$this->answers[self::LOGIN . '/token'] = [200, ['access_token' => 'secret-token', 'expires_in' => 3600]];
		$this->assertSame('signedIn', $this->controller->checkSignIn(MicrosoftTodo::ID)->getData()['status']);
		$this->assertSame([
			['id' => 'LT=', 'name' => 'Tasks', 'isDefault' => true],
			['id' => 'LG=', 'name' => '🛒 Groceries', 'isDefault' => false],
		], $this->controller->lists(MicrosoftTodo::ID)->getData());

		$this->controller->signOut(MicrosoftTodo::ID);
		$this->assertSame([], $this->session);
		$this->assertError(Http::STATUS_CONFLICT, 'notSignedIn', $this->controller->lists(MicrosoftTodo::ID));
	}

	public function testDecliningAndWaitingTooLong(): void {
		foreach (['authorization_declined' => 'declined', 'expired_token' => 'expired'] as $error => $status) {
			$this->controller->signIn(MicrosoftTodo::ID);
			$this->answers[self::LOGIN . '/token'] = [400, ['error' => $error]];
			$this->assertSame($status, $this->controller->checkSignIn(MicrosoftTodo::ID)->getData()['status']);
			$this->assertSame([], $this->session);
		}
	}

	public function testMicrosoftsErrorsHaveTheirOwnCode(): void {
		$this->signIn();
		foreach ([401 => [409, 'notSignedIn'], 404 => [404, 'notFound'], 429 => [503, 'sourceBusy'], 500 => [503, 'sourceBusy'], 504 => [503, 'sourceBusy'], 400 => [502, 'sourceFailed']] as $answer => [$status, $error]) {
			$this->answers[self::GRAPH] = [$answer, []];
			$this->assertError($status, $error, $this->controller->lists(MicrosoftTodo::ID));
		}
		$this->answers[self::LOGIN . '/devicecode'] = [400, ['error' => 'unauthorized_client', 'error_description' => 'AADSTS700016: no such app']];
		$this->assertError(Http::STATUS_BAD_GATEWAY, 'sourceFailed', $this->controller->signIn(MicrosoftTodo::ID));
		$this->assertSame('AADSTS700016: no such app', $this->logged[count($this->logged) - 1]['error'], 'The administrator finds the reason in the log');
	}

	public function testAListWithItsTasksIsImportedOnce(): void {
		$this->signIn();
		$next = self::GRAPH . '/LG=/tasks-page-2?$skip=100';
		$future = gmdate('Y-m-d\TH:i:s', time() + 86_400);
		$this->answers[self::GRAPH . '/LG%3D/tasks'] = [200, ['@odata.nextLink' => $next, 'value' => [
			self::task('t2', 'Bread', '2025-03-02T10:00:00Z', [
				'importance' => 'high',
				'categories' => ['Weekend shop', 'weekend SHOP'],
				'recurrence' => ['pattern' => ['type' => 'daily', 'interval' => 2]],
				'isReminderOn' => true,
				'reminderDateTime' => ['dateTime' => $future, 'timeZone' => 'UTC'],
				'checklistItems' => [['id' => 's1', 'displayName' => 'Whole grain', 'isChecked' => true], ['id' => 's2', 'displayName' => 'Sliced', 'isChecked' => false]],
			]),
			self::task('t1', "  Oat\nmilk ", '2025-03-01T10:00:00Z', [
				'isReminderOn' => true,
				'reminderDateTime' => ['dateTime' => '2025-03-01T12:00:00', 'timeZone' => 'UTC'],
			]),
		]]];
		$this->answers[self::GRAPH . '/LG=/tasks-page-2'] = [200, ['value' => [
			self::task('t0', 'Eggs', '2025-02-01T10:00:00Z', [
				'status' => 'completed',
				'completedDateTime' => ['dateTime' => '2025-02-03T00:00:00.0000000', 'timeZone' => 'UTC'],
				'recurrence' => ['pattern' => ['type' => 'daily', 'interval' => 1]],
			]),
			self::task('t3', '', '2025-04-01T10:00:00Z', []),
		]]];

		$listId = $this->importList('LG=');
		$first = $this->importTasks('LG=', $listId);
		$this->assertSame(['imported' => 2, 'skipped' => 0, 'withFiles' => [], 'cursor' => $next], $first);
		$this->assertSame(['imported' => 2, 'skipped' => 0, 'withFiles' => [], 'cursor' => null], $this->importTasks('LG=', $listId, $next));

		$changes = $this->syncAs(self::ANNA);
		$this->assertSame('🛒 Groceries', $this->rowWithId($changes['lists'], $listId)['name']);
		$tasks = array_column($changes['tasks'], null, 'title');
		$this->assertCount(4, $tasks);
		uasort($tasks, static fn (array $a, array $b): int => strcmp($a['position'], $b['position']));
		$this->assertSame(['Eggs', 'Oat milk', 'Bread', 'Untitled'], array_keys($tasks));

		$bread = $tasks['Bread'];
		$this->assertTrue($bread['important']);
		$this->assertSame('2025-03-02T10:00:00.000Z', $bread['createdAt']);
		$this->assertSame(['Weekend shop'], $bread['categories']);
		$this->assertSame(['frequency' => 'daily', 'interval' => 2], $bread['repeat']);
		$this->assertNotNull($bread['dueDate'], 'A repeat needs a due date');
		$this->assertNull($bread['completedAt']);
		$this->assertSame('2025-02-03T00:00:00.000Z', $tasks['Eggs']['completedAt']);
		$this->assertNull($tasks['Eggs']['repeat']);

		$steps = $changes['steps'];
		usort($steps, static fn (array $a, array $b): int => strcmp($a['position'], $b['position']));
		$this->assertSame([['Whole grain', true], ['Sliced', false]], array_map(static fn (array $step): array => [$step['title'], $step['done']], $steps));
		$this->assertCount(1, $changes['taskPrefs'], 'A reminder of the past is left out');
		$this->assertSame($future . '.000Z', $changes['taskPrefs'][0]['reminderAt']);
		$this->assertSame('Europe/Amsterdam', $changes['taskPrefs'][0]['reminderTimeZone']);
		$names = array_column($changes['categories'], 'color', 'name');
		$this->assertSame('pink', $names['Weekend shop'], 'The first colour not in use');

		// A change made since then stays when a step is done again, and nothing comes twice.
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $bread['id'], self::T, ['title' => 'Rye bread']));
		$this->assertSame($listId, $this->importList('LG='));
		$this->assertSame($first, $this->importTasks('LG=', $listId));
		$again = $this->syncAs(self::ANNA);
		$this->assertSame('Rye bread', $this->rowWithId($again['tasks'], $bread['id'])['title']);
		$this->assertCount(4, $again['tasks']);
		$this->assertCount(2, $again['steps']);
	}

	public function testWhatTheUserDeletedComesBackAndWhatTheyChangedStays(): void {
		$this->signIn();
		$this->answers[self::GRAPH . '/LG%3D/tasks'] = [200, ['value' => [
			self::task('t1', 'Milk', '2025-03-01T10:00:00Z', ['categories' => ['Shop'], 'checklistItems' => [['id' => 's1', 'displayName' => 'Oat', 'isChecked' => false]]]),
			self::task('t2', 'Bread', '2025-03-02T10:00:00Z', []),
		]]];
		$listId = $this->importList('LG=');
		$this->importTasks('LG=', $listId);
		$before = $this->syncAs(self::ANNA);
		$ids = array_column($before['tasks'], 'id', 'title');
		$shop = array_column($before['categories'], 'id', 'name')['Shop'];
		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $ids['Milk'], self::T));
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $ids['Bread'], self::T, ['completedAt' => '2026-12-01T10:00:00.000Z']));
		$this->assertApplied($this->send(self::ANNA, 'list', 'upsert', $listId, PHP_INT_MAX >> 10, ['name' => 'Food']));
		$this->assertApplied($this->send(self::ANNA, 'category', 'upsert', $shop, PHP_INT_MAX >> 10, ['name' => 'Market']));

		$this->assertSame($listId, $this->importList('LG='));
		$this->assertSame(2, $this->importTasks('LG=', $listId)['imported']);
		$after = $this->syncAs(self::ANNA);
		$live = self::live($after['tasks']);
		$this->assertEqualsCanonicalizing(['Milk', 'Bread'], array_column($live, 'title'));
		$this->assertNotNull(array_column($live, 'completedAt', 'title')['Bread']);
		$this->assertSame('Food', $this->rowWithId($after['lists'], $listId)['name']);
		$this->assertSame('Market', $this->rowWithId($after['categories'], $shop)['name']);
		$milk = array_column($live, 'id', 'title')['Milk'];
		$this->assertContains($milk, array_column($after['steps'], 'taskId'), 'It comes back with its steps');

		// A deleted list comes back as a new one, with all its tasks.
		$this->assertApplied($this->send(self::ANNA, 'list', 'delete', $listId, self::T));
		$new = $this->importList('LG=');
		$this->assertNotSame($listId, $new);
		$this->assertSame(2, $this->importTasks('LG=', $new)['imported']);
		$tasks = self::live($this->syncAs(self::ANNA)['tasks']);
		$this->assertSame([$new, $new], array_column($tasks, 'listId'));
	}

	public function testTheDoubleTasksOfTheFirstVersionGoUnlessTheyWereTouched(): void {
		$this->signIn();
		$done = ['status' => 'completed', 'completedDateTime' => ['dateTime' => '2025-03-04T00:00:00', 'timeZone' => 'UTC']];
		$this->answers[self::GRAPH . '/LT%3D/tasks'] = [200, ['value' => [
			self::task('t1', 'Milk', '2025-03-01T10:00:00Z', ['checklistItems' => [['id' => 's1', 'displayName' => 'Oat', 'isChecked' => false]]]),
			self::task('t2', 'Bread', '2025-03-02T10:00:00Z', $done),
			self::task('t3', 'Eggs', '2025-03-03T10:00:00Z', []),
			self::task('t4', 'Salt', '2025-03-03T11:00:00Z', []),
			// The same task twice in To Do itself.
			self::task('t5', 'Twin', '2025-03-05T10:00:00Z', []),
			self::task('t6', 'Twin', '2025-03-05T10:00:00Z', []),
		]]];
		$listId = $this->importList('LT=');
		$old = [];
		foreach (['a', 'b'] as $run) {
			$old["milk-$run"] = $this->oldTask($listId, "$run/1", 'Milk', '2025-03-01T10:00:00Z');
			$this->oldRow('step', Uuid::v5(Repeat::NAMESPACE, "$run/s1"), '2025-03-01T10:00:00Z', ['taskId' => $old["milk-$run"], 'title' => 'Oat', 'position' => 'a0']);
			$old["bread-$run"] = $this->oldTask($listId, "$run/2", 'Bread', '2025-03-02T10:00:00Z', '2025-03-04T00:00:00.000Z');
			$old["eggs-$run"] = $this->oldTask($listId, "$run/3", 'Eggs', '2025-03-03T10:00:00Z');
			$old["salt-$run"] = $this->oldTask($listId, "$run/4", 'Salt', '2025-03-03T11:00:00Z');
			$old["twin-$run"] = $this->oldTask($listId, "$run/5", 'Twin', '2025-03-05T10:00:00Z');
		}
		$gone = $this->oldTask($listId, 'a/9', 'No longer in To Do', '2025-03-01T10:00:00Z');
		// Anna changed one, and put another in My Day.
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $old['eggs-a'], self::T, ['note' => 'A dozen']));
		$this->assertApplied($this->send(self::ANNA, 'taskPref', 'upsert', $old['salt-b'], self::T, ['myDayDate' => '2026-12-30']));
		$own = $this->makeTask(self::ANNA, $listId);

		for ($i = 0; $i < 2; $i++) {
			$this->assertSame(6, $this->importTasks('LT=', $listId)['imported']);
			$tasks = self::live($this->syncAs(self::ANNA)['tasks']);
			$ids = array_column($tasks, 'id');
			$this->assertEqualsCanonicalizing([$old['eggs-a'], $old['salt-b']], array_values(array_intersect($old, $ids)));
			$this->assertContains($gone, $ids);
			$this->assertContains($own, $ids);
			$this->assertCount(6 + 4, $tasks);
		}
	}

	public function testARefusedFileIsLeftOut(): void {
		$this->signIn();
		$this->answers[self::GRAPH . '/LG%3D/tasks'] = [200, ['value' => [self::task('t1', 'Taxes', '2025-03-01T10:00:00Z', ['hasAttachments' => true])]]];
		$files = self::GRAPH . '/LG%3D/tasks/t1/attachments';
		$this->answers[$files] = [200, ['value' => [['id' => 'f1', 'name' => 'link', 'size' => 1], ['id' => 'f2', 'name' => 'receipt.txt', 'size' => 12]]]];
		$this->answers[$files . '/f1/$value'] = [400, []];
		$this->answers[$files . '/f2/$value'] = [200, 'Paid in cash'];
		$listId = $this->importList('LG=');
		$this->importTasks('LG=', $listId);
		$import = fn (): DataResponse => $this->controller->importFiles(MicrosoftTodo::ID, 'LG=', 't1');
		$this->assertSame(['imported' => 1, 'skipped' => ['link']], $import()->getData());
		$this->answers[$files . '/f1/$value'] = [503, []];
		$this->assertError(Http::STATUS_SERVICE_UNAVAILABLE, 'sourceBusy', $import());
	}

	public function testTheNextPageAtAnotherAddressIsNotIgnored(): void {
		$this->signIn();
		$this->answers[self::GRAPH . '/LG%3D/tasks'] = [200, ['value' => [], '@odata.nextLink' => 'https://example.com/next']];
		$this->assertError(Http::STATUS_BAD_GATEWAY, 'sourceFailed', $this->tasksResponse('LG=', $this->importList('LG=')));
	}

	public function testTheDefaultListGoesIntoTasksWithoutCompletedOnes(): void {
		$this->signIn();
		$this->answers[self::GRAPH . '/LT%3D/tasks'] = [200, ['value' => [
			self::task('t1', 'Open', '2025-03-01T10:00:00Z', []),
			self::task('t2', 'Done', '2025-03-01T10:00:00Z', ['status' => 'completed']),
		]]];

		$listId = $this->importList('LT=');
		$this->assertSame(1, $this->importTasks('LT=', $listId, '', false)['imported']);

		$changes = $this->syncAs(self::ANNA);
		$this->assertCount(1, $changes['lists']);
		$this->assertTrue($this->rowWithId($changes['lists'], $listId)['isDefault']);
		$this->assertSame(['Open'], array_column($changes['tasks'], 'title'));
	}

	public function testFilesAreImportedUnlessTheyAreTooLarge(): void {
		$this->signIn();
		Server::get(AdminSettings::class)->setMaxAttachmentSize(100);
		$this->answers[self::GRAPH . '/LG%3D/tasks'] = [200, ['value' => [self::task('t1', 'Taxes', '2025-03-01T10:00:00Z', ['hasAttachments' => true])]]];
		$files = self::GRAPH . '/LG%3D/tasks/t1/attachments';
		$this->answers[$files] = [200, ['value' => [
			['id' => 'f1', 'name' => 'receipt.txt', 'size' => 12],
			['id' => 'f2', 'name' => 'film.mp4', 'size' => 5000],
		]]];
		$this->answers[$files . '/f1/$value'] = [200, 'Paid in cash'];

		$listId = $this->importList('LG=');
		$this->assertSame(['t1'], $this->importTasks('LG=', $listId)['withFiles']);
		for ($i = 0; $i < 2; $i++) {
			$this->assertSame(
				['imported' => 1, 'skipped' => ['film.mp4']],
				$this->controller->importFiles(MicrosoftTodo::ID, 'LG=', 't1')->getData(),
			);
		}
		$attachments = $this->syncAs(self::ANNA)['attachments'];
		$this->assertSame(['receipt.txt'], array_column($attachments, 'name'));
		[, $file] = Server::get(AttachmentService::class)->open(self::ANNA, $attachments[0]['id']);
		$this->assertSame('Paid in cash', $file->getContent());
	}

	public function testTheAccessGoesToMicrosoftOnly(): void {
		$this->signIn();
		$listId = $this->importList('LG=');
		$this->requests = [];
		foreach (['https://example.com/', 'https://graph.microsoft.com.example.com/v1.0/', 'http://localhost/'] as $cursor) {
			$this->assertError(Http::STATUS_BAD_REQUEST, 'invalid', $this->tasksResponse('LG=', $listId, $cursor));
		}
		$this->assertSame([], $this->requests);
	}

	public function testNoTasksGoIntoAListOfSomeoneElse(): void {
		$this->signIn();
		$this->answers[self::GRAPH . '/LG%3D/tasks'] = [200, ['value' => [self::task('t1', 'Milk', '2025-03-01T10:00:00Z', [])]]];
		$bramsList = $this->makeList(self::BRAM);

		$this->assertSame(1, $this->importTasks('LG=', $bramsList)['skipped']);
		$this->assertSame([], $this->syncAs(self::BRAM)['tasks']);
	}

	/** A task as version 1.1.0 imported it. */
	private function oldTask(string $listId, string $name, string $title, string $createdAt, ?string $completedAt = null): string {
		$id = Uuid::v5(Repeat::NAMESPACE, $name);
		$this->oldRow('task', $id, $createdAt, ['listId' => $listId, 'title' => $title, 'position' => 'a0', 'completedAt' => $completedAt]);
		return $id;
	}

	/**
	 * @param array<string, mixed> $fields
	 */
	private function oldRow(string $type, string $id, string $createdAt, array $fields): void {
		$clock = new Clock((int)strtotime($createdAt) * 1000, Clock::SERVER_DEVICE);
		$this->assertSame('applied', Server::get(MutationService::class)->applyServer(self::ANNA, Mutation::server($type, $id, $clock, $fields))['status']);
	}

	/**
	 * @param list<array<string, mixed>> $rows
	 * @return list<array<string, mixed>>
	 */
	private static function live(array $rows): array {
		return array_values(array_filter($rows, static fn (array $row): bool => ($row['deletedAt'] ?? null) === null));
	}

	private function signIn(): void {
		$this->controller->signIn(MicrosoftTodo::ID);
		$this->controller->checkSignIn(MicrosoftTodo::ID);
	}

	private function importList(string $listId): string {
		$response = $this->controller->importList(MicrosoftTodo::ID, $listId);
		$this->assertSame(Http::STATUS_OK, $response->getStatus());
		return $response->getData()['listId'];
	}

	/**
	 * @return array<string, mixed>
	 */
	private function importTasks(string $listId, string $into, string $cursor = '', bool $completed = true): array {
		$response = $this->tasksResponse($listId, $into, $cursor, $completed);
		$this->assertSame(Http::STATUS_OK, $response->getStatus());
		return $response->getData();
	}

	private function tasksResponse(string $listId, string $into, string $cursor = '', bool $completed = true): DataResponse {
		return $this->controller->importTasks(MicrosoftTodo::ID, $listId, $into, 'Europe/Amsterdam', $cursor, $completed);
	}

	private function assertError(int $status, string $error, DataResponse $response): void {
		$this->assertSame([$status, $error], [$response->getStatus(), $response->getData()['error'] ?? null]);
	}

	/**
	 * A task as Microsoft Graph gives it.
	 *
	 * @param array<string, mixed> $fields
	 * @return array<string, mixed>
	 */
	private static function task(string $id, string $title, string $createdAt, array $fields): array {
		return $fields + ['id' => $id, 'title' => $title, 'createdDateTime' => $createdAt, 'status' => 'notStarted', 'importance' => 'normal'];
	}

	private function controller(): ImportController {
		$session = $this->createStub(ISession::class);
		$session->method('get')->willReturnCallback(fn (string $key): mixed => $this->session[$key] ?? null);
		$session->method('set')->willReturnCallback(function (string $key, mixed $value): void {
			$this->session[$key] = $value;
		});
		$session->method('remove')->willReturnCallback(function (string $key): void {
			unset($this->session[$key]);
		});
		$client = $this->createStub(IClient::class);
		$client->method('get')->willReturnCallback($this->answer(...));
		$client->method('post')->willReturnCallback($this->answer(...));
		$clients = $this->createStub(IClientService::class);
		$clients->method('newClient')->willReturn($client);
		$source = new MicrosoftTodo($clients, $session, Server::get(AdminSettings::class), Server::get(ITimeFactory::class), $this->logger);
		return new ImportController($this->createStub(IRequest::class), new ImportSources($source), Server::get(ImportService::class), self::ANNA);
	}

	/**
	 * @param array<string, mixed> $options
	 */
	private function answer(string $url, array $options = []): IResponse {
		$this->requests[] = [$url, $options];
		if (str_starts_with($url, self::GRAPH)) {
			$this->assertSame('Bearer secret-token', $options['headers']['Authorization'] ?? null);
		} else {
			$this->assertSame(self::CLIENT_ID, $options['form_params']['client_id'] ?? null);
		}
		[$status, $data] = $this->answers[explode('?', $url)[0]] ?? $this->fail("Microsoft has no $url");
		$body = is_string($data) ? $data : json_encode($data, JSON_THROW_ON_ERROR);
		if (isset($options['sink'])) {
			file_put_contents($options['sink'], $body);
		}
		$response = $this->createStub(IResponse::class);
		$response->method('getStatusCode')->willReturn($status);
		// As Nextcloud's, it gives the body only once.
		$response->method('getBody')->willReturnOnConsecutiveCalls($body, '');
		return $response;
	}

	private function resetConfig(): void {
		$config = Server::get(IAppConfig::class);
		$config->deleteKey('minnodo', AdminSettings::MICROSOFT_CLIENT_ID_KEY);
		$config->deleteKey('minnodo', AdminSettings::MAX_ATTACHMENT_SIZE_KEY);
	}
}
