import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import AppLayout from '@/components/layout/AppLayout.vue'

export const routes: RouteRecordRaw[] = [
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
      { path: 'review', name: 'review', component: () => import('@/views/ReviewView.vue'), meta: { title: '复习' } },
      { path: 'stats', name: 'stats', component: () => import('@/views/StatsView.vue'), meta: { title: '学习统计' } },
      { path: 'settings', name: 'settings', component: () => import('@/views/SettingsView.vue'), meta: { title: '设置' } },
      { path: 'help', name: 'help', component: () => import('@/views/PlaceholderView.vue'), meta: { title: '帮助' } },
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

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · 学习助手` : '学习助手'
})

export default router
