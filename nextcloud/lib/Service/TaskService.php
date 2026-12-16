<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\Categories;
use OCA\Minnodo\Db\ChangeCounter;
use OCA\Minnodo\Db\RepeatRule;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Rejected;
use OCA\Minnodo\Sync\Repeat;
use OCA\Minnodo\Sync\Timestamp;
use OCP\AppFramework\Db\TTransactional;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\IDateTimeZone;
use OCP\IDBConnection;

/**
 * Changes to a task outside POST /sync, made with the server's clock. So far completing a task
 * from the button of a reminder (docs/api.md#tasks).
 *
 * @psalm-import-type MinnodoRepeat from \OCA\Minnodo\ResponseDefinitions
 */
final class TaskService {
	use TTransactional;

	public function __construct(
		private readonly IDBConnection $db,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
		private readonly ChangeCounter $counter,
		private readonly TaskMutations $tasks,
		private readonly StepMutations $steps,
		private readonly ITimeFactory $time,
		private readonly IDateTimeZone $timeZone,
	) {
	}

	/**
	 * Completes a task, as a device would: a repeating task gets its next task, with copies of its
	 * steps, unticked (docs/sync.md#repeating-tasks). A task that is completed already stays as it
	 * is.
	 *
	 * @throws Rejected notFound when the task does not exist, forbidden without access to its list
	 */
	public function complete(string $userId, string $taskId): void {
		$this->atomic(function () use ($userId, $taskId): void {
			// Taking a number first locks the counter, as for a mutation.
			$this->counter->next();
			$task = $this->rows->find(Tables::tasks(), $taskId);
			if ($task === null || $task->isDeleted()) {
				throw Rejected::notFound('The task does not exist');
			}
			if ($this->access->role($task->string('listId'), $userId) === null) {
				throw Rejected::forbidden('No access to the list of this task');
			}
			if ($task->nullableInt('completedAt') !== null) {
				return;
			}
			$now = Timestamp::now($this->time);
			$clock = new Clock($now, Clock::SERVER_DEVICE);
			$this->apply($this->tasks, $userId, Mutation::server('task', $taskId, $clock, ['completedAt' => Timestamp::toIso($now)]));

			$rule = RepeatRule::fromJson($task->nullableString('repeat'));
			$nextId = Repeat::nextTaskId($taskId);
			if ($rule === null || $this->rows->find(Tables::tasks(), $nextId) !== null) {
				return;
			}
			$this->apply($this->tasks, $userId, Mutation::server('task', $nextId, $clock, $this->nextTaskFields($task, $rule, $now)));
			foreach ($this->rows->liveRowsWhere(Tables::steps(), ['task_id' => $taskId]) as $step) {
				$this->apply($this->steps, $userId, Mutation::server('step', Repeat::nextStepId($nextId, $step->id), $clock, [
					'taskId' => $nextId,
					'title' => $step->string('title'),
					'position' => $step->string('position'),
				]));
			}
		}, $this->db);
	}

	/**
	 * Applies a change as the mutation of a client would be applied, inside the transaction.
	 *
	 * @throws Rejected
	 */
	private function apply(MutationHandler $handler, string $userId, Mutation $mutation): void {
		$handler->upsert($userId, $mutation);
	}

	/**
	 * The fields of the next task: a copy in the same place, due on the next date, as the clients
	 * make it.
	 *
	 * @param MinnodoRepeat $rule
	 * @return array<string, mixed>
	 */
	private function nextTaskFields(Row $task, array $rule, int $now): array {
		// A repeating task without a due date counts from today, in the user's time zone.
		$today = (new \DateTimeImmutable('@' . intdiv($now, 1000)))->setTimezone($this->timeZone->getTimeZone(intdiv($now, 1000)))->format('Y-m-d');
		return [
			'listId' => $task->string('listId'),
			'title' => $task->string('title'),
			'note' => $task->string('note'),
			'important' => $task->bool('important'),
			'categories' => Categories::fromJson($task->string('categories')),
			'assigneeId' => $task->nullableString('assigneeId'),
			'repeat' => $rule,
			'position' => $task->string('position'),
			'dueDate' => Repeat::nextDueDate($rule, $task->nullableString('dueDate') ?? $today),
			'previousId' => $task->id,
		];
	}
}
