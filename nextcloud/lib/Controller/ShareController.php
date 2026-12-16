<?php

declare(strict_types=1);

namespace OCA\Minnodo\Controller;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\ShareError;
use OCA\Minnodo\Service\ShareService;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\ApiRoute;
use OCP\AppFramework\Http\Attribute\BruteForceProtection;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\OCSController;
use OCP\IRequest;

/**
 * Sharing a list: members, leaving, the invite link and joining with it. See docs/api.md#sharing.
 * Only the owner manages who has access.
 *
 * @psalm-import-type MinnodoError from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoInvite from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoInviteLink from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoJoined from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoListUser from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoMember from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoSharee from \OCA\Minnodo\ResponseDefinitions
 * @psalm-suppress UnusedClass Nextcloud creates the controller for its routes.
 */
final class ShareController extends OCSController {
	private const BRUTE_FORCE_ACTION = 'minnodo-invite';

	public function __construct(
		IRequest $request,
		private readonly ShareService $shares,
		private readonly ?string $userId,
	) {
		parent::__construct(Application::APP_ID, $request);
	}

	/**
	 * Find users and groups to share with
	 *
	 * Follows the server's sharing settings, as Nextcloud's own sharing does.
	 *
	 * @param string $search What the user typed
	 * @return DataResponse<Http::STATUS_OK, list<MinnodoSharee>, array{}>
	 *
	 * 200: The users and groups found
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/sharees')]
	public function sharees(string $search = ''): DataResponse {
		return new DataResponse($this->shares->sharees($this->user(), $search));
	}

	/**
	 * Add a member to a list
	 *
	 * Adding a user or group that is a member already changes nothing.
	 *
	 * @param string $listId The list
	 * @param string $type What the member is: user or group
	 * @param string $principal The ID of the user or the group
	 * @return DataResponse<Http::STATUS_OK, MinnodoMember, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The member
	 * 400: The member is not valid, or the list is the default list
	 * 403: The caller is not the owner, or the sharing settings do not allow it
	 * 404: The list does not exist
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/lists/{listId}/members')]
	public function addMember(string $listId, string $type = '', string $principal = ''): DataResponse {
		try {
			return new DataResponse($this->shares->addMember($this->user(), $listId, $type, $principal));
		} catch (ShareError $e) {
			return self::error($e);
		}
	}

	/**
	 * Remove a member from a list
	 *
	 * @param string $listId The list
	 * @param string $memberId The member
	 * @return DataResponse<Http::STATUS_OK, array{}, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The member is removed
	 * 400: The request is not valid
	 * 403: The caller is not the owner
	 * 404: The list or the member does not exist
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'DELETE', url: '/api/v1/lists/{listId}/members/{memberId}')]
	public function removeMember(string $listId, string $memberId): DataResponse {
		try {
			$this->shares->removeMember($this->user(), $listId, $memberId);
			return new DataResponse([]);
		} catch (ShareError $e) {
			return self::error($e);
		}
	}

	/**
	 * Leave a list
	 *
	 * Also a list the caller has through a group. Not for the owner.
	 *
	 * @param string $listId The list
	 * @return DataResponse<Http::STATUS_OK, array{}, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The caller left the list
	 * 400: The caller owns the list
	 * 403: Not allowed
	 * 404: The list does not exist
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/lists/{listId}/leave')]
	public function leave(string $listId): DataResponse {
		try {
			$this->shares->leave($this->user(), $listId);
			return new DataResponse([]);
		} catch (ShareError $e) {
			return self::error($e);
		}
	}

	/**
	 * Stop sharing a list
	 *
	 * Removes every member and turns the invite link off.
	 *
	 * @param string $listId The list
	 * @return DataResponse<Http::STATUS_OK, array{}, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The list is no longer shared
	 * 400: The request is not valid
	 * 403: The caller is not the owner
	 * 404: The list does not exist
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/lists/{listId}/stop-sharing')]
	public function stopSharing(string $listId): DataResponse {
		try {
			$this->shares->stopSharing($this->user(), $listId);
			return new DataResponse([]);
		} catch (ShareError $e) {
			return self::error($e);
		}
	}

	/**
	 * Turn the invite link on, or make a new one
	 *
	 * A new link replaces the old one, which stops working.
	 *
	 * @param string $listId The list
	 * @return DataResponse<Http::STATUS_OK, MinnodoInviteLink, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The link
	 * 400: The list is the default list
	 * 403: The caller is not the owner, or sharing is turned off for them
	 * 404: The list does not exist
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/lists/{listId}/invite')]
	public function enableInvite(string $listId): DataResponse {
		try {
			return new DataResponse($this->shares->enableInvite($this->user(), $listId));
		} catch (ShareError $e) {
			return self::error($e);
		}
	}

	/**
	 * Turn the invite link off
	 *
	 * @param string $listId The list
	 * @return DataResponse<Http::STATUS_OK, array{}, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The link is off
	 * 400: The request is not valid
	 * 403: The caller is not the owner
	 * 404: The list does not exist
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'DELETE', url: '/api/v1/lists/{listId}/invite')]
	public function disableInvite(string $listId): DataResponse {
		try {
			$this->shares->disableInvite($this->user(), $listId);
			return new DataResponse([]);
		} catch (ShareError $e) {
			return self::error($e);
		}
	}

	/**
	 * Get what an invite link is for
	 *
	 * @param string $token The token of the link
	 * @return DataResponse<Http::STATUS_OK, MinnodoInvite, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The list of the link
	 * 400: The request is not valid
	 * 403: Not allowed
	 * 404: No list has this link
	 */
	#[NoAdminRequired]
	#[BruteForceProtection(action: self::BRUTE_FORCE_ACTION)]
	#[ApiRoute(verb: 'GET', url: '/api/v1/invites/{token}')]
	public function invite(string $token): DataResponse {
		try {
			return new DataResponse($this->shares->invite($this->user(), $token));
		} catch (ShareError $e) {
			return self::error($e, true);
		}
	}

