import { generateUrl } from '@nextcloud/router'
import { createRouter, createWebHistory } from 'vue-router'
import ListView from './views/ListView.vue'

/**
 * The addresses of the web client (docs/nextcloud-app.md#addresses). Until My Day exists, the
 * start shows the default list.
 */
export const router = createRouter({
	history: createWebHistory(generateUrl('/apps/minnodo')),
	routes: [
		{ path: '/', name: 'home', component: ListView },
		{ path: '/lists/:listId', name: 'list', component: ListView, props: true },
		{ path: '/:pathMatch(.*)*', redirect: { name: 'home' } },
	],
})
