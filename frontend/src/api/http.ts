import axios, {
  AxiosError,
  type AxiosRequestConfig,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import { message } from 'antdv-next'
import type { ApiResponse } from '@/types'

export const TOKEN_KEY = 'astra.token'
export const WORKSPACE_KEY = 'astra.workspace.id'

/** 读取本地 token（供路由守卫与 axios 共用） */
export function getToken(): string {
  return localStorage.getItem(TOKEN_KEY) ?? ''
}

/** 读取当前工作区 id（供 X-Workspace-Id 使用） */
export function getWorkspaceId(): string {
  return localStorage.getItem(WORKSPACE_KEY) ?? ''
}

export function setWorkspaceId(id: number | string | null): void {
  if (id === null || id === '') localStorage.removeItem(WORKSPACE_KEY)
  else localStorage.setItem(WORKSPACE_KEY, String(id))
}

/** 业务异常：HTTP 200 但 code !== 0 */
export class ApiError extends Error {
  readonly code: number

  constructor(code: number, msg: string) {
    super(msg)
    this.name = 'ApiError'
    this.code = code
  }
}

let unauthorizedHandler: (() => void) | null = null

/** 401 时由 main.ts 注册的处理器接管（清会话 + 跳登录页） */
export function onUnauthorized(handler: () => void): void {
  unauthorizedHandler = handler
}

const instance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 20000,
})

instance.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = getToken()
  if (token) config.headers.set('Authorization', `Bearer ${token}`)
  const workspaceId = getWorkspaceId()
  if (workspaceId) config.headers.set('X-Workspace-Id', workspaceId)
  return config
})

instance.interceptors.response.use(
  (response: AxiosResponse<ApiResponse<unknown>>) => {
    const payload = response.data
    // 统一响应包：直接解包 data
    if (payload && typeof payload === 'object' && 'code' in payload) {
      if (payload.code !== 0) {
        const msg = payload.message || '请求失败'
        message.error(msg)
        return Promise.reject(new ApiError(payload.code, msg)) as never
      }
      return payload.data as never
    }
    return payload as never
  },
  (error: AxiosError<ApiResponse<unknown>>) => {
    const status = error.response?.status
    const payload = error.response?.data
    const msg = payload?.message || error.message || '请求失败'
    if (status === 401) {
      unauthorizedHandler?.()
      message.error('登录已过期，请重新登录')
    } else if (status === 403) {
      message.error(msg || '没有权限执行该操作')
    } else if (status === 404) {
      message.error(msg || '请求的资源不存在')
    } else if (!error.response) {
      message.error('无法连接后端服务，请确认 http://127.0.0.1:8080 已启动')
    } else {
      message.error(msg)
    }
    return Promise.reject(error)
  },
)

async function send<T>(config: AxiosRequestConfig): Promise<T> {
  // 响应拦截器已解包为 data，这里做一次类型断言
  return (await instance.request(config)) as unknown as T
}

/** 轻量请求封装：返回业务数据本体 */
export const http = {
  get<T>(url: string, params?: object, config?: AxiosRequestConfig): Promise<T> {
    return send<T>({ ...config, url, method: 'GET', params })
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return send<T>({ ...config, url, method: 'POST', data })
  },
  put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return send<T>({ ...config, url, method: 'PUT', data })
  },
  patch<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return send<T>({ ...config, url, method: 'PATCH', data })
  },
  delete<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    return send<T>({ ...config, url, method: 'DELETE' })
  },
}

export default http
