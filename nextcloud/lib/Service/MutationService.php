<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Rejected;
use OCP\AppFramework\Db\TTransactional;
use OCP\IDBConnection;

/**
 * Applies POST /sync: each mutation on its own, in its own transaction, and one result per
 * mutation. See docs/sync.md#sending-changes.
 *
 * @psalm-import-type MinnodoMutationResult from \OCA\Minnodo\ResponseDefinitions
 */
final class MutationService {
	use TTransactional;

	public const MAX_BATCH = 500;

	public function __construct(
		private readonly IDBConnection $db,
		private readonly ChangeCounter $counter,
		private readonly ListMutations $lists,
		private readonly ListPrefMutations $listPrefs,
		private readonly ListGroupMutations $listGroups,
		private readonly TaskMutations $tasks,
		private readonly StepMutations $steps,
		private readonly AttachmentMutations $attachments,
		private readonly TaskPrefMutations $taskPrefs,
		private readonly CategoryMutations $categories,
		private readonly SettingMutations $settings,
	) {
	}

	/**
	 * @param array<array-key, mixed> $mutations as the client sent them
	 * @return list<MinnodoMutationResult>
	 */
	public function apply(string $userId, string $deviceId, array $mutations): array {
		$results = [];
		/** @psalm-suppress MixedAssignment Mutation::parse() checks each one */
		foreach ($mutations as $raw) {
			$results[] = $this->applyOne($userId, $deviceId, $raw);
		}
		return $results;
	}

	/**
	 * @return MinnodoMutationResult
	 */
	private function applyOne(string $userId, string $deviceId, mixed $raw): array {
		try {
			$mutation = Mutation::parse($raw, $deviceId);
			$handler = $this->handler($mutation->type);
			$changed = $this->atomic(function () use ($handler, $userId, $mutation): bool {
				// Taking a number first locks the counter before anything is read, so mutations
				// on the same row cannot interleave. The number itself goes unused.
				$this->counter->next();
				return $mutation->op === 'delete'
					? $handler->delete($userId, $mutation)
					: $handler->upsert($userId, $mutation);
			}, $this->db);
			return ['status' => $changed ? 'applied' : 'ignored'];
		} catch (Rejected $e) {
			return ['status' => 'rejected', 'reason' => $e->reason];
		}
	}

	/**
	 * @throws Rejected
	 */
	private function handler(string $type): MutationHandler {
		return match ($type) {
			'list' => $this->lists,
			'listPref' => $this->listPrefs,
			'listGroup' => $this->listGroups,
			'task' => $this->tasks,
			'step' => $this->steps,
			'attachment' => $this->attachments,
			'taskPref' => $this->taskPrefs,
			'category' => $this->categories,
			'setting' => $this->settings,
			default => throw Rejected::invalid("Unknown type $type"),
		};
	}
}
