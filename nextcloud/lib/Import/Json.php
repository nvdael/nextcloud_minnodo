<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

/**
 * Reads values from another app's JSON, which may hold anything.
 */
final class Json {
	/**
	 * The text under a key, or null when there is none.
	 *
	 * @param array<array-key, mixed> $data
	 */
	public static function text(array $data, string $key): ?string {
		return isset($data[$key]) && is_string($data[$key]) ? $data[$key] : null;
	}

	/**
	 * @param array<array-key, mixed> $data
	 */
	public static function int(array $data, string $key, int $default): int {
		return isset($data[$key]) && is_numeric($data[$key]) ? (int)$data[$key] : $default;
	}

	/**
	 * @param array<array-key, mixed> $data
	 */
	public static function isTrue(array $data, string $key): bool {
		return ($data[$key] ?? null) === true;
	}

	/**
	 * The object under a key; empty when there is none.
	 *
	 * @param array<array-key, mixed> $data
	 * @return array<array-key, mixed>
	 */
	public static function object(array $data, string $key): array {
		return isset($data[$key]) && is_array($data[$key]) ? $data[$key] : [];
	}

	/**
	 * The objects in the list under a key.
	 *
	 * @param array<array-key, mixed> $data
	 * @return list<array<array-key, mixed>>
	 */
	public static function objects(array $data, string $key): array {
		$objects = [];
		/** @psalm-suppress MixedAssignment checked here */
		foreach (self::object($data, $key) as $value) {
			if (is_array($value)) {
				$objects[] = $value;
			}
		}
		return $objects;
	}

	/**
	 * The texts in the list under a key.
	 *
	 * @param array<array-key, mixed> $data
	 * @return list<string>
	 */
	public static function texts(array $data, string $key): array {
		$texts = [];
		/** @psalm-suppress MixedAssignment checked here */
		foreach (self::object($data, $key) as $value) {
			if (is_string($value)) {
				$texts[] = $value;
			}
		}
		return $texts;
	}
}
