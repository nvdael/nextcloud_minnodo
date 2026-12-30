<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\Categories;
use OCA\Minnodo\Db\Kind;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Table;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Import\ImportedTask;
use OCA\Minnodo\Import\ImportError;
use OCA\Minnodo\Import\ImportSource;
use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Position;
use OCA\Minnodo\Sync\Repeat;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Sync\Uuid;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\ITempManager;
use Psr\Log\LoggerInterface;

/**
 * Writes what an ImportSource reads (docs/nextcloud-app.md#importing). The client goes through the
 * lists one by one and through their tasks page by page, so no request takes long.
 *
 * Everything is written as mutations the server makes, so the rules and limits of any change
 * apply, and the clients receive it with their next sync. The IDs are derived from the user and the
 * IDs in the source, so nothing comes twice: not when a step is done again after a lost connection,
 * and not when the user imports again. What is there already stays as it is, and what the user
 * deleted since then comes back.
 *
 * @psalm-import-type MinnodoImportedTasks from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoImportedFiles from \OCA\Minnodo\ResponseDefinitions
 */
final class ImportService {
	public function __construct(
		private readonly MutationService $mutations,
		private readonly NewUserService $newUsers,
		private readonly DoubleImports $doubles,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly AttachmentService $attachments,
		private readonly AdminSettings $settings,
		private readonly UserL10n $l10n,
		private readonly ITimeFactory $time,
		private readonly ITempManager $temp,
		private readonly LoggerInterface $logger,
	) {
	}

	/**
	 * Makes the list that a list of the source is imported into. The source's default list goes
	 * into the user's own list Tasks.
	 *
	 * @return string the list's ID in Minnodo
	 * @throws ImportError
	 */
	public function list(string $userId, ImportSource $source, string $listId): string {
		foreach ($source->lists() as $list) {
			if ($list->id !== $listId) {
				continue;
			}
			// The user may import before their first sync, which makes Tasks and To Do's categories.
			$this->newUsers->ensure($userId);
			if ($list->isDefault) {
				foreach ($this->rows->liveRowsWhere(Tables::lists(), ['owner_id' => $userId]) as $row) {
					if ($row->bool('isDefault')) {
						return $row->id;
					}
				}
			}
			[$id, $row] = $this->place($userId, $source, Tables::lists(), $listId);
			if ($row !== null) {
				return $id;
			}
			$this->apply($userId, 'list', $id, Timestamp::now($this->time), [
				'name' => self::line($list->name, Tables::LIST_NAME_LENGTH) ?? $this->l10n->get($userId)->t('Untitled'),
			]);
			return $id;
		}
		throw ImportError::notFound('The source has no such list');
	}

	/**
	 * Imports a page of the tasks of a list, with their steps, reminders and categories.
	 *
	 * @param string $listId the list in the source
	 * @param string $intoListId the list in Minnodo, from list()
	 * @param string $cursor from the page before, or empty for the first
	 * @param string $timeZone the user's IANA time zone
	 * @return MinnodoImportedTasks
	 * @throws ImportError
	 */
	public function tasks(string $userId, ImportSource $source, string $listId, string $intoListId, string $cursor, bool $completed, string $timeZone): array {
		if (!Uuid::isValid($intoListId)) {
			throw ImportError::invalid('intoListId must be a UUID in lower case');
		}
		if (!Kind::isTimeZone($timeZone)) {
			throw ImportError::invalid('timeZone must be an IANA time zone');
		}
		$zone = new \DateTimeZone($timeZone);
		$page = $source->tasks($listId, $cursor, $zone);
		$tasks = array_values(array_filter($page->tasks, static fn (ImportedTask $task): bool => $completed || $task->completedAt === null));

		$this->addCategories($userId, $tasks);
		$doubles = $this->doubles->find($intoListId, $tasks);
		$imported = 0;
		$skipped = 0;
		$withFiles = [];
		$problem = null;
		foreach ($tasks as $task) {
			try {
				$done = $this->task($userId, $source, $intoListId, $task, $zone, $doubles);
			} catch (\Exception $e) {
				// One task that goes wrong must not keep the rest out.
				$this->logger->error('A task could not be imported', ['app' => Application::APP_ID, 'exception' => $e]);
				$problem = $e;
				$done = false;
			}
			if (!$done) {
				$skipped++;
				continue;
			}
			$imported++;
			if ($task->hasFiles) {
				$withFiles[] = $task->id;
			}
		}
		if ($imported === 0 && $problem !== null) {
			// Then it is not the task, but for example the database.
			throw $problem;
		}
		return ['imported' => $imported, 'skipped' => $skipped, 'withFiles' => $withFiles, 'cursor' => $page->cursor];
	}

