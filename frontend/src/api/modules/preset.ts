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

  /* ---------- 创意工坊 ---------- */
  author?: string
  version?: string
  /** 是否已发布到工坊 */
  published?: boolean
  /** 被安装次数，工坊按它排序 */
  installCount?: number
  /** 逗号分隔的标签 */
  tags?: string
  /** 是不是我自己的（决定工坊里显示「安装」还是「已拥有」） */
  mine?: boolean
}

/**
 * 可导出、可导入、可分享的完整预设包。
 *
 * 人设部分（prompt / helpLevel / rules）才是「人设」；
 * 采样参数单独放在 modelParams 里，分享人设时可以不带上。
 */
export interface PresetPackage {
  /** learnassist.preset/v2；v1 旧包后端仍能导入 */
  format: string
  code?: string
  name: string
  description?: string
  author?: string
  version?: string
  helpLevel?: string
  prompt?: string
  /** 模型采样参数：temperature / max_tokens 等，不属于人设 */
  modelParams?: Record<string, unknown>
  /** v1 旧包的混合参数（采样参数 + rules.*）；导出不再写，只用于兼容旧文件 */
  params?: Record<string, unknown>
  /** 干预规则，key 不含 rules. 前缀 */
  rules?: Record<string, unknown>
  tags?: string
  /** 导出时写入的来源 id，导入时后端据此给源包累计安装数 */
  sourceId?: number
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

  /* ==================== 创意工坊 ==================== */

  /** 工坊里已发布的预设包 */
  market(): Promise<Preset[]> {
    return pick({
      mock: () => [],
      empty: () => [],
      api: () => http.get<Preset[]>('/api/presets/market'),
      delay: 160,
    })
  },

  /** 把一个预设导出成可分享的包 */
  exportPackage(id: number): Promise<PresetPackage> {
    return pick({
      mock: () => { throw new Error(NOT_READY) },
      empty: () => { throw new Error(NOT_READY) },
      api: () => http.get<PresetPackage>('/api/presets/' + id + '/export'),
    })
  },

  /** 导入一个包，落成自己的一份预设 */
  importPackage(pkg: PresetPackage): Promise<Preset> {
    return pick({
      mock: () => { throw new Error(NOT_READY) },
      empty: () => { throw new Error(NOT_READY) },
      api: () => http.post<Preset>('/api/presets/import', pkg),
    })
  },

  /** 发布 / 取消发布到工坊 */
  publish(id: number, published: boolean): Promise<Preset> {
    return pick({
      mock: () => { throw new Error(NOT_READY) },
      empty: () => { throw new Error(NOT_READY) },
      api: () =>
        http.post<Preset>('/api/presets/' + id + '/publish?published=' + published),
    })
  },
}
