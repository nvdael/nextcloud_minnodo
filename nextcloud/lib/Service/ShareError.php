<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCP\AppFramework\Http;

/**
 * Why a sharing request failed, with its error code and HTTP status (docs/api.md#errors).
 */
final class ShareError extends \Exception {
	/**
	 * @param 'invalid'|'defaultList'|'forbidden'|'notFound' $error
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

	public static function defaultList(): self {
		return new self('defaultList', 'The default list cannot be shared');
	}

	public static function forbidden(string $message): self {
		return new self('forbidden', $message);
	}

	public static function notFound(string $message): self {
		return new self('notFound', $message);
	}

	/**
	 * @return Http::STATUS_BAD_REQUEST|Http::STATUS_FORBIDDEN|Http::STATUS_NOT_FOUND
	 */
	public function status(): int {
		return match ($this->error) {
			'forbidden' => Http::STATUS_FORBIDDEN,
			'notFound' => Http::STATUS_NOT_FOUND,
			default => Http::STATUS_BAD_REQUEST,
		};
	}
}
