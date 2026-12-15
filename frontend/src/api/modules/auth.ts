import { http } from '../client'
import { pick } from '../config'
import type {
  AuthResult,
  AuthUser,
  LoginPayload,
  RegisterPayload,
} from '@/types/models'

function mockUser(username: string, email?: string): AuthUser {
  return {
    id: Date.now() % 100000,
    username,
    email,
    initials: username.slice(0, 1).toUpperCase(),
    createdAt: new Date().toISOString(),
  }
}

const NOT_READY = '后端尚未就绪，登录功能暂时不可用'

export const authApi = {
  login(payload: LoginPayload): Promise<AuthResult> {
    return pick<AuthResult>({
      mock: () => {
        if (!payload.username || !payload.password) throw new Error('用户名和密码不能为空')
        return {
          accessToken: 'mock-access-' + Date.now(),
          refreshToken: 'mock-refresh-' + Date.now(),
          expiresIn: 7200,
          user: mockUser(payload.username),
        }
      },
      empty: () => {
        throw new Error(NOT_READY)
      },
      api: () => http.post<AuthResult>('/api/auth/login', payload),
      delay: 520,
    })
  },

  /** 本地免登录（单机版）：不用注册，后端自动返回本地账号的登录态 */
  localLogin(): Promise<AuthResult> {
    return pick<AuthResult>({
      mock: () => ({
        accessToken: 'mock-local-' + Date.now(),
        refreshToken: 'mock-local-' + Date.now(),
        expiresIn: 7200,
        user: mockUser('local'),
      }),
      empty: () => {
        throw new Error(NOT_READY)
      },
      api: () => http.post<AuthResult>('/api/auth/local-login'),
      delay: 0,
    })
  },

  register(payload: RegisterPayload): Promise<AuthResult> {
    return pick<AuthResult>({
      mock: () => {
        if (payload.password.length < 6) throw new Error('密码至少 6 位')
        return {
          accessToken: 'mock-access-' + Date.now(),
          refreshToken: 'mock-refresh-' + Date.now(),
          expiresIn: 7200,
          user: mockUser(payload.username, payload.email),
        }
      },
      empty: () => {
        throw new Error(NOT_READY)
      },
      api: () => http.post<AuthResult>('/api/auth/register', payload),
      delay: 620,
    })
  },

  /** 发送找回密码的验证码 */
  sendResetCode(target: string): Promise<{ sent: boolean }> {
    return pick({
      mock: () => ({ sent: true }),
      empty: () => {
        throw new Error(NOT_READY)
      },
      api: () => http.post<{ sent: boolean }>('/api/auth/reset-code', { target }),
      delay: 480,
    })
  },

  /** 用验证码重置密码 */
  resetPassword(target: string, code: string, password: string): Promise<void> {
    return pick({
      mock: () => {
        if (code !== '123456') throw new Error('验证码错误（演示环境请填 123456）')
        return undefined
      },
      empty: () => {
        throw new Error(NOT_READY)
      },
      api: () => http.post<void>('/api/auth/reset-password', { target, code, password }),
      delay: 520,
    })
  },

  /** 拉取当前登录用户 */
  me(): Promise<AuthUser> {
    return pick<AuthUser>({
      mock: () => mockUser('董同学'),
      empty: () => {
        throw new Error(NOT_READY)
      },
      api: () => http.get<AuthUser>('/api/auth/me'),
      delay: 200,
    })
  },

  /** 更新账号资料 */
  updateProfile(patch: { username?: string; email?: string }): Promise<AuthUser> {
    return pick<AuthUser>({
      mock: () => mockUser(patch.username ?? '董同学', patch.email),
      empty: () => {
        throw new Error(NOT_READY)
      },
      api: () => http.put<AuthUser>('/api/auth/profile', patch),
      delay: 420,
    })
  },

  /** 修改密码 */
  changePassword(oldPassword: string, newPassword: string): Promise<void> {
    return pick({
      mock: () => {
        if (newPassword.length < 6) throw new Error('新密码至少 6 位')
        if (!oldPassword) throw new Error('请输入当前密码')
        return undefined
      },
      empty: () => {
        throw new Error(NOT_READY)
      },
      api: () => http.post<void>('/api/auth/change-password', { oldPassword, newPassword }),
      delay: 520,
    })
  },

  logout(): Promise<void> {
    return pick({
      mock: () => undefined,
      empty: () => undefined,
      api: () => http.post<void>('/api/auth/logout'),
      delay: 180,
    })
  },
}
