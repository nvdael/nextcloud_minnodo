<?php

declare(strict_types=1);

namespace OCA\Minnodo\Import;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Service\AdminSettings;
use OCP\AppFramework\Utility\ITimeFactory;
use OCP\Http\Client\IClientService;
use OCP\Http\Client\IResponse;
use OCP\ISession;
use Psr\Log\LoggerInterface;

/**
 * Microsoft To Do, read through Microsoft Graph. The administrator registers an app with Microsoft
 * and enters its client ID (docs/nextcloud-app.md#microsoft-to-do); the user then signs in with a
 * code (OAuth's device authorization grant), which gives access to read their tasks for about an
 * hour. That access is kept in the user's session, never in the database, and is not renewed.
 *
 * Only this class talks to Microsoft, and only for an import the user started.
 */
final class MicrosoftTodo implements ImportSource, CodeSignIn {
	public const ID = 'microsoftTodo';

	private const LOGIN = 'https://login.microsoftonline.com/common/oauth2/v2.0';
	private const GRAPH = 'https://graph.microsoft.com/v1.0/';
	private const LISTS = self::GRAPH . 'me/todo/lists';
	private const SCOPE = 'https://graph.microsoft.com/Tasks.Read';
	private const SESSION_KEY = 'minnodo.import.' . self::ID;
	/** Small enough for a slow server to write before its web server gives up on the request. */
	private const PAGE_SIZE = 50;
	private const TIMEOUT = 30;
	private const DOWNLOAD_TIMEOUT = 300;

	public function __construct(
		private readonly IClientService $clients,
		private readonly ISession $session,
		private readonly AdminSettings $settings,
		private readonly ITimeFactory $time,
		private readonly LoggerInterface $logger,
	) {
	}

	#[\Override]
	public function id(): string {
		return self::ID;
	}

	#[\Override]
	public function name(): string {
		return 'Microsoft To Do';
	}

	#[\Override]
	public function isAvailable(): bool {
		return $this->settings->microsoftClientId() !== null;
	}

	#[\Override]
	public function start(): array {
		$this->signOut();
		$response = $this->post('/devicecode', ['client_id' => $this->clientId(), 'scope' => self::SCOPE]);
		$data = self::json($response);
		$deviceCode = Json::text($data, 'device_code');
		$code = Json::text($data, 'user_code');
		$url = Json::text($data, 'verification_uri') ?? '';
		// The browser makes a link of it.
		$isPage = str_starts_with($url, 'https://');
		if ($deviceCode === null || $code === null || !$isPage) {
			throw $this->failure('Microsoft refused to start signing in', $response, $data);
		}
		$interval = max(1, Json::int($data, 'interval', 5));
		$this->remember(['deviceCode' => $deviceCode, 'interval' => $interval]);
		return ['code' => $code, 'url' => $url, 'interval' => $interval];
	}

	#[\Override]
	public function check(): array {
		$state = $this->state();
		$interval = Json::int($state, 'interval', 5);
		if (isset($state['accessToken'])) {
			return ['status' => 'signedIn', 'interval' => $interval];
		}
		$deviceCode = Json::text($state, 'deviceCode');
		if ($deviceCode === null) {
			throw ImportError::notSignedIn('Signing in has not been started');
		}
		$response = $this->post('/token', [
			'grant_type' => 'urn:ietf:params:oauth:grant-type:device_code',
			'client_id' => $this->clientId(),
			'device_code' => $deviceCode,
		]);
		$data = self::json($response);
		$token = Json::text($data, 'access_token');
		if ($response->getStatusCode() === 200 && $token !== null) {
			$this->remember([
				'accessToken' => $token,
				'expiresAt' => $this->time->getTime() + Json::int($data, 'expires_in', 3600),
				'interval' => $interval,
			]);
			return ['status' => 'signedIn', 'interval' => $interval];
		}
		switch (Json::text($data, 'error')) {
			case 'authorization_pending':
				return ['status' => 'waiting', 'interval' => $interval];
			case 'slow_down':
				$interval += 5;
				$this->remember(['deviceCode' => $deviceCode, 'interval' => $interval]);
				return ['status' => 'waiting', 'interval' => $interval];
			case 'authorization_declined':
			case 'access_denied':
				$this->signOut();
				return ['status' => 'declined', 'interval' => $interval];
			case 'expired_token':
			case 'code_expired':
				$this->signOut();
				return ['status' => 'expired', 'interval' => $interval];
		}
		throw $this->failure('Microsoft refused the sign-in', $response, $data);
	}

