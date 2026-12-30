import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { authApi } from '@/api/modules/auth'
import type { AuthUser, LoginPayload, RegisterPayload } from '@/types/models'

const TOKEN_KEY = 'la-token'
const USER_KEY = 'la-user'

function readUser(): AuthUser | null {
  try {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? (JSON.parse(raw) as AuthUser) : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(localStorage.getItem(TOKEN_KEY) ?? '')
  const user = ref<AuthUser | null>(readUser())
  const loading = ref(false)

  const isLoggedIn = computed(() => !!token.value)
  const displayName = computed(() => user.value?.username ?? '未登录')
  const initials = computed(() => user.value?.initials ?? user.value?.username?.slice(0, 1) ?? '?')

  function persist(result: { accessToken: string; user: AuthUser }) {
    token.value = result.accessToken
    user.value = result.user
    localStorage.setItem(TOKEN_KEY, result.accessToken)
    localStorage.setItem(USER_KEY, JSON.stringify(result.user))
  }

  async function login(payload: LoginPayload) {
    loading.value = true
    try {
      const res = await authApi.login(payload)
      persist(res)
      return res.user
    } finally {
      loading.value = false
    }
  }

  /** 本地免登录（单机版）；失败时抛错，由调用方决定是否忽略 */
  async function localLogin() {
    const res = await authApi.localLogin()
    persist(res)
    return res.user
  }

  async function register(payload: RegisterPayload) {
    loading.value = true
    try {
      const res = await authApi.register(payload)
      persist(res)
      return res.user
    } finally {
      loading.value = false
    }
  }

  async function logout() {
    try {
      await authApi.logout()
    } catch {
      /* 登出失败也要清本地状态 */
    }
    token.value = ''
    user.value = null
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
  }

  /** 扫码配对等外部登录流程完成后写入会话 */
  function applySession(result: { accessToken: string; user: AuthUser }) {
    persist(result)
  }

  function updateProfile(patch: Partial<AuthUser>) {
    if (!user.value) return
    user.value = { ...user.value, ...patch }
    localStorage.setItem(USER_KEY, JSON.stringify(user.value))
  }

  return {
    token,
    user,
    loading,
    isLoggedIn,
    displayName,
    initials,
    login,
    localLogin,
    register,
    logout,
    applySession,
    updateProfile,
  }
})
