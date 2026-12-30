import axios, { AxiosError, type AxiosInstance, type AxiosRequestConfig } from 'axios'
import type { ApiResult } from '@/types/api'
import { getApiBase } from './base'

/** 业务错误：HTTP 200 但 code !== 0 */
export class BizError extends Error {
  constructor(
    public readonly code: number,
    message: string,
    public readonly traceId?: string,
  ) {
    super(message)
    this.name = 'BizError'
  }
}

const client: AxiosInstance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || '',
  timeout: 30_000,
  headers: { 'Content-Type': 'application/json' },
})

/** 与后端 sa-token.token-name 保持一致 */
const TOKEN_KEY = 'la-token'

/**
 * 生成请求追踪 ID。
 * 注意 crypto.randomUUID 只在安全上下文（HTTPS / localhost）存在，
 * 直接用 http://<服务器IP>:9090 访问时它是 undefined——会导致每个 axios 请求在拦截器里抛错。
 */
function newRequestId(): string {
  try {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return crypto.randomUUID()
    }
  } catch {
    // 落到下面的降级实现
  }
  return 'req-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 10)
}

client.interceptors.request.use((config) => {
  // 服务器地址可在运行时切换（安卓扫码连接电脑 / 公网服务），每次请求都取当前值
  config.baseURL = getApiBase()
  config.headers['X-Request-Id'] = newRequestId()

  // 登录后拿到的 token 存 localStorage，每个请求都要带上，
  // 否则后端 Sa-Token 一律当未登录处理
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers[TOKEN_KEY] = token
  }
  return config
})

client.interceptors.response.use(
  (resp) => {
    // 二进制响应（原文件下载）不是 ApiResult，直接给出去
    if (resp.config.responseType === 'blob') return resp.data as never
    const body = resp.data as ApiResult
    if (body.code !== 0) throw new BizError(body.code, body.message, body.traceId)
    return body.data as never
  },
  (err: AxiosError<ApiResult>) => {
    const body = err.response?.data
    if (body && typeof body.code === 'number') {
      throw new BizError(body.code, body.message, body.traceId)
    }
    throw new BizError(-1, err.message || '网络异常')
  },
)

export const http = {
  get: <T>(url: string, params?: Record<string, unknown>, cfg?: AxiosRequestConfig) =>
    client.get(url, { params, ...cfg }) as unknown as Promise<T>,
  post: <T>(url: string, data?: unknown, cfg?: AxiosRequestConfig) =>
    client.post(url, data, cfg) as unknown as Promise<T>,
  put: <T>(url: string, data?: unknown, cfg?: AxiosRequestConfig) =>
    client.put(url, data, cfg) as unknown as Promise<T>,
  del: <T>(url: string, cfg?: AxiosRequestConfig) =>
    client.delete(url, cfg) as unknown as Promise<T>,
}

export default client
