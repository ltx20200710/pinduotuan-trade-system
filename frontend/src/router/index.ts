import {
  createRouter,
  createWebHashHistory,
  type RouteLocationNormalized,
  type RouteLocationRaw,
  type RouteRecordRaw,
} from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    requiresAuth?: boolean
    requiresAdmin?: boolean
  }
}

/**
 * 路由表：全部视图懒加载分包，首屏只下首页所需代码，管理端单独成包。
 * 使用 hash 历史模式：后端单端口静态托管无 SPA history 回退，
 * 且与升级前 #/activities 等既有链接完全兼容（取舍见 README / 面试手册）。
 */
export const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'home',
    component: () => import('@/views/HomeView.vue'),
    meta: { title: '拼多团 · 多人拼团更便宜' },
  },
  {
    path: '/activities',
    name: 'activities',
    component: () => import('@/views/ActivitiesView.vue'),
    meta: { title: '拼团活动 · 拼多团' },
  },
  {
    path: '/activity/:id(\\d+)',
    name: 'activity-detail',
    component: () => import('@/views/DetailView.vue'),
    props: (route) => ({ kind: 'activity', id: Number(route.params.id) }),
    meta: { title: '商品详情 · 拼多团' },
  },
  {
    path: '/product/:id(\\d+)',
    name: 'product-detail',
    component: () => import('@/views/DetailView.vue'),
    props: (route) => ({ kind: 'product', id: Number(route.params.id) }),
    meta: { title: '商品详情 · 拼多团' },
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录 / 注册 · 拼多团' },
  },
  {
    path: '/orders',
    name: 'orders',
    component: () => import('@/views/OrdersView.vue'),
    meta: { title: '我的订单 · 拼多团', requiresAuth: true },
  },
  {
    path: '/profile',
    name: 'profile',
    component: () => import('@/views/ProfileView.vue'),
    meta: { title: '个人中心 · 拼多团', requiresAuth: true },
  },
  {
    path: '/admin',
    name: 'admin',
    component: () => import('@/views/AdminView.vue'),
    meta: { title: '管理端 · 拼多团', requiresAuth: true, requiresAdmin: true },
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('@/views/ForbiddenView.vue'),
    meta: { title: '暂无访问权限 · 拼多团' },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面不存在 · 拼多团' },
  },
]

export interface GuardAuthState {
  isLoggedIn: boolean
  isAdmin: boolean
}

/**
 * 路由守卫判定（纯函数，便于单测）：
 * 未登录访问受限页 → 跳登录并带 redirect 回跳；已登录非管理员访问管理端 → 403 页。
 */
export function resolveGuard(
  to: Pick<RouteLocationNormalized, 'fullPath' | 'meta'>,
  auth: GuardAuthState,
): true | RouteLocationRaw {
  if (to.meta.requiresAuth && !auth.isLoggedIn) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.meta.requiresAdmin && !auth.isAdmin) {
    return { name: 'forbidden' }
  }
  return true
}

export const router = createRouter({
  history: createWebHashHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  const result = resolveGuard(to, auth)
  if (result !== true && to.meta.requiresAuth && !auth.isLoggedIn) {
    useUiStore().toast('请先登录后继续', 'err')
  }
  return result
})

router.afterEach((to) => {
  if (to.meta.title) document.title = to.meta.title
})
