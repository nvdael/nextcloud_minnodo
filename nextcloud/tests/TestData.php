<?php

declare(strict_types=1);

namespace OCA\Minnodo\Tests;

/**
 * The shared test cases of testdata/ (docs/development.md#shared-test-cases): next to the app, where
 * CI and the development container put them, or in the repository around it.
 */
final class TestData {
	/**
	 * @return array<array-key, mixed>
	 */
	public static function load(string $name): array {
		foreach ([dirname(__DIR__) . '/testdata', dirname(__DIR__, 2) . '/testdata'] as $folder) {
			$file = "$folder/$name.json";
			if (is_file($file)) {
				$data = json_decode((string)file_get_contents($file), true, flags: JSON_THROW_ON_ERROR);
				return is_array($data) ? $data : throw new \RuntimeException("$file is not an object");
			}
		}
		throw new \RuntimeException("testdata/$name.json was not found next to the app or in the repository");
	}
}
