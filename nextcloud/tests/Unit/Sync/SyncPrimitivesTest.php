<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Unit\Sync;

use OCA\Minnodo\Sync\Clock;
use OCA\Minnodo\Sync\Cursor;
use OCA\Minnodo\Sync\FieldClocks;
use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Rejected;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Sync\Uuid;
use PHPUnit\Framework\Attributes\DataProvider;
use PHPUnit\Framework\TestCase;

final class SyncPrimitivesTest extends TestCase {
	private const DEVICE_A = '00000000-0000-4000-8000-00000000000a';
	private const DEVICE_B = '00000000-0000-4000-8000-00000000000b';

	public function testTheLaterClockWinsAndTheHigherDeviceBreaksATie(): void {
		$this->assertTrue((new Clock(2, self::DEVICE_A))->isAfter(new Clock(1, self::DEVICE_B)));
		$this->assertFalse((new Clock(1, self::DEVICE_B))->isAfter(new Clock(2, self::DEVICE_A)));
		$this->assertTrue((new Clock(1, self::DEVICE_B))->isAfter(new Clock(1, self::DEVICE_A)));
		$this->assertFalse((new Clock(1, self::DEVICE_A))->isAfter(new Clock(1, self::DEVICE_A)));
	}

	public function testFieldClocksKeepTheirClocksThroughJson(): void {
		$clocks = FieldClocks::none()->with(['title', 'note'], new Clock(5, self::DEVICE_A));
		$copy = FieldClocks::fromJson($clocks->toJson());

		$this->assertSame('{}', FieldClocks::none()->toJson());
		$this->assertFalse($copy->isWonBy('title', new Clock(4, self::DEVICE_B)));
		$this->assertTrue($copy->isWonBy('title', new Clock(6, self::DEVICE_B)));
		$this->assertTrue($copy->isWonBy('important', new Clock(1, self::DEVICE_B)));
		// The same clock as the title's does not win; the note's clock was the same too.
		$this->assertSame(
			['important' => true],
			$copy->winners(['title' => 'a', 'note' => 'b', 'important' => true], new Clock(5, self::DEVICE_A)),
		);
		// In the same millisecond the higher device ID wins.
		$this->assertSame(
			['title' => 'a', 'important' => true],
			$copy->winners(['title' => 'a', 'important' => true], new Clock(5, self::DEVICE_B)),
		);
	}

	public function testACursorComesBackAsItsNumber(): void {
		$this->assertSame(0, Cursor::read('')->seq);
		$this->assertSame(4821, Cursor::read(Cursor::encode(4821))->seq);
		$this->assertSame('c2VxOjQ4MjE', Cursor::encode(4821));
	}

	public function testACursorInTheMiddleOfThePagesKeepsWhereTheClientStarted(): void {
		$first = Cursor::read('');
		$this->assertSame([0, 0], [$first->seq, $first->since]);
		$complete = Cursor::read(Cursor::encode(4821));
		$this->assertSame([4821, 4821], [$complete->seq, $complete->since]);
		$this->assertSame(Cursor::encode(4821), Cursor::encode(4821, 4821));
		$page = Cursor::read(Cursor::encode(5000, 4821));
		$this->assertSame([5000, 4821], [$page->seq, $page->since]);
		$this->assertSame(5000, Cursor::read(Cursor::encode(5000, 0))->seq);
		$this->assertSame(0, Cursor::read(Cursor::encode(5000, 0))->since);
	}

	#[DataProvider('invalidCursors')]
	public function testAnInvalidCursorIsRefused(string $cursor): void {
		$this->expectException(\InvalidArgumentException::class);
		Cursor::read($cursor);
	}

