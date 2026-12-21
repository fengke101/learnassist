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
   *
   * 为什么必须走后端，不能前端直连：
   *   1. OpenAI / DeepSeek / 通义 / 智谱 / Moonshot 等厂商的 API 不返回
   *      Access-Control-Allow-Origin，浏览器直连会被 CORS 拦截。
   *   2. 前端直连会把 apiKey 暴露在浏览器网络面板里，与「密钥加密存储、
   *      仅在内存解密」的产品承诺相悖。
   *   3. 生产环境是 HTTPS，直连 http://localhost:11434 这类本地服务会被
   *      当作混合内容拦截。
   *
   * 后端实现该接口时必须做三件事：
   *   1. SSRF 白名单：baseUrl 是不可信输入，需校验域名，禁止访问内网地址
   *      （127.0.0.1 / 10.x / 192.168.x / 169.254.x 等），否则可被用来探测内网。
   *   2. 日志脱敏：调用日志只记域名与状态码，绝不记录 apiKey 与请求头。
   *   3. 上游不支持 /models 时返回 501，前端会降级到预设列表。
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
        const models = payload.modelItems?.length
          ? payload.modelItems
          : payload.model
            ? [{ model: payload.model, vision: false }]
            : []
        const def = payload.defaultModel || models[0]?.model || ''
        const item: LlmConfig = {
          id: id ?? Date.now(),
          name: payload.name,
          scope: payload.scope,
          baseUrl: payload.baseUrl,
          apiKeyMasked: payload.apiKey
            ? 'sk-****' + payload.apiKey.slice(-4)
            : 'sk-****9f2a',
          model: def,
          models: models.map((m) => ({ model: m.model, vision: !!m.vision, isDefault: m.model === def })),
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

  /**
   * 编辑回填：读取已保存的 API Key。
   * 列表接口只给掩码；只有点开编辑这一条时才单独向后端要明文（仅本人）。
   */
  revealKey(id: number): Promise<string> {
    return pick<string>({
      mock: () => 'sk-mock-demo-key-9f2a',
      empty: () => {
        throw new Error('后端尚未就绪，无法读取密钥')
      },
      api: () =>
        http.post<{ apiKey: string }>(`/api/llm-configs/${id}/api-key`).then((r) => r.apiKey ?? ''),
      delay: 180,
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
