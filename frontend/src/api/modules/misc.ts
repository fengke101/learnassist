import { http } from '../client'
import { pick } from '../config'

/** 设置页里由后端 app_config 托管的配置项 */

export interface AsrEndpointConfig {
  /** null 表示没配：音频只保存、不转写 */
  endpoint: string | null
}

export interface DataSummary {
  documents: number
  conversations: number
  messages: number
  reviewItems: number
  presets: number
}

/** 导出包。只有元信息，不含原始文件 */
export interface DataExportBundle {
  format: string
  exportedAt: string
  summary: DataSummary
  documents: Record<string, unknown>[]
  conversations: Record<string, unknown>[]
  messages: Record<string, unknown>[]
  reviewItems: Record<string, unknown>[]
  presets: Record<string, unknown>[]
}

const EMPTY_SUMMARY: DataSummary = {
  documents: 0,
  conversations: 0,
  messages: 0,
  reviewItems: 0,
  presets: 0,
}

export const asrConfigApi = {
  /** 读取已保存的端点 */
  get(): Promise<AsrEndpointConfig> {
    return pick({
      mock: () => ({ endpoint: 'http://localhost:9000/asr' }),
      empty: () => ({ endpoint: null }),
      api: () => http.get<AsrEndpointConfig>('/api/config/asr-endpoint'),
      delay: 160,
    })
  },

  /** 保存端点，空串表示清空 */
  save(endpoint: string): Promise<AsrEndpointConfig> {
    return pick({
      mock: () => ({ endpoint: endpoint.trim() || null }),
      empty: () => {
        throw new Error('后端尚未就绪，无法保存语音识别端点')
      },
      api: () => http.put<AsrEndpointConfig>('/api/config/asr-endpoint', { endpoint }),
      delay: 320,
    })
  },
}

/** 语音识别的处理方式：浏览器本地跑模型 / 调外部端点 */
export type AsrMode = 'local' | 'cloud'

export interface AsrModeConfig {
  mode: AsrMode
}

export const asrModeApi = {
  get(): Promise<AsrModeConfig> {
    return pick({
      mock: () => ({ mode: 'cloud' as AsrMode }),
      empty: () => ({ mode: 'cloud' as AsrMode }),
      api: () => http.get<AsrModeConfig>('/api/config/asr-mode'),
      delay: 120,
    })
  },

  save(mode: AsrMode): Promise<AsrModeConfig> {
    return pick({
      mock: () => ({ mode }),
      empty: () => {
        throw new Error('后端尚未就绪，无法保存处理方式')
      },
      api: () => http.put<AsrModeConfig>('/api/config/asr-mode', { mode }),
      delay: 280,
    })
  },
}

/** 图片 OCR 的处理方式：浏览器本地模型 / 调外部 OCR 端点 */
export type OcrMode = 'local' | 'cloud'

export interface OcrModeConfig {
  mode: OcrMode
}

export const ocrModeApi = {
  get(): Promise<OcrModeConfig> {
    return pick({
      mock: () => ({ mode: 'cloud' as OcrMode }),
      empty: () => ({ mode: 'cloud' as OcrMode }),
      api: () => http.get<OcrModeConfig>('/api/config/ocr-mode'),
      delay: 120,
    })
  },

  save(mode: OcrMode): Promise<OcrModeConfig> {
    return pick({
      mock: () => ({ mode }),
      empty: () => {
        throw new Error('后端尚未就绪，无法保存处理方式')
      },
      api: () => http.put<OcrModeConfig>('/api/config/ocr-mode', { mode }),
      delay: 280,
    })
  },
}

/** 云端模式选用的模型配置 id（null = 没选，后端用默认/第一套；配置来自上方「模型配置」） */
export interface CloudSelection {
  asrConfigId: number | null
  ocrConfigId: number | null
  embedConfigId: number | null
}

export type CloudSelectionScope = 'ASR' | 'OCR' | 'EMBED'

export const cloudConfigApi = {
  get(): Promise<CloudSelection> {
    return pick({
      mock: () => ({ asrConfigId: null, ocrConfigId: null, embedConfigId: null }),
      empty: () => ({ asrConfigId: null, ocrConfigId: null, embedConfigId: null }),
      api: () => http.get<CloudSelection>('/api/config/cloud-selection'),
      delay: 80,
    })
  },

  save(scope: CloudSelectionScope, configId: number | null): Promise<CloudSelection> {
    return pick({
      mock: () => ({ asrConfigId: null, ocrConfigId: null, embedConfigId: null }),
      empty: () => {
        throw new Error('后端尚未就绪，无法保存云端配置选择')
      },
      api: () => http.put<CloudSelection>('/api/config/cloud-selection', { scope, configId }),
      delay: 200,
    })
  },
}

