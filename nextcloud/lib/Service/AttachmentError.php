<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCP\AppFramework\Http;

/**
 * Why an upload or a download of an attachment failed, with its error code and HTTP status
 * (docs/api.md#errors).
 */
final class AttachmentError extends \Exception {
	/**
	 * @param 'invalid'|'forbidden'|'notFound'|'tooLarge'|'quotaExceeded' $error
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

	public static function forbidden(string $message): self {
		return new self('forbidden', $message);
	}

	public static function notFound(string $message): self {
		return new self('notFound', $message);
	}

	public static function tooLarge(string $message): self {
		return new self('tooLarge', $message);
	}

	public static function quotaExceeded(string $message): self {
		return new self('quotaExceeded', $message);
	}

	/**
	 * @return Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND|Http::STATUS_REQUEST_ENTITY_TOO_LARGE|Http::STATUS_INSUFFICIENT_STORAGE
	 */
	public function status(): int {
		return match ($this->error) {
			'forbidden' => Http::STATUS_FORBIDDEN,
			'notFound' => Http::STATUS_NOT_FOUND,
			'tooLarge' => Http::STATUS_REQUEST_ENTITY_TOO_LARGE,
			'quotaExceeded' => Http::STATUS_INSUFFICIENT_STORAGE,
			default => Http::STATUS_BAD_REQUEST,
		};
	}
}
