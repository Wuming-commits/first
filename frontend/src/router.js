import { createRouter, createWebHistory } from 'vue-router'
import { isAuthenticated } from './store/auth'
import LoginView from './views/LoginView.vue'
import WorkbenchLayout from './layouts/WorkbenchLayout.vue'

const routes = [
  { path: '/login', name: 'login', component: LoginView },
  {
    path: '/',
    component: WorkbenchLayout,
    meta: { requiresAuth: true },
    children: [
      { path: '', redirect: '/dashboard' },
      { path: 'dashboard', name: 'dashboard', component: () => import('./views/DashboardView.vue') },
      { path: 'import', name: 'import', component: () => import('./views/ImportView.vue') },
      { path: 'templates', name: 'templates', component: () => import('./views/TemplateView.vue') },
      { path: 'review', name: 'review', component: () => import('./views/ReviewView.vue') },
      { path: 'trace', name: 'trace', component: () => import('./views/TraceView.vue') },
      { path: 'reference', name: 'reference', component: () => import('./views/ReferenceView.vue') },
      { path: 'icp-import', name: 'icp-import', component: () => import('./views/IcpImportView.vue') },
      { path: 'icp-report', name: 'icp-report', component: () => import('./views/IcpReportView.vue') }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  if (to.meta.requiresAuth && !isAuthenticated.value) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.name === 'login' && isAuthenticated.value) {
    return { path: '/' }
  }
})

export default router