	#[\Override]
	public function signOut(): void {
		$this->session->remove(self::SESSION_KEY);
	}

	/**
	 * Without Flagged email, which belongs to Outlook and not to the user's own lists.
	 */
	#[\Override]
	public function lists(): array {
		$lists = [];
		$url = self::LISTS;
		while ($url !== null) {
			$data = $this->get($url);
			foreach (Json::objects($data, 'value') as $list) {
				$id = Json::text($list, 'id');
				$kind = Json::text($list, 'wellknownListName');
				if ($id !== null && $kind !== 'flaggedEmails') {
					$lists[] = new ImportedList($id, Json::text($list, 'displayName') ?? '', $kind === 'defaultList');
				}
			}
			$url = self::nextPage($data);
		}
		return $lists;
	}

	#[\Override]
	public function tasks(string $listId, string $cursor, \DateTimeZone $timeZone): TaskPage {
		// The cursor is Graph's address of the next page. It comes back from the browser, so
		// the user's access is sent to no other server than Graph.
		if ($cursor !== '' && !str_starts_with($cursor, self::GRAPH)) {
			throw ImportError::invalid('The cursor is not valid');
		}
		$url = $cursor !== '' ? $cursor : self::LISTS . '/' . rawurlencode($listId) . '/tasks?'
			. http_build_query(['$top' => self::PAGE_SIZE, '$expand' => 'checklistItems'], '', '&', PHP_QUERY_RFC3986);
		$data = $this->get($url);
		$tasks = [];
		foreach (Json::objects($data, 'value') as $raw) {
			$task = MicrosoftTask::read($raw, $timeZone);
			if ($task !== null) {
				$tasks[] = $task;
			}
		}
		return new TaskPage($tasks, self::nextPage($data));
	}

	#[\Override]
	public function files(string $listId, string $taskId): array {
		$files = [];
		$url = self::filesUrl($listId, $taskId);
		while ($url !== null) {
			$data = $this->get($url);
			foreach (Json::objects($data, 'value') as $file) {
				$id = Json::text($file, 'id');
				if ($id !== null) {
					$files[] = new ImportedFile($id, Json::text($file, 'name') ?? '', Json::int($file, 'size', 0));
				}
			}
			$url = self::nextPage($data);
		}
		return $files;
	}

	#[\Override]
	public function download(string $listId, string $taskId, string $fileId, string $path): void {
		$url = self::filesUrl($listId, $taskId) . '/' . rawurlencode($fileId) . '/$value';
		$this->request($url, ['sink' => $path, 'timeout' => self::DOWNLOAD_TIMEOUT]);
	}

	private static function filesUrl(string $listId, string $taskId): string {
		return self::LISTS . '/' . rawurlencode($listId) . '/tasks/' . rawurlencode($taskId) . '/attachments';
	}

	/**
	 * @return array<array-key, mixed>
	 * @throws ImportError
	 */
	private function get(string $url): array {
		return self::json($this->request($url, []));
	}

