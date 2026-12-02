import { http } from '../client'
import { USE_MOCK, mockDelay } from '../config'
import { MOCK_LLM_CONFIGS, MOCK_PROVIDER_PRESETS } from '../mock/data'
import type { ConnectionTestResult, LlmConfig, ProviderPreset } from '@/types/models'

export const llmConfigApi = {
  /** 已配置的模型列表（apiKey 已脱敏） */
  async list(): Promise<LlmConfig[]> {
    if (USE_MOCK) {
      await mockDelay(180)
      return MOCK_LLM_CONFIGS
    }
    return http.get<LlmConfig[]>('/api/llm-configs')
  },

  /** 内置厂商预设 */
  async presets(): Promise<ProviderPreset[]> {
    if (USE_MOCK) {
      await mockDelay(140)
      return MOCK_PROVIDER_PRESETS
    }
    return http.get<ProviderPreset[]>('/api/llm-configs/presets')
  },

  /** 测试连接 */
  async test(id: number): Promise<ConnectionTestResult> {
    if (USE_MOCK) {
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
    return http.post<ConnectionTestResult>(`/api/llm-configs/${id}/test`)
  },
}
