<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Unit\Controller;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Controller\PageController;
use OCP\EventDispatcher\IEventDispatcher;
use OCP\IRequest;
use PHPUnit\Framework\TestCase;

final class PageControllerTest extends TestCase {
	public function testIndexServesThePageOfTheWebClient(): void {
		$controller = new PageController(Application::APP_ID, $this->createStub(IRequest::class), $this->createStub(IEventDispatcher::class));

		$response = $controller->index();

		$this->assertSame(Application::APP_ID, $response->getApp());
		$this->assertSame('main', $response->getTemplateName());
	}
}
