import { http } from '../client'
import { pick } from '../config'

export interface Preset {
  id: number
  code: string
  name: string
  description?: string
  /** AUTO 交给规则链；L1/L2/L3 强制该强度 */
  helpLevel: 'AUTO' | 'L1' | 'L2' | 'L3'
  isSystem: boolean
  /** 内置预设不可直接改，需要先克隆 */
  editable: boolean
  /** 预设提示词（角色与风格）。系统保护段不在这里，由后端固定拼接 */
  prompt?: string
  params: Record<string, unknown>
}

export interface PresetSavePayload {
  name: string
  description?: string
  helpLevel?: string
  /** 预设提示词：角色与风格 */
  prompt?: string
  params?: Record<string, unknown>
}

const NOT_READY = '后端尚未就绪，无法管理预设'

export const presetApi = {
  list(): Promise<Preset[]> {
    return pick({
      mock: () => [],
      empty: () => [],
      api: () => http.get<Preset[]>('/api/presets'),
      delay: 140,
    })
  },

  create(payload: PresetSavePayload): Promise<Preset> {
    return pick({
      mock: () => { throw new Error(NOT_READY) },
      empty: () => { throw new Error(NOT_READY) },
      api: () => http.post<Preset>('/api/presets', payload),
    })
  },

  update(id: number, payload: PresetSavePayload): Promise<Preset> {
    return pick({
      mock: () => { throw new Error(NOT_READY) },
      empty: () => { throw new Error(NOT_READY) },
      api: () => http.put<Preset>('/api/presets/' + id, payload),
    })
  },

  remove(id: number): Promise<void> {
    return pick({
      mock: () => undefined,
      empty: () => undefined,
      api: () => http.del<void>('/api/presets/' + id),
    })
  },

  /** 把内置预设复制成自己的一份再改 */
  clone(id: number): Promise<Preset> {
    return pick({
      mock: () => { throw new Error(NOT_READY) },
      empty: () => { throw new Error(NOT_READY) },
      api: () => http.post<Preset>('/api/presets/' + id + '/clone'),
    })
  },
}
