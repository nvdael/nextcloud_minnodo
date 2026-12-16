<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Unit\Sync;

use OCA\Minnodo\Sync\ReminderTime;
use OCA\Minnodo\Sync\Repeat;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Tests\TestData;
use PHPUnit\Framework\Attributes\DataProvider;
use PHPUnit\Framework\TestCase;

/**
 * The rules the server shares with the clients, against the cases of testdata/: repeating tasks
 * and moving reminders.
 *
 * @psalm-import-type MinnodoRepeat from \OCA\Minnodo\ResponseDefinitions
 */
final class SharedCasesTest extends TestCase {
	/**
	 * @return iterable<string, array{array<array-key, mixed>}>
	 */
	public static function nextDueDates(): iterable {
		return self::cases('repeat', 'nextDueDate', fn (array $c): string => json_encode($c['rule'] ?? null) . ' from ' . (string)($c['from'] ?? ''));
	}

	/**
	 * @param array<array-key, mixed> $case
	 */
	#[DataProvider('nextDueDates')]
	public function testNextDueDate(array $case): void {
		/** @var MinnodoRepeat $rule */
		$rule = $case['rule'];
		$this->assertSame($case['next'], Repeat::nextDueDate($rule, (string)$case['from']));
	}

	public function testDerivedIds(): void {
		$data = TestData::load('repeat');
		foreach (self::list($data['nextTaskId'] ?? null) as $case) {
			$this->assertSame($case['nextId'], Repeat::nextTaskId((string)$case['taskId']));
		}
		foreach (self::list($data['nextStepId'] ?? null) as $case) {
			$this->assertSame($case['nextId'], Repeat::nextStepId((string)$case['nextTaskId'], (string)$case['stepId']));
		}
	}

	public function testDaysBetweenDates(): void {
		$this->assertSame(1, Repeat::daysBetween('2027-03-27', '2027-03-28'));
		$this->assertSame(-31, Repeat::daysBetween('2027-02-28', '2027-01-28'));
		$this->assertSame(366, Repeat::daysBetween('2028-01-01', '2029-01-01'));
	}

	/**
	 * @return iterable<string, array{array<array-key, mixed>}>
	 */
	public static function reminderMoves(): iterable {
		return self::cases('reminders', 'move', fn (array $c): string => (string)($c['at'] ?? '') . ' ' . json_encode($c['timeZone'] ?? null) . ' ' . (string)($c['days'] ?? ''));
	}

	/**
	 * @param array<array-key, mixed> $case
	 */
	#[DataProvider('reminderMoves')]
	public function testMoveReminder(array $case): void {
		$at = Timestamp::fromIso((string)$case['at']) ?? throw new \RuntimeException('Not a timestamp');
		$zone = $case['timeZone'];
		$moved = ReminderTime::move($at, is_string($zone) ? $zone : null, (int)$case['days']);
		$this->assertSame($case['moved'], Timestamp::toIso($moved));
	}

	/**
	 * @param callable(array<array-key, mixed>): string $name
	 * @return iterable<string, array{array<array-key, mixed>}>
	 */
	private static function cases(string $file, string $key, callable $name): iterable {
		foreach (self::list(TestData::load($file)[$key] ?? null) as $case) {
			yield $name($case) => [$case];
		}
	}

	/**
	 * @return list<array<array-key, mixed>>
	 */
	private static function list(mixed $cases): array {
		if (!is_array($cases)) {
			throw new \RuntimeException('The test cases are not a list');
		}
		return array_values(array_filter($cases, 'is_array'));
	}
}
