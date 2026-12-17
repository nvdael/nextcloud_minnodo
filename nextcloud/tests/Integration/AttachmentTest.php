<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Controller\AttachmentController;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Service\AttachmentError;
use OCA\Minnodo\Service\AttachmentService;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\Http\FileDisplayResponse;
use OCP\IAppConfig;
use OCP\IRequest;
use OCP\IUserManager;
use OCP\Server;

/**
 * The files of tasks: adding, opening and deleting them, the limits, and what happens to them with
 * their task (docs/spec.md#attachments, docs/sync.md#attachments).
 */
final class AttachmentTest extends SyncTestCase {
	private AttachmentService $attachments;
	/** @var list<string> */
	private array $tempFiles = [];

	protected function setUp(): void {
		parent::setUp();
		$this->attachments = Server::get(AttachmentService::class);
		$this->resetLimits();
	}

	protected function tearDown(): void {
		$this->resetLimits();
		foreach ($this->tempFiles as $file) {
			if (is_file($file)) {
				unlink($file);
			}
		}
		Server::get(IUserManager::class)->get(self::DORA)?->delete();
		parent::tearDown();
	}

	public function testEveryMemberSeesAndOpensAFileAMemberAdded(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$this->share($listId, self::BRAM);

		$row = $this->upload(self::BRAM, $taskId, 'Shopping notes.txt', 'Oat milk, not soy');
		$this->assertSame('text/plain', $row->string('mimeType'));
		$this->assertSame(17, $row->int('size'));
		$this->assertSame(self::BRAM, $row->string('uploadedBy'));

		$changes = $this->syncAs(self::ANNA);
		$attachment = $this->rowWithId($changes['attachments'], $row->id);
		$this->assertSame($taskId, $attachment['taskId']);
		$this->assertSame('Shopping notes.txt', $attachment['name']);
		$this->assertSame(17, $attachment['size']);
		$this->assertNull($attachment['deletedAt']);
		$this->assertContains(self::BRAM, array_column($changes['people'], 'id'));

		[, $file] = $this->attachments->open(self::ANNA, $row->id);
		$this->assertSame('Oat milk, not soy', $file->getContent());
		$this->assertSame('application/pdf', $this->upload(self::ANNA, $taskId, 'Receipt.PDF', '%PDF')->string('mimeType'));
	}

	public function testSendingTheSameIdAgainReturnsTheAttachment(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$id = self::newId();
		$first = $this->upload(self::ANNA, $taskId, 'a.txt', 'one', $id);
		$again = $this->upload(self::ANNA, $taskId, 'a.txt', 'one', $id);
		$this->assertSame($first->seq, $again->seq);
		$this->assertCount(1, $this->syncAs(self::ANNA)['attachments']);

		$other = $this->makeTask(self::ANNA, $this->makeList(self::ANNA, 'Other'));
		$this->assertError('invalid', fn () => $this->upload(self::ANNA, $other, 'a.txt', 'one', $id));
		$this->assertError('invalid', fn () => $this->upload(self::ANNA, $other, 'b.txt', 'two', $taskId));
		$this->assertError('invalid', fn () => $this->upload(self::ANNA, $other, 'b.txt', 'two', 'not-a-uuid'));
	}

