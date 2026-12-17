<?php

declare(strict_types=1);

namespace OCA\Minnodo\Migration;

use Closure;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

/**
 * The attachments of tasks. The files are in the app's data folder; this table has what clients
 * see of them. See docs/data-model.md and the rules in docs/nextcloud-app.md#database.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the migrations.
 */
final class Version00010Date20261220100000 extends SimpleMigrationStep {
	/**
	 * @param Closure(): ISchemaWrapper $schemaClosure
	 * @param array<array-key, mixed> $options
	 */
	#[\Override]
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		$schema = $schemaClosure();

		if (!$schema->hasTable('minnodo_attachments')) {
			$table = $schema->createTable('minnodo_attachments');
			$table->addColumn('id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('task_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('name', Types::STRING, ['notnull' => true, 'length' => 255]);
			$table->addColumn('mime_type', Types::STRING, ['notnull' => true, 'length' => 255]);
			$table->addColumn('size', Types::BIGINT, ['notnull' => true]);
			$table->addColumn('uploaded_by', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('created_at', Types::BIGINT, ['notnull' => true]);
			// The columns every synced table has (docs/data-model.md#columns-every-synced-table-has).
			$table->addColumn('seq', Types::BIGINT, ['notnull' => true]);
			$table->addColumn('field_clock', Types::TEXT, ['notnull' => true]);
			$table->addColumn('deleted_at', Types::BIGINT, ['notnull' => false]);
			$table->addColumn('deleted_by', Types::STRING, ['notnull' => false, 'length' => 64]);
			$table->setPrimaryKey(['id']);
			$table->addIndex(['seq'], 'minnodo_attachments_seq');
			$table->addIndex(['task_id', 'seq'], 'minnodo_attachments_task_seq');
			// For the space a user's attachments take.
			$table->addIndex(['uploaded_by'], 'minnodo_attachments_uploader');
		}

		return $schema;
	}
}
