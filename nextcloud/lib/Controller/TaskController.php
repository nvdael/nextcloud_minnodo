<?php

declare(strict_types=1);

namespace OCA\Minnodo\Controller;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\EventService;
use OCA\Minnodo\Service\ReminderService;
use OCA\Minnodo\Service\TaskService;
use OCA\Minnodo\Sync\Rejected;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\ApiRoute;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\OCSController;
use OCP\IRequest;

/**
 * A task's requests outside POST /sync: those of its Nextcloud notifications. See docs/api.md#tasks.
 *
 * @psalm-import-type MinnodoError from \OCA\Minnodo\ResponseDefinitions
 * @psalm-suppress UnusedClass Nextcloud creates the controller for its routes.
 */
final class TaskController extends OCSController {
	public function __construct(
		IRequest $request,
		private readonly TaskService $tasks,
		private readonly ReminderService $reminders,
		private readonly EventService $events,
		private readonly ?string $userId,
	) {
		parent::__construct(Application::APP_ID, $request);
	}

	/**
	 * Mark a task as completed
	 *
	 * With the server's clock, as a device would: a repeating task gets its next task. A task that
	 * is completed already stays as it is. Used by the button of a reminder's notification.
	 *
	 * @param string $taskId The task
	 * @return DataResponse<Http::STATUS_OK, array{}, array{}>|DataResponse<Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND, MinnodoError, array{}>
	 *
	 * 200: The task is completed
	 * 403: No access to the task's list
	 * 404: The task does not exist
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'POST', url: '/api/v1/tasks/{taskId}/complete')]
	public function complete(string $taskId): DataResponse {
		try {
			$this->tasks->complete($this->user(), $taskId);
			return new DataResponse([]);
		} catch (Rejected $e) {
			return $e->reason === 'forbidden'
				? new DataResponse(['error' => 'forbidden', 'message' => $e->getMessage()], Http::STATUS_FORBIDDEN)
				: new DataResponse(['error' => 'notFound', 'message' => $e->getMessage()], Http::STATUS_NOT_FOUND);
		}
	}

	/**
	 * Withdraw the caller's notifications about a task
	 *
	 * The web client calls it when it opens a task from a notification, which counts as dealing
	 * with it: the notification goes from all of the caller's devices.
	 *
	 * @param string $taskId The task
	 * @return DataResponse<Http::STATUS_OK, array{}, array{}>
	 *
	 * 200: The notifications are withdrawn, if there were any
	 */
	#[NoAdminRequired]
	#[ApiRoute(verb: 'DELETE', url: '/api/v1/tasks/{taskId}/notifications')]
	public function withdrawNotifications(string $taskId): DataResponse {
		$this->reminders->withdraw($taskId, $this->user());
		$this->events->withdrawAssigned($taskId, $this->user());
		return new DataResponse([]);
	}

	private function user(): string {
		// Nextcloud lets only logged-in users reach these routes.
		return $this->userId ?? throw new \LogicException('No user is logged in');
	}
}
