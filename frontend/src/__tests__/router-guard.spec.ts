import { describe, expect, it } from 'vitest'
import type { RouteMeta } from 'vue-router'
import { resolveGuard } from '@/router'

function to(fullPath: string, meta: RouteMeta) {
  return { fullPath, meta }
}

describe('路由守卫', () => {
  it('未登录访问受限页跳登录并带回跳地址', () => {
    const result = resolveGuard(to('/orders', { requiresAuth: true }), {
      isLoggedIn: false,
      isAdmin: false,
    })
    expect(result).toEqual({ name: 'login', query: { redirect: '/orders' } })
  })

  it('已登录非管理员访问管理端跳 403', () => {
    const result = resolveGuard(to('/admin', { requiresAuth: true, requiresAdmin: true }), {
      isLoggedIn: true,
      isAdmin: false,
    })
    expect(result).toEqual({ name: 'forbidden' })
  })

  it('管理员访问管理端、任何人访问公开页均放行', () => {
    expect(
      resolveGuard(to('/admin', { requiresAuth: true, requiresAdmin: true }), {
        isLoggedIn: true,
        isAdmin: true,
      }),
    ).toBe(true)
    expect(resolveGuard(to('/', {}), { isLoggedIn: false, isAdmin: false })).toBe(true)
    expect(resolveGuard(to('/orders', { requiresAuth: true }), { isLoggedIn: true, isAdmin: false })).toBe(
      true,
    )
  })
})
