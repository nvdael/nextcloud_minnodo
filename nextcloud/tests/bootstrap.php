<?php

declare(strict_types=1);

// The tests run inside a Nextcloud server, with this app in its apps or custom_apps folder: in
// the development container and in CI (see docs/development.md).
require_once __DIR__ . '/../../../lib/base.php';

\OCP\Server::get(\OCP\App\IAppManager::class)->loadApp('minnodo');
