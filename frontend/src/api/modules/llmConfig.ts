import { http } from '../client'
import { DATA_SOURCE, mockDelay } from '../config'
import { MOCK_LLM_CONFIGS, MOCK_PROVIDER_PRESETS } from '../mock/data'
import type { ConnectionTestResult, LlmConfig, ProviderPreset } from '@/types/models'

export const llmConfigApi = {
  async list(): Promise<LlmConfig[]> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(180)
      return MOCK_LLM_CONFIGS
    }
    if (DATA_SOURCE === 'empty') return []
    return http.get<LlmConfig[]>('/api/llm-configs')
  },

  /** 厂商预设是前端常量，不依赖后端 */
  async presets(): Promise<ProviderPreset[]> {
    if (DATA_SOURCE === 'api') {
      return http.get<ProviderPreset[]>('/api/llm-configs/presets')
    }
    return MOCK_PROVIDER_PRESETS
  },

  async test(id: number): Promise<ConnectionTestResult> {
    if (DATA_SOURCE === 'mock') {
      await mockDelay(700)
      return {
        ok: true,
        latencyMs: 412,
        models: ['deepseek-chat', 'deepseek-reasoner'],
        tokenIn: 12,
        tokenOut: 8,
        costEstimate: 0.0001,
        capabilities: { stream: true, jsonMode: true, systemRole: true, toolCall: false },
      }
    }
    if (DATA_SOURCE === 'empty') throw new Error('还没有保存任何配置')
    return http.post<ConnectionTestResult>(`/api/llm-configs/${id}/test`)
  },
}
