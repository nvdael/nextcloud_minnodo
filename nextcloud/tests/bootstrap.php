<?php

declare(strict_types=1);

// The tests run inside a Nextcloud server, with this app in its apps or custom_apps folder: in
// the development container and in CI (see docs/development.md).
require_once __DIR__ . '/../../../lib/base.php';

// Nextcloud loads the app's classes from lib/; the tests' own classes, such as shared base
// classes, come from tests/.
spl_autoload_register(static function (string $class): void {
	$prefix = 'OCA\\Minnodo\\Tests\\';
	if (str_starts_with($class, $prefix)) {
		$file = __DIR__ . '/' . str_replace('\\', '/', substr($class, strlen($prefix))) . '.php';
		if (is_file($file)) {
			require_once $file;
		}
	}
});

\OCP\Server::get(\OCP\App\IAppManager::class)->loadApp('minnodo');
