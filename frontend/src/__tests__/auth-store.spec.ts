import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '@/stores/auth'

describe('auth store 登录态', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
  })

  it('保存登录结果后 token 与用户分离存放，管理员判定正确', () => {
    const auth = useAuthStore()
    auth.save({
      token: 'jwt-token',
      userId: 1,
      username: 'admin',
      nickname: '管理员',
      role: 'ADMIN',
      crowdTag: 'ALL',
    })
    expect(auth.isLoggedIn).toBe(true)
    expect(auth.isAdmin).toBe(true)
    expect(auth.token).toBe('jwt-token')
    expect(auth.user?.username).toBe('admin')
    expect(localStorage.getItem('pinduotuan_token')).toBe('jwt-token')
    const storedUser = JSON.parse(localStorage.getItem('pinduotuan_user') ?? '{}') as Record<string, unknown>
    expect(storedUser.token).toBeUndefined()
  })

  it('clear 清除内存与本地登录态', () => {
    const auth = useAuthStore()
    auth.save({
      token: 'jwt-token',
      userId: 2,
      username: 'user',
      nickname: null,
      role: 'USER',
      crowdTag: 'NEW_USER',
    })
    auth.clear()
    expect(auth.isLoggedIn).toBe(false)
    expect(auth.isAdmin).toBe(false)
    expect(localStorage.getItem('pinduotuan_token')).toBeNull()
    expect(localStorage.getItem('pinduotuan_user')).toBeNull()
  })

  it('本地存储损坏时不抛错，按未登录处理', () => {
    localStorage.setItem('pinduotuan_user', '{broken json')
    setActivePinia(createPinia())
    const auth = useAuthStore()
    expect(auth.user).toBeNull()
    expect(auth.isLoggedIn).toBe(false)
  })
})
