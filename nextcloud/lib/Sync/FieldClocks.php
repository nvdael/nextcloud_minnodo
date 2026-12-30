<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * For each field of a row, the clock of the change that last set it: the column field_clock.
 * Stored as JSON, {"title": [1765704600123, "<device ID>"], …}. A field without a clock was never
 * set by a client, so any change wins over it.
 */
final class FieldClocks {
	/**
	 * @param array<string, Clock> $clocks
	 */
	private function __construct(
		private readonly array $clocks,
	) {
	}

	public static function none(): self {
		return new self([]);
	}

	public static function fromJson(string $json): self {
		$decoded = json_decode($json, true);
		if (!is_array($decoded)) {
			throw new \UnexpectedValueException('field_clock is not a JSON object');
		}
		$clocks = [];
		foreach ($decoded as $field => $clock) {
			if (!is_string($field) || !is_array($clock) || !isset($clock[0], $clock[1])
				|| !is_int($clock[0]) || !is_string($clock[1])) {
				throw new \UnexpectedValueException('field_clock has an entry that is not [millis, device]');
			}
			$clocks[$field] = new Clock($clock[0], $clock[1]);
		}
		return new self($clocks);
	}

	public function toJson(): string {
		$plain = [];
		foreach ($this->clocks as $field => $clock) {
			$plain[$field] = [$clock->millis, $clock->device];
		}
		return json_encode((object)$plain, JSON_THROW_ON_ERROR);
	}

	/**
	 * Whether a change with this clock wins over the one that set the field last.
	 */
	public function isWonBy(string $field, Clock $clock): bool {
		$current = $this->clocks[$field] ?? null;
		return $current === null || $clock->isAfter($current);
	}

	/**
	 * Whether no field was set by any other change than the one with this clock.
	 */
	public function areAll(Clock $clock): bool {
		foreach ($this->clocks as $current) {
			if ($current->millis !== $clock->millis || $current->device !== $clock->device) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The changes whose clock wins over that of their field.
	 *
	 * @template T
	 * @param array<string, T> $changes
	 * @return array<string, T>
	 */
	public function winners(array $changes, Clock $clock): array {
		return array_filter(
			$changes,
			fn (string $field): bool => $this->isWonBy($field, $clock),
			ARRAY_FILTER_USE_KEY,
		);
	}

	/**
	 * @param list<string> $fields
	 */
	public function with(array $fields, Clock $clock): self {
		$clocks = $this->clocks;
		foreach ($fields as $field) {
			$clocks[$field] = $clock;
		}
		return new self($clocks);
	}
}
