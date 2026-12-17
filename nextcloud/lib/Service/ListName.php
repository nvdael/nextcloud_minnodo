<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\Row;
use OCP\IL10N;

/**
 * A list's name as the user sees it outside the app: in notifications, on the dashboard and in
 * search results.
 */
final class ListName {
	/**
	 * The default list is Tasks in the user's language; a list that no longer exists too.
	 */
	public static function of(?Row $list, IL10N $l): string {
		return $list === null || $list->bool('isDefault') ? $l->t('Tasks') : $list->string('name');
	}
}
