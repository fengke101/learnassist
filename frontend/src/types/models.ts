/**
 * 领域模型。字段与 docs/00-总览与接口契约.md 保持一致。
 * 前端所有数据都从这里取，组件里不允许出现业务数据的字面量。
 */

export type HelpLevel = 'L1' | 'L2' | 'L3'

export type DocType = 'PDF' | 'PPTX' | 'DOCX' | 'IMAGE' | 'AUDIO'
export type DocStatus = 'UPLOADING' | 'PARSING' | 'EMBEDDING' | 'READY' | 'FAILED'

export interface DocumentItem {
  id: number
  title: string
  type: DocType
  status: DocStatus
  /** 页数（文档类） */
  pageCount?: number
  /** 时长秒数（音视频类） */
  durationSec?: number
  /** 解析/向量化进度 0-100 */
  progress?: number
  chunkCount?: number
  /** 文件体积（字节），用于排序与展示 */
  sizeBytes?: number
  updatedAt: string
}

export interface Course {
  id: number
  name: string
  docCount: number
}

/** 文档列表排序方式 */
export type DocSortKey = 'updated' | 'name' | 'size'

export interface DocQuery {
  keyword?: string
  courseId?: number
  status?: DocStatus
  type?: DocType
  sort?: DocSortKey
  page?: number
  size?: number
}

export interface Citation {
  chunkId: number
  docId: number
  docTitle: string
  /** 展示用锚点：p.37 或 12:35 */
  anchor: string
}

export interface ChatMessage {
  id: number
  role: 'USER' | 'ASSISTANT'
  content: string
  helpLevel?: HelpLevel
  helpReason?: string
  citations: Citation[]
  tokenIn?: number
  tokenOut?: number
  costEstimate?: number
  createdAt: string
}

export interface Conversation {
  id: number
  title: string
  sourceDoc?: string
  updatedAt: string
  group: 'today' | 'yesterday' | 'earlier'
}

export interface ReviewItem {
  id: number
  name: string
  subject: string
  reviewCount: number
  /** 掌握度 0-100，用于排序 */
  mastery?: number
  /** 下次到期时间标签 */
  dueLabel?: string
}

/** 待复习列表的排序方式 */
export type ReviewSortKey = 'mastery' | 'interval' | 'subject'

export interface TodoItem {
  id: number
  title: string
  done: boolean
  /** 来源标签，例如「第3章 操作系统」 */
  source?: string
  dueLabel?: string
}

export interface SearchResultItem {
  type: 'DOCUMENT' | 'CONVERSATION' | 'KNOWLEDGE'
  id: number
  title: string
  snippet?: string
}

/** 上传/新建文档后的返回 */
export interface CreateDocumentResult {
  documentId: number
  taskId?: number
}

export interface UploadOptions {
  /** 上传进度回调，0-100 */
  onProgress?: (percent: number) => void
}

/** 学习统计的时间范围 */
export type StatsRange = '7d' | '30d' | 'all'

export interface OverviewStats {
  /** 本周新增资料（不随时间范围变化） */
  newDocsThisWeek: number
  totalChats: number
  independentRate: number
  newDocsTrend?: string
  chatsTrend?: string
  rateTrend?: string
}

export interface TaskItem {
  id: number
  title: string
  status: 'RUNNING' | 'PENDING' | 'DONE' | 'FAILED'
  progress: number
}

export type LlmScope = 'CHAT' | 'EMBED' | 'ASR'

export interface LlmConfig {
  id: number
  name: string
  scope: LlmScope
  baseUrl: string
  apiKeyMasked: string
  model: string
  dim?: number
  isDefault: boolean
}

export interface ProviderPreset {
  key: string
  name: string
  baseUrl: string
  chatModels: string[]
  embedModels: string[]
}

export interface ConnectionTestResult {
  ok: boolean
  latencyMs: number
  models: string[]
  tokenIn: number
  tokenOut: number
  costEstimate: number
  capabilities: {
    stream: boolean
    jsonMode: boolean
    systemRole: boolean
    toolCall: boolean
  }
}
