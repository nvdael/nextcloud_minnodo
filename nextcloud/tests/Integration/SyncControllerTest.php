<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Controller\SyncController;
use OCP\AppFramework\Http;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\IRequest;
use OCP\Server;

/**
 * The checks of the sync endpoints before any data is read or written.
 */
final class SyncControllerTest extends SyncTestCase {
	private SyncController $controller;

	protected function setUp(): void {
		parent::setUp();
		$this->controller = new SyncController(
			Server::get(IRequest::class),
			$this->sync,
			$this->mutations,
			Server::get(ITimeFactory::class),
			self::ANNA,
		);
	}

	public function testAValidRequestGetsTheChanges(): void {
		$response = $this->controller->changes();
		$this->assertSame(Http::STATUS_OK, $response->getStatus());
		$this->assertCount(1, $response->getData()['lists']);
	}

	public function testALimitOutOfRangeIsRefused(): void {
		$this->assertSame(Http::STATUS_BAD_REQUEST, $this->controller->changes('', 0)->getStatus());
		$this->assertSame(Http::STATUS_BAD_REQUEST, $this->controller->changes('', 5001)->getStatus());
	}

	public function testAnInvalidCursorIsRefused(): void {
		$response = $this->controller->changes('not-a-cursor');
		$this->assertSame(Http::STATUS_BAD_REQUEST, $response->getStatus());
		$this->assertSame('invalid', $response->getData()['error']);
	}

	public function testABatchNeedsADeviceIdAndAtMost500Mutations(): void {
		$this->assertSame(Http::STATUS_BAD_REQUEST, $this->controller->mutate('', [])->getStatus());
		$this->assertSame(Http::STATUS_BAD_REQUEST, $this->controller->mutate('phone', [])->getStatus());
		$tooMany = array_fill(0, 501, ['type' => 'task', 'op' => 'delete', 'id' => self::newId(), 'clock' => self::T]);
		$this->assertSame(Http::STATUS_BAD_REQUEST, $this->controller->mutate(self::DEVICE_A, $tooMany)->getStatus());

		$response = $this->controller->mutate(self::DEVICE_A, [
			['type' => 'task', 'op' => 'delete', 'id' => self::newId(), 'clock' => self::T],
		]);
		$this->assertSame(Http::STATUS_OK, $response->getStatus());
		$this->assertSame([['status' => 'ignored']], $response->getData()['results']);
	}
}
