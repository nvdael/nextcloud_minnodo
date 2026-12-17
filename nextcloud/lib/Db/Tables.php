<?php

declare(strict_types=1);

namespace OCA\Minnodo\Db;

/**
 * The synced tables, as docs/data-model.md describes them.
 */
final class Tables {
	public const LIST_NAME_LENGTH = 255;
	public const GROUP_NAME_LENGTH = 255;
	public const TASK_TITLE_LENGTH = 1000;
	public const NOTE_LENGTH = 50000;
	public const STEP_TITLE_LENGTH = 1000;
	public const STEPS_PER_TASK = 100;
	public const ATTACHMENT_NAME_LENGTH = 255;
	public const CATEGORY_NAME_LENGTH = Categories::MAX_NAME_LENGTH;

	private static ?Table $lists = null;
	private static ?Table $listPrefs = null;
	private static ?Table $listGroups = null;
	private static ?Table $tasks = null;
	private static ?Table $steps = null;
	private static ?Table $attachments = null;
	private static ?Table $taskPrefs = null;
	private static ?Table $settings = null;
	private static ?Table $categories = null;
	private static ?Table $members = null;

	public static function lists(): Table {
		return self::$lists ??= new Table('list', 'minnodo_lists', listColumn: 'id', fields: [
			new Field('ownerId', 'owner_id', Kind::UserId, writable: false),
			new Field('name', 'name', Kind::Text, required: true, maxLength: self::LIST_NAME_LENGTH),
			new Field('theme', 'theme', Kind::Theme, default: 'color:blue'),
			new Field('isDefault', 'is_default', Kind::Bool, writable: false, default: false),
			new Field('inviteToken', 'invite_token', Kind::Token, writable: false, nullable: true),
			new Field('createdAt', 'created_at', Kind::Timestamp, writable: false),
		]);
	}

	/**
	 * A user's own settings for a list, keyed by the list's ID and the user: where it is in their
	 * navigation, and how they sort and show it.
	 */
	public static function listPrefs(): Table {
		return self::$listPrefs ??= new Table('listPref', 'minnodo_list_prefs', idColumn: 'list_id', userColumn: 'user_id', fields: [
			new Field('groupId', 'group_id', Kind::Uuid, nullable: true),
			new Field('position', 'position', Kind::Position, nullable: true),
			new Field('sortBy', 'sort_by', Kind::SortBy, default: 'manual'),
			new Field('sortReversed', 'sort_reversed', Kind::Bool, default: false),
			new Field('showCompleted', 'show_completed', Kind::Bool, default: true),
		]);
	}

	/**
	 * A user's own groups of lists in their navigation.
	 */
	public static function listGroups(): Table {
		return self::$listGroups ??= new Table('listGroup', 'minnodo_list_groups', userColumn: 'user_id', fields: [
			new Field('name', 'name', Kind::Text, required: true, maxLength: self::GROUP_NAME_LENGTH),
			new Field('position', 'position', Kind::Position, required: true),
		]);
	}

	public static function tasks(): Table {
		return self::$tasks ??= new Table('task', 'minnodo_tasks', listColumn: 'list_id', fields: [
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
	 * The checklist inside a task. A step stays with the task it was made in.
	 */
	public static function steps(): Table {
		return self::$steps ??= new Table('step', 'minnodo_steps', taskColumn: 'task_id', fields: [
			new Field('taskId', 'task_id', Kind::Uuid, required: true),
			new Field('title', 'title', Kind::Text, required: true, maxLength: self::STEP_TITLE_LENGTH),
			new Field('done', 'done', Kind::Bool, default: false),
			new Field('position', 'position', Kind::Position, required: true),
		]);
	}

	/**
	 * The files of a task (docs/spec.md#attachments). Only the server writes these rows, when a file
	 * is uploaded (AttachmentService); clients can only delete them. The file itself is in the app's
	 * data folder, named after the row's ID.
	 */
	public static function attachments(): Table {
		return self::$attachments ??= new Table('attachment', 'minnodo_attachments', taskColumn: 'task_id', fields: [
			new Field('taskId', 'task_id', Kind::Uuid, writable: false),
			new Field('name', 'name', Kind::Text, writable: false, maxLength: self::ATTACHMENT_NAME_LENGTH),
			new Field('mimeType', 'mime_type', Kind::Text, writable: false),
			new Field('size', 'size', Kind::Integer, writable: false),
			new Field('uploadedBy', 'uploaded_by', Kind::UserId, writable: false),
			new Field('createdAt', 'created_at', Kind::Timestamp, writable: false),
		]);
	}

	/**
	 * A user's own settings for a task, keyed by the task's ID and the user: My Day and the
	 * reminder. The table also has reminder_handled_at, which clients never see: when the server
	 * dealt with the reminder (ReminderStore).
	 */
	public static function taskPrefs(): Table {
		return self::$taskPrefs ??= new Table('taskPref', 'minnodo_task_prefs', idColumn: 'task_id', userColumn: 'user_id', fields: [
			new Field('myDayDate', 'my_day_date', Kind::Date, nullable: true),
			new Field('myDayPosition', 'my_day_position', Kind::Position, nullable: true),
			new Field('reminderAt', 'reminder_at', Kind::Timestamp, nullable: true),
			new Field('reminderTimeZone', 'reminder_time_zone', Kind::TimeZone, nullable: true),
		]);
	}

	/**
	 * A user's own categories, each with a colour. Tasks hold category names, not IDs
	 * (docs/spec.md#categories); CategoryMutations keeps the names unique per user.
	 */
	public static function categories(): Table {
		return self::$categories ??= new Table('category', 'minnodo_categories', userColumn: 'user_id', fields: [
			new Field('name', 'name', Kind::Text, required: true, maxLength: self::CATEGORY_NAME_LENGTH),
			new Field('color', 'color', Kind::Color, default: 'blue'),
		]);
	}

	/**
	 * Who the owner gave access to a list: a user or a group (docs/data-model.md#member-minnodo_members).
	 * Only the server writes these rows, through the sharing endpoints; clients never send them. A
	 * row of a user with the state left records that they left a list they had through a group.
	 */
	public static function members(): Table {
		return self::$members ??= new Table('member', 'minnodo_members', listColumn: 'list_id', fields: [
			new Field('listId', 'list_id', Kind::Uuid, writable: false),
			new Field('type', 'type', Kind::Text, writable: false),
			new Field('principal', 'principal', Kind::Text, writable: false),
			new Field('state', 'state', Kind::Text, writable: false, default: 'member'),
			new Field('addedBy', 'added_by', Kind::UserId, writable: false),
			new Field('createdAt', 'created_at', Kind::Timestamp, writable: false),
		]);
	}

	/**
	 * A user's settings, keyed by the setting's key and the user. Settings checks the values.
	 */
	public static function settings(): Table {
		return self::$settings ??= new Table('setting', 'minnodo_settings', idColumn: 'setting_key', userColumn: 'user_id', fields: [
			new Field('value', 'value', Kind::Json, required: true),
		]);
	}

	/**
	 * The tables whose rows have an ID of their own, which no other row may have.
	 *
	 * @return list<Table>
	 */
	public static function withOwnIds(): array {
		return [self::lists(), self::listGroups(), self::tasks(), self::steps(), self::attachments(), self::categories(), self::members()];
	}
}
