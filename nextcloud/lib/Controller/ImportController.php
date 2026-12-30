<?php

declare(strict_types=1);

namespace OCA\Minnodo\Controller;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Import\ImportedList;
use OCA\Minnodo\Import\ImportError;
use OCA\Minnodo\Import\ImportSource;
use OCA\Minnodo\Import\ImportSources;
use OCA\Minnodo\Service\ImportService;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\ApiRoute;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\Attribute\UseSession;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\OCSController;
use OCP\IRequest;

/**
 * Importing from another task app, step by step (docs/api.md#importing). The access to the other
 * app is in the session, so these are for the web client.
 *
 * @psalm-import-type MinnodoError from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoImportCode from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoImportList from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoImportSignIn from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoImportSource from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoImportedFiles from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoImportedList from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoImportedTasks from \OCA\Minnodo\ResponseDefinitions
 * @psalm-suppress UnusedClass Nextcloud creates the controller for its routes.
 */
final class ImportController extends OCSController {
	public function __construct(
		IRequest $request,
		private readonly ImportSources $sources,
		private readonly ImportService $imports,
		private readonly ?string $userId,
	) {
		parent::__construct(Application::APP_ID, $request);
	}

	/**
	 * Get the task apps to import from
	 *
	 * Only those that can be used on this server.
	 *
	 * @return DataResponse<Http::STATUS_OK, list<MinnodoImportSource>, array{}>
	 *
	 * 200: The sources
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/imports')]
	public function sources(): DataResponse {
		return new DataResponse(array_map(
			static fn (ImportSource $source): array => ['id' => $source->id(), 'name' => $source->name()],
			$this->sources->available(),
		));
	}

	/**
	 * Start signing in to the other app
	 *
	 * The user enters the code on the page of the other app. An earlier sign-in is forgotten.
	 *
	 * @param string $source The source
	 * @return DataResponse<Http::STATUS_OK, MinnodoImportCode, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_NOT_FOUND|Http::STATUS_CONFLICT|Http::STATUS_BAD_GATEWAY|Http::STATUS_SERVICE_UNAVAILABLE, MinnodoError, array{}>
	 *
	 * 200: The code, the page to enter it on, and how many seconds to wait between checks
	 * 400: The request is not valid
	 * 404: There is no such source
	 * 409: Not signed in
	 * 502: The other app cannot be reached or refused
	 * 503: The other app asks to try again later
	 */
	#[NoAdminRequired]
	#[UseSession]
	#[ApiRoute(verb: 'POST', url: '/api/v1/imports/{source}/sign-in')]
	public function signIn(string $source): DataResponse {
		try {
			return new DataResponse($this->sources->get($source)->start());
		} catch (ImportError $e) {
			return self::error($e);
		}
	}

	/**
	 * Check whether the user has signed in to the other app
	 *
	 * @param string $source The source
	 * @return DataResponse<Http::STATUS_OK, MinnodoImportSignIn, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_NOT_FOUND|Http::STATUS_CONFLICT|Http::STATUS_BAD_GATEWAY|Http::STATUS_SERVICE_UNAVAILABLE, MinnodoError, array{}>
	 *
	 * 200: How far it is, and how many seconds to wait before the next check
	 * 400: The request is not valid
	 * 404: There is no such source
	 * 409: Signing in was not started
	 * 502: The other app cannot be reached or refused
	 * 503: The other app asks to try again later
	 */
	#[NoAdminRequired]
	#[UseSession]
	#[ApiRoute(verb: 'POST', url: '/api/v1/imports/{source}/sign-in/check')]
	public function checkSignIn(string $source): DataResponse {
		try {
			return new DataResponse($this->sources->get($source)->check());
		} catch (ImportError $e) {
			return self::error($e);
		}
	}

	/**
	 * Forget the access to the other app
	 *
	 * @param string $source The source
	 * @return DataResponse<Http::STATUS_OK, array{}, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_NOT_FOUND|Http::STATUS_CONFLICT|Http::STATUS_BAD_GATEWAY|Http::STATUS_SERVICE_UNAVAILABLE, MinnodoError, array{}>
	 *
	 * 200: The access is forgotten
	 * 400: The request is not valid
	 * 404: There is no such source
	 * 409: Not signed in
	 * 502: The other app cannot be reached or refused
	 * 503: The other app asks to try again later
	 */
	#[NoAdminRequired]
	#[UseSession]
	#[ApiRoute(verb: 'DELETE', url: '/api/v1/imports/{source}/sign-in')]
	public function signOut(string $source): DataResponse {
		try {
			$this->sources->get($source)->signOut();
			return new DataResponse([]);
		} catch (ImportError $e) {
			return self::error($e);
		}
	}

