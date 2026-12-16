<?php

declare(strict_types=1);

namespace OCA\Minnodo\Migration;

use Closure;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

/**
 * Reminders: a user's reminder on a task, the time zone it was set in, and when the server dealt
 * with it, which clients never see. The index finds the reminders that are due. See
 * docs/data-model.md and the rules in docs/nextcloud-app.md#database.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the migrations.
 */
final class Version00008Date20261218100000 extends SimpleMigrationStep {
	/**
	 * @param Closure(): ISchemaWrapper $schemaClosure
	 * @param array<array-key, mixed> $options
	 */
	#[\Override]
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		$schema = $schemaClosure();
		$table = $schema->getTable('minnodo_task_prefs');

		if (!$table->hasColumn('reminder_at')) {
			$table->addColumn('reminder_at', Types::BIGINT, ['notnull' => false]);
		}
		if (!$table->hasColumn('reminder_time_zone')) {
			$table->addColumn('reminder_time_zone', Types::STRING, ['notnull' => false, 'length' => 64]);
		}
		if (!$table->hasColumn('reminder_handled_at')) {
			$table->addColumn('reminder_handled_at', Types::BIGINT, ['notnull' => false]);
		}
		if (!$table->hasIndex('minnodo_task_prefs_reminder')) {
			$table->addIndex(['reminder_at'], 'minnodo_task_prefs_reminder');
		}

		return $schema;
	}
}
