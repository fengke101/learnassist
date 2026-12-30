import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import AppLayout from '@/components/layout/AppLayout.vue'

export const routes: RouteRecordRaw[] = [
  {
    path: '/mobile-connect',
    name: 'mobile-connect',
    component: () => import('@/views/MobileConnectView.vue'),
    meta: { title: '连接电脑', public: true },
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录', public: true },
  },
  {
    path: '/',
    component: AppLayout,
    children: [
      { path: '', name: 'home', component: () => import('@/views/HomeView.vue'), meta: { title: '工作台' } },
      { path: 'docs', name: 'docs', component: () => import('@/views/DocsView.vue'), meta: { title: '文档库' } },
      {
        path: 'docs/:id',
        name: 'reader',
        component: () => import('@/views/ReaderView.vue'),
        meta: { title: '阅读器', bleed: true },
      },
      { path: 'chat', name: 'chat', component: () => import('@/views/ChatView.vue'), meta: { title: 'AI 对话', bleed: true } },
      { path: 'courses', name: 'courses', component: () => import('@/views/CoursesView.vue'), meta: { title: '课程' } },
      { path: 'review', name: 'review', component: () => import('@/views/ReviewView.vue'), meta: { title: '复习' } },
      { path: 'papers', name: 'papers', component: () => import('@/views/PapersView.vue'), meta: { title: '出卷' } },
      { path: 'stats', name: 'stats', component: () => import('@/views/StatsView.vue'), meta: { title: '学习统计' } },
      {
        path: 'workshop',
        name: 'workshop',
        component: () => import('@/views/WorkshopView.vue'),
        meta: { title: '创意工坊' },
      },
      { path: 'settings', name: 'settings', component: () => import('@/views/SettingsView.vue'), meta: { title: '设置' } },
      {
        path: 'profile',
        name: 'profile',
        component: () => import('@/views/ProfileView.vue'),
        meta: { title: '个人中心' },
      },
      { path: 'help', name: 'help', component: () => import('@/views/HelpView.vue'), meta: { title: '帮助' } },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'notFound',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面不存在' },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

/**
 * 登录守卫：除登录页与标记 public 的路由外，未登录一律跳登录页。
 * 单机版在 main.ts 挂载前已自动 local-login，不会走到这里；
 * 多用户在线部署（关闭本地免登录）时，未登录用户会被挡在登录页。
 */
router.beforeEach(async (to) => {
  if (to.name === 'login' || to.meta.public === true) return true
  const { useAuthStore } = await import('@/stores/auth')
  const auth = useAuthStore()
  if (auth.isLoggedIn) return true
  return { name: 'login', query: { redirect: to.fullPath } }
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · 学习助手` : '学习助手'
})

export default router
