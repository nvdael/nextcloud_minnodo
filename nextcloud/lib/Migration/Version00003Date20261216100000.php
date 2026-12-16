<?php

declare(strict_types=1);

namespace OCA\Minnodo\Migration;

use Closure;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

/**
 * The steps of tasks. See docs/data-model.md and the rules in docs/nextcloud-app.md#database.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the migrations.
 */
final class Version00003Date20261216100000 extends SimpleMigrationStep {
	/**
	 * @param Closure(): ISchemaWrapper $schemaClosure
	 * @param array<array-key, mixed> $options
	 */
	#[\Override]
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		$schema = $schemaClosure();

		if (!$schema->hasTable('minnodo_steps')) {
			$table = $schema->createTable('minnodo_steps');
			$table->addColumn('id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('task_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('title', Types::STRING, ['notnull' => true, 'length' => 1000]);
			$table->addColumn('done', Types::BOOLEAN, ['notnull' => false, 'default' => false]);
			$table->addColumn('position', Types::STRING, ['notnull' => true, 'length' => 255]);
			// The columns every synced table has (docs/data-model.md#columns-every-synced-table-has).
			$table->addColumn('seq', Types::BIGINT, ['notnull' => true]);
			$table->addColumn('field_clock', Types::TEXT, ['notnull' => true]);
			$table->addColumn('deleted_at', Types::BIGINT, ['notnull' => false]);
			$table->addColumn('deleted_by', Types::STRING, ['notnull' => false, 'length' => 64]);
			$table->setPrimaryKey(['id']);
			$table->addIndex(['seq'], 'minnodo_steps_seq');
			$table->addIndex(['task_id', 'seq'], 'minnodo_steps_task_seq');
		}

		return $schema;
	}
}