	/**
	 * Asks Graph for something with the user's access.
	 *
	 * @param array<string, mixed> $options
	 * @throws ImportError
	 */
	private function request(string $url, array $options): IResponse {
		$state = $this->state();
		$token = Json::text($state, 'accessToken');
		if ($token === null || Json::int($state, 'expiresAt', 0) <= $this->time->getTime()) {
			throw ImportError::notSignedIn('Not signed in to Microsoft, or the access has expired');
		}
		try {
			$response = $this->clients->newClient()->get($url, $options + [
				'headers' => ['Authorization' => 'Bearer ' . $token],
				'http_errors' => false,
				'timeout' => self::TIMEOUT,
			]);
		} catch (\Exception $e) {
			// The user has just signed in, so Microsoft can be reached: it takes too long, or the
			// connection broke.
			$this->unreachable($e);
			throw ImportError::busy('Microsoft could not be reached');
		}
		$status = $response->getStatusCode();
		if ($status >= 200 && $status < 300) {
			return $response;
		}
		if ($status === 429 || $status >= 500) {
			$this->failure('Microsoft Graph is busy or has a problem', $response, self::json($response));
			throw ImportError::busy('Microsoft asks to slow down, or has a problem');
		}
		throw match ($status) {
			401 => ImportError::notSignedIn('Microsoft no longer accepts the access'),
			404 => ImportError::notFound('Microsoft To Do no longer has this list, task or file'),
			default => $this->failure('Microsoft Graph answered with an error', $response, self::json($response)),
		};
	}

	/**
	 * @param array<string, string> $fields
	 * @throws ImportError
	 */
	private function post(string $path, array $fields): IResponse {
		try {
			return $this->clients->newClient()->post(self::LOGIN . $path, [
				'form_params' => $fields,
				'http_errors' => false,
				'timeout' => self::TIMEOUT,
			]);
		} catch (\Exception $e) {
			throw $this->unreachable($e);
		}
	}

	private function unreachable(\Exception $e): ImportError {
		// Only the message: the trace would hold the user's access.
		$this->logger->warning('Microsoft could not be reached: ' . $e->getMessage(), ['app' => Application::APP_ID]);
		return ImportError::failed('Microsoft could not be reached');
	}

	/**
	 * Logs what Microsoft answered, for the administrator: it says, for example, that the client ID
	 * is wrong. An error has no access or code in it.
	 *
	 * @param array<array-key, mixed> $data what is in the response
	 */
	private function failure(string $message, IResponse $response, array $data): ImportError {
		$this->logger->warning($message, [
			'app' => Application::APP_ID,
			'status' => $response->getStatusCode(),
			'error' => Json::text($data, 'error_description') ?? json_encode($data['error'] ?? null),
		]);
		return ImportError::failed($message);
	}

	/**
	 * @throws ImportError
	 */
	private function clientId(): string {
		return $this->settings->microsoftClientId() ?? throw ImportError::notFound('Microsoft To Do is not set up');
	}

	/**
	 * @return array<array-key, mixed>
	 */
	private function state(): array {
		/** @psalm-suppress MixedAssignment checked here */
		$state = $this->session->get(self::SESSION_KEY);
		return is_array($state) ? $state : [];
	}

	/**
	 * @param array<string, string|int> $state
	 */
	private function remember(array $state): void {
		$this->session->set(self::SESSION_KEY, $state);
	}

	/**
	 * What is in a response. Nextcloud gives the body only once.
	 *
	 * @return array<array-key, mixed>
	 */
	private static function json(IResponse $response): array {
		$body = $response->getBody();
		/** @psalm-suppress MixedAssignment checked here */
		$data = is_string($body) ? json_decode($body, true) : null;
		return is_array($data) ? $data : [];
	}

	/**
	 * @param array<array-key, mixed> $data
	 * @throws ImportError
	 */
	private static function nextPage(array $data): ?string {
		$url = Json::text($data, '@odata.nextLink');
		if ($url !== null && !str_starts_with($url, self::GRAPH)) {
			// Stopping here without a word would leave out the rest.
			throw ImportError::failed('Microsoft gives the next page at another address');
		}
		return $url;
	}
}
