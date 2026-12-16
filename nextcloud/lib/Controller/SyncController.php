<?php

declare(strict_types=1);

namespace OCA\Minnodo\Controller;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\MutationService;
use OCA\Minnodo\Service\SyncService;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Sync\Uuid;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\ApiRoute;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\OCSController;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\IRequest;

/**
 * GET and POST /sync: the changes since a cursor, and a batch of changes from a client. See
 * docs/api.md#sync and docs/sync.md.
 *
 * @psalm-import-type MinnodoChanges from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoError from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoMutation from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoMutationResults from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoSnapshot from \OCA\Minnodo\ResponseDefinitions
 * @psalm-suppress UnusedClass Nextcloud creates the controller for its routes.
 */
final class SyncController extends OCSController {
	public function __construct(
		IRequest $request,
		private readonly SyncService $sync,
		private readonly MutationService $mutations,
		private readonly ITimeFactory $time,
		private readonly ?string $userId,
	) {
		parent::__construct(Application::APP_ID, $request);
	}

	/**
	 * Get the changes since a cursor
	 *
	 * Every row the user may see with a change number above the cursor, in order of that number.
	 *
	 * @param string $cursor The cursor of the previous response; empty for a first sync
	 * @param int<1, 5000> $limit The most rows in one response
	 * @return DataResponse<Http::STATUS_OK, MinnodoChanges, array{}>|DataResponse<Http::STATUS_BAD_REQUEST, MinnodoError, array{}>
	 *
	 * 200: The changes
	 * 400: The cursor or the limit is not valid
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/sync')]
	public function changes(string $cursor = '', int $limit = SyncService::DEFAULT_LIMIT): DataResponse {
		/** @psalm-suppress DocblockTypeContradiction Nextcloud does not check the range of the docblock. */
		if ($limit < 1 || $limit > SyncService::MAX_LIMIT) {
			return self::invalid('limit must be from 1 to ' . SyncService::MAX_LIMIT);
		}
		try {
			return new DataResponse($this->sync->changes($this->user(), $cursor, $limit));
		} catch (\InvalidArgumentException $e) {
			return self::invalid($e->getMessage());
		}
	}

	/**
	 * Send a batch of changes
	 *
	 * The server applies each mutation on its own and answers with one result per mutation, in
	 * the same order. Sending the same batch again changes nothing.
	 *
	 * @param string $deviceId The ID of the device that made the changes, a UUID
	 * @param list<MinnodoMutation> $mutations The changes in the order they were made, at most 500
	 * @return DataResponse<Http::STATUS_OK, MinnodoMutationResults, array{}>|DataResponse<Http::STATUS_BAD_REQUEST, MinnodoError, array{}>
	 *
	 * 200: The result of each mutation
	 * 400: The device ID is not valid, or there are too many mutations
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/sync')]
	public function mutate(string $deviceId = '', array $mutations = []): DataResponse {
		if (!Uuid::isValid($deviceId)) {
			return self::invalid('deviceId must be a UUID in lower case');
		}
		if (count($mutations) > MutationService::MAX_BATCH) {
			return self::invalid('A batch has at most ' . MutationService::MAX_BATCH . ' mutations');
		}
		$results = $this->mutations->apply($this->user(), $deviceId, $mutations);
		return new DataResponse([
			'serverTime' => Timestamp::toIso(Timestamp::now($this->time)),
			'results' => $results,
		]);
	}

	/**
	 * Get everything of one list
	 *
	 * For a list the user was just given: its rows may have change numbers below the client's
	 * cursor. The list, its members, tasks and steps, the user's preferences for it and its tasks,
	 * and the people; deleted rows are left out.
	 *
	 * @param string $listId The list
	 * @return DataResponse<Http::STATUS_OK, MinnodoSnapshot, array{}>|DataResponse<Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The list and everything in it
	 * 404: The list does not exist, or the user has no access to it
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/lists/{listId}/snapshot')]
	public function snapshot(string $listId): DataResponse {
		$snapshot = $this->sync->snapshot($this->user(), $listId);
		if ($snapshot === null) {
			return new DataResponse(['error' => 'notFound', 'message' => 'The list does not exist'], Http::STATUS_NOT_FOUND);
		}
		return new DataResponse($snapshot);
	}

	private function user(): string {
		// Nextcloud lets only logged-in users reach these routes.
		return $this->userId ?? throw new \LogicException('No user is logged in');
	}

	/**
	 * @return DataResponse<Http::STATUS_BAD_REQUEST, MinnodoError, array{}>
	 */
	private static function invalid(string $message): DataResponse {
		return new DataResponse(['error' => 'invalid', 'message' => $message], Http::STATUS_BAD_REQUEST);
	}
}
