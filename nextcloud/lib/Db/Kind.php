<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

use OCA\Minnodo\Sync\Rejected;
use OCA\Minnodo\Sync\Timestamp;
use OCA\Minnodo\Sync\Uuid;

/**
 * The kind of a field: how a value from a client is checked, and how a value from the database is
 * read. Values in between are database values: strings, integers, booleans or null.
 */
enum Kind {
	/** A UUID; see docs/data-model.md#identifiers. */
	case Uuid;
	/** A Nextcloud user ID. */
	case UserId;
	/** Text that is not empty, such as a name or a title. */
	case Text;
	/** Text that may be empty, such as a note; stored as null on databases that make '' null. */
	case Note;
	case Bool;
	/** A calendar date, YYYY-MM-DD. */
	case Date;
	/** Milliseconds since 1970 in the database, ISO 8601 in the API. */
	case Timestamp;
	/** A position key; see docs/data-model.md#positions. */
	case Position;
	/** color:<name> or background:<name>; see docs/data-model.md#themes. */
	case Theme;
	/** A colour name of the palette, such as a category's; see docs/data-model.md#themes. */
	case Color;
	/** A repeat rule, stored as JSON. */
	case Repeat;
	/** A list of category names, stored as JSON. */
	case Categories;
	/** A secret the server makes, such as an invite token. */
	case Token;
	/** Any JSON value, such as the value of a setting; Settings checks it per setting. */
	case Json;
	/** How a list is sorted: one of SORT_ORDERS. */
	case SortBy;
	/** An IANA time zone, such as Europe/Amsterdam. */
	case TimeZone;
	/** A whole number, such as the size of a file in bytes. */
	case Integer;

	public const MAX_POSITION_LENGTH = 255;

	/**
	 * The ways to sort a list (docs/spec.md#showing-a-list). manual is the list's own order: by hand
	 * in a list and in My Day, and in the other smart lists the order the specification gives them.
	 */
	public const SORT_ORDERS = ['manual', 'importance', 'dueDate', 'myDay', 'title', 'createdAt'];

	/**
	 * Checks a value from a client and returns it as a database value.
	 *
	 * @throws Rejected
	 */
	public function fromApi(mixed $value, Field $field): string|int|bool|null {
		if ($value === null) {
			if ($field->nullable) {
				return null;
			}
			throw Rejected::invalid($field->name . ' may not be null');
		}
		return match ($this) {
			self::Uuid => is_string($value) && Uuid::isValid($value)
				? $value
				: throw Rejected::invalid($field->name . ' must be a UUID in lower case'),
			self::UserId => is_string($value) && $value !== '' && strlen($value) <= 64
				? $value
				: throw Rejected::invalid($field->name . ' must be a user ID'),
			self::Text => self::text($value, $field, false),
			self::Note => self::text($value, $field, true),
			self::Bool => is_bool($value) ? $value : throw Rejected::invalid($field->name . ' must be true or false'),
			self::Date => self::date($value, $field),
			self::Timestamp => (is_string($value) ? Timestamp::fromIso($value) : null)
				?? throw Rejected::invalid($field->name . ' must be an ISO 8601 timestamp'),
			self::Position => self::position($value, $field),
			self::Theme => is_string($value) && preg_match('/^(color|background):[a-z][a-z0-9-]{0,49}$/', $value) === 1
				? $value
				: throw Rejected::invalid($field->name . ' must be color:<name> or background:<name>'),
			self::Color => is_string($value) && preg_match('/^[a-z][a-z0-9-]{0,49}$/', $value) === 1
				? $value
				: throw Rejected::invalid($field->name . ' must be a colour name'),
			self::Repeat => is_array($value)
				? RepeatRule::toJson($value)
				: throw Rejected::invalid($field->name . ' must be an object'),
			self::Categories => is_array($value)
				? Categories::toJson($value)
				: throw Rejected::invalid($field->name . ' must be a list'),
			self::Token => throw Rejected::invalid($field->name . ' cannot be set by a client'),
			self::Json => json_encode($value, JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES),
			self::SortBy => is_string($value) && in_array($value, self::SORT_ORDERS, true)
				? $value
				: throw Rejected::invalid($field->name . ' must be one of ' . implode(', ', self::SORT_ORDERS)),
			self::TimeZone => is_string($value) && self::isTimeZone($value)
				? $value
				: throw Rejected::invalid($field->name . ' must be an IANA time zone'),
			self::Integer => is_int($value) ? $value : throw Rejected::invalid($field->name . ' must be a whole number'),
		};
	}

