import { createRouter, createWebHashHistory, type RouteRecordRaw } from 'vue-router'
import { getToken } from '@/api/http'
import TabLayout from '@/layouts/TabLayout.vue'

const routes: RouteRecordRaw[] = [
  { path: '/login', name: 'login', component: () => import('@/views/LoginView.vue') },
  {
    path: '/',
    component: TabLayout,
    redirect: '/home',
    children: [
      { path: 'home', name: 'home', component: () => import('@/views/HomeView.vue') },
      { path: 'projects', name: 'projects', component: () => import('@/views/ProjectsView.vue') },
      { path: 'ai', name: 'ai', component: () => import('@/views/AiChatView.vue') },
      { path: 'me', name: 'me', component: () => import('@/views/ProfileView.vue') },
    ],
  },
  { path: '/projects/:id', name: 'project', component: () => import('@/views/ProjectDetailView.vue') },
  { path: '/tasks/:id', name: 'task', component: () => import('@/views/TaskDetailView.vue') },
  { path: '/my-tasks', name: 'my-tasks', component: () => import('@/views/MyTasksView.vue') },
  { path: '/knowledge', name: 'knowledge', component: () => import('@/views/KnowledgeView.vue') },
  { path: '/activities', name: 'activities', component: () => import('@/views/ActivitiesView.vue') },
  { path: '/team', name: 'team', component: () => import('@/views/TeamView.vue') },
  { path: '/notifications', name: 'notifications', component: () => import('@/views/NotificationsView.vue') },
  { path: '/:pathMatch(.*)*', redirect: '/home' },
]

const router = createRouter({
  // Capacitor 内以 file:// 或自定义 scheme 加载，hash 路由最稳
  history: createWebHashHistory(),
  routes,
})

router.beforeEach((to) => {
  const token = getToken()
  if (to.name !== 'login' && !token) return { name: 'login' }
  if (to.name === 'login' && token) return { name: 'home' }
  return true
})

export default router
