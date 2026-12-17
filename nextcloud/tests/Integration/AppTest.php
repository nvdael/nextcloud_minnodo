<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\BackgroundJob\CleanupJob;
use OCA\Minnodo\BackgroundJob\ReminderJob;
use OCA\Minnodo\Dashboard\MyDayWidget;
use OCP\App\IAppManager;
use OCP\BackgroundJob\IJobList;
use OCP\Dashboard\IManager as IDashboardManager;
use OCP\IURLGenerator;
use OCP\Server;
use PHPUnit\Framework\TestCase;

final class AppTest extends TestCase {
	public function testTheAppIsEnabled(): void {
		$this->assertTrue(Server::get(IAppManager::class)->isEnabledForAnyone('minnodo'));
	}

	public function testTheWebClientHasItsAddress(): void {
		$url = Server::get(IURLGenerator::class)->linkToRoute('minnodo.page.index');

		$this->assertStringEndsWith('/apps/minnodo/', $url);
	}

	public function testTheBackgroundJobsAreRegistered(): void {
		$this->assertTrue(Server::get(IJobList::class)->has(ReminderJob::class, null));
		$this->assertTrue(Server::get(IJobList::class)->has(CleanupJob::class, null));
	}

	public function testTheDashboardWidgetIsRegistered(): void {
		$widgets = Server::get(IDashboardManager::class)->getWidgets();

		$this->assertInstanceOf(MyDayWidget::class, $widgets['minnodo-my-day'] ?? null);
	}
}
