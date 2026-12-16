import type { RouteLocationNormalized, RouteRecordRaw } from 'vue-router'
import type { SmartListId } from './model/smartLists.ts'

import { generateUrl } from '@nextcloud/router'
import { createRouter, createWebHistory } from 'vue-router'
import SuggestionsPanel from './components/SuggestionsPanel.vue'
import TaskSidebar from './components/TaskSidebar.vue'
import InviteView from './views/InviteView.vue'
import ListView from './views/ListView.vue'
import SearchView from './views/SearchView.vue'
import SmartListView from './views/SmartListView.vue'
import { withdrawListNotifications, withdrawTaskNotifications } from './api/notifications.ts'
import { SMART_LISTS } from './model/smartLists.ts'

declare module 'vue-router' {
	interface RouteMeta {
		/** The smart list on screen, if it is one. */
		smartList?: SmartListId
	}
}

/** Where each smart list is; My Day is the start. */
const PATHS: Record<SmartListId, string> = {
	myDay: '',
	important: '/important',
	planned: '/planned',
	assigned: '/assigned',
	all: '/all',
	completed: '/completed',
}

/**
 * The task in an address, for the sidebar.
 *
 * @param route the address
 */
function taskProps(route: RouteLocationNormalized): { taskId: string } {
	return { taskId: String(route.params.taskId) }
}

/**
 * What is searched for in an address.
 *
 * @param route the address
 */
function searchProps(route: RouteLocationNormalized): { query: string } {
	return { query: typeof route.query.q === 'string' ? route.query.q : '' }
}

/**
 * The addresses of a smart list: the list, and the list with a task in the sidebar.
 *
 * @param smartList the smart list
 */
function smartListRoutes(smartList: SmartListId): RouteRecordRaw[] {
	const path = PATHS[smartList]
	return [
		{ path: path === '' ? '/' : path, name: smartList, component: SmartListView, props: { smartList }, meta: { smartList } },
		{
			path: `${path}/tasks/:taskId`,
			name: `${smartList}-task`,
			components: { default: SmartListView, sidebar: TaskSidebar },
			props: { default: (route) => ({ smartList, ...taskProps(route) }), sidebar: taskProps },
			meta: { smartList },
		},
	]
}

/**
 * The addresses of the web client (docs/nextcloud-app.md#addresses). An address with a task shows
 * it in the sidebar, next to the list it was opened from.
 */
export const router = createRouter({
	history: createWebHistory(generateUrl('/apps/minnodo')),
	routes: [
		...SMART_LISTS.flatMap(smartListRoutes),
		{
			path: '/suggestions',
			name: 'suggestions',
			components: { default: SmartListView, sidebar: SuggestionsPanel },
			props: { default: { smartList: 'myDay' } },
			meta: { smartList: 'myDay' },
		},
		{ path: '/lists/:listId', name: 'list', component: ListView, props: true },
		{
			path: '/lists/:listId/tasks/:taskId',
			name: 'list-task',
			components: { default: ListView, sidebar: TaskSidebar },
			props: { default: true, sidebar: taskProps },
		},
		{ path: '/search', name: 'search', component: SearchView, props: searchProps },
		{
			path: '/search/tasks/:taskId',
			name: 'search-task',
			components: { default: SearchView, sidebar: TaskSidebar },
			props: { default: (route) => ({ ...searchProps(route), ...taskProps(route) }), sidebar: taskProps },
		},
		{ path: '/invite/:token', name: 'invite', component: InviteView, props: true },
		{ path: '/:pathMatch(.*)*', redirect: { name: 'myDay' } },
	],
})

// A Nextcloud notification links to its task or list with ?from=notification: opening it there
// withdraws the notification (docs/spec.md#where-they-appear). The address then goes on without it.
router.beforeEach((to) => {
	if (to.query.from !== 'notification') {
		return true
	}
	if (typeof to.params.taskId === 'string') {
		withdrawTaskNotifications(to.params.taskId).catch(() => {})
	} else if (typeof to.params.listId === 'string') {
		withdrawListNotifications(to.params.listId).catch(() => {})
	}
	const query = { ...to.query }
	delete query.from
	return { path: to.path, query, hash: to.hash, replace: true }
})
