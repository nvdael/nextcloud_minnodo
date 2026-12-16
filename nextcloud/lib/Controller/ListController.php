<?php

declare(strict_types=1);

namespace OCA\Minnodo\Controller;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\EventService;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\ApiRoute;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\OCSController;
use OCP\IRequest;

/**
 * A list's requests outside POST /sync and sharing: those of its Nextcloud notifications. See
 * docs/api.md#lists.
 *
 * @psalm-suppress UnusedClass Nextcloud creates the controller for its routes.
 */
final class ListController extends OCSController {
	public function __construct(
		IRequest $request,
		private readonly EventService $events,
		private readonly ?string $userId,
	) {
		parent::__construct(Application::APP_ID, $request);
	}

	/**
	 * Withdraw the caller's notifications about a list
	 *
	 * The activity in the list and its sharing. The web client calls it when it opens a list from
	 * a notification, which counts as dealing with it: the notification goes from all of the
	 * caller's devices.
	 *
	 * @param string $listId The list
	 * @return DataResponse<Http::STATUS_OK, array{}, array{}>
	 *
	 * 200: The notifications are withdrawn, if there were any
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'DELETE', url: '/api/v1/lists/{listId}/notifications')]
	public function withdrawNotifications(string $listId): DataResponse {
		// Nextcloud lets only logged-in users reach this route.
		$userId = $this->userId ?? throw new \LogicException('No user is logged in');
		$this->events->withdrawList($listId, $userId);
		return new DataResponse([]);
	}
}
