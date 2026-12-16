<?php

declare(strict_types=1);

namespace OCA\Minnodo\Migration;

use Closure;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

/**
 * The users' own settings for lists, and their list groups. See docs/data-model.md and the rules
 * in docs/nextcloud-app.md#database.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the migrations.
 */
final class Version00005Date20261216180000 extends SimpleMigrationStep {
	/**
	 * @param Closure(): ISchemaWrapper $schemaClosure
	 * @param array<array-key, mixed> $options
	 */
	#[\Override]
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		$schema = $schemaClosure();

		if (!$schema->hasTable('minnodo_list_prefs')) {
			$table = $schema->createTable('minnodo_list_prefs');
			$table->addColumn('list_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('user_id', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('group_id', Types::STRING, ['notnull' => false, 'length' => 36]);
			$table->addColumn('position', Types::STRING, ['notnull' => false, 'length' => 255]);
			$table->addColumn('sort_by', Types::STRING, ['notnull' => false, 'length' => 16]);
			$table->addColumn('sort_reversed', Types::BOOLEAN, ['notnull' => false]);
			$table->addColumn('show_completed', Types::BOOLEAN, ['notnull' => false]);
			// The columns every synced table has (docs/data-model.md#columns-every-synced-table-has).
			$table->addColumn('seq', Types::BIGINT, ['notnull' => true]);
			$table->addColumn('field_clock', Types::TEXT, ['notnull' => true]);
			$table->addColumn('deleted_at', Types::BIGINT, ['notnull' => false]);
			$table->addColumn('deleted_by', Types::STRING, ['notnull' => false, 'length' => 64]);
			$table->setPrimaryKey(['list_id', 'user_id']);
			$table->addIndex(['seq'], 'minnodo_list_prefs_seq');
			$table->addIndex(['user_id', 'seq'], 'minnodo_list_prefs_user_seq');
		}

		if (!$schema->hasTable('minnodo_list_groups')) {
			$table = $schema->createTable('minnodo_list_groups');
			$table->addColumn('id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('user_id', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('name', Types::STRING, ['notnull' => true, 'length' => 255]);
			$table->addColumn('position', Types::STRING, ['notnull' => true, 'length' => 255]);
			// The columns every synced table has (docs/data-model.md#columns-every-synced-table-has).
			$table->addColumn('seq', Types::BIGINT, ['notnull' => true]);
			$table->addColumn('field_clock', Types::TEXT, ['notnull' => true]);
			$table->addColumn('deleted_at', Types::BIGINT, ['notnull' => false]);
			$table->addColumn('deleted_by', Types::STRING, ['notnull' => false, 'length' => 64]);
			$table->setPrimaryKey(['id']);
			$table->addIndex(['seq'], 'minnodo_list_groups_seq');
			$table->addIndex(['user_id', 'seq'], 'minnodo_list_groups_user_seq');
		}

		return $schema;
	}
}
