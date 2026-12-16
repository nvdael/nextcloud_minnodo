<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Settings;
use OCA\Minnodo\Db\Tables;

/**
 * Reads a user's own settings on the server, such as whether they want notifications
 * (docs/data-model.md#setting-minnodo_settings-personal). A setting the user never changed has its
 * default.
 */
final class UserSettings {
	public function __construct(
		private readonly RowStore $rows,
	) {
	}

	/**
	 * Whether all of the given settings, which are switches, are on for the user.
	 *
	 * @param list<string> $keys
	 */
	public function allOn(string $userId, array $keys): bool {
		foreach ($keys as $key) {
			$row = $this->rows->find(Tables::settings(), $key, $userId);
			$on = $row === null ? (Settings::DEFAULTS[$key] ?? false) === true : Settings::fromJson($key, $row->string('value')) === true;
			if (!$on) {
				return false;
			}
		}
		return true;
	}
}
