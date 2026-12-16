<?php

declare(strict_types=1);

namespace OCA\Minnodo\Migration;

use Closure;
use OCA\Minnodo\Db\EventStore;
use OCP\DB\ISchemaWrapper;
use OCP\DB\Types;
use OCP\Migration\IOutput;
use OCP\Migration\SimpleMigrationStep;

/**
 * Activity in shared lists: one event per recipient, written by the server. The column
 * notification, which clients never see, ties together the events of one combined Nextcloud
 * notification. See docs/data-model.md and the rules in docs/nextcloud-app.md#database.
 *
 * @psalm-suppress UnusedClass Nextcloud runs the migrations.
 */
final class Version00009Date20261219100000 extends SimpleMigrationStep {
	/**
	 * @param Closure(): ISchemaWrapper $schemaClosure
	 * @param array<array-key, mixed> $options
	 */
	#[\Override]
	public function changeSchema(IOutput $output, Closure $schemaClosure, array $options): ?ISchemaWrapper {
		$schema = $schemaClosure();

		if (!$schema->hasTable(EventStore::TABLE)) {
			$table = $schema->createTable(EventStore::TABLE);
			$table->addColumn('id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('user_id', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('type', Types::STRING, ['notnull' => true, 'length' => 32]);
			$table->addColumn('list_id', Types::STRING, ['notnull' => true, 'length' => 36]);
			$table->addColumn('task_id', Types::STRING, ['notnull' => false, 'length' => 36]);
			$table->addColumn('task_title', Types::STRING, ['notnull' => false, 'length' => 1000]);
			$table->addColumn('actor_id', Types::STRING, ['notnull' => true, 'length' => 64]);
			$table->addColumn('created_at', Types::BIGINT, ['notnull' => true]);
			$table->addColumn('notification', Types::STRING, ['notnull' => false, 'length' => 36]);
			$table->addColumn('seq', Types::BIGINT, ['notnull' => true]);
			$table->setPrimaryKey(['id']);
			$table->addIndex(['user_id', 'seq'], 'minnodo_events_user_seq');
			// Finds the latest activity of one person in one list, to combine it.
			$table->addIndex(['user_id', 'list_id', 'actor_id', 'created_at'], 'minnodo_events_actor');
			$table->addIndex(['notification'], 'minnodo_events_notification');
			$table->addIndex(['created_at'], 'minnodo_events_created');
		}

		return $schema;
	}
}
