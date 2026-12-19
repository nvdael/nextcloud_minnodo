<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Integration;

use OCA\Minnodo\Db\Tables;

/**
 * The steps of a task (docs/sync.md, type step).
 */
final class StepTest extends SyncTestCase {
	public function testStepsComeToWhoeverSeesTheirTask(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$cursor = $this->syncAs(self::ANNA)['cursor'];

		$stepId = $this->makeStep(self::ANNA, $taskId, 'Oat', ['position' => 'a1'], self::T + 10);

		$changes = $this->syncAs(self::ANNA, $cursor);
		$this->assertSame([], $changes['tasks']);
		$this->assertCount(1, $changes['steps']);
		$step = $changes['steps'][0];
		$this->assertSame([
			'id' => $stepId,
			'taskId' => $taskId,
			'title' => 'Oat',
			'done' => false,
			'position' => 'a1',
			'deletedAt' => null,
		], array_diff_key($step, ['seq' => true]));

		$this->assertSame([], $this->syncAs(self::BRAM)['steps']);
		$this->share($listId, self::BRAM);
		$this->assertSame($stepId, $this->rowWithId($this->syncAs(self::BRAM)['steps'], $stepId)['id']);
		$this->assertApplied($this->send(self::BRAM, 'step', 'upsert', $stepId, self::T + 20, ['done' => true]));
		$this->assertTrue($this->rowWithId($this->syncAs(self::ANNA, $cursor)['steps'], $stepId)['done']);
	}

	public function testFieldsMergeByTheirClocks(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$stepId = $this->makeStep(self::ANNA, $taskId, 'Oat', [], self::T + 10);
		$this->assertApplied($this->send(self::ANNA, 'step', 'upsert', $stepId, self::T + 30, ['title' => 'Oat milk']));

		// An older change loses, a newer one wins, each field on its own.
		$this->assertIgnored($this->send(self::ANNA, 'step', 'upsert', $stepId, self::T + 20, ['title' => 'Soy milk'], self::DEVICE_B));
		$this->assertApplied($this->send(self::ANNA, 'step', 'upsert', $stepId, self::T + 20, ['title' => 'Soy milk', 'done' => true], self::DEVICE_B));
		$step = $this->rowWithId($this->syncAs(self::ANNA)['steps'], $stepId);
		$this->assertSame('Oat milk', $step['title']);
		$this->assertTrue($step['done']);
	}

	public function testAStepStaysWithItsTask(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$otherTaskId = $this->makeTask(self::ANNA, $listId, 'Bread');
		$stepId = $this->makeStep(self::ANNA, $taskId, 'Oat', [], self::T + 10);

		$this->assertRejected('invalid', $this->send(self::ANNA, 'step', 'upsert', $stepId, self::T + 20, ['taskId' => $otherTaskId]));
		// A second device that creates the same step, as for a repeating task, merges with it.
		$this->assertApplied($this->send(self::ANNA, 'step', 'upsert', $stepId, self::T + 20, [
			'taskId' => $taskId,
			'title' => 'Oat',
			'position' => 'a0',
		], self::DEVICE_B));
		$this->assertSame($taskId, $this->rowWithId($this->syncAs(self::ANNA)['steps'], $stepId)['taskId']);
	}

