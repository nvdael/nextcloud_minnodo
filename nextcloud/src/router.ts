import { generateUrl } from '@nextcloud/router'
import { createRouter, createWebHistory } from 'vue-router'
import TaskSidebar from './components/TaskSidebar.vue'
import ListView from './views/ListView.vue'

/**
 * The addresses of the web client (docs/nextcloud-app.md#addresses). Until My Day exists, the
 * start shows the default list. An address with a task shows it in the sidebar, next to its list.
 */
export const router = createRouter({
	history: createWebHistory(generateUrl('/apps/minnodo')),
	routes: [
		{ path: '/', name: 'home', component: ListView },
		{
			path: '/tasks/:taskId',
			name: 'home-task',
			components: { default: ListView, sidebar: TaskSidebar },
			props: { default: true, sidebar: true },
		},
		{ path: '/lists/:listId', name: 'list', component: ListView, props: true },
		{
			path: '/lists/:listId/tasks/:taskId',
			name: 'list-task',
			components: { default: ListView, sidebar: TaskSidebar },
			props: { default: true, sidebar: true },
		},
		{ path: '/:pathMatch(.*)*', redirect: { name: 'home' } },
	],
})
