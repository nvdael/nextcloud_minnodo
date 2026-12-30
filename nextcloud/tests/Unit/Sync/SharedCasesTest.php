<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Unit\Sync;

use OCA\Minnodo\Db\Categories;
use OCA\Minnodo\Sync\MyDay;
use OCA\Minnodo\Sync\ReminderTime;
use OCA\Minnodo\Sync\Repeat;
use OCA\Minnodo\Sync\Search;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Tests\TestData;
use PHPUnit\Framework\Attributes\DataProvider;
use PHPUnit\Framework\TestCase;

/**
 * The rules the server shares with the clients, against the cases of testdata/: repeating tasks,
 * moving reminders, the colour of a new category, search, and My Day for the dashboard widget.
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
	 * @return iterable<string, array{array<array-key, mixed>}>
	 */
	public static function searches(): iterable {
		foreach (self::list(TestData::load('search')['cases'] ?? null) as $i => $case) {
			yield "#$i " . json_encode($case['query'] ?? null) => [$case];
		}
	}

	/**
	 * @param array<array-key, mixed> $case
	 */
	#[DataProvider('searches')]
	public function testSearch(array $case): void {
		$found = Search::isFound(
			(string)$case['title'],
			(string)$case['note'],
			self::strings($case['steps'] ?? null),
			Search::words((string)$case['query']),
		);
		$this->assertSame($case['found'], $found);
	}

	/**
	 * The cases of testdata/smart-lists.json that check My Day.
	 *
	 * @return iterable<string, array{array<array-key, mixed>, array<array-key, mixed>}>
	 */
	public static function myDays(): iterable {
		$data = TestData::load('smart-lists');
		$defaults = is_array($data['taskDefaults'] ?? null) ? $data['taskDefaults'] : [];
		foreach (self::list($data['cases'] ?? null) as $case) {
			$expect = $case['expect'] ?? null;
			if (is_array($expect) && array_key_exists('myDay', $expect)) {
				yield (string)$case['name'] => [$case, $defaults];
			}
		}
	}

	/**
	 * @param array<array-key, mixed> $case
	 * @param array<array-key, mixed> $defaults
	 */
	#[DataProvider('myDays')]
	public function testMyDay(array $case, array $defaults): void {
		$tasks = [];
		foreach (self::list($case['tasks'] ?? null) as $task) {
			$task = array_merge($defaults, $task);
			$tasks[] = [
				'id' => (string)$task['id'],
				'important' => $task['important'] === true,
				'dueDate' => is_string($task['dueDate']) ? $task['dueDate'] : null,
				'completed' => $task['completedAt'] !== null,
			];
		}
		$prefs = [];
		foreach (self::list($case['taskPrefs'] ?? null) as $pref) {
			$prefs[(string)$pref['taskId']] = [
				'myDayDate' => is_string($pref['myDayDate'] ?? null) ? $pref['myDayDate'] : null,
				'myDayPosition' => is_string($pref['myDayPosition'] ?? null) ? $pref['myDayPosition'] : null,
			];
		}
		$settings = is_array($case['settings'] ?? null) ? $case['settings'] : [];
		$expect = is_array($case['expect'] ?? null) ? $case['expect'] : [];
		$this->assertSame($expect['myDay'] ?? null, MyDay::open(
			$tasks,
			$prefs,
			(string)$case['today'],
			($settings['starredToTop'] ?? true) === true,
			($settings['dueTodayInMyDay'] ?? false) === true,
		));
	}

	public function testTheColourOfANewCategory(): void {
		foreach (self::list(TestData::load('categories')['nextColor'] ?? null) as $case) {
			$this->assertSame($case['color'], Categories::nextColor(self::strings($case['used'] ?? null)));
		}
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

	/**
	 * @return list<string>
	 */
	private static function strings(mixed $values): array {
		if (!is_array($values)) {
			throw new \RuntimeException('The values are not a list');
		}
		return array_values(array_filter($values, 'is_string'));
	}
}
