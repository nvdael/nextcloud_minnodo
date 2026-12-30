<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

/**
 * The task apps Minnodo can import from. A new one is added here.
 */
final class ImportSources {
	/** @var list<ImportSource&CodeSignIn> */
	private readonly array $sources;

	public function __construct(MicrosoftTodo $microsoftTodo) {
		$this->sources = [$microsoftTodo];
	}

	/**
	 * The sources that can be used on this server.
	 *
	 * @return list<ImportSource&CodeSignIn>
	 */
	public function available(): array {
		return array_values(array_filter($this->sources, static fn (ImportSource $source): bool => $source->isAvailable()));
	}

	/**
	 * @throws ImportError when there is no such source, or it cannot be used on this server
	 */
	public function get(string $id): ImportSource&CodeSignIn {
		foreach ($this->available() as $source) {
			if ($source->id() === $id) {
				return $source;
			}
		}
		throw ImportError::notFound('There is no such source to import from');
	}
}