	public function testOnlyTasksInTheUsersListsCanHaveThem(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$stepId = $this->makeStep(self::ANNA, $taskId);
		$step = ['taskId' => $taskId, 'title' => 'Oat', 'position' => 'a1'];

		$this->assertRejected('forbidden', $this->send(self::BRAM, 'step', 'upsert', self::newId(), self::T + 10, $step));
		$this->assertRejected('forbidden', $this->send(self::BRAM, 'step', 'upsert', $stepId, self::T + 10, ['done' => true]));
		$this->assertRejected('forbidden', $this->send(self::BRAM, 'step', 'delete', $stepId, self::T + 10));
		$this->assertRejected('notFound', $this->send(self::ANNA, 'step', 'upsert', self::newId(), self::T + 10, ['taskId' => self::newId()] + $step));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'step', 'upsert', self::newId(), self::T + 10, ['title' => 'Oat', 'position' => 'a1']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'step', 'upsert', self::newId(), self::T + 10, ['taskId' => $taskId, 'position' => 'a1']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'step', 'upsert', self::newId(), self::T + 10, ['title' => ''] + $step));
		$this->assertRejected('limit', $this->send(self::ANNA, 'step', 'upsert', self::newId(), self::T + 10, ['title' => str_repeat('x', 1001)] + $step));
		$this->assertCount(1, $this->syncAs(self::ANNA)['steps']);
	}

	public function testStepsOfADeletedTaskAreLeftAlone(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$stepId = $this->makeStep(self::ANNA, $taskId);
		$this->assertApplied($this->send(self::ANNA, 'task', 'delete', $taskId, self::T + 10));

		$this->assertIgnored($this->send(self::ANNA, 'step', 'upsert', self::newId(), self::T + 20, ['taskId' => $taskId, 'title' => 'Oat', 'position' => 'a1']));
		$this->assertIgnored($this->send(self::ANNA, 'step', 'upsert', $stepId, self::T + 20, ['done' => true]));
		$this->assertIgnored($this->send(self::ANNA, 'step', 'delete', $stepId, self::T + 20));
		$step = $this->rowWithId($this->syncAs(self::ANNA)['steps'], $stepId);
		$this->assertFalse($step['done']);
		$this->assertNull($step['deletedAt']);
	}

	public function testDeletingWins(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$stepId = $this->makeStep(self::ANNA, $taskId);

		$this->assertApplied($this->send(self::ANNA, 'step', 'delete', $stepId, self::T + 10));
		$this->assertIgnored($this->send(self::ANNA, 'step', 'delete', $stepId, self::T + 20));
		$this->assertIgnored($this->send(self::ANNA, 'step', 'upsert', $stepId, self::T + 30, ['title' => 'Oat milk']));
		$this->assertIgnored($this->send(self::ANNA, 'step', 'delete', self::newId(), self::T + 30));

		$step = $this->rowWithId($this->syncAs(self::ANNA)['steps'], $stepId);
		$this->assertSame('Oat', $step['title']);
		$this->assertNotNull($step['deletedAt']);
	}

	public function testAnIdIsUsedByOneKindOfRow(): void {
		$listId = $this->makeList(self::ANNA);
		$taskId = $this->makeTask(self::ANNA, $listId);
		$stepId = $this->makeStep(self::ANNA, $taskId);

		$this->assertRejected('invalid', $this->send(self::ANNA, 'step', 'upsert', $taskId, self::T + 10, ['taskId' => $taskId, 'title' => 'Oat', 'position' => 'a1']));
		$this->assertRejected('invalid', $this->send(self::ANNA, 'task', 'upsert', $stepId, self::T + 10, ['listId' => $listId, 'title' => 'Bread', 'position' => 'a1']));
	}

	public function testATaskHasALimitedNumberOfSteps(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$mutations = [];
		for ($i = 0; $i <= Tables::STEPS_PER_TASK; $i++) {
			$mutations[] = [
				'type' => 'step',
				'op' => 'upsert',
				'id' => self::newId(),
				'clock' => self::T + 10 + $i,
				'fields' => ['taskId' => $taskId, 'title' => "Step $i", 'position' => sprintf('c%03d', $i)],
			];
		}
		$results = $this->mutations->apply(self::ANNA, self::DEVICE_A, $mutations);

		$this->assertSame(array_fill(0, Tables::STEPS_PER_TASK, ['status' => 'applied']), array_slice($results, 0, Tables::STEPS_PER_TASK));
		$this->assertSame(['status' => 'rejected', 'reason' => 'limit'], $results[Tables::STEPS_PER_TASK]);

		// A deleted step makes room for another.
		$this->assertApplied($this->send(self::ANNA, 'step', 'delete', $mutations[0]['id'], self::T + 200));
		$this->makeStep(self::ANNA, $taskId, 'One more', [], self::T + 210);
		$this->assertRejected('limit', $this->send(self::ANNA, 'step', 'upsert', self::newId(), self::T + 220, ['taskId' => $taskId, 'title' => 'Too many', 'position' => 'd0000']));
	}

	public function testATaskThatMovesBringsItsStepsToTheMembersOfItsNewList(): void {
		$from = $this->makeList(self::ANNA);
		$to = $this->makeList(self::ANNA, 'Shared');
		$this->share($to, self::BRAM);
		$taskId = $this->makeTask(self::ANNA, $from);
		$liveId = $this->makeStep(self::ANNA, $taskId, 'Oat');
		$deletedId = $this->makeStep(self::ANNA, $taskId, 'Soy', ['position' => 'a1']);
		$this->assertApplied($this->send(self::ANNA, 'step', 'delete', $deletedId, self::T + 10));
		$cursor = $this->syncAs(self::BRAM)['cursor'];
		$this->assertSame([], $this->syncAs(self::BRAM)['steps']);

		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 20, ['listId' => $to]));

		$changes = $this->syncAs(self::BRAM, $cursor);
		$this->assertSame([$taskId], array_column($changes['tasks'], 'id'));
		$this->assertSame([$liveId], array_column($changes['steps'], 'id'));
		$this->assertGreaterThan($changes['tasks'][0]['seq'], $changes['steps'][0]['seq']);

		// A change that leaves the task where it is does not renumber its steps.
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 30, ['title' => 'Oat milk']));
		$this->assertSame([], $this->syncAs(self::BRAM, $changes['cursor'])['steps']);
	}

	public function testTheyCountTowardsAPage(): void {
		$taskId = $this->makeTask(self::ANNA, $this->makeList(self::ANNA));
		$cursor = $this->syncAs(self::ANNA)['cursor'];
		$this->assertApplied($this->send(self::ANNA, 'task', 'upsert', $taskId, self::T + 10, ['title' => 'Oat milk']));
		$this->makeStep(self::ANNA, $taskId, 'Oat', [], self::T + 20);

		$first = $this->syncAs(self::ANNA, $cursor, 1);
		$this->assertTrue($first['hasMore']);
		$this->assertCount(1, $first['tasks']);
		$this->assertSame([], $first['steps']);

		$second = $this->syncAs(self::ANNA, $first['cursor'], 1);
		$this->assertFalse($second['hasMore']);
		$this->assertSame([], $second['tasks']);
		$this->assertCount(1, $second['steps']);
	}
}