/** 向量检索的处理方式：local 服务端哈希 / semantic 浏览器 MiniLM / cloud 外部 EMBED 端点 */
export type EmbeddingMode = 'local' | 'semantic' | 'cloud'

export interface SemanticStatus {
  modelKey: string
  total: number
  missing: number
}

export interface SemanticChunk {
  id: number
  content: string
}

export const semanticApi = {
  status(): Promise<SemanticStatus> {
    return pick({
      mock: () => ({ modelKey: 'local-minilm-l6-v2', total: 0, missing: 0 }),
      empty: () => ({ modelKey: 'local-minilm-l6-v2', total: 0, missing: 0 }),
      api: () => http.get<SemanticStatus>('/api/semantic/status'),
      delay: 120,
    })
  },

  missingChunks(limit = 8): Promise<SemanticChunk[]> {
    return pick({
      mock: () => [],
      empty: () => [],
      api: () => http.get<SemanticChunk[]>('/api/semantic/chunks', { limit }),
      delay: 60,
    })
  },

  saveEmbeddings(rows: { chunkId: number; vector: number[] }[]): Promise<{ saved: number; skipped: number }> {
    return pick({
      mock: () => ({ saved: rows.length, skipped: 0 }),
      empty: () => {
        throw new Error('后端尚未就绪，无法保存语义向量')
      },
      api: () => http.post<{ saved: number; skipped: number }>('/api/semantic/embeddings', { rows }),
      delay: 60,
    })
  },
}

export interface EmbeddingModeConfig {
  mode: EmbeddingMode
}

export const embeddingModeApi = {
  get(): Promise<EmbeddingModeConfig> {
    return pick({
      mock: () => ({ mode: 'cloud' as EmbeddingMode }),
      empty: () => ({ mode: 'cloud' as EmbeddingMode }),
      api: () => http.get<EmbeddingModeConfig>('/api/config/embedding-mode'),
      delay: 120,
    })
  },

  save(mode: EmbeddingMode): Promise<EmbeddingModeConfig> {
    return pick({
      mock: () => ({ mode }),
      empty: () => {
        throw new Error('后端尚未就绪，无法保存处理方式')
      },
      api: () => http.put<EmbeddingModeConfig>('/api/config/embedding-mode', { mode }),
      delay: 280,
    })
  },
}

/** 服务端一键下载本地模型权重（写到后端 data/models，/models/** 同源提供） */
export interface LocalModelDownloadResult {
  dir: string
  downloaded: string[]
  skipped: string[]
}

/** 本地模型从哪来：server = 服务端磁盘（单机）；client = 浏览器各自缓存（多用户在线） */
export type ModelDelivery = 'server' | 'client'

export const localModelsApi = {
  delivery(): Promise<{ delivery: ModelDelivery }> {
    return pick({
      mock: () => ({ delivery: 'server' as ModelDelivery }),
      empty: () => ({ delivery: 'server' as ModelDelivery }),
      api: () => http.get<{ delivery: ModelDelivery }>('/api/config/local-models/delivery'),
      delay: 60,
    })
  },

  downloadWhisper(): Promise<LocalModelDownloadResult> {
    return pick({
      mock: () => ({ dir: '(mock)', downloaded: [], skipped: [] }),
      empty: () => {
        throw new Error('后端尚未就绪，无法下载本地模型')
      },
      api: () => http.post<LocalModelDownloadResult>('/api/config/local-models/whisper/download'),
      delay: 0,
    })
  },

  downloadMinilm(): Promise<LocalModelDownloadResult> {
    return pick({
      mock: () => ({ dir: '(mock)', downloaded: [], skipped: [] }),
      empty: () => {
        throw new Error('后端尚未就绪，无法下载本地模型')
      },
      api: () => http.post<LocalModelDownloadResult>('/api/config/local-models/minilm/download'),
      delay: 0,
    })
  },
}

export const dataExportApi = {
  /** 各类数据条数，导出前给用户确认 */
  summary(): Promise<DataSummary> {
    return pick({
      mock: () => ({ documents: 12, conversations: 3, messages: 88, reviewItems: 40, presets: 2 }),
      empty: () => EMPTY_SUMMARY,
      api: () => http.get<DataSummary>('/api/data/export/summary'),
      delay: 200,
    })
  },

  /** 导出全部数据，返回打包好的 JSON */
  exportAll(): Promise<DataExportBundle> {
    return pick({
      mock: () => ({
        format: 'learnassist.data/v1',
        exportedAt: new Date().toISOString(),
        summary: EMPTY_SUMMARY,
        documents: [],
        conversations: [],
        messages: [],
        reviewItems: [],
        presets: [],
      }),
      empty: () => {
        throw new Error('后端尚未就绪，无法导出数据')
      },
      api: () => http.post<DataExportBundle>('/api/data/export'),
      delay: 800,
    })
  },
}