	/**
	 * Imports the files of a task that was imported.
	 *
	 * @param string $listId the list in the source
	 * @param string $taskId the task in the source
	 * @return MinnodoImportedFiles
	 * @throws ImportError
	 */
	public function files(string $userId, ImportSource $source, string $listId, string $taskId): array {
		[$into, $row] = $this->place($userId, $source, Tables::tasks(), $taskId);
		if ($row === null) {
			throw ImportError::notFound('The task was not imported, or is deleted');
		}
		$imported = 0;
		$skipped = [];
		foreach ($source->files($listId, $taskId) as $file) {
			$id = self::derivedId("$into/file/$file->id");
			if ($this->rows->find(Tables::attachments(), $id) !== null) {
				$imported++;
				continue;
			}
			if ($file->size > $this->settings->maxAttachmentSize()) {
				$skipped[] = $file->name;
				continue;
			}
			$path = $this->temp->getTemporaryFile();
			if ($path === false) {
				throw new \RuntimeException('There is no room for a temporary file');
			}
			try {
				$source->download($listId, $taskId, $file->id, $path);
				// PHP may still know the file as empty, from before the download.
				clearstatcache(true, $path);
				$this->attachments->upload($userId, $into, $id, $file->name, $path);
				$imported++;
			} catch (AttachmentError) {
				// Too large after all, no room left, or a name Minnodo does not take.
				$skipped[] = $file->name;
			} catch (ImportError $e) {
				if ($e->error !== 'sourceFailed' && $e->error !== 'notFound') {
					throw $e;
				}
				// The source does not give this file, now or later.
				$skipped[] = $file->name;
			} finally {
				if (is_file($path)) {
					unlink($path);
				}
			}
		}
		return ['imported' => $imported, 'skipped' => $skipped];
	}

	/**
	 * @param list<Row> $doubles from DoubleImports::find()
	 * @return bool false when Minnodo refused the task
	 */
	private function task(string $userId, ImportSource $source, string $listId, ImportedTask $task, \DateTimeZone $timeZone, array $doubles): bool {
		[$id, $row] = $this->place($userId, $source, Tables::tasks(), $task->id);
		$title = self::line($task->title, Tables::TASK_TITLE_LENGTH) ?? $this->l10n->get($userId)->t('Untitled');
		if ($row === null && !$this->addTask($userId, $id, $listId, $task, $title, $timeZone)) {
			return false;
		}
		// Also for a task that was there: the import may have stopped between it and its steps.
		$this->addDetails($userId, $id, $task, $timeZone);
		$this->doubles->remove($userId, $doubles, $task, $title);
		return true;
	}

	/**
	 * @return bool false when Minnodo refused the task
	 */
	private function addTask(string $userId, string $id, string $listId, ImportedTask $task, string $title, \DateTimeZone $timeZone): bool {
		$open = $task->completedAt === null;
		// A completed task has had its next one; opening and completing it again must not make another.
		$repeat = $open ? $task->repeat : null;
		$dueDate = $task->dueDate;
		if ($repeat !== null && $dueDate === null) {
			// As for a repeat the user sets on a task without a due date.
			$dueDate = $this->time->now()->setTimezone($timeZone)->format('Y-m-d');
		}
		// The moment of creation as clock: it becomes the task's createdAt, and any change the user
		// makes later is newer.
		return $this->apply($userId, 'task', $id, $task->createdAt, [
			'listId' => $listId,
			'title' => $title,
			'note' => mb_substr($task->note, 0, Tables::NOTE_LENGTH),
			'important' => $task->important,
			'dueDate' => $dueDate,
			'repeat' => $repeat,
			'categories' => self::categoryNames($task),
			'position' => Position::byMoment($task->createdAt),
			'completedAt' => $task->completedAt === null ? null : Timestamp::toIso($task->completedAt),
		]);
	}

