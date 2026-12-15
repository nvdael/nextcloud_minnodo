<?php

declare(strict_types=1);

namespace OCA\Minnodo\Service;

use OCA\Minnodo\Sync\Mutation;
use OCA\Minnodo\Sync\Rejected;

/**
 * Applies the mutations of one type. Runs inside the mutation's transaction, after it took the
 * change counter's lock. Returns whether anything changed: true is "applied", false "ignored".
 */
interface MutationHandler {
	/**
	 * @throws Rejected
	 */
	public function upsert(string $userId, Mutation $mutation): bool;

	/**
	 * @throws Rejected
	 */
	public function delete(string $userId, Mutation $mutation): bool;
}
