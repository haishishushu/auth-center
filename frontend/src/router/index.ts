import { createRouter, createWebHistory } from 'vue-router'
import { useSessionStore } from '../stores/session'
import AppShell from '../layouts/AppShell.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: () => import('../views/auth/LoginView.vue'), meta: { public: true, title: '登录' } },
    { path: '/', component: AppShell, children: [
      { path: '', redirect: '/dashboard' },
      { path: 'dashboard', component: () => import('../views/dashboard/DashboardView.vue'), meta: { title: '工作台' } },
      { path: 'apps', component: () => import('../views/apps/AppListView.vue'), meta: { title: '应用管理' } },
      { path: 'apps/:appId/overview', component: () => import('../views/apps/AppOverviewView.vue'), meta: { title: '应用概览' } },
      { path: 'apps/:appId/users', component: () => import('../views/apps/AppUserListView.vue'), meta: { title: '用户管理' } },
      { path: 'apps/:appId/api-keys', component: () => import('../views/apps/ApiKeyView.vue'), meta: { title: 'API Key管理' } },
      { path: 'apps/:appId/roles', component: () => import('../views/apps/RoleView.vue'), meta: { title: '角色管理' } },
      { path: 'apps/:appId/permissions', component: () => import('../views/apps/PermissionView.vue'), meta: { title: '权限管理' } },
      { path: 'audit-logs', component: () => import('../views/audit/AuditLogView.vue'), meta: { title: '审计日志' } },
      { path: 'profile', component: () => import('../views/profile/ProfileLayout.vue'), children: [
        { path: '', redirect: '/profile/basic' }, { path: 'basic', component: () => import('../views/profile/BasicProfileView.vue'), meta: { title: '基本资料' } }, { path: 'security', component: () => import('../views/profile/SecurityView.vue'), meta: { title: '安全设置' } },
      ] },
    ] },
    { path: '/:pathMatch(.*)*', redirect: '/dashboard' },
  ],
})

router.beforeEach(async (to) => {
  const store = useSessionStore()
  if (!to.meta.public && !store.initialized) await store.restore()
  if (!to.meta.public && !store.user) return { path: '/login', query: { redirect: to.fullPath } }
  if (to.path === '/login' && store.user) return '/dashboard'
})

export default router
