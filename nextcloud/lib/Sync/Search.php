<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * Which tasks search finds (docs/spec.md#search), as the clients do: those that have every word of
 * the query in their title, their note or the title of one of their steps, compared without case
 * and without accents. The cases are in testdata/search.json.
 */
final class Search {
	/**
	 * Text in the form search compares it: decomposed, without combining marks, in lower case.
	 */
	public static function fold(string $text): string {
		// From PHP's intl extension, or the polyfill Nextcloud ships in its place, whose function
		// declares no types: Psalm knows the type only with the extension.
		/**
		 * @var string|false $decomposed
		 * @psalm-suppress UnnecessaryVarAnnotation
		 */
		$decomposed = normalizer_normalize($text, \Normalizer::FORM_D);
		$bare = preg_replace('/\p{M}/u', '', $decomposed === false ? $text : $decomposed);
		return mb_strtolower($bare ?? $text);
	}

	/**
	 * The words of a query, folded.
	 *
	 * @return list<string>
	 */
	public static function words(string $query): array {
		return array_values(array_filter(preg_split('/\s+/u', self::fold($query)) ?: [], static fn (string $word): bool => $word !== ''));
	}

	/**
	 * Whether search finds a task.
	 *
	 * @param list<string> $stepTitles the titles of its steps
	 * @param list<string> $words the words of the query, from words()
	 */
	public static function isFound(string $title, string $note, array $stepTitles, array $words): bool {
		if ($words === []) {
			return false;
		}
		$texts = array_map(self::fold(...), [$title, $note, ...$stepTitles]);
		foreach ($words as $word) {
			$inSome = false;
			foreach ($texts as $text) {
				if (str_contains($text, $word)) {
					$inSome = true;
					break;
				}
			}
			if (!$inSome) {
				return false;
			}
		}
		return true;
	}
}
