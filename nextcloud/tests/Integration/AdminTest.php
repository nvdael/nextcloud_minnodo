<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Capabilities;
use OCA\Minnodo\Controller\AdminController;
use OCA\Minnodo\Service\AdminSettings;
use OCA\Minnodo\Settings\Admin;
use OCP\AppFramework\Http;
use OCP\IAppConfig;
use OCP\IRequest;
use OCP\Server;
use OCP\Settings\IManager;
use PHPUnit\Framework\TestCase;

/**
 * The administrator's settings: the administration page, its API and how the app uses them
 * (docs/nextcloud-app.md#administration-settings).
 */
final class AdminTest extends TestCase {
	private const KEYS = [AdminSettings::POLL_INTERVAL_KEY, AdminSettings::MAX_ATTACHMENT_SIZE_KEY, AdminSettings::ATTACHMENT_QUOTA_KEY, AdminSettings::MICROSOFT_CLIENT_ID_KEY];

	protected function setUp(): void {
		$this->reset();
	}

	protected function tearDown(): void {
		$this->reset();
	}

	public function testThePageIsInItsOwnSection(): void {
		$settings = Server::get(IManager::class);

		$sections = array_merge(...array_values($settings->getAdminSections()));
		$this->assertContains('minnodo', array_map(static fn ($section): string => $section->getID(), $sections));
		$pages = array_merge(...array_values($settings->getAdminSettings('minnodo')));
		$this->assertCount(1, $pages);
		$this->assertInstanceOf(Admin::class, $pages[0]);
	}

	public function testTheDefaultsWithoutSettings(): void {
		$data = $this->controller()->show()->getData();

		$this->assertSame(5, $data['pollInterval']);
		$this->assertSame(25 * 1024 * 1024, $data['maxAttachmentSize']);
		$this->assertNull($data['attachmentQuota']);
		$this->assertContains($data['backgroundJobsMode'], ['ajax', 'webcron', 'cron']);
	}

	public function testAChangeIsSavedAndTheCapabilitiesFollow(): void {
		$response = $this->controller(['pollInterval' => 10, 'attachmentQuota' => 2048])->update(10, null, 2048);

		$this->assertSame(Http::STATUS_OK, $response->getStatus());
		$this->assertSame(10, $response->getData()['pollInterval']);
		$this->assertSame(25 * 1024 * 1024, $response->getData()['maxAttachmentSize']);
		$this->assertSame(2048, $response->getData()['attachmentQuota']);
		$capabilities = Server::get(Capabilities::class)->getCapabilities()['minnodo'];
		$this->assertSame(10, $capabilities['pollInterval']);
	}

	public function testALeftOutQuotaStaysAndANullQuotaMeansNoLimit(): void {
		Server::get(AdminSettings::class)->setAttachmentQuota(4096);

		$this->assertSame(4096, $this->controller(['maxAttachmentSize' => 1024])->update(null, 1024)->getData()['attachmentQuota']);
		$data = $this->controller(['attachmentQuota' => null])->update()->getData();
		$this->assertNull($data['attachmentQuota']);
		$this->assertSame(1024, $data['maxAttachmentSize']);
	}

	public function testTheClientIdForMicrosoftIsSavedAndRemoved(): void {
		$id = 'ABCDEF01-2222-4333-8444-555555555555';
		$this->assertNull($this->controller()->show()->getData()['microsoftClientId']);
		$data = $this->controller(['microsoftClientId' => $id])->update(microsoftClientId: $id)->getData();
		$this->assertSame(strtolower($id), $data['microsoftClientId']);

		$this->assertSame(Http::STATUS_BAD_REQUEST, $this->controller(['microsoftClientId' => 'x'])->update(microsoftClientId: 'x')->getStatus());
		$this->assertSame(strtolower($id), $this->controller()->update()->getData()['microsoftClientId']);
		$this->assertNull($this->controller(['microsoftClientId' => null])->update()->getData()['microsoftClientId']);
	}

	public function testNothingChangesWhenASettingIsNotValid(): void {
		foreach ([[1, null, null], [61, null, null], [null, 0, null], [null, null, -1]] as [$poll, $size, $quota]) {
			$response = $this->controller(['pollInterval' => $poll, 'maxAttachmentSize' => $size, 'attachmentQuota' => $quota])
				->update($poll ?? 20, $size ?? 2048, $quota ?? 4096);
			$this->assertSame(Http::STATUS_BAD_REQUEST, $response->getStatus());
			$this->assertSame('invalid', $response->getData()['error']);
		}
		$settings = Server::get(AdminSettings::class);
		$this->assertSame(5, $settings->pollInterval());
		$this->assertSame(25 * 1024 * 1024, $settings->maxAttachmentSize());
		$this->assertNull($settings->attachmentQuota());
	}

	public function testASettingSetWithOccAsTextStillWorks(): void {
		$config = Server::get(IAppConfig::class);
		$config->setValueString(Application::APP_ID, AdminSettings::POLL_INTERVAL_KEY, '7');
		$settings = Server::get(AdminSettings::class);
		$this->assertSame(7, $settings->pollInterval());

		$settings->setPollInterval(9);
		$this->assertSame(9, $settings->pollInterval());
	}

	/**
	 * The controller for a request with these parameters in its body.
	 *
	 * @param array<string, mixed> $params
	 */
	private function controller(array $params = []): AdminController {
		$request = $this->createStub(IRequest::class);
		$request->method('getParams')->willReturn($params);
		return new AdminController($request, Server::get(AdminSettings::class));
	}

	private function reset(): void {
		$config = Server::get(IAppConfig::class);
		foreach (self::KEYS as $key) {
			$config->deleteKey(Application::APP_ID, $key);
		}
	}
}