	/**
	 * @return array<string, array{string}>
	 */
	public static function invalidCursors(): array {
		return [
			'not base64' => ['!!!'],
			'other text' => [rtrim(base64_encode('hello'), '=')],
			'negative' => [rtrim(base64_encode('seq:-1'), '=')],
			'leading zero' => [rtrim(base64_encode('seq:01'), '=')],
			'started after it' => [rtrim(base64_encode('seq:5,since:6'), '=')],
			'start without a number' => [rtrim(base64_encode('seq:5,since:'), '=')],
		];
	}

	public function testTimestampsAreIsoInUtcWithMilliseconds(): void {
		$this->assertSame('2025-12-14T09:30:00.123Z', Timestamp::toIso(1765704600123));
		$this->assertSame(1765704600123, Timestamp::fromIso('2025-12-14T09:30:00.123Z'));
		$this->assertSame(1765704600000, Timestamp::fromIso('2025-12-14T10:30:00+01:00'));
		$this->assertNull(Timestamp::fromIso('2026-12-14 09:30:00'));
		$this->assertNull(Timestamp::fromIso('2026-02-30T09:30:00.000Z'));
		$this->assertNull(Timestamp::fromIso('tomorrow'));
	}

	public function testNewIdsAreVersion7UuidsThatStartWithTheTime(): void {
		$id = Uuid::v7(1765704600123);
		$this->assertTrue(Uuid::isValid($id));
		$this->assertSame('7', $id[14]);
		$this->assertContains($id[19], ['8', '9', 'a', 'b']);
		$this->assertSame(substr(str_pad(dechex(1765704600123), 12, '0', STR_PAD_LEFT), 0, 8), substr($id, 0, 8));
		$this->assertFalse(Uuid::isValid(strtoupper($id)));
	}

	public function testAWellFormedMutationIsParsed(): void {
		$mutation = Mutation::parse([
			'type' => 'task',
			'op' => 'upsert',
			'id' => self::DEVICE_A,
			'clock' => 10,
			'fields' => ['title' => 'Milk'],
		], self::DEVICE_B);

		$this->assertSame('task', $mutation->type);
		$this->assertSame('upsert', $mutation->op);
		$this->assertSame(['title' => 'Milk'], $mutation->fields);
		$this->assertSame(10, $mutation->clock->millis);
		$this->assertSame(self::DEVICE_B, $mutation->clock->device);
	}

	public function testTheIdOfASettingIsItsKey(): void {
		$mutation = Mutation::parse(['type' => 'setting', 'op' => 'upsert', 'id' => 'confirmDelete', 'clock' => 10, 'fields' => ['value' => false]], self::DEVICE_B);
		$this->assertSame('confirmDelete', $mutation->id);
	}

	/**
	 * @param array<string, mixed>|string $raw
	 */
	#[DataProvider('malformedMutations')]
	public function testAMalformedMutationIsRejectedAsInvalid(array|string $raw): void {
		try {
			Mutation::parse($raw, self::DEVICE_B);
			$this->fail('The mutation was accepted');
		} catch (Rejected $e) {
			$this->assertSame('invalid', $e->reason);
		}
	}

	/**
	 * @return array<string, array{array<string, mixed>|string}>
	 */
	public static function malformedMutations(): array {
		$good = ['type' => 'task', 'op' => 'upsert', 'id' => self::DEVICE_A, 'clock' => 10, 'fields' => []];
		return [
			'not an object' => ['task'],
			'no type' => [array_diff_key($good, ['type' => true])],
			'unknown op' => [['op' => 'patch'] + $good],
			'id not a UUID' => [['id' => 'milk'] + $good],
			'id in upper case' => [['id' => strtoupper(self::DEVICE_A)] + $good],
			'a setting with a UUID' => [['type' => 'setting', 'id' => self::DEVICE_A] + $good],
			'a setting with a key that is not a name' => [['type' => 'setting', 'id' => 'confirm-delete'] + $good],
			'clock not an integer' => [['clock' => '10'] + $good],
			'clock zero' => [['clock' => 0] + $good],
			'fields a list' => [['fields' => ['Milk']] + $good],
		];
	}
}
