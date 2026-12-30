<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

/**
 * A source the user signs in to by entering a code on the other app's own page, so their password
 * never passes through Minnodo. The access is kept in the user's session only.
 *
 * @psalm-import-type MinnodoImportCode from \OCA\Minnodo\ResponseDefinitions
 * @psalm-import-type MinnodoImportSignIn from \OCA\Minnodo\ResponseDefinitions
 */
interface CodeSignIn {
	/**
	 * Starts signing in, and forgets an earlier sign-in.
	 *
	 * @return MinnodoImportCode the code, and the page to enter it on
	 * @throws ImportError
	 */
	public function start(): array;

	/**
	 * Asks whether the user has entered the code.
	 *
	 * @return MinnodoImportSignIn
	 * @throws ImportError
	 */
	public function check(): array;

	/** Forgets the access. */
	public function signOut(): void;
}
