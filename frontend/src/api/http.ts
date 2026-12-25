import axios, {
  AxiosError,
  type AxiosInstance,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import type { ApiResponse } from '@/types/api'
import { newRequestId } from '@/utils/format'

/**
 * Axios 统一封装：
 * - 请求拦截器注入 JWT 与链路 ID（X-Request-Id，后端透传回写，报错可凭编号定位日志）；
 * - 响应拦截器解包统一响应 { code, message, data }，业务码非 200/0 抛 ApiError；
 * - 401（登录/注册接口除外）触发未授权回调：清登录态并跳登录页（main.ts 注册，避免循环依赖）。
 */

export class ApiError extends Error {
  readonly status: number
  readonly code: number
  readonly requestId: string

  constructor(message: string, status: number, code: number, requestId: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.requestId = requestId
  }
}

type TokenProvider = () => string
type UnauthorizedHandler = () => void

let tokenProvider: TokenProvider = () => ''
let unauthorizedHandler: UnauthorizedHandler | null = null

export function setTokenProvider(provider: TokenProvider): void {
  tokenProvider = provider
}

export function setUnauthorizedHandler(handler: UnauthorizedHandler): void {
  unauthorizedHandler = handler
}

const AUTH_PUBLIC_PATHS = ['/auth/login', '/auth/register']

function isPublicAuthPath(url: string | undefined): boolean {
  return !!url && AUTH_PUBLIC_PATHS.some((p) => url.endsWith(p))
}

interface ErrorBody {
  code?: number
  message?: string
}

function toApiError(error: AxiosError<ErrorBody>, fallbackRequestId: string): ApiError {
  const status = error.response?.status ?? 0
  const body = error.response?.data
  const headerId = error.response?.headers?.['x-request-id']
  const requestId = typeof headerId === 'string' && headerId ? headerId : fallbackRequestId
  if (!error.response) {
    // 无响应：断网 / 超时 / 服务未启动，不外露内部细节。
    const message = error.code === 'ECONNABORTED' ? '请求超时，请稍后重试' : '网络异常，请检查网络后重试'
    return new ApiError(message, 0, 0, requestId)
  }
  return new ApiError(body?.message || `请求失败（HTTP ${status}）`, status, body?.code ?? status, requestId)
}

export const http: AxiosInstance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 15000,
  headers: { 'Content-Type': 'application/json' },
})

http.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const requestId = newRequestId()
  config.headers.set('X-Request-Id', requestId)
  const token = tokenProvider()
  if (token) config.headers.set('Authorization', `Bearer ${token}`)
  return config
})

http.interceptors.response.use(
  (response) => {
    const body = response.data as ApiResponse<unknown> | null
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code !== 200 && body.code !== 0) {
        const headerId = response.headers['x-request-id']
        const sentId = response.config.headers.get('X-Request-Id')
        throw new ApiError(
          body.message || '请求失败，请重试',
          response.status,
          body.code,
          typeof headerId === 'string' && headerId ? headerId : typeof sentId === 'string' ? sentId : '',
        )
      }
      // 解包 data：调用方拿到的是业务数据本身（类型由下方泛型助手保证）。
      return body.data as AxiosResponse
    }
    return body as unknown as AxiosResponse
  },
  (error: AxiosError<ErrorBody>) => {
    const sentId = error.config?.headers?.get('X-Request-Id')
    const apiError = toApiError(error, typeof sentId === 'string' ? sentId : '')
    if (apiError.status === 401 && !isPublicAuthPath(error.config?.url)) {
      unauthorizedHandler?.()
    }
    return Promise.reject(apiError)
  },
)

/** 类型化请求助手：T 为 data 的类型，拦截器已完成解包。 */
export function get<T>(url: string): Promise<T> {
  return http.get(url) as Promise<T>
}

export function post<T, D = Record<string, never>>(url: string, data?: D): Promise<T> {
  return http.post(url, data ?? {}) as Promise<T>
}

export function put<T, D = Record<string, never>>(url: string, data?: D): Promise<T> {
  return http.put(url, data ?? {}) as Promise<T>
}

export function del<T>(url: string): Promise<T> {
  return http.delete(url) as Promise<T>
}
