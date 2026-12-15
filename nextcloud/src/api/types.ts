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
	lists?: TaskList[]
	access?: Access[]
	tasks?: Task[]
	people?: Person[]
}

/**
 * A change sent with POST /sync. See docs/sync.md#sending-changes.
 */
export interface Mutation {
	type: 'list' | 'task'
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
