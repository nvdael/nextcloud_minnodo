<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Unit\Db;

use OCA\Minnodo\Db\Categories;
use OCA\Minnodo\Db\Kind;
use OCA\Minnodo\Db\RepeatRule;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Rejected;
use OCA\Minnodo\Tests\TestData;
use PHPUnit\Framework\Attributes\DataProvider;
use PHPUnit\Framework\TestCase;

final class FieldValuesTest extends TestCase {
	public function testValidTaskFieldsBecomeDatabaseValues(): void {
		$checked = Tables::tasks()->check([
			'listId' => '0193c1e2-0000-7000-8000-000000000001',
			'title' => '🥛 Milk',
			'note' => '',
			'important' => true,
			'dueDate' => '2028-02-29',
			'repeat' => ['frequency' => 'weekly', 'interval' => 2, 'weekdays' => ['fr', 'mo']],
			'categories' => ['Shop', 'Home'],
			'assigneeId' => null,
			'position' => 'a0V',
			'completedAt' => '2025-12-14T09:30:00.000Z',
		]);

		$this->assertSame([
			'listId' => '0193c1e2-0000-7000-8000-000000000001',
			'title' => '🥛 Milk',
			'note' => '',
			'important' => true,
			'dueDate' => '2028-02-29',
			'repeat' => '{"frequency":"weekly","interval":2,"weekdays":["mo","fr"]}',
			'categories' => '["Shop","Home"]',
			'assigneeId' => null,
			'position' => 'a0V',
			'completedAt' => 1765704600000,
		], $checked);
	}

	/**
	 * @param 'invalid'|'limit' $reason
	 */
	#[DataProvider('refusedTaskFields')]
	public function testRefusedTaskFieldsGiveTheirReason(string $field, mixed $value, string $reason): void {
		try {
			Tables::tasks()->check([$field => $value]);
			$this->fail("$field was accepted");
		} catch (Rejected $e) {
			$this->assertSame($reason, $e->reason);
		}
	}

	/**
	 * @return array<string, array{string, mixed, string}>
	 */
	public static function refusedTaskFields(): array {
		return [
			'unknown field' => ['colour', 'red', 'invalid'],
			'field of the server' => ['createdBy', 'anna', 'invalid'],
			'empty title' => ['title', '   ', 'invalid'],
			'title too long' => ['title', str_repeat('é', Tables::TASK_TITLE_LENGTH + 1), 'limit'],
			'note too long' => ['note', str_repeat('a', Tables::NOTE_LENGTH + 1), 'limit'],
			'null title' => ['title', null, 'invalid'],
			'important as text' => ['important', 'yes', 'invalid'],
			'impossible date' => ['dueDate', '2027-02-29', 'invalid'],
			'date with time' => ['dueDate', '2027-02-01T10:00:00Z', 'invalid'],
			'timestamp without zone' => ['completedAt', '2026-12-14T09:30:00', 'invalid'],
			'position with a dash' => ['position', 'a-1', 'invalid'],
			'position too long' => ['position', str_repeat('a', Kind::MAX_POSITION_LENGTH + 1), 'limit'],
			'position shorter than its integer part' => ['position', 'zz', 'invalid'],
			'position with a fraction ending in 0' => ['position', 'a00', 'invalid'],
			'position starting with a digit' => ['position', '0a', 'invalid'],
			'position of the smallest integer' => ['position', 'A' . str_repeat('0', 26), 'invalid'],
			'list ID not a UUID' => ['listId', 'groceries', 'invalid'],
			'repeat as text' => ['repeat', 'weekly', 'invalid'],
			'repeat interval zero' => ['repeat', ['frequency' => 'daily', 'interval' => 0], 'invalid'],
			'repeat weekdays when daily' => ['repeat', ['frequency' => 'daily', 'interval' => 1, 'weekdays' => ['mo']], 'invalid'],
			'repeat weekday twice' => ['repeat', ['frequency' => 'weekly', 'interval' => 1, 'weekdays' => ['mo', 'mo']], 'invalid'],
			'repeat unknown field' => ['repeat', ['frequency' => 'daily', 'interval' => 1, 'at' => '9:00'], 'invalid'],
			'categories as object' => ['categories', ['a' => 'Shop'], 'invalid'],
			'category twice' => ['categories', ['Shop', 'shop'], 'invalid'],
			'too many categories' => ['categories', array_map(fn (int $i): string => "c$i", range(1, Categories::MAX_COUNT + 1)), 'limit'],
		];
	}

	/**
	 * Every key the clients make is accepted, from the shared cases (docs/data-model.md#positions).
	 */
	public function testPositionKeysOfTheClientsAreAccepted(): void {
		$cases = TestData::load('positions')['cases'] ?? null;
		$keys = is_array($cases) ? array_values(array_filter(array_column($cases, 'key'), 'is_string')) : [];
		$this->assertNotEmpty($keys);
		foreach ($keys as $key) {
			$this->assertSame(['position' => $key], Tables::tasks()->check(['position' => $key]), $key);
		}
	}

	public function testThemesAreAColourOrABackground(): void {
		$lists = Tables::lists();
		$this->assertSame(['theme' => 'background:waves'], $lists->check(['theme' => 'background:waves']));
		$this->expectException(Rejected::class);
		$lists->check(['theme' => 'photo:beach']);
	}

	public function testANewRowNeedsItsRequiredFields(): void {
		$this->expectException(Rejected::class);
		Tables::tasks()->newRow([], ['title' => 'Milk', 'position' => 'a0']);
	}

	public function testANewRowGetsTheDefaults(): void {
		$values = Tables::tasks()->newRow(['createdBy' => 'anna'], [
			'listId' => '0193c1e2-0000-7000-8000-000000000001',
			'title' => 'Milk',
			'position' => 'a0',
		]);
		$this->assertSame('', $values['note']);
		$this->assertFalse($values['important']);
		$this->assertSame('[]', $values['categories']);
		$this->assertNull($values['dueDate']);
		$this->assertSame('anna', $values['createdBy']);
	}

	public function testDatabaseValuesAreReadTheSameOnEveryDatabase(): void {
		$this->assertTrue(Kind::Bool->fromDb(true));
		$this->assertTrue(Kind::Bool->fromDb(1));
		$this->assertTrue(Kind::Bool->fromDb('1'));
		$this->assertFalse(Kind::Bool->fromDb(null));
		$this->assertFalse(Kind::Bool->fromDb('0'));
		$this->assertSame(1765704600123, Kind::Timestamp->fromDb('1765704600123'));
		$this->assertSame('', Kind::Note->fromDb(null));
		$this->assertSame('[]', Kind::Categories->fromDb(null));
	}

	public function testStoredRulesAndCategoriesBecomeApiValues(): void {
		$this->assertSame(
			['frequency' => 'weekly', 'interval' => 1, 'weekdays' => ['mo', 'fr']],
			RepeatRule::fromJson('{"frequency":"weekly","interval":1,"weekdays":["mo","fr"]}'),
		);
		$this->assertSame(['frequency' => 'monthly', 'interval' => 3], RepeatRule::fromJson('{"frequency":"monthly","interval":3}'));
		$this->assertNull(RepeatRule::fromJson(null));
		$this->assertSame(['Shop'], Categories::fromJson('["Shop"]'));
	}
}
