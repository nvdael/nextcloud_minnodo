<?php

declare(strict_types=1);

namespace OCA\Minnodo\Sync;

/**
 * A mutation the server does not apply, with one of the reasons of docs/sync.md#sending-changes.
 * Thrown inside the mutation's transaction, so nothing of it is kept.
 */
final class Rejected extends \Exception {
	/**
	 * @param 'forbidden'|'notFound'|'invalid'|'limit' $reason
	 */
	private function __construct(
		public readonly string $reason,
		string $message,
	) {
		parent::__construct($message);
	}

	public static function forbidden(string $message): self {
		return new self('forbidden', $message);
	}

	public static function notFound(string $message): self {
		return new self('notFound', $message);
	}

	public static function invalid(string $message): self {
		return new self('invalid', $message);
	}

	public static function limit(string $message): self {
		return new self('limit', $message);
	}
}
