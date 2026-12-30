<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * One change from a client in POST /sync. See docs/sync.md#sending-changes.
 */
final class Mutation {
	/**
	 * @param 'upsert'|'delete' $op
	 * @param array<string, mixed> $fields only the fields that changed, as the client sent them
	 */
	private function __construct(
		public readonly string $type,
		public readonly string $op,
		public readonly string $id,
		public readonly Clock $clock,
		public readonly array $fields,
	) {
	}

	/**
	 * An upsert the server makes itself, such as completing a task from the button of a reminder.
	 *
	 * @param array<string, mixed> $fields the fields, in the API's shape
	 */
	public static function server(string $type, string $id, Clock $clock, array $fields): self {
		return new self($type, 'upsert', $id, $clock, $fields);
	}

	/**
	 * A deletion the server makes itself.
	 */
	public static function serverDelete(string $type, string $id, Clock $clock): self {
		return new self($type, 'delete', $id, $clock, []);
	}

	/**
	 * @throws Rejected when the mutation is not well-formed
	 */
	public static function parse(mixed $raw, string $deviceId): self {
		if (!is_array($raw)) {
			throw Rejected::invalid('A mutation must be an object');
		}
		$type = $raw['type'] ?? null;
		if (!is_string($type)) {
			throw Rejected::invalid('type must be a string');
		}
		$op = $raw['op'] ?? null;
		if ($op !== 'upsert' && $op !== 'delete') {
			throw Rejected::invalid('op must be upsert or delete');
		}
		$id = $raw['id'] ?? null;
		if ($type === 'setting') {
			// The ID of a setting is its key, such as confirmDelete.
			if (!is_string($id) || preg_match('/^[a-z][A-Za-z]{0,63}$/', $id) !== 1) {
				throw Rejected::invalid('id must be the key of a setting');
			}
		} elseif (!is_string($id) || !Uuid::isValid($id)) {
			throw Rejected::invalid('id must be a UUID in lower case');
		}
		$clock = $raw['clock'] ?? null;
		if (!is_int($clock) || $clock < 1) {
			throw Rejected::invalid('clock must be a positive integer');
		}
		$fields = $raw['fields'] ?? [];
		if (!is_array($fields)) {
			throw Rejected::invalid('fields must be an object');
		}
		$checked = [];
		/** @psalm-suppress MixedAssignment the values are checked by the table's fields */
		foreach ($fields as $name => $value) {
			if (!is_string($name)) {
				throw Rejected::invalid('fields must be an object');
			}
			$checked[$name] = $value;
		}
		return new self($type, $op, $id, new Clock($clock, $deviceId), $checked);
	}
}
