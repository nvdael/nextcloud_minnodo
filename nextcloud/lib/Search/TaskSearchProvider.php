<?php

declare(strict_types=1);

namespace OCA\Minnodo\Search;

use OCA\Minnodo\AppInfo\Application;
use OCA\Minnodo\Db\AccessStore;
use OCA\Minnodo\Db\Row;
use OCA\Minnodo\Db\RowStore;
use OCA\Minnodo\Db\Tables;
use OCA\Minnodo\Service\ListName;
use OCA\Minnodo\Sync\Search;
use OCP\IL10N;
use OCP\IURLGenerator;
use OCP\IUser;
use OCP\Search\IProvider;
use OCP\Search\ISearchQuery;
use OCP\Search\SearchResult;
use OCP\Search\SearchResultEntry;

/**
 * Minnodo in Nextcloud's search bar (docs/nextcloud-app.md#unified-search): the tasks in the
 * user's lists that the app's own search finds, open ones first by due date, then completed ones,
 * the last completed first.
 */
final class TaskSearchProvider implements IProvider {
	private const CHUNK = 500;

	public function __construct(
		private readonly IL10N $l,
		private readonly IURLGenerator $urls,
		private readonly RowStore $rows,
		private readonly AccessStore $access,
	) {
	}

	#[\Override]
	public function getId(): string {
		return Application::APP_ID;
	}

	#[\Override]
	public function getName(): string {
		return 'Minnodo';
	}

	/**
	 * First inside Minnodo, after the usual providers elsewhere.
	 */
	#[\Override]
	public function getOrder(string $route, array $routeParameters): ?int {
		return str_starts_with($route, Application::APP_ID . '.') ? -1 : 40;
	}

	#[\Override]
	public function search(IUser $user, ISearchQuery $query): SearchResult {
		$words = Search::words($query->getTerm());
		if ($words === []) {
			return SearchResult::complete($this->getName(), []);
		}
		$found = $this->found($user->getUID(), $words);

		$offset = max(0, (int)$query->getCursor());
		$page = array_slice($found, $offset, max(1, $query->getLimit()));
		$lists = $this->listNames(array_map(static fn (Row $task): string => $task->string('listId'), $page));
		$entries = array_map(fn (Row $task): SearchResultEntry => $this->entry($task, $lists[$task->string('listId')]), $page);
		return SearchResult::paginated($this->getName(), $entries, $offset + count($entries));
	}

	/**
	 * The tasks the words find, in the order they are shown.
	 *
	 * @param non-empty-list<string> $words
	 * @return list<Row>
	 */
	private function found(string $userId, array $words): array {
		$tasks = [];
		foreach (array_chunk($this->access->grantedListIdsOfUser($userId), self::CHUNK) as $listIds) {
			array_push($tasks, ...$this->rows->liveRowsWhere(Tables::tasks(), ['list_id' => $listIds]));
		}
		$stepTitles = [];
		foreach (array_chunk(array_map(static fn (Row $task): string => $task->id, $tasks), self::CHUNK) as $taskIds) {
			foreach ($this->rows->liveRowsWhere(Tables::steps(), ['task_id' => $taskIds]) as $step) {
				$stepTitles[$step->string('taskId')][] = $step->string('title');
			}
		}
		$found = array_values(array_filter($tasks, static fn (Row $task): bool => Search::isFound(
			$task->string('title'),
			$task->string('note'),
			$stepTitles[$task->id] ?? [],
			$words,
		)));
		usort($found, self::compare(...));
		return $found;
	}

	/**
	 * Open tasks first, by due date with those without one last; then completed tasks, the last
	 * completed first. Otherwise by title, and by ID so the order is stable between pages.
	 */
	private static function compare(Row $a, Row $b): int {
		$aCompleted = $a->nullableInt('completedAt');
		$bCompleted = $b->nullableInt('completedAt');
		if (($aCompleted === null) !== ($bCompleted === null)) {
			return $aCompleted === null ? -1 : 1;
		}
		if ($aCompleted !== null && $bCompleted !== null && $aCompleted !== $bCompleted) {
			return $bCompleted <=> $aCompleted;
		}
		if ($aCompleted === null) {
			$aDue = $a->nullableString('dueDate');
			$bDue = $b->nullableString('dueDate');
			if ($aDue !== $bDue) {
				return match (true) {
					$aDue === null => 1,
					$bDue === null => -1,
					default => strcmp($aDue, $bDue),
				};
			}
		}
		return strcmp(Search::fold($a->string('title')), Search::fold($b->string('title'))) ?: strcmp($a->id, $b->id);
	}

	/**
	 * @param list<string> $listIds
	 * @return array<string, string>
	 */
	private function listNames(array $listIds): array {
		$names = [];
		foreach (array_unique($listIds) as $listId) {
			$names[$listId] = ListName::of($this->rows->find(Tables::lists(), $listId), $this->l);
		}
		return $names;
	}

	private function entry(Row $task, string $listName): SearchResultEntry {
		$listId = $task->string('listId');
		$dueDate = $task->nullableString('dueDate');
		if ($task->nullableInt('completedAt') !== null) {
			$subline = $listName . ' · ' . $this->l->t('Completed');
			$icon = 'task-completed.svg';
		} else {
			$subline = $dueDate === null ? $listName : $listName . ' · ' . strtr($this->l->t('Due {date}'), ['{date}' => $this->date($dueDate)]);
			$icon = 'task.svg';
		}
		return new SearchResultEntry(
			'',
			$task->string('title'),
			$subline,
			$this->urls->getAbsoluteURL($this->urls->linkToRoute('minnodo.page.index') . "lists/$listId/tasks/$task->id"),
			$this->urls->getAbsoluteURL($this->urls->imagePath(Application::APP_ID, $icon)),
		);
	}

	/**
	 * A due date in the user's language, such as 20 Dec 2026. It is a day, not a moment, so it is
	 * formatted in UTC at noon.
	 */
	private function date(string $date): string {
		$value = \DateTime::createFromFormat('!Y-m-d H:i', "$date 12:00", new \DateTimeZone('UTC'));
		$formatted = $value === false ? false : $this->l->l('date', $value, ['width' => 'medium']);
		return is_string($formatted) ? $formatted : $date;
	}
}