	/**
	 * Get the lists in the other app
	 *
	 * @param string $source The source
	 * @return DataResponse<Http::STATUS_OK, list<MinnodoImportList>, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_NOT_FOUND|Http::STATUS_CONFLICT|Http::STATUS_BAD_GATEWAY|Http::STATUS_SERVICE_UNAVAILABLE, MinnodoError, array{}>
	 *
	 * 200: The lists that can be imported
	 * 400: The request is not valid
	 * 404: There is no such source
	 * 409: Not signed in, or the access has expired
	 * 502: The other app cannot be reached or refused
	 * 503: The other app asks to try again later
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/imports/{source}/lists')]
	public function lists(string $source): DataResponse {
		try {
			return new DataResponse(array_map(
				static fn (ImportedList $list): array => ['id' => $list->id, 'name' => $list->name, 'isDefault' => $list->isDefault],
				$this->sources->get($source)->lists(),
			));
		} catch (ImportError $e) {
			return self::error($e);
		}
	}

	/**
	 * Import a list, without its tasks
	 *
	 * Makes a new list, or gives the caller's own list Tasks for the other app's default list.
	 * Doing it again in the same import gives the same list.
	 *
	 * @param string $source The source
	 * @param string $importId The import, a UUID the client made
	 * @param string $listId The list in the other app
	 * @return DataResponse<Http::STATUS_OK, MinnodoImportedList, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_NOT_FOUND|Http::STATUS_CONFLICT|Http::STATUS_BAD_GATEWAY|Http::STATUS_SERVICE_UNAVAILABLE, MinnodoError, array{}>
	 *
	 * 200: The list in Minnodo
	 * 400: The import's ID is not valid
	 * 404: There is no such source or list
	 * 409: Not signed in, or the access has expired
	 * 502: The other app cannot be reached or refused
	 * 503: The other app asks to try again later
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/imports/{source}/lists')]
	public function importList(string $source, string $importId = '', string $listId = ''): DataResponse {
		try {
			return new DataResponse(['listId' => $this->imports->list($this->user(), $this->sources->get($source), $importId, $listId)]);
		} catch (ImportError $e) {
			return self::error($e);
		}
	}

	/**
	 * Import a page of the tasks of a list
	 *
	 * With their steps, reminders and categories, not their files. Doing it again in the same
	 * import adds nothing twice.
	 *
	 * @param string $source The source
	 * @param string $importId The import, a UUID the client made
	 * @param string $listId The list in the other app
	 * @param string $intoListId The list in Minnodo
	 * @param string $timeZone The user's IANA time zone, for due dates and reminders
	 * @param string $cursor The cursor of the previous page; empty for the first
	 * @param bool $completed Whether to import completed tasks too
	 * @return DataResponse<Http::STATUS_OK, MinnodoImportedTasks, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_NOT_FOUND|Http::STATUS_CONFLICT|Http::STATUS_BAD_GATEWAY|Http::STATUS_SERVICE_UNAVAILABLE, MinnodoError, array{}>
	 *
	 * 200: How many tasks were imported, those with files, and the cursor of the next page
	 * 400: An ID, the time zone or the cursor is not valid
	 * 404: There is no such source or list
	 * 409: Not signed in, or the access has expired
	 * 502: The other app cannot be reached or refused
	 * 503: The other app asks to try again later
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/imports/{source}/tasks')]
	public function importTasks(string $source, string $importId = '', string $listId = '', string $intoListId = '', string $timeZone = '', string $cursor = '', bool $completed = true): DataResponse {
		try {
			return new DataResponse($this->imports->tasks($this->user(), $this->sources->get($source), $importId, $listId, $intoListId, $cursor, $completed, $timeZone));
		} catch (ImportError $e) {
			return self::error($e);
		}
	}

	/**
	 * Import the files of an imported task
	 *
	 * Doing it again in the same import adds nothing twice.
	 *
	 * @param string $source The source
	 * @param string $importId The import, a UUID the client made
	 * @param string $listId The list in the other app
	 * @param string $taskId The task in the other app
	 * @return DataResponse<Http::STATUS_OK, MinnodoImportedFiles, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_NOT_FOUND|Http::STATUS_CONFLICT|Http::STATUS_BAD_GATEWAY|Http::STATUS_SERVICE_UNAVAILABLE, MinnodoError, array{}>
	 *
	 * 200: How many files were imported, and the names of those that were not: they are too large or do not fit
	 * 400: The import's ID is not valid
	 * 404: There is no such source, list or task
	 * 409: Not signed in, or the access has expired
	 * 502: The other app cannot be reached or refused
	 * 503: The other app asks to try again later
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/imports/{source}/files')]
	public function importFiles(string $source, string $importId = '', string $listId = '', string $taskId = ''): DataResponse {
		try {
			return new DataResponse($this->imports->files($this->user(), $this->sources->get($source), $importId, $listId, $taskId));
		} catch (ImportError $e) {
			return self::error($e);
		}
	}

	/**
	 * @return DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_NOT_FOUND|Http::STATUS_CONFLICT|Http::STATUS_BAD_GATEWAY|Http::STATUS_SERVICE_UNAVAILABLE, MinnodoError, array{}>
	 */
	private static function error(ImportError $e): DataResponse {
		return new DataResponse(['error' => $e->error, 'message' => $e->getMessage()], $e->status());
	}

	private function user(): string {
		// Nextcloud lets only logged-in users reach these routes.
		return $this->userId ?? throw new \LogicException('No user is logged in');
	}
}
