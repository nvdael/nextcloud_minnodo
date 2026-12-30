<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests\Unit\Sync;

use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Sync\Position;
use PHPUnit\Framework\TestCase;

final class PositionTest extends TestCase {
	public function testKeysAreValidAndInOrder(): void {
		$keys = [
			'a0',
			...array_map(Position::byIndex(...), [0, 1, 61, 62, 99, 3843]),
			...array_map(Position::byMoment(...), [0, 1_600_000_000_000, 1_600_000_000_001, 1_798_000_000_000]),
		];
		$sorted = $keys;
		sort($sorted, SORT_STRING);
		$this->assertSame($sorted, $keys);
		$this->assertCount(count($keys), array_unique($keys));
		foreach ($keys as $key) {
			$this->assertSame(['position' => $key], Tables::steps()->check(['position' => $key]));
		}
		$this->assertSame('b00', $keys[1]);
	}
}
