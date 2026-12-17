<?php

declare(strict_types=1);

namespace OCA\Minnodo\Controller;

use OCA\Minnodo\AppInfo\Application;
use OCA\Viewer\Event\LoadViewer;
use OCP\AppFramework\Controller;
use OCP\AppFramework\Http\Attribute\FrontpageRoute;
use OCP\AppFramework\Http\Attribute\NoAdminRequired;
use OCP\AppFramework\Http\Attribute\NoCSRFRequired;
use OCP\AppFramework\Http\Attribute\OpenAPI;
use OCP\AppFramework\Http\TemplateResponse;
use OCP\EventDispatcher\IEventDispatcher;
use OCP\IRequest;

/**
 * Serves the page that loads the web client.
 *
 * @psalm-suppress UnusedClass Nextcloud's router creates the controller.
 */
final class PageController extends Controller {
	public function __construct(
		string $appName,
		IRequest $request,
		private readonly IEventDispatcher $events,
	) {
		parent::__construct($appName, $request);
	}

	/**
	 * The same page on /apps/minnodo/ and every address below it: the web client's router shows
	 * what an address stands for (docs/nextcloud-app.md#addresses).
	 */
	#[NoAdminRequired]
	#[NoCSRFRequired]
	#[OpenAPI(OpenAPI::SCOPE_IGNORE)]
	#[FrontpageRoute(verb: 'GET', url: '/')]
	#[FrontpageRoute(verb: 'GET', url: '/{path}', requirements: ['path' => '.+'], postfix: 'path')]
	public function index(): TemplateResponse {
		// Nextcloud's Viewer opens attachments, as it opens files in Files. It is an app of its
		// own, which may be missing or disabled; then attachments are downloaded.
		if (class_exists(LoadViewer::class)) {
			$this->events->dispatchTyped(new LoadViewer());
		}
		return new TemplateResponse(Application::APP_ID, 'main');
	}
}
