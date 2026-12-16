<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\Kind;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Sync\Uuid;
use OCP\AppFramework\Db\TTransactional;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\DB\QueryBuilder\IQueryBuilder;
use OCP\IDBConnection;
use OCP\IL10N;

/**
 * Gives a user what they start with, the first time they sync: the default list Tasks
 * (docs/spec.md#the-default-list) and To Do's six categories (docs/spec.md#categories). Clients
 * show the default list's name in the user's language; the stored name is the English one. The
 * categories are named in the user's language of that moment, because tasks hold their names.
 */
final class NewUserService {
	use TTransactional;

	public const NAME = 'Tasks';

	public function __construct(
		private readonly IDBConnection $db,
		private readonly ChangeCounter $counter,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ITimeFactory $time,
		private readonly UserL10n $l10n,
	) {
	}

	public function ensure(string $userId): void {
		if ($this->exists($userId)) {
			return;
		}
		$this->atomic(function () use ($userId): void {
			// The counter's lock makes a second request for the same user wait here, and then
			// find the list the first one made.
			$seq = $this->counter->next();
			if ($this->exists($userId)) {
				return;
			}
			$now = Timestamp::now($this->time);
			$id = Uuid::v7($now);
			$lists = Tables::lists();
			$this->rows->insert($lists, $id, $lists->newRow([
				'ownerId' => $userId,
				'name' => self::NAME,
				'isDefault' => true,
				'createdAt' => $now,
			], []), $seq, FieldClocks::none());
			$this->access->grant($id, $userId, 'owner', $this->counter->next());

			$categories = Tables::categories();
			foreach (self::categories($this->l10n->get($userId)) as $color => $name) {
				$this->rows->insert(
					$categories,
					Uuid::v7($now),
					$categories->newRow([], ['name' => $name, 'color' => $color]),
					$this->counter->next(),
					FieldClocks::none(),
					$userId,
				);
			}
		}, $this->db);
	}

	/**
	 * To Do's six categories, by colour, as Outlook names them.
	 *
	 * @return array<string, string>
	 */
	private static function categories(IL10N $l): array {
		return [
			'blue' => $l->t('Blue category'),
			'green' => $l->t('Green category'),
			'orange' => $l->t('Orange category'),
			'purple' => $l->t('Purple category'),
			'red' => $l->t('Red category'),
			'yellow' => $l->t('Yellow category'),
		];
	}

	private function exists(string $userId): bool {
		$qb = $this->db->getQueryBuilder();
		$qb->select('id')
			->from(Tables::lists()->name)
			->where($qb->expr()->eq('owner_id', $qb->createNamedParameter($userId)))
			->andWhere($qb->expr()->eq('is_default', $qb->createNamedParameter(true, IQueryBuilder::PARAM_BOOL)))
			->setMaxResults(1);
		$result = $qb->executeQuery();
		$found = Kind::cell($result->fetchOne()) !== false;
		$result->closeCursor();
		return $found;
	}
}