	public function testOnlyMembersOfTheTasksListAddAndOpenFiles(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$row = $this->upload(self::ANNA, $taskId, 'a.txt', 'one');

		$this->assertError('forbidden', fn () => $this->upload(self::CARL, $taskId, 'b.txt', 'two'));
		$this->assertError('forbidden', fn () => $this->attachments->open(self::CARL, $row->id));
		$this->assertError('notFound', fn () => $this->upload(self::ANNA, self::newId(), 'b.txt', 'two'));
		$this->assertError('notFound', fn () => $this->attachments->open(self::ANNA, self::newId()));
		$this->assertSame([], $this->syncAs(self::CARL)['attachments']);

		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $taskId, self::T + 1000));
		$this->assertError('notFound', fn () => $this->upload(self::ANNA, $taskId, 'b.txt', 'two'));
	}

	public function testAFileKeepsOnlyItsNameWithoutFolders(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$this->assertSame('report.pdf', $this->upload(self::ANNA, $taskId, 'C:\\Users\\Anna\\report.pdf', '%PDF')->string('name'));
		$this->assertSame('notes.txt', $this->upload(self::ANNA, $taskId, '/home/anna/notes.txt', 'x')->string('name'));
		$this->assertSame('No extension', $this->upload(self::ANNA, $taskId, 'No extension', 'x')->string('name'));
		$this->assertError('invalid', fn () => $this->upload(self::ANNA, $taskId, '   ', 'x'));
		$this->assertError('invalid', fn () => $this->upload(self::ANNA, $taskId, str_repeat('é', 256), 'x'));
		$this->assertSame(str_repeat('é', 255), $this->upload(self::ANNA, $taskId, str_repeat('é', 255), 'x')->string('name'));
	}

	public function testTheAdministratorsLimitsRefuseWhatDoesNotFit(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$this->share($listId, self::BRAM);
		$config = Server::get(IAppConfig::class);

		$config->setValueInt('minnodo', AttachmentService::MAX_SIZE_KEY, 10);
		$this->assertError('tooLarge', fn () => $this->upload(self::ANNA, $taskId, 'big.txt', '12345678901'));
		$this->assertSame(10, $this->upload(self::ANNA, $taskId, 'fits.txt', '1234567890')->int('size'));

		$config->setValueInt('minnodo', AttachmentService::QUOTA_KEY, 15);
		$this->assertError('quotaExceeded', fn () => $this->upload(self::ANNA, $taskId, 'more.txt', '123456'));
		// The quota counts what each user added, in every list.
		$bram = $this->upload(self::BRAM, $taskId, 'bram.txt', '1234567890');
		$this->assertSame(5, $this->upload(self::ANNA, $taskId, 'rest.txt', '12345')->int('size'));

		// Deleting a file frees its space.
		$this->assertApplied($this->send(self::ANNA, 'attachment', 'delete', $bram->id, self::T + 1000));
		$this->assertSame(10, $this->upload(self::BRAM, $taskId, 'again.txt', '1234567890')->int('size'));
		$this->assertCount(3, array_filter($this->syncAs(self::ANNA)['attachments'], fn (array $a): bool => $a['deletedAt'] === null));
		$this->assertSame(['fits.txt', 'rest.txt', 'again.txt'], $this->filesInFolder());
	}

	public function testAnyMemberDeletesAFile(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$this->share($listId, self::BRAM);
		$row = $this->upload(self::ANNA, $taskId, 'a.txt', 'one');
		$cursor = $this->syncAs(self::BRAM)['cursor'];

		$this->assertRejected('forbidden', $this->send(self::CARL, 'attachment', 'delete', $row->id, self::T + 1000));
		$this->assertRejected('invalid', $this->send(self::BRAM, 'attachment', 'upsert', $row->id, self::T + 1000, ['name' => 'b.txt']));
		$this->assertApplied($this->send(self::BRAM, 'attachment', 'delete', $row->id, self::T + 1000));
		$this->assertIgnored($this->send(self::ANNA, 'attachment', 'delete', $row->id, self::T + 2000));
		$this->assertIgnored($this->send(self::ANNA, 'attachment', 'delete', self::newId(), self::T + 2000));

		$this->assertNotNull($this->rowWithId($this->syncAs(self::BRAM, $cursor)['attachments'], $row->id)['deletedAt']);
		$this->assertError('notFound', fn () => $this->attachments->open(self::ANNA, $row->id));
		$this->assertSame([], $this->filesInFolder());
		$this->assertError('notFound', fn () => $this->upload(self::ANNA, $taskId, 'a.txt', 'one', $row->id));
	}

	public function testTheFilesGoWithTheirTaskOrList(): void {
		$listId = $this->makeList(self::ANNA);
		$first = $this->makeTask(self::ANNA, $listId);
		$second = $this->makeTask(self::ANNA, $listId, 'Bread');
		$this->upload(self::ANNA, $first, 'first.txt', 'x');
		$this->upload(self::ANNA, $second, 'second.txt', 'x');

		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $first, self::T + 1000));
		$this->assertSame(['second.txt'], $this->filesInFolder());
		$this->assertApplied($this->send(self::ANNA, 'list', 'delete', $listId, self::T + 2000));
		$this->assertSame([], $this->filesInFolder());
		$this->assertSame([], array_filter($this->syncAs(self::ANNA)['attachments'], fn (array $a): bool => $a['deletedAt'] === null));
	}

	public function testTheFilesOfADeletedUsersListsGoWithThem(): void {
		$users = Server::get(IUserManager::class);
		$users->createUser(self::DORA, 'minnodo-test-password-' . self::DORA);
		$doraFile = $this->upload(self::DORA, $this->makeTask(self::DORA, $this->makeList(self::DORA, 'Dora alone')), 'dora.txt', 'x');
		$annaList = $this->makeList(self::ANNA);
		$this->share($annaList, self::DORA);
		$inAnna = $this->upload(self::DORA, $this->makeTask(self::ANNA, $annaList), 'in anna.txt', 'x');

		$users->get(self::DORA)?->delete();
		$folder = self::appData()->getFolder(AttachmentService::FOLDER);
		$this->assertFalse($folder->fileExists($doraFile->id));
		// The file Dora added to Anna's list stays with the list.
		$this->assertTrue($folder->fileExists($inAnna->id));
	}

	public function testFilesFollowTheirTaskToAnotherList(): void {
		$from = $this->makeList(self::ANNA, 'From');
		$to = $this->makeList(self::ANNA, 'To');
		$this->share($to, self::CARL);
		$taskId = $this->makeTask(self::ANNA, $from);
		$row = $this->upload(self::ANNA, $taskId, 'a.txt', 'one');
		$cursor = $this->syncAs(self::CARL)['cursor'];

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 1000, ['listId' => $to]));
		$this->assertSame($taskId, $this->rowWithId($this->syncAs(self::CARL, $cursor)['attachments'], $row->id)['taskId']);
		[, $file] = $this->attachments->open(self::CARL, $row->id);
		$this->assertSame('one', $file->getContent());

		// A list someone is given comes with its files.
		$this->share($from, self::BRAM);
		$fromTask = $this->makeTask(self::ANNA, $from, 'Bread');
		$fromFile = $this->upload(self::ANNA, $fromTask, 'b.txt', 'two');
		$snapshot = $this->sync->snapshot(self::BRAM, $from);
		$this->assertNotNull($snapshot);
		$this->assertSame([$fromFile->id], array_column($snapshot['attachments'], 'id'));
	}

	public function testTheCleanupRemovesFilesWithoutAnAttachment(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$row = $this->upload(self::ANNA, $taskId, 'kept.txt', 'x');
		$stray = self::newId();
		self::appData()->getFolder(AttachmentService::FOLDER)->newFile($stray, 'left behind');

		// A file that may still be uploading is kept.
		$this->assertSame(0, $this->attachments->removeOrphans((time() - 3600) * 1000));
		$this->assertSame(1, $this->attachments->removeOrphans((time() + 10) * 1000));
		$this->assertFalse(self::appData()->getFolder(AttachmentService::FOLDER)->fileExists($stray));
		$this->assertTrue(self::appData()->getFolder(AttachmentService::FOLDER)->fileExists($row->id));
	}

	public function testTheControllerUploadsAndServesFilesAsDownloads(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$id = self::newId();
		$response = $this->controller(self::ANNA, [
			'name' => 'Café "menu".txt', 'type' => 'text/html', 'tmp_name' => $this->tempFile('<b>soup</b>'), 'error' => UPLOAD_ERR_OK, 'size' => 11,
		])->upload($taskId, $id);
		$this->assertSame(Http::STATUS_OK, $response->getStatus());
		$this->assertSame('Café "menu".txt', $response->getData()['name']);
		// The server decides the type, not the browser.
		$this->assertSame('text/plain', $response->getData()['mimeType']);

		$download = $this->controller(self::ANNA)->content($id);
		$this->assertInstanceOf(FileDisplayResponse::class, $download);
		$headers = $download->getHeaders();
		$this->assertSame('text/plain', $headers['Content-Type']);
		$this->assertSame('attachment; filename="Caf_ _menu_.txt"; filename*=UTF-8\'\'Caf%C3%A9%20%22menu%22.txt', $headers['Content-Disposition']);

		$this->assertErrorResponse(Http::STATUS_NOT_FOUND, 'notFound', $this->controller(self::ANNA)->content(self::newId()));
		$this->assertErrorResponse(Http::STATUS_FORBIDDEN, 'forbidden', $this->controller(self::CARL)->content($id));
		$this->assertErrorResponse(Http::STATUS_BAD_REQUEST, 'invalid', $this->controller(self::ANNA)->upload($taskId, self::newId()));
		$this->assertErrorResponse(Http::STATUS_REQUEST_ENTITY_TOO_LARGE, 'tooLarge', $this->controller(self::ANNA, [
			'name' => 'big.bin', 'type' => '', 'tmp_name' => '', 'error' => UPLOAD_ERR_INI_SIZE, 'size' => 0,
		])->upload($taskId, self::newId()));
		Server::get(IAppConfig::class)->setValueInt('minnodo', AttachmentService::QUOTA_KEY, 5);
		$this->assertErrorResponse(Http::STATUS_INSUFFICIENT_STORAGE, 'quotaExceeded', $this->controller(self::ANNA, [
			'name' => 'more.txt', 'type' => '', 'tmp_name' => $this->tempFile('more'), 'error' => UPLOAD_ERR_OK, 'size' => 4,
		])->upload($taskId, self::newId()));
	}

	/**
	 * Uploads a file with this content, as the controller would hand it over.
	 */
	private function upload(string $userId, string $taskId, string $name, string $content, ?string $id = null): Row {
		return $this->attachments->upload($userId, $taskId, $id ?? self::newId(), $name, $this->tempFile($content));
	}

	private function tempFile(string $content): string {
		$path = tempnam(sys_get_temp_dir(), 'minnodo-test-');
		if ($path === false) {
			throw new \RuntimeException('No temporary file');
		}
		file_put_contents($path, $content);
		$this->tempFiles[] = $path;
		return $path;
	}

	/**
	 * The names of the attachments whose files are in the app's folder, in the order they were added.
	 *
	 * @return list<string>
	 */
	private function filesInFolder(): array {
		$names = [];
		foreach ($this->syncAs(self::ANNA)['attachments'] as $attachment) {
			if (self::appData()->getFolder(AttachmentService::FOLDER)->fileExists($attachment['id'])) {
				$names[] = $attachment['name'];
			}
		}
		return $names;
	}

	/**
	 * @param ?array<string, string|int> $file what PHP gives for the uploaded file, if any
	 */
	private function controller(string $userId, ?array $file = null): AttachmentController {
		$request = $this->createStub(IRequest::class);
		$request->method('getUploadedFile')->willReturn($file);
		$request->method('getHeader')->willReturn('');
		return new AttachmentController($request, $this->attachments, $userId);
	}

	private function assertError(string $error, callable $call): void {
		try {
			$call();
			$this->fail("Expected the error $error");
		} catch (AttachmentError $e) {
			$this->assertSame($error, $e->error, $e->getMessage());
		}
	}

	private function assertErrorResponse(int $status, string $error, DataResponse|FileDisplayResponse $response): void {
		$this->assertInstanceOf(DataResponse::class, $response);
		$this->assertSame($status, $response->getStatus());
		$data = $response->getData();
		$this->assertIsArray($data);
		$this->assertSame($error, $data['error'] ?? null);
	}

	private function resetLimits(): void {
		$config = Server::get(IAppConfig::class);
		$config->deleteKey('minnodo', AttachmentService::MAX_SIZE_KEY);
		$config->deleteKey('minnodo', AttachmentService::QUOTA_KEY);
	}
}
