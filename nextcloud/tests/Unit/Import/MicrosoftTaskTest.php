<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Unit\Import;

use OCA\Minnodo\Import\ImportedTask;
use OCA\Minnodo\Import\MicrosoftTask;
use PHPUnit\Framework\Attributes\DataProvider;
use PHPUnit\Framework\TestCase;

/**
 * Reading a task of Microsoft Graph.
 */
final class MicrosoftTaskTest extends TestCase {
	public function testATaskWithEverything(): void {
		$task = self::read([
			'title' => 'Paint the fence',
			'importance' => 'high',
			'body' => ['content' => "Two coats\r\nGreen", 'contentType' => 'text'],
			'dueDateTime' => ['dateTime' => '2027-01-08T00:00:00.0000000', 'timeZone' => 'UTC'],
			'isReminderOn' => true,
			'reminderDateTime' => ['dateTime' => '2027-01-08T08:00:00.0000000', 'timeZone' => 'UTC'],
			'categories' => ['Garden'],
			'hasAttachments' => true,
			'checklistItems' => [
				['id' => 's1', 'displayName' => 'Buy paint', 'isChecked' => true],
				['id' => 's2', 'displayName' => 'Sand it', 'isChecked' => false],
			],
		]);

		$this->assertSame('Paint the fence', $task->title);
		$this->assertTrue($task->important);
		$this->assertSame("Two coats\nGreen", $task->note);
		$this->assertSame('2027-01-08', $task->dueDate);
		$this->assertSame(1_799_395_200_000, $task->reminderAt);
		$this->assertSame(['Garden'], $task->categories);
		$this->assertTrue($task->hasFiles);
		$this->assertNull($task->completedAt);
		$this->assertSame([['s1', 'Buy paint', true], ['s2', 'Sand it', false]], array_map(static fn ($step): array => [$step->id, $step->title, $step->done], $task->steps));
	}

	/**
	 * @return iterable<string, array{string, string, string}>
	 */
	public static function dueDates(): iterable {
		yield 'midnight in UTC is that day' => ['2027-07-08T00:00:00.0000000', 'UTC', '2027-07-08'];
		yield 'midnight in Amsterdam, given in UTC' => ['2027-07-07T22:00:00.0000000', 'UTC', '2027-07-08'];
		yield 'midnight in a zone by its Windows name' => ['2027-07-08T00:00:00.0000000', 'Pacific Standard Time', '2027-07-08'];
		yield 'a zone nobody knows' => ['2027-07-08T00:00:00.0000000', 'Nowhere', '2027-07-08'];
	}

	#[DataProvider('dueDates')]
	public function testDueDates(string $dateTime, string $timeZone, string $expected): void {
		$this->assertSame($expected, self::read(['dueDateTime' => ['dateTime' => $dateTime, 'timeZone' => $timeZone]])->dueDate);
	}

	public function testAReminderThatIsOffIsNone(): void {
		$this->assertNull(self::read(['isReminderOn' => false, 'reminderDateTime' => ['dateTime' => '2027-01-08T08:00:00', 'timeZone' => 'UTC']])->reminderAt);
	}

	public function testACompletedTaskHasAMomentEvenWithoutADate(): void {
		$this->assertSame(1_799_395_200_000, self::read(['status' => 'completed', 'completedDateTime' => ['dateTime' => '2027-01-08T08:00:00.0000000', 'timeZone' => 'UTC']])->completedAt);
		$this->assertSame(1_799_395_200_000, self::read(['status' => 'completed', 'lastModifiedDateTime' => '2027-01-08T08:00:00Z'])->completedAt);
		$this->assertSame((int)(strtotime('2026-07-09T08:00:00Z') * 1000 + 123), self::read(['status' => 'completed'])->completedAt);
		$this->assertNull(self::read(['status' => 'waitingOnOthers'])->completedAt);
	}

	/**
	 * @return iterable<string, array{array<string, mixed>, ?array<string, mixed>}>
	 */
	public static function repeats(): iterable {
		yield 'daily' => [['type' => 'daily', 'interval' => 3], ['frequency' => 'daily', 'interval' => 3]];
		yield 'weekly' => [
			['type' => 'weekly', 'interval' => 2, 'daysOfWeek' => ['monday', 'friday'], 'firstDayOfWeek' => 'monday'],
			['frequency' => 'weekly', 'interval' => 2, 'weekdays' => ['mo', 'fr'], 'weekStart' => 'mo'],
		];
		yield 'monthly' => [['type' => 'absoluteMonthly', 'interval' => 1, 'dayOfMonth' => 31], ['frequency' => 'monthly', 'interval' => 1]];
		yield 'second Tuesday' => [['type' => 'relativeMonthly', 'interval' => 1, 'index' => 'second'], ['frequency' => 'monthly', 'interval' => 1]];
		yield 'yearly' => [['type' => 'absoluteYearly', 'interval' => 1], ['frequency' => 'yearly', 'interval' => 1]];
		yield 'unknown' => [['type' => 'hourly', 'interval' => 1], null];
	}

	/**
	 * @param array<string, mixed> $pattern
	 * @param ?array<string, mixed> $expected
	 */
	#[DataProvider('repeats')]
	public function testRepeats(array $pattern, ?array $expected): void {
		$this->assertSame($expected, self::read(['recurrence' => ['pattern' => $pattern]])->repeat);
	}

	public function testAnHtmlNoteBecomesPlainText(): void {
		$html = "<html><head><style>p { color: red }</style></head><body>\r\n<p>Milk &amp; <b>eggs</b></p>\r\n<div>1 &lt; 2<br>Bye&nbsp;now</div></body></html>";
		$this->assertSame("Milk & eggs\n1 < 2\nBye now", self::read(['body' => ['content' => $html, 'contentType' => 'html']])->note);
	}

	public function testSomethingWithoutAnIdIsNotATask(): void {
		$this->assertNull(MicrosoftTask::read(['title' => 'x'], new \DateTimeZone('UTC')));
	}

	/**
	 * @param array<string, mixed> $raw
	 */
	private static function read(array $raw): ImportedTask {
		return MicrosoftTask::read($raw + ['id' => 't1', 'createdDateTime' => '2026-07-09T08:00:00.1234567Z', 'status' => 'notStarted'], new \DateTimeZone('Europe/Amsterdam'))
			?? throw new \RuntimeException('Not a task');
	}
}
