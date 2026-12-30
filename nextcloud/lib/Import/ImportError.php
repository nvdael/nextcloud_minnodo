<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

use OCP\AppFramework\Http;

/**
 * Why a step of an import failed, with its error code and HTTP status (docs/api.md#errors).
 */
final class ImportError extends \Exception {
	/**
	 * @param 'invalid'|'notFound'|'notSignedIn'|'sourceBusy'|'sourceFailed' $error
	 */
	private function __construct(
		public readonly string $error,
		string $message,
	) {
		parent::__construct($message);
	}

	public static function invalid(string $message): self {
		return new self('invalid', $message);
	}

	public static function notFound(string $message): self {
		return new self('notFound', $message);
	}

	/** The user has not signed in to the other app, or the access has expired. */
	public static function notSignedIn(string $message): self {
		return new self('notSignedIn', $message);
	}

	/** The other app asks to slow down: the same request works later. */
	public static function busy(string $message): self {
		return new self('sourceBusy', $message);
	}

	/** The other app cannot be reached, or answers with an error. */
	public static function failed(string $message): self {
		return new self('sourceFailed', $message);
	}

	/**
	 * @return Http::STATUS_BAD_REQUEST|Http::STATUS_NOT_FOUND|Http::STATUS_CONFLICT|Http::STATUS_BAD_GATEWAY|Http::STATUS_SERVICE_UNAVAILABLE
	 */
	public function status(): int {
		return match ($this->error) {
			'notFound' => Http::STATUS_NOT_FOUND,
			'notSignedIn' => Http::STATUS_CONFLICT,
			'sourceBusy' => Http::STATUS_SERVICE_UNAVAILABLE,
			'sourceFailed' => Http::STATUS_BAD_GATEWAY,
			default => Http::STATUS_BAD_REQUEST,
		};
	}
}
