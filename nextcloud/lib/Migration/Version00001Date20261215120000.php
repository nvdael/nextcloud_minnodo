<?php

declare(strict_types=1);

namespace OCA\Minnodo\Migration;

use Closure;
use OCA\Minnodo\Db\ChangeCounter;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

/**
 * The change counter, lists, access and tasks. See docs/data-model.md and the rules in
 * docs/nextcloud-app.md#database.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the migrations.
 */
final class Version00001Date20261215120000 extends SimpleMigrationStep {
	/**
	 * The columns every synced table has (docs/data-model.md#columns-every-synced-table-has).
	 * createTable() returns a Doctrine table on Nextcloud 34 and Nextcloud's own on 35, so the
	 * columns are added in place rather than by a helper that would need the type.
	 */
	private const SYNC_COLUMNS = [
		['seq', Types::BIGINT, ['notnull' => true]],
		['field_clock', Types::TEXT, ['notnull' => true]],
		['deleted_at', Types::BIGINT, ['notnull' => false]],
		['deleted_by', Types::STRING, ['notnull' => false, 'length' => 64]],
	];

	/**
	 * @param Closure(): ISchemaWrapper $schemaClosure
	 * @param array<array-key, mixed> $options
	 */
	#[\Override]
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		$schema = $schemaClosure();

		if (!$schema->hasTable(ChangeCounter::TABLE)) {
			$table = $schema->createTable(ChangeCounter::TABLE);
			$table->addColumn('id', Types::INTEGER, ['notnull' => true]);
			$table->addColumn('last_seq', Types::BIGINT, ['notnull' => true, 'default' => 0]);
			$table->addColumn('removed_seq', Types::BIGINT, ['notnull' => true, 'default' => 0]);
			$table->setPrimaryKey(['id']);
		}

		if (!$schema->hasTable('minnodo_lists')) {
			$table = $schema->createTable('minnodo_lists');
			$table->addColumn('id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('owner_id', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('name', Types::STRING, ['notnull' => true, 'length' => 255]);
			$table->addColumn('theme', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('is_default', Types::BOOLEAN, ['notnull' => false, 'default' => false]);
			$table->addColumn('invite_token', Types::STRING, ['notnull' => false, 'length' => 32]);
			$table->addColumn('created_at', Types::BIGINT, ['notnull' => true]);
			foreach (self::SYNC_COLUMNS as [$name, $type, $options]) {
				$table->addColumn($name, $type, $options);
			}
			$table->setPrimaryKey(['id']);
			$table->addIndex(['seq'], 'minnodo_lists_seq');
			$table->addIndex(['owner_id', 'is_default'], 'minnodo_lists_owner');
		}

		if (!$schema->hasTable('minnodo_access')) {
			$table = $schema->createTable('minnodo_access');
			$table->addColumn('list_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('user_id', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('role', Types::STRING, ['notnull' => true, 'length' => 16]);
			$table->addColumn('granted', Types::BOOLEAN, ['notnull' => false, 'default' => false]);
			$table->addColumn('seq', Types::BIGINT, ['notnull' => true]);
			$table->setPrimaryKey(['list_id', 'user_id']);
			$table->addIndex(['seq'], 'minnodo_access_seq');
			$table->addIndex(['user_id', 'seq'], 'minnodo_access_user_seq');
			$table->addIndex(['user_id', 'granted'], 'minnodo_access_user');
		}

		if (!$schema->hasTable('minnodo_tasks')) {
			$table = $schema->createTable('minnodo_tasks');
			$table->addColumn('id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('list_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('title', Types::STRING, ['notnull' => true, 'length' => 1000]);
			// Empty notes are null on Oracle, where '' is null.
			$table->addColumn('note', Types::TEXT, ['notnull' => false]);
			$table->addColumn('important', Types::BOOLEAN, ['notnull' => false, 'default' => false]);
			$table->addColumn('due_date', Types::STRING, ['notnull' => false, 'length' => 10]);
			$table->addColumn('repeat_rule', Types::STRING, ['notnull' => false, 'length' => 255]);
			$table->addColumn('categories', Types::TEXT, ['notnull' => false]);
			$table->addColumn('assignee_id', Types::STRING, ['notnull' => false, 'length' => 64]);
			$table->addColumn('position', Types::STRING, ['notnull' => true, 'length' => 255]);
			$table->addColumn('completed_at', Types::BIGINT, ['notnull' => false]);
			$table->addColumn('completed_by', Types::STRING, ['notnull' => false, 'length' => 64]);
			$table->addColumn('previous_id', Types::STRING, ['notnull' => false, 'length' => 36]);
			$table->addColumn('created_at', Types::BIGINT, ['notnull' => true]);
			$table->addColumn('created_by', Types::STRING, ['notnull' => true, 'length' => 64]);
			foreach (self::SYNC_COLUMNS as [$name, $type, $options]) {
				$table->addColumn($name, $type, $options);
			}
			$table->setPrimaryKey(['id']);
			$table->addIndex(['seq'], 'minnodo_tasks_seq');
			$table->addIndex(['list_id', 'seq'], 'minnodo_tasks_list_seq');
		}

		return $schema;
	}
}
