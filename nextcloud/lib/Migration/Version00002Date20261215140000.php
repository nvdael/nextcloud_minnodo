<?php

declare(strict_types=1);

namespace OCA\Minnodo\Migration;

use Closure;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

/**
 * The users' own settings for tasks: so far My Day. See docs/data-model.md and the rules in
 * docs/nextcloud-app.md#database.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the migrations.
 */
final class Version00002Date20261215140000 extends SimpleMigrationStep {
	/**
	 * @param Closure(): ISchemaWrapper $schemaClosure
	 * @param array<array-key, mixed> $options
	 */
	#[\Override]
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		$schema = $schemaClosure();

		if (!$schema->hasTable('minnodo_task_prefs')) {
			$table = $schema->createTable('minnodo_task_prefs');
			$table->addColumn('task_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('user_id', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('my_day_date', Types::STRING, ['notnull' => false, 'length' => 10]);
			$table->addColumn('my_day_position', Types::STRING, ['notnull' => false, 'length' => 255]);
			// The columns every synced table has (docs/data-model.md#columns-every-synced-table-has).
			$table->addColumn('seq', Types::BIGINT, ['notnull' => true]);
			$table->addColumn('field_clock', Types::TEXT, ['notnull' => true]);
			$table->addColumn('deleted_at', Types::BIGINT, ['notnull' => false]);
			$table->addColumn('deleted_by', Types::STRING, ['notnull' => false, 'length' => 64]);
			$table->setPrimaryKey(['task_id', 'user_id']);
			$table->addIndex(['seq'], 'minnodo_task_prefs_seq');
			$table->addIndex(['user_id', 'seq'], 'minnodo_task_prefs_user_seq');
		}

		return $schema;
	}
}
