import { afterEach, describe, expect, it, vi } from 'vitest'
import type { AxiosAdapter, AxiosResponse, InternalAxiosRequestConfig } from 'axios'
import { ApiError, get, http, setTokenProvider, setUnauthorizedHandler } from '@/api/http'

function okAdapter(data: unknown, capture?: (config: InternalAxiosRequestConfig) => void): AxiosAdapter {
  return async (config) => {
    capture?.(config)
    return {
      data: { code: 200, message: 'ok', data },
      status: 200,
      statusText: 'OK',
      headers: {},
      config,
    } satisfies AxiosResponse
  }
}

function errorAdapter(status: number, code: number, message: string): AxiosAdapter {
  return async (config) => {
    const response = {
      data: { code, message, data: null },
      status,
      statusText: 'Error',
      headers: { 'x-request-id': 'server-request-id-1234' },
      config,
    } satisfies AxiosResponse
    const { AxiosError } = await import('axios')
    throw new AxiosError(message, 'ERR_BAD_RESPONSE', config, null, response)
  }
}

describe('Axios 封装拦截器', () => {
  afterEach(() => {
    http.defaults.adapter = undefined
    setTokenProvider(() => '')
    setUnauthorizedHandler(() => {})
  })

  it('解包统一响应 data，并注入 JWT 与链路 ID 请求头', async () => {
    setTokenProvider(() => 'jwt-token')
    let seen: InternalAxiosRequestConfig | undefined
    http.defaults.adapter = okAdapter({ hello: 'world' }, (config) => (seen = config))
    const data = await get<{ hello: string }>('/products')
    expect(data).toEqual({ hello: 'world' })
    expect(seen?.headers.get('Authorization')).toBe('Bearer jwt-token')
    expect(seen?.headers.get('X-Request-Id')).toBeTruthy()
  })

  it('业务错误转 ApiError 并保留状态码与服务端链路 ID', async () => {
    http.defaults.adapter = errorAdapter(409, 409, '库存不足')
    const err = await get('/trade/orders').catch((e: unknown) => e)
    expect(err).toBeInstanceOf(ApiError)
    const apiErr = err as ApiError
    expect(apiErr.message).toBe('库存不足')
    expect(apiErr.status).toBe(409)
    expect(apiErr.requestId).toBe('server-request-id-1234')
  })

  it('401 触发未授权回调，登录接口 401 不触发（避免登录失败误跳）', async () => {
    const handler = vi.fn()
    setUnauthorizedHandler(handler)
    http.defaults.adapter = errorAdapter(401, 401, '未登录或登录已过期')
    await get('/trade/orders/mine').catch(() => {})
    expect(handler).toHaveBeenCalledTimes(1)
    await get('/auth/login').catch(() => {})
    expect(handler).toHaveBeenCalledTimes(1)
  })

  it('网络异常给出友好提示而非内部细节', async () => {
    http.defaults.adapter = async (config) => {
      const { AxiosError } = await import('axios')
      throw new AxiosError('Network Error', 'ERR_NETWORK', config)
    }
    const err = await get('/products').catch((e: unknown) => e)
    expect(err).toBeInstanceOf(ApiError)
    expect((err as ApiError).message).toContain('网络异常')
    expect((err as ApiError).status).toBe(0)
  })
})
