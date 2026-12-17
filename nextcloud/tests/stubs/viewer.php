<?php

declare(strict_types=1);

namespace OCA\Viewer\Event;

use OCP\EventDispatcher\Event;

/**
 * For Psalm: the event of Nextcloud's Viewer app that loads the Viewer on a page. The app may be
 * missing; PageController checks that the class exists.
 */
class LoadViewer extends Event {
}
