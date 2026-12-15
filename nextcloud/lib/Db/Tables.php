<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

/**
 * The synced tables, as docs/data-model.md describes them.
 */
final class Tables {
	public const LIST_NAME_LENGTH = 255;
	public const TASK_TITLE_LENGTH = 1000;
	public const NOTE_LENGTH = 50000;

	private static ?Table $lists = null;
	private static ?Table $tasks = null;

	public static function lists(): Table {
		return self::$lists ??= new Table('list', 'minnodo_lists', 'id', [
			new Field('ownerId', 'owner_id', Kind::UserId, writable: false),
			new Field('name', 'name', Kind::Text, required: true, maxLength: self::LIST_NAME_LENGTH),
			new Field('theme', 'theme', Kind::Theme, default: 'color:blue'),
			new Field('isDefault', 'is_default', Kind::Bool, writable: false, default: false),
			new Field('inviteToken', 'invite_token', Kind::Token, writable: false, nullable: true),
			new Field('createdAt', 'created_at', Kind::Timestamp, writable: false),
		]);
	}

	public static function tasks(): Table {
		return self::$tasks ??= new Table('task', 'minnodo_tasks', 'list_id', [
			new Field('listId', 'list_id', Kind::Uuid, required: true),
			new Field('title', 'title', Kind::Text, required: true, maxLength: self::TASK_TITLE_LENGTH),
			new Field('note', 'note', Kind::Note, maxLength: self::NOTE_LENGTH, default: ''),
			new Field('important', 'important', Kind::Bool, default: false),
			new Field('dueDate', 'due_date', Kind::Date, nullable: true),
			new Field('repeat', 'repeat_rule', Kind::Repeat, nullable: true),
			new Field('categories', 'categories', Kind::Categories, default: '[]'),
			new Field('assigneeId', 'assignee_id', Kind::UserId, nullable: true),
			new Field('position', 'position', Kind::Position, required: true),
			new Field('completedAt', 'completed_at', Kind::Timestamp, nullable: true),
			new Field('completedBy', 'completed_by', Kind::UserId, writable: false, nullable: true),
			new Field('previousId', 'previous_id', Kind::Uuid, nullable: true),
			new Field('createdAt', 'created_at', Kind::Timestamp, writable: false),
			new Field('createdBy', 'created_by', Kind::UserId, writable: false),
		]);
	}

	/**
	 * @return list<Table>
	 */
	public static function all(): array {
		return [self::lists(), self::tasks()];
	}
}
