<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

use OCA\Minnodo\Sync\Timestamp;

/**
 * Turns a task as Microsoft Graph gives it (a todoTask) into an ImportedTask.
 *
 * @psalm-import-type MinnodoRepeat from \OCA\Minnodo\ResponseDefinitions
 */
final class MicrosoftTask {
	private const WEEKDAYS = [
		'monday' => 'mo',
		'tuesday' => 'tu',
		'wednesday' => 'we',
		'thursday' => 'th',
		'friday' => 'fr',
		'saturday' => 'sa',
		'sunday' => 'su',
	];

	/**
	 * @param array<array-key, mixed> $raw
	 * @param \DateTimeZone $timeZone the user's
	 * @return ?ImportedTask null when it has no ID or no moment of creation, so it is not a task
	 */
	public static function read(array $raw, \DateTimeZone $timeZone): ?ImportedTask {
		$id = (Json::text($raw, 'id') ?? '');
		$createdAt = Timestamp::fromIso(Json::text($raw, 'createdDateTime') ?? '');
		if ($id === '' || $createdAt === null) {
			return null;
		}
		$completedAt = null;
		if (($raw['status'] ?? null) === 'completed') {
			$completedAt = self::moment(Json::object($raw, 'completedDateTime'))
				?? Timestamp::fromIso(Json::text($raw, 'lastModifiedDateTime') ?? '')
				?? $createdAt;
		}
		$reminder = Json::isTrue($raw, 'isReminderOn') ? self::moment(Json::object($raw, 'reminderDateTime')) : null;

		$steps = [];
		foreach (Json::objects($raw, 'checklistItems') as $item) {
			$stepId = Json::text($item, 'id');
			if ($stepId !== null) {
				$steps[] = new ImportedStep($stepId, Json::text($item, 'displayName') ?? '', Json::isTrue($item, 'isChecked'));
			}
		}
		return new ImportedTask(
			id: $id,
			title: Json::text($raw, 'title') ?? '',
			createdAt: $createdAt,
			note: self::note(Json::object($raw, 'body')),
			important: ($raw['importance'] ?? null) === 'high',
			dueDate: self::date(Json::object($raw, 'dueDateTime'), $timeZone),
			repeat: self::repeat(Json::object($raw, 'recurrence')),
			categories: Json::texts($raw, 'categories'),
			reminderAt: $reminder,
			completedAt: $completedAt,
			steps: $steps,
			hasFiles: Json::isTrue($raw, 'hasAttachments'),
		);
	}

	/**
	 * The note as plain text. Outlook may have made it HTML.
	 *
	 * @param array<array-key, mixed> $body
	 */
	private static function note(array $body): string {
		$text = str_replace(["\r\n", "\r"], "\n", (Json::text($body, 'content') ?? ''));
		if (($body['contentType'] ?? null) !== 'html') {
			return trim($text);
		}
		// In HTML a line break in the source is a space; <br> and the end of a block break the line.
		$text = preg_replace('~<(style|script|head)\b.*?</\1>~is', '', $text) ?? $text;
		$text = preg_replace('~\s+~', ' ', $text) ?? $text;
		$text = preg_replace('~ ?<(?:br\s*/?|/(?:p|div|li|tr|h[1-6]))> ?~i', "\n", $text) ?? $text;
		$text = html_entity_decode(strip_tags($text), ENT_QUOTES | ENT_HTML5, 'UTF-8');
		return trim(str_replace("\u{00A0}", ' ', $text));
	}

	/**
	 * A due date. Graph gives it as a moment, mostly in UTC: midnight there, or midnight where the
	 * user was. Midnight as it stands is that day; any other time is a day in the user's time zone.
	 *
	 * @param array<array-key, mixed> $value
	 */
	private static function date(array $value, \DateTimeZone $timeZone): ?string {
		$parsed = self::parse($value);
		if ($parsed === null) {
			return null;
		}
		return ($parsed->format('H:i') === '00:00' ? $parsed : $parsed->setTimezone($timeZone))->format('Y-m-d');
	}

	/**
	 * @param array<array-key, mixed> $value
	 */
	private static function moment(array $value): ?int {
		$parsed = self::parse($value);
		return $parsed === null ? null : (int)$parsed->format('Uv');
	}

	/**
	 * Graph's dateTimeTimeZone: a time without a zone, and the zone's name.
	 *
	 * @param array<array-key, mixed> $value empty when there is none
	 */
	private static function parse(array $value): ?\DateTimeImmutable {
		// Seven decimals of a second are more than PHP reads.
		if (preg_match('/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}/', (Json::text($value, 'dateTime') ?? ''), $match) !== 1) {
			return null;
		}
		try {
			return new \DateTimeImmutable($match[0], self::zone(Json::text($value, 'timeZone') ?? ''));
		} catch (\Exception) {
			return null;
		}
	}

	/**
	 * A time zone by its IANA name or, as Microsoft often names them, by its name in Windows.
	 */
	private static function zone(string $name): \DateTimeZone {
		try {
			return new \DateTimeZone($name === '' ? 'UTC' : $name);
		} catch (\Exception) {
			/** @psalm-suppress MixedAssignment Psalm does not know what intl returns */
			$iana = class_exists(\IntlTimeZone::class) ? \IntlTimeZone::getIDForWindowsID($name) : false;
			return new \DateTimeZone(is_string($iana) && $iana !== '' ? $iana : 'UTC');
		}
	}

	/**
	 * Outlook can also repeat on, for example, the second Tuesday of a month. Minnodo, like To Do,
	 * cannot: such a task repeats every month or year from its due date.
	 *
	 * @param array<array-key, mixed> $recurrence
	 * @return MinnodoRepeat|null
	 */
	private static function repeat(array $recurrence): ?array {
		$pattern = Json::object($recurrence, 'pattern');
		$interval = min(999, max(1, Json::int($pattern, 'interval', 1)));
		switch ($pattern['type'] ?? null) {
			case 'daily':
				return ['frequency' => 'daily', 'interval' => $interval];
			case 'weekly':
				$weekdays = [];
				foreach (Json::texts($pattern, 'daysOfWeek') as $day) {
					$day = self::WEEKDAYS[strtolower($day)] ?? null;
					if ($day !== null && !in_array($day, $weekdays, true)) {
						$weekdays[] = $day;
					}
				}
				return [
					'frequency' => 'weekly',
					'interval' => $interval,
					'weekdays' => $weekdays,
					'weekStart' => self::WEEKDAYS[strtolower(Json::text($pattern, 'firstDayOfWeek') ?? '')] ?? 'su',
				];
			case 'absoluteMonthly':
			case 'relativeMonthly':
				return ['frequency' => 'monthly', 'interval' => $interval];
			case 'absoluteYearly':
			case 'relativeYearly':
				return ['frequency' => 'yearly', 'interval' => $interval];
		}
		return null;
	}
}
