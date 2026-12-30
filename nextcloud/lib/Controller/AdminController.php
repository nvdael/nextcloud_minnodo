<?php

declare(strict_types=1);

namespace OCA\Minnodo\Controller;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\AdminSettings;
use OCA\Minnodo\Settings\Admin;
use OCP\AppFramework\Http;
use OCP\AppFramework\Http\Attribute\ApiRoute;
use OCP\AppFramework\Http\Attribute\AuthorizedAdminSetting;
use OCP\AppFramework\Http\DataResponse;
use OCP\AppFramework\OCSController;
use OCP\IRequest;

/**
 * The administrator's settings, for the administration page. See docs/api.md#administration.
 * Nextcloud lets only administrators in, and the groups they handed the page to.
 *
 * @psalm-import-type MinnodoAdminSettings from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoError from \OCA\Minnodo\ResponseDefinitions
 * @psalm-suppress UnusedClass Nextcloud creates the controller for its routes.
 */
final class AdminController extends OCSController {
	public function __construct(
		IRequest $request,
		private readonly AdminSettings $settings,
	) {
		parent::__construct(Application::APP_ID, $request);
	}

	/**
	 * Get the administrator's settings
	 *
	 * @return DataResponse<Http::STATUS_OK, MinnodoAdminSettings, array{}>
	 *
	 * 200: The settings
	 */
	#[AuthorizedAdminSetting(settings: Admin::class)]
	#[ApiRoute(verb: 'GET', url: '/api/v1/admin/settings')]
	public function show(): DataResponse {
		return new DataResponse($this->values());
	}

	/**
	 * Change the administrator's settings
	 *
	 * A setting left out stays as it is. Nothing changes when one of them is not valid.
	 *
	 * @param ?int $pollInterval Seconds between syncs while an app is open, from 2 to 60
	 * @param ?int $maxAttachmentSize The largest attachment, in bytes
	 * @param ?int $attachmentQuota The bytes a user's attachments may take in total; null for no limit
	 * @param ?string $microsoftClientId The client ID of the app registered with Microsoft, for importing from Microsoft To Do; null to turn that off
	 * @return DataResponse<Http::STATUS_OK, MinnodoAdminSettings, array{}>|DataResponse<Http::STATUS_BAD_REQUEST, MinnodoError, array{}>
	 *
	 * 200: The settings after the change
	 * 400: A setting is not valid
	 */
	#[AuthorizedAdminSetting(settings: Admin::class)]
	#[ApiRoute(verb: 'PUT', url: '/api/v1/admin/settings')]
	public function update(?int $pollInterval = null, ?int $maxAttachmentSize = null, ?int $attachmentQuota = null, ?string $microsoftClientId = null): DataResponse {
		// A null attachmentQuota means no limit; left out, the limit stays. The client ID likewise.
		$setQuota = array_key_exists('attachmentQuota', $this->request->getParams());
		$setClientId = array_key_exists('microsoftClientId', $this->request->getParams());
		try {
			if ($pollInterval !== null) {
				AdminSettings::assertPollInterval($pollInterval);
			}
			if ($maxAttachmentSize !== null) {
				AdminSettings::assertMaxAttachmentSize($maxAttachmentSize);
			}
			AdminSettings::assertAttachmentQuota($attachmentQuota);
			AdminSettings::assertMicrosoftClientId($microsoftClientId);
		} catch (\InvalidArgumentException $e) {
			return new DataResponse(['error' => 'invalid', 'message' => $e->getMessage()], Http::STATUS_BAD_REQUEST);
		}
		if ($pollInterval !== null) {
			$this->settings->setPollInterval($pollInterval);
		}
		if ($maxAttachmentSize !== null) {
			$this->settings->setMaxAttachmentSize($maxAttachmentSize);
		}
		if ($setQuota) {
			$this->settings->setAttachmentQuota($attachmentQuota);
		}
		if ($setClientId) {
			$this->settings->setMicrosoftClientId($microsoftClientId);
		}
		return new DataResponse($this->values());
	}

	/**
	 * @return MinnodoAdminSettings
	 */
	private function values(): array {
		return [
			'pollInterval' => $this->settings->pollInterval(),
			'maxAttachmentSize' => $this->settings->maxAttachmentSize(),
			'attachmentQuota' => $this->settings->attachmentQuota(),
			'microsoftClientId' => $this->settings->microsoftClientId(),
			'phpUploadLimit' => $this->settings->phpUploadLimit(),
			'backgroundJobsMode' => $this->settings->backgroundJobsMode(),
		];
	}
}
