<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * Position keys the server makes itself, for imported tasks and steps. The clients make the others,
 * between two neighbours; here the order follows from a number, so nothing needs to be read first.
 * See docs/data-model.md#positions.
 */
final class Position {
	private const DIGITS = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz';

	/**
	 * A key by a moment: the oldest first, after every key the clients count up to from a0.
	 */
	public static function byMoment(int $millis): string {
		return self::key(max(0, $millis), 8);
	}

	/**
	 * A key by an index from 0: up to 3,844 items in their order.
	 */
	public static function byIndex(int $index): string {
		return self::key($index, 2);
	}

	/**
	 * An integer part of the given number of digits; its first letter says how many there are.
	 */
	private static function key(int $number, int $digits): string {
		$key = '';
		for ($i = 0; $i < $digits; $i++) {
			$key = self::DIGITS[$number % 62] . $key;
			$number = intdiv($number, 62);
		}
		if ($number > 0) {
			throw new \InvalidArgumentException('The number is too large for a position');
		}
		return chr(ord('a') + $digits - 1) . $key;
	}
}
