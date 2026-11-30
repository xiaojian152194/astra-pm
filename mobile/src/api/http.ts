import axios, { type AxiosRequestConfig } from 'axios'
import { message } from '@antdv-next/mobile'
import { Capacitor } from '@capacitor/core'
import type { ApiResponse } from '@/types'

export const TOKEN_KEY = 'astra.token'
export const WS_KEY = 'astra.workspace.id'

export function getToken(): string {
  return localStorage.getItem(TOKEN_KEY) ?? ''
}

export function getWorkspaceId(): string {
  return localStorage.getItem(WS_KEY) ?? ''
}

export function setWorkspaceId(id: number | string | null): void {
  if (id === null || id === '') localStorage.removeItem(WS_KEY)
  else localStorage.setItem(WS_KEY, String(id))
}

/**
 * 原生壳里页面来自 capacitor://localhost，没有同源 /api。
 * - 开发（浏览器 / Vite）：走 /api，由 Vite 代理到后端
 * - 生产：构建时用 VITE_API_BASE_URL 指定线上地址，如 https://pm.example.com/api
 * - 兜底：Android 模拟器用 10.0.2.2 指向宿主机
 */
export function resolveBaseURL(): string {
  const env = import.meta.env.VITE_API_BASE_URL
  if (env) return env.replace(/\/+$/, '')
  if (Capacitor.isNativePlatform() && !import.meta.env.DEV) {
    return 'http://10.0.2.2:8080/api'
  }
  return '/api'
}

const instance = axios.create({
  baseURL: resolveBaseURL(),
  timeout: 20000,
})

instance.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.set('Authorization', `Bearer ${token}`)
  const ws = getWorkspaceId()
  if (ws) config.headers.set('X-Workspace-Id', ws)
  return config
})

instance.interceptors.response.use(
  (response) => {
    const payload = response.data as ApiResponse<unknown>
    if (payload && typeof payload === 'object' && 'code' in payload) {
      if (payload.code !== 0) {
        message.error(payload.message || '请求失败')
        return Promise.reject(new Error(payload.message || '请求失败')) as never
      }
      return payload.data as never
    }
    return payload as never
  },
  (error) => {
    const status = error?.response?.status
    const backend = error?.response?.data?.message
    const raw = error?.response?.data
    // Vite 代理在目标不可达时返回 500 + 纯文本，这类错误最容易误判成业务异常
    const proxyDown =
      (status === 500 || status === 502 || status === 504) &&
      (typeof raw === 'string' ? /proxy|ECONNREFUSED|ECONNRESET/i.test(raw) : !backend)
    if (status === 401) {
      localStorage.removeItem(TOKEN_KEY)
      message.error('登录已过期，请重新登录')
      window.setTimeout(() => window.location.replace('/login'), 300)
    } else if (status === 403) {
      message.error(backend || '没有权限执行该操作')
    } else if (!error?.response) {
      message.error('无法连接后端服务，请检查网络或 API 地址')
    } else if (proxyDown) {
      message.error('后端连不上：本地后端没启动，或 VITE_PROXY_TARGET 指向的地址不可达')
    } else {
      message.error(backend || error.message || '请求失败')
    }
    return Promise.reject(error)
  },
)

async function send<T>(config: AxiosRequestConfig): Promise<T> {
  return (await instance.request(config)) as unknown as T
}

export const http = {
  get<T>(url: string, params?: object) {
    return send<T>({ url, method: 'GET', params })
  },
  post<T>(url: string, data?: unknown) {
    return send<T>({ url, method: 'POST', data })
  },
  put<T>(url: string, data?: unknown) {
    return send<T>({ url, method: 'PUT', data })
  },
  patch<T>(url: string, data?: unknown) {
    return send<T>({ url, method: 'PATCH', data })
  },
  delete<T>(url: string) {
    return send<T>({ url, method: 'DELETE' })
  },
}

export default http
