import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { api } from '@/api'
import type { AuthRequest, LoginResult, SessionUser } from '@/types/api'

const TOKEN_KEY = 'pinduotuan_token'
const USER_KEY = 'pinduotuan_user'

function readStoredUser(): SessionUser | null {
  try {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? (JSON.parse(raw) as SessionUser) : null
  } catch {
    return null
  }
}

/**
 * 登录态 store。
 * token 存 localStorage：后端为 Bearer JWT（24h 过期、登出/改密/禁用可吊销），
 * 无 Cookie 会话接口；前端以「不用 v-html + Vue 默认转义 + 图片地址白名单」控制 XSS 面。
 */
export const useAuthStore = defineStore('auth', () => {
  const token = ref(localStorage.getItem(TOKEN_KEY) || '')
  const user = ref<SessionUser | null>(readStoredUser())

  const isLoggedIn = computed(() => !!token.value && !!user.value)
  const isAdmin = computed(() => user.value?.role === 'ADMIN')

  function save(result: LoginResult): void {
    token.value = result.token
    const { token: _token, ...sessionUser } = result
    user.value = sessionUser
    localStorage.setItem(TOKEN_KEY, result.token)
    localStorage.setItem(USER_KEY, JSON.stringify(sessionUser))
  }

  function clear(): void {
    token.value = ''
    user.value = null
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
  }

  async function login(data: AuthRequest): Promise<LoginResult> {
    const result = await api.auth.login(data)
    save(result)
    return result
  }

  async function register(data: AuthRequest): Promise<LoginResult> {
    const result = await api.auth.register(data)
    save(result)
    return result
  }

  /** 先请服务端吊销当前 token，再清本地登录态；网络异常时仍清本地，不卡住用户。 */
  async function logout(): Promise<void> {
    try {
      await api.auth.logout()
    } catch {
      // token 已失效或网络异常，本地清理照常进行
    }
    clear()
  }

  /** 改密成功返回新 token 并替换本地登录态，旧 token 已全部失效。 */
  async function changePassword(oldPassword: string, newPassword: string): Promise<void> {
    const result = await api.auth.changePassword(oldPassword, newPassword)
    save(result)
  }

  return { token, user, isLoggedIn, isAdmin, save, clear, login, register, logout, changePassword }
})
