import { Capacitor } from '@capacitor/core'

const SERVER_KEY = 'la-server-url'

/** 未单独配置服务器时，安卓 App 默认使用的公网服务地址 */
export const PUBLIC_SERVER = 'https://111.228.17.185:8443'

export function isNativeApp(): boolean {
  try {
    return Capacitor.isNativePlatform()
  } catch {
    return false
  }
}

export function normalizeBase(raw: string): string {
  let s = (raw || '').trim()
  if (!s) return ''
  if (!/^https?:\/\//i.test(s)) s = 'https://' + s
  return s.replace(/\/+$/, '')
}

export function getStoredServer(): string {
  try {
    if (typeof localStorage === 'undefined') return ''
    return normalizeBase(localStorage.getItem(SERVER_KEY) || '')
  } catch {
    return ''
  }
}

/** 当前后端基址：优先已连接的服务器；其次构建期 VITE_API_BASE；安卓端默认公网服务 */
export function getApiBase(): string {
  if (typeof window !== 'undefined') {
    const stored = getStoredServer()
    if (stored) return stored
  }
  const envBase = normalizeBase(import.meta.env.VITE_API_BASE || '')
  if (envBase) return envBase
  if (typeof window !== 'undefined' && isNativeApp()) return PUBLIC_SERVER
  return ''
}

export function setServerBase(raw: string): string {
  const n = normalizeBase(raw)
  if (!/^https?:\/\/[^/\s]+/i.test(n)) {
    throw new Error('服务器地址格式不正确，应以 http:// 或 https:// 开头')
  }
  try {
    localStorage.setItem(SERVER_KEY, n)
  } catch {
    /* 存储不可用时仍返回地址 */
  }
  return n
}

export function resetServerBase(): void {
  try {
    localStorage.removeItem(SERVER_KEY)
  } catch {
    /* 忽略 */
  }
}

export function apiUrl(path: string): string {
  return getApiBase() + path
}