	/**
	 * Reads a value as the database returns it, which differs per database.
	 */
	public function fromDb(mixed $value): string|int|bool|null {
		return match ($this) {
			// Booleans are nullable in Nextcloud's database layer; null means false.
			self::Bool => in_array($value, [true, 1, '1', 't', 'true'], true),
			self::Timestamp, self::Integer => $value === null ? null : self::int($value),
			self::Note => $value === null ? '' : self::string($value),
			self::Categories => $value === null ? '[]' : self::string($value),
			self::Json => $value === null ? 'null' : self::string($value),
			self::SortBy => $value === null ? 'manual' : self::string($value),
			default => $value === null ? null : self::string($value),
		};
	}

	/**
	 * A sort order as stored; one this server does not know is manual.
	 *
	 * @return 'manual'|'importance'|'dueDate'|'myDay'|'title'|'createdAt'
	 */
	public static function sortBy(string $value): string {
		return match ($value) {
			'importance' => 'importance',
			'dueDate' => 'dueDate',
			'myDay' => 'myDay',
			'title' => 'title',
			'createdAt' => 'createdAt',
			default => 'manual',
		};
	}

	/**
	 * Whether a value names a time zone of the IANA database, also an older name of one, such as
	 * Europe/Kiev, which a browser may still give.
	 *
	 * @psalm-assert-if-true non-empty-string $value
	 */
	public static function isTimeZone(string $value): bool {
		/** @var ?array<string, int> $zones */
		static $zones = null;
		$zones ??= array_flip(\DateTimeZone::listIdentifiers(\DateTimeZone::ALL_WITH_BC));
		return isset($zones[$value]);
	}

	/**
	 * A value from IResult::fetchOne(): false when there was no row.
	 */
	public static function cell(mixed $value): string|int|false {
		if ($value === false || is_string($value) || is_int($value)) {
			return $value;
		}
		throw new \UnexpectedValueException('The database returned a value that is not text or an integer');
	}

	public static function nullableInt(mixed $value): ?int {
		return $value === null ? null : self::int($value);
	}

	public static function int(mixed $value): int {
		if (is_int($value)) {
			return $value;
		}
		if (is_string($value) && preg_match('/^-?[0-9]+$/', $value) === 1) {
			return (int)$value;
		}
		throw new \UnexpectedValueException('The database returned a value that is not an integer');
	}

	public static function string(mixed $value): string {
		if (is_string($value)) {
			return $value;
		}
		if (is_int($value)) {
			return (string)$value;
		}
		throw new \UnexpectedValueException('The database returned a value that is not text');
	}

	/**
	 * @throws Rejected
	 */
	private static function text(mixed $value, Field $field, bool $mayBeEmpty): string {
		if (!is_string($value) || !mb_check_encoding($value, 'UTF-8')) {
			throw Rejected::invalid($field->name . ' must be text');
		}
		if (!$mayBeEmpty && trim($value) === '') {
			throw Rejected::invalid($field->name . ' may not be empty');
		}
		if (mb_strlen($value) > $field->maxLength) {
			throw Rejected::limit($field->name . ' has at most ' . $field->maxLength . ' characters');
		}
		return $value;
	}

	/**
	 * @throws Rejected
	 */
	private static function date(mixed $value, Field $field): string {
		if (!is_string($value) || preg_match('/^(\d{4})-(\d{2})-(\d{2})$/', $value, $parts) !== 1
			|| !checkdate((int)$parts[2], (int)$parts[3], (int)$parts[1])) {
			throw Rejected::invalid($field->name . ' must be a date, YYYY-MM-DD');
		}
		return $value;
	}

	/**
	 * @throws Rejected
	 */
	private static function position(mixed $value, Field $field): string {
		if (!is_string($value) || preg_match('/^[0-9A-Za-z]+$/', $value) !== 1) {
			throw Rejected::invalid($field->name . ' must be a position key of 0-9, A-Z and a-z');
		}
		if (strlen($value) > self::MAX_POSITION_LENGTH) {
			throw Rejected::limit($field->name . ' has at most ' . self::MAX_POSITION_LENGTH . ' characters');
		}
		if (!self::isPositionKey($value)) {
			throw Rejected::invalid($field->name . ' must be a position key as fractional indexing makes it');
		}
		return $value;
	}

	/**
	 * Whether a key of 0-9, A-Z and a-z is made as the clients make them: an integer part whose first
	 * letter gives its length, then a fraction that does not end in 0 (docs/data-model.md#positions).
	 * The clients cannot place anything next to another key.
	 */
	private static function isPositionKey(string $key): bool {
		$head = ord($key[0]);
		$length = match (true) {
			$head >= ord('a') && $head <= ord('z') => $head - ord('a') + 2,
			$head >= ord('A') && $head <= ord('Z') => ord('Z') - $head + 2,
			default => 0,
		};
		return $length > 0
			&& strlen($key) >= $length
			&& $key !== 'A' . str_repeat('0', 26)
			&& !str_ends_with(substr($key, $length), '0');
	}
}
