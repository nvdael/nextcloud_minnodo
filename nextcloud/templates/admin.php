<?php

declare(strict_types=1);

use OCA\Minnodo\AppInfo\Application;
use OCP\Util;

// Loading the script also loads its translations.
Util::addScript(Application::APP_ID, Application::APP_ID . '-admin');
Util::addStyle(Application::APP_ID, Application::APP_ID . '-admin');

?>

<div id="minnodo-admin"></div>
