import { http } from '../client'
import { pick } from '../config'
import { MOCK_LLM_CONFIGS, MOCK_PROVIDER_PRESETS } from '../mock/data'
import type {
  ConnectionTestResult,
  LlmConfig,
  LlmConfigInput,
  ProviderPreset,
  RemoteModel,
} from '@/types/models'

export const llmConfigApi = {
  /** 已配置的模型列表 */
  list(): Promise<LlmConfig[]> {
    return pick({
      mock: () => MOCK_LLM_CONFIGS,
      empty: () => [],
      api: () => http.get<LlmConfig[]>('/api/llm-configs'),
      delay: 180,
    })
  },

  /** 厂商预设是前端常量，不依赖后端 */
  presets(): Promise<ProviderPreset[]> {
    return pick({
      mock: () => MOCK_PROVIDER_PRESETS,
      empty: () => MOCK_PROVIDER_PRESETS,
      api: () => http.get<ProviderPreset[]>('/api/llm-configs/presets'),
      delay: 120,
    })
  },

  /**
   * 拉取厂商可用模型列表。
   * 由后端代为请求 {baseUrl}/models，避免浏览器跨域和 Key 暴露。
   */
  listModels(payload: { baseUrl: string; apiKey: string }): Promise<RemoteModel[]> {
    return pick<RemoteModel[]>({
      mock: () => {
        const preset = MOCK_PROVIDER_PRESETS.find((p) =>
          payload.baseUrl.includes(p.baseUrl.replace('https://', '').split('/')[0] ?? ''),
        )
        if (!preset) {
          return [
            { id: 'custom-model-a', ownedBy: 'custom' },
            { id: 'custom-model-b', ownedBy: 'custom' },
          ]
        }
        const ids = [...preset.chatModels, ...preset.embedModels]
        return ids.map((id) => ({ id, ownedBy: preset.name }))
      },
      empty: () => {
        throw new Error('后端尚未就绪，无法获取模型列表')
      },
      api: () => http.post<RemoteModel[]>('/api/llm-configs/models', payload),
      delay: 900,
    })
  },

  /** 用还没保存的表单内容测试连接 */
  testDraft(payload: {
    baseUrl: string
    apiKey: string
    model: string
  }): Promise<ConnectionTestResult> {
    return pick<ConnectionTestResult>({
      mock: () => {
        if (!payload.baseUrl) throw new Error('请先填写 Base URL')
        if (!payload.apiKey) throw new Error('请先填写 API Key')
        return {
          ok: true,
          latencyMs: 386,
          models: [payload.model || 'unknown'],
          tokenIn: 12,
          tokenOut: 8,
          costEstimate: 0.0001,
          capabilities: { stream: true, jsonMode: true, systemRole: true, toolCall: false },
        }
      },
      empty: () => {
        throw new Error('后端尚未就绪，无法测试连接')
      },
      api: () => http.post<ConnectionTestResult>('/api/llm-configs/test-draft', payload),
      delay: 800,
    })
  },

  /** 新建或更新一套配置。id 为空表示新建 */
  save(payload: LlmConfigInput, id?: number): Promise<LlmConfig> {
    return pick<LlmConfig>({
      mock: () => {
        const item: LlmConfig = {
          id: id ?? Date.now(),
          name: payload.name,
          scope: payload.scope,
          baseUrl: payload.baseUrl,
          apiKeyMasked: payload.apiKey
            ? 'sk-****' + payload.apiKey.slice(-4)
            : 'sk-****9f2a',
          model: payload.model,
          dim: payload.dim,
          isDefault: payload.isDefault ?? false,
          extraParams: payload.extraParams,
        }
        const idx = id ? MOCK_LLM_CONFIGS.findIndex((x) => x.id === id) : -1
        if (idx >= 0) MOCK_LLM_CONFIGS[idx] = item
        else MOCK_LLM_CONFIGS.push(item)
        return item
      },
      empty: () => {
        throw new Error('后端尚未就绪，无法保存配置')
      },
      api: () =>
        id
          ? http.put<LlmConfig>(`/api/llm-configs/${id}`, payload)
          : http.post<LlmConfig>('/api/llm-configs', payload),
      delay: 460,
    })
  },

  /** 删除一套配置 */
  remove(id: number): Promise<void> {
    return pick({
      mock: () => {
        const idx = MOCK_LLM_CONFIGS.findIndex((x) => x.id === id)
        if (idx >= 0) MOCK_LLM_CONFIGS.splice(idx, 1)
        return undefined
      },
      empty: () => {
        throw new Error('后端尚未就绪，无法删除配置')
      },
      api: () => http.del<void>(`/api/llm-configs/${id}`),
      delay: 320,
    })
  },

  /** 测试连接 */
  test(id: number): Promise<ConnectionTestResult> {
    return pick<ConnectionTestResult>({
      mock: () => ({
        ok: true,
        latencyMs: 412,
        models: ['deepseek-chat', 'deepseek-reasoner'],
        tokenIn: 12,
        tokenOut: 8,
        costEstimate: 0.0001,
        capabilities: { stream: true, jsonMode: true, systemRole: true, toolCall: false },
      }),
      empty: () => {
        throw new Error('还没有保存任何配置')
      },
      api: () => http.post<ConnectionTestResult>(`/api/llm-configs/${id}/test`),
      delay: 700,
    })
  },
}
