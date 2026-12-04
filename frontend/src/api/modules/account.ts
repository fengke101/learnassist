import { http } from '../client'
import { pick } from '../config'
import type { ExportResult } from '@/types/models'

export const accountApi = {
  /** 导出全部数据，返回下载地址 */
  exportData(): Promise<ExportResult> {
    return pick<ExportResult>({
      mock: () => ({
        summary: '文档 13 份、会话 8 个、复习记录 4 条',
      }),
      empty: () => {
        throw new Error('后端尚未就绪，无法导出数据')
      },
      api: () => http.post<ExportResult>('/api/account/export'),
      delay: 800,
    })
  },

  /** 注销账号。需要二次确认，后端应要求重新验证密码 */
  deleteAccount(password: string): Promise<void> {
    return pick({
      mock: () => {
        if (!password) throw new Error('请输入密码以确认注销')
        return undefined
      },
      empty: () => {
        throw new Error('后端尚未就绪，无法注销账号')
      },
      api: () => http.post<void>('/api/account/delete', { password }),
      delay: 700,
    })
  },
}