	/**
	 * Adds the steps and the reminder of an imported task that are not there yet.
	 */
	private function addDetails(string $userId, string $id, ImportedTask $task, \DateTimeZone $timeZone): void {
		// Also the deleted ones: a step the user deleted from a task they kept stays away.
		$have = $task->steps === [] ? [] : array_map(static fn (Row $step): string => $step->id, $this->rows->rowsWhere(Tables::steps(), ['task_id' => $id]));
		foreach (array_slice($task->steps, 0, Tables::STEPS_PER_TASK) as $index => $step) {
			$title = self::line($step->title, Tables::STEP_TITLE_LENGTH);
			$stepId = self::derivedId("$id/step/$step->id");
			if ($title !== null && !in_array($stepId, $have, true)) {
				$this->apply($userId, 'step', $stepId, $task->createdAt, [
					'taskId' => $id,
					'title' => $title,
					'done' => $step->done,
					'position' => Position::byIndex($index),
				]);
			}
		}
		// The other app has already given the reminders of the past.
		if ($task->completedAt === null && $task->reminderAt !== null && $task->reminderAt > Timestamp::now($this->time)
			&& $this->rows->find(Tables::taskPrefs(), $id, $userId) === null) {
			$this->apply($userId, 'taskPref', $id, $task->createdAt, [
				'reminderAt' => Timestamp::toIso($task->reminderAt),
				'reminderTimeZone' => $timeZone->getName(),
			]);
		}
	}

	/**
	 * Gives the user the categories of these tasks that they do not have yet, each in the colour a
	 * new category gets.
	 *
	 * @param list<ImportedTask> $tasks
	 */
	private function addCategories(string $userId, array $tasks): void {
		$names = array_merge(...array_map(self::categoryNames(...), $tasks));
		if ($names === []) {
			return;
		}
		$have = [];
		$colors = [];
		foreach ($this->rows->liveRowsOfUser(Tables::categories(), $userId) as $category) {
			$have[mb_strtolower($category->string('name'))] = true;
			$colors[] = $category->string('color');
		}
		foreach ($names as $name) {
			$key = mb_strtolower($name);
			if (!isset($have[$key])) {
				$have[$key] = true;
				$color = Categories::nextColor($colors);
				$colors[] = $color;
				$now = Timestamp::now($this->time);
				$this->apply($userId, 'category', Uuid::v7($now), $now, [
					'name' => $name,
					'color' => $color,
				]);
			}
		}
	}

	/**
	 * The names of a task's categories as Minnodo takes them: each once, and not too many.
	 *
	 * @return list<string>
	 */
	private static function categoryNames(ImportedTask $task): array {
		$names = [];
		foreach ($task->categories as $name) {
			$name = self::line($name, Categories::MAX_NAME_LENGTH);
			if ($name !== null) {
				$names[mb_strtolower($name)] ??= $name;
			}
		}
		return array_slice(array_values($names), 0, Categories::MAX_COUNT);
	}

	/**
	 * @param array<string, mixed> $fields
	 * @return bool false when the mutation was rejected
	 */
	private function apply(string $userId, string $type, string $id, int $clock, array $fields): bool {
		$mutation = Mutation::server($type, $id, new Clock(max(1, $clock), Clock::IMPORT_DEVICE), $fields);
		return $this->mutations->applyServer($userId, $mutation)['status'] !== 'rejected';
	}

	/**
	 * A text as one line within a limit, or null when nothing is left.
	 */
	private static function line(string $text, int $maxLength): ?string {
		$text = trim(mb_substr(trim(preg_replace('/\s+/u', ' ', $text) ?? ''), 0, $maxLength));
		return $text === '' ? null : $text;
	}

	/**
	 * Where a list or task of the source is in Minnodo, or can go: its ID, and its row when it was
	 * imported before. When the user no longer has that one, it gets the next ID, because a deleted
	 * row never comes back.
	 *
	 * @return array{string, ?Row}
	 */
	private function place(string $userId, ImportSource $source, Table $table, string $sourceId): array {
		for ($number = 1; ; $number++) {
			$id = self::derivedId("import/$userId/{$source->id()}/$table->type/$number/$sourceId");
			$row = $this->rows->find($table, $id);
			if ($row === null) {
				return [$id, null];
			}
			$listId = $table === Tables::lists() ? $row->id : $row->string('listId');
			if (!$row->isDeleted() && $this->access->role($listId, $userId) !== null) {
				return [$id, $row];
			}
		}
	}

	private static function derivedId(string $name): string {
		return Uuid::v5(Repeat::NAMESPACE, $name);
	}
}
