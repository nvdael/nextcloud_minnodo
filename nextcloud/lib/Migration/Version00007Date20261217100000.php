<?php

declare(strict_types=1);

namespace OCA\Minnodo\Migration;

use Closure;
use OCA\Minnodo\Db\TaskMoveStore;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

/**
 * Sharing: the members of lists, the moves of tasks out of a list, which tell its members that a
 * task is gone, and an index to find a list by its invite token. See docs/data-model.md and the rules in docs/nextcloud-app.md#database.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the migrations.
 */
final class Version00007Date20261217100000 extends SimpleMigrationStep {
	/**
	 * @param Closure(): ISchemaWrapper $schemaClosure
	 * @param array<array-key, mixed> $options
	 */
	#[\Override]
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		$schema = $schemaClosure();

		if (!$schema->hasTable('minnodo_members')) {
			$table = $schema->createTable('minnodo_members');
			$table->addColumn('id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('list_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('type', Types::STRING, ['notnull' => true, 'length' => 16]);
			$table->addColumn('principal', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('state', Types::STRING, ['notnull' => true, 'length' => 16]);
			$table->addColumn('added_by', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('created_at', Types::BIGINT, ['notnull' => true]);
			// The columns every synced table has (docs/data-model.md#columns-every-synced-table-has).
			$table->addColumn('seq', Types::BIGINT, ['notnull' => true]);
			$table->addColumn('field_clock', Types::TEXT, ['notnull' => true]);
			$table->addColumn('deleted_at', Types::BIGINT, ['notnull' => false]);
			$table->addColumn('deleted_by', Types::STRING, ['notnull' => false, 'length' => 64]);
			$table->setPrimaryKey(['id']);
			$table->addIndex(['seq'], 'minnodo_members_seq');
			$table->addIndex(['list_id', 'seq'], 'minnodo_members_list_seq');
			$table->addIndex(['type', 'principal'], 'minnodo_members_principal');
		}

		if (!$schema->hasTable(TaskMoveStore::TABLE)) {
			$table = $schema->createTable(TaskMoveStore::TABLE);
			$table->addColumn('task_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('from_list_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('seq', Types::BIGINT, ['notnull' => true]);
			$table->setPrimaryKey(['task_id', 'from_list_id']);
			$table->addIndex(['seq'], 'minnodo_task_moves_seq');
			$table->addIndex(['from_list_id', 'seq'], 'minnodo_task_moves_list_seq');
		}

		// Opening an invite link finds its list by the token.
		$lists = $schema->getTable('minnodo_lists');
		if (!$lists->hasIndex('minnodo_lists_invite')) {
			$lists->addIndex(['invite_token'], 'minnodo_lists_invite');
		}

		return $schema;
	}
}
