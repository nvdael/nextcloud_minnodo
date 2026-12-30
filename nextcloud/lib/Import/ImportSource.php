<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

/**
 * Another task app that lists and tasks can be imported from (docs/nextcloud-app.md#importing). A
 * source only reads: it turns what the other app has into the neutral Imported… classes, and
 * ImportService writes those. How the user gives access to their account is the source's own; so
 * far every source signs in with a code (CodeSignIn). A new source is added to ImportSources.
 *
 * The IDs of lists, tasks and files are those of the other app. A source that no longer has access
 * throws ImportError::notSignedIn().
 */
interface ImportSource {
	/** The ID in the API, such as microsoftTodo. */
	public function id(): string;

	/** The other app's name, which is the same in every language. */
	public function name(): string;

	/** Whether it can be used on this server, for example because the administrator set it up. */
	public function isAvailable(): bool;

	/**
	 * The lists the user can import.
	 *
	 * @return list<ImportedList>
	 * @throws ImportError
	 */
	public function lists(): array;

	/**
	 * A page of the tasks of a list, completed ones too.
	 *
	 * @param string $cursor the cursor of the page before, or empty for the first page
	 * @param \DateTimeZone $timeZone the user's time zone, for due dates and reminders
	 * @throws ImportError
	 */
	public function tasks(string $listId, string $cursor, \DateTimeZone $timeZone): TaskPage;

	/**
	 * The files of a task.
	 *
	 * @return list<ImportedFile>
	 * @throws ImportError
	 */
	public function files(string $listId, string $taskId): array;

	/**
	 * Downloads a file of a task.
	 *
	 * @param string $path the file to write it to
	 * @throws ImportError
	 */
	public function download(string $listId, string $taskId, string $fileId, string $path): void;
}
