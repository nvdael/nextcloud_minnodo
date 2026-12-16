/**
 * The data of the API, as nextcloud/openapi.json describes it. See docs/api.md.
 */

export interface TaskList {
	id: string
	ownerId: string
	name: string
	theme: string
	isDefault: boolean
	inviteToken: string | null
	createdAt: string
	seq: number
	deletedAt: string | null
}

export interface Access {
	listId: string
	role: 'owner' | 'member'
	granted: boolean
	seq: number
}

export interface Repeat {
	frequency: 'daily' | 'weekly' | 'monthly' | 'yearly'
	interval: number
	weekdays?: ('mo' | 'tu' | 'we' | 'th' | 'fr' | 'sa' | 'su')[]
	/** For weekly: the first day of the week of whoever set the rule; missing is Monday. */
	weekStart?: 'mo' | 'tu' | 'we' | 'th' | 'fr' | 'sa' | 'su'
}

export interface Task {
	id: string
	listId: string
	title: string
	note: string
	important: boolean
	dueDate: string | null
	repeat: Repeat | null
	categories: string[]
	assigneeId: string | null
	position: string
	completedAt: string | null
	completedBy: string | null
	previousId: string | null
	createdAt: string
	createdBy: string
	seq: number
	deletedAt: string | null
}

/** An item of the checklist inside a task. */
export interface Step {
	id: string
	taskId: string
	title: string
	done: boolean
	position: string
	seq: number
	deletedAt: string | null
}

/** The user's own settings for a task, keyed by the task (docs/data-model.md). */
export interface TaskPref {
	taskId: string
	/** The task is in My Day when this is today. */
	myDayDate: string | null
	/** The task's place in My Day. */
	myDayPosition: string | null
	seq: number
}

/** One of the user's settings (docs/data-model.md). */
export interface Setting {
	key: string
	value: boolean
	seq: number
}

export interface Person {
	id: string
	displayName: string
}

/**
 * The response of GET /sync. Arrays the server does not send count as empty.
 */
export interface Changes {
	cursor: string
	hasMore: boolean
	resyncRequired: boolean
	serverTime: string
	/** The user's first day of the week in Nextcloud, 0 for Sunday to 6 for Saturday. */
	firstDayOfWeek: number
	lists?: TaskList[]
	access?: Access[]
	tasks?: Task[]
	steps?: Step[]
	taskPrefs?: TaskPref[]
	settings?: Setting[]
	people?: Person[]
}

/**
 * A change sent with POST /sync. See docs/sync.md#sending-changes. The ID of a setting is its key.
 */
export interface Mutation {
	type: 'list' | 'task' | 'step' | 'taskPref' | 'setting'
	op: 'upsert' | 'delete'
	id: string
	clock: number
	fields?: Record<string, unknown>
}

export interface MutationResult {
	status: 'applied' | 'ignored' | 'rejected'
	reason?: 'forbidden' | 'notFound' | 'invalid' | 'limit'
}

export interface MutationResults {
	serverTime: string
	results: MutationResult[]
}