	/**
	 * Join a list with its invite link
	 *
	 * Joining a list the caller has already changes nothing.
	 *
	 * @param string $token The token of the link
	 * @return DataResponse<Http::STATUS_OK, MinnodoJoined, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The caller has the list
	 * 400: The request is not valid
	 * 403: Not allowed
	 * 404: No list has this link
	 */
	#[NoAdminRequired]
	#[BruteForceProtection(action: self::BRUTE_FORCE_ACTION)]
	#[ApiRoute(verb: 'POST', url: '/api/v1/invites/{token}/join')]
	public function join(string $token): DataResponse {
		try {
			return new DataResponse(['listId' => $this->shares->join($this->user(), $token)]);
		} catch (ShareError $e) {
			return self::error($e, true);
		}
	}

	/**
	 * Get everyone who has access to a list
	 *
	 * The owner first, then the others by name: the people a task can be assigned to.
	 *
	 * @param string $listId The list
	 * @return DataResponse<Http::STATUS_OK, list<MinnodoListUser>, array{}>|DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The users
	 * 400: The request is not valid
	 * 403: Not allowed
	 * 404: The list does not exist
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'GET', url: '/api/v1/lists/{listId}/users')]
	public function users(string $listId): DataResponse {
		try {
			return new DataResponse($this->shares->users($this->user(), $listId));
		} catch (ShareError $e) {
			return self::error($e);
		}
	}

	private function user(): string {
		// Nextcloud lets only logged-in users reach these routes.
		return $this->userId ?? throw new \LogicException('No user is logged in');
	}

	/**
	 * @param bool $throttle whether a wrong invite token counts towards brute-force protection
	 * @return DataResponse<Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 */
	private static function error(ShareError $e, bool $throttle = false): DataResponse {
		$response = new DataResponse(['error' => $e->error, 'message' => $e->getMessage()], $e->status());
		if ($throttle && $e->error === 'notFound') {
			$response->throttle(['action' => self::BRUTE_FORCE_ACTION]);
		}
		return $response;
	}
}
