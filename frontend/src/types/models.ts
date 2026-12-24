/**
 * 领域模型。字段与 docs/00-总览与接口契约.md 保持一致。
 * 前端所有数据都从这里取，组件里不允许出现业务数据的字面量。
 */

export type HelpLevel = 'L1' | 'L2' | 'L3'

/**
 * 文档类型。新增类型时：
 *   1. 在这里补一个值
 *   2. 在 components/viewer/<Xxx>Viewer.vue 写查看器
 *   3. 在 components/viewer/registry.ts 注册
 * 阅读器与文档库都会自动支持，无需改动页面代码。
 */
export type DocType = 'PDF' | 'PPTX' | 'DOCX' | 'IMAGE' | 'AUDIO' | 'MARKDOWN'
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
  /** 解析失败时的原因，成功时为空 */
  errorMessage?: string
  /** 真实扩展名（pdf / docx / doc / md ...），阅读器据此挑渲染器 */
  format?: string
  /** 是否已被当前用户收藏 */
  favorited?: boolean
}

export interface Course {
  id: number
  name: string
  docCount: number
  color?: string | null
  /** 对话组里的对话数 */
  conversationCount?: number
  /** 题库（课程复习项）数量 */
  itemCount?: number
  /** 已有 AI 生成题目的复习项数量 */
  questionReadyCount?: number
  /** 到期/待复习的复习项数量 */
  dueCount?: number
  /** 课程题库平均掌握度 0-100 */
  masteryAvg?: number
  createdAt?: string
}

export interface CourseDocRef {
  id: number
  title: string
  docType?: DocType
  status?: DocStatus
  chunkCount?: number
  updatedAt?: string
  courseId?: number | null
}

export interface CourseConvRef {
  id: number
  title: string
  messageCount?: number
  sourceDocTitle?: string | null
  updatedAt?: string
}

export interface CourseReviewItemRef {
  id: number
  name: string
  subject?: string | null
  mastery?: number
  reviewCount?: number
  dueLabel?: string | null
  documentId?: number | null
  documentTitle?: string | null
  chunkId?: number | null
  /** 是否已有 AI 按资料生成的题目 */
  questionReady?: boolean
  /** 最新一道题的题型（没有题时为 null） */
  questionType?: QuestionType | null
}

/** 课程详情：资料组 + 对话组 + 题库 + 可添加的候选 */
export interface CourseDetail extends Course {
  documents: CourseDocRef[]
  conversations: CourseConvRef[]
  reviewItems: CourseReviewItemRef[]
  candidates: {
    documents: CourseDocRef[]
    conversations: CourseConvRef[]
  }
}

/** 文档列表排序方式 */
export type DocSortKey = 'updated' | 'name' | 'size'

export interface DocQuery {
  keyword?: string
  courseId?: number
  /** 概念筛选：知识块概念标签里包含该概念的文档 */
  concept?: string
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

/** 生成前回答计划的一步 */
export interface AiPlanStep {
  title: string
  detail?: string
  tools?: string[]
}

/** 生成前的回答计划（后端预生成） */
export interface AiPlan {
  goal?: string
  steps: AiPlanStep[]
}

/** 一次工具调用的足迹（操作能力的结果） */
export interface AiToolAction {
  name: string
  label?: string
  summary?: string
  artifactIds?: number[]
  /** false = 这次调用失败（前端标 ✕） */
  ok?: boolean
}

/** AI 生成的学习产物（文件 / 文档总结 / 练习卷） */
export interface AiArtifact {
  id: number
  title: string
  kind: 'file' | 'summary' | 'quiz' | string
  format: string
  messageId?: number
  createdAt?: string
  /** 只有详情接口才带正文 */
  content?: string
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
  /** 提示词优化后的提问（为空表示没有优化 / 跳过了预生成） */
  optimizedPrompt?: string
  /** 生成前的回答计划 */
  plan?: AiPlan | null
  /** 本轮工具调用足迹 */
  toolTrace?: AiToolAction[]
  /** 本轮生成的文件/总结/练习卷 */
  artifacts?: AiArtifact[]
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
  /** 来源：所属课程（为空=未归课程） */
  courseId?: number | null
  courseName?: string | null
  /** 来源：资料 */
  documentId?: number | null
  documentTitle?: string | null
  chunkId?: number | null
  /** 是否已有 AI 生成的题目（false=首次作答时现场生成） */
  questionReady?: boolean
  dueNow?: boolean
  /** 最新一道题的题型（单选/多选/判断/填空） */
  questionType?: QuestionType | null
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
  /** 浏览器本地 ASR 的预转写（JSON 字符串：{durationMs, segments:[{startMs,endMs,text}]}） */
  transcript?: string
  /** 上传时直接归入的课程（当前文档库筛选了某门课程时带上） */
  courseId?: number
}

/** 学习统计的时间范围 */
export type StatsRange = '7d' | '30d' | 'all'

/** 趋势图上的一个点 */
export interface StatPoint {
  date: string
  /** 当天求助次数 */
  helpCount: number
  /** 当天独立完成率 0-100 */
  independentRate: number
}

/** 知识点掌握度条目 */
export interface MasteryItem {
  name: string
  subject: string
  mastery: number
}

/** 每日消耗 */
export interface CostPoint {
  day: string
  cost: number
  tokens: number
}

/* ==================== 账号 ==================== */

export interface AuthUser {
  id: number
  username: string
  email?: string
  /** 头像上显示的文字，取用户名首字 */
  initials?: string
  createdAt?: string
}

export interface LoginPayload {
  username: string
  password: string
}

export interface RegisterPayload {
  username: string
  password: string
  email?: string
}

export interface AuthResult {
  accessToken: string
  refreshToken: string
  expiresIn: number
  user: AuthUser
}

/* ==================== 答案反馈 / 数据导出 ==================== */

export interface MessageFeedbackPayload {
  messageId: number
  /** true = 这次我独立想通了；false = 还是没懂 */
  helpful: boolean
  /** 选填备注 */
  note?: string
}

export interface ExportResult {
  /** 下载地址；后端就绪前为空 */
  downloadUrl?: string
  /** 本次要打包的数据量描述 */
  summary: string
}

export interface StudyDuration {
  totalMinutes: number
  averageMinutesPerDay: number
  byDay: { day: string; minutes: number }[]
}

/** 从厂商接口拉回来的模型 */
export interface RemoteModel {
  id: string
  ownedBy?: string
  /** 上下文长度，部分厂商会返回 */
  contextLength?: number
}

/** 自定义请求参数，会原样透传给模型调用 */
export interface LlmParam {
  key: string
  /** 统一用字符串存，提交时再转成数字 / 布尔 */
  value: string
}

/** 新增/编辑模型配置的提交体 */
export interface LlmConfigInput {
  name: string
  scope: LlmScope
  baseUrl: string
  /** 编辑时留空表示不改 */
  apiKey?: string
  /** 旧单模型字段（兼容）；新代码用 modelItems + defaultModel */
  model?: string
  /** 这条链接下的全部模型 */
  modelItems?: { model: string; vision?: boolean }[]
  /** 默认模型（须在 modelItems 中） */
  defaultModel?: string
  dim?: number
  isDefault?: boolean
  /** 自定义请求参数，如 top_p、frequency_penalty、response_format */
  extraParams?: Record<string, string | number | boolean>
}

/* ==================== 反馈 ==================== */

export type FeedbackType = 'bug' | 'suggestion' | 'other'

export interface FeedbackPayload {
  type: FeedbackType
  content: string
  /** 选填联系方式 */
  contact?: string
}

export interface FeedbackResult {
  ticketId: number
  message: string
}

/** 统计页的完整数据 */
export interface StatsDetail {
  range: StatsRange
  overview: OverviewStats
  trend: StatPoint[]
  mastery: MasteryItem[]
  cost: CostPoint[]
  totalCost: number
  totalTokens: number
}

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

export type LlmScope = 'CHAT' | 'EMBED' | 'ASR' | 'OCR'

export interface LlmModelInLink {
  model: string
  /** 可直接识图（视觉多模态） */
  vision?: boolean
  /** 该链接的默认模型 */
  isDefault?: boolean
}

/** 一条「链接」= baseUrl + API Key + 用途；下面可以挂多个模型 */
export interface LlmConfig {
  id: number
  name: string
  scope: LlmScope
  baseUrl: string
  apiKeyMasked: string
  /** 默认模型（兼容旧字段；= models 中 isDefault 的那个） */
  model: string
  /** 链接下的全部模型 */
  models?: LlmModelInLink[]
  dim?: number
  isDefault: boolean
  /** 自定义请求参数 */
  extraParams?: Record<string, string | number | boolean>
}

/* ==================== 底部模型选择面板 ==================== */

export interface ModelPickerItem {
  key: string
  label: string
  sublabel?: string
  tags?: string[]
  selected?: boolean
}

export interface ModelPickerGroup {
  label: string
  items: ModelPickerItem[]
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

/* ==================== 文档内容模型 ==================== */

/** 内容块。查看器按 kind 渲染，新增块类型只需扩这里 + 对应渲染分支 */
export type ContentBlock =
  | { kind: 'heading'; level: 1 | 2 | 3; text: string }
  | { kind: 'paragraph'; text: string; highlight?: boolean }
  | { kind: 'quote'; text: string }
  | { kind: 'code'; text: string; lang?: string }
  | { kind: 'list'; items: string[]; ordered?: boolean }
  | { kind: 'table'; head: string[]; rows: string[][] }
  | { kind: 'formula'; text: string; caption?: string }

/** 一页内容 */
export interface DocPage {
  pageNo: number
  title?: string
  blocks: ContentBlock[]
  /** 图片类文档的图片地址（可为 data URI） */
  imageUrl?: string
}

/** 音频转写片段 */
export interface TranscriptSegment {
  id: number
  startMs: number
  endMs: number
  text: string
  /** 是否被证据引用 */
  cited?: boolean
}

export interface DocumentContent {
  /** 后端返回的字段名是 docId，不是 documentId */
  docId: number
  /** 文档标题，部分查看器的工具栏会显示 */
  title?: string
  docType?: DocType
  /** 分页内容（PDF / DOCX / PPTX / MARKDOWN） */
  pages: DocPage[]
  /** 图片类文档的所有图片 */
  images?: string[]
  /** 音频总时长 */
  durationMs?: number
  /** 音频转写 */
  transcript?: TranscriptSegment[]
  /** 音频波形采样值 0-1 */
  waveform?: number[]
}

/* ==================== 复习答题模型 ==================== */

export interface ReviewOption {
  /** 选项标识：A / B / C / D */
  key: string
  text: string
}

/** 题型：单选 / 多选 / 判断 / 填空（客观）+ 简答 / 论述 / 算法（主观，AI 判分） */
export type QuestionType = 'SINGLE' | 'MULTI' | 'JUDGE' | 'FILL' | 'SHORT' | 'ESSAY' | 'ALGO'

export interface ReviewQuestion {
  id: number
  /** 对应的知识点 id，与 ReviewItem.id 对应 */
  itemId: number
  /** 题型（旧接口可能没有，按单选处理） */
  type?: QuestionType
  stem: string
  /** 单选/多选/判断有选项；填空/简答为空数组 */
  options: ReviewOption[]
}

export interface AnswerResult {
  correct: boolean
  /** 选择题/判断题/多选题的正确答案（多选为升序字母串；填空题为 null） */
  correctKey?: string | null
  /** 填空/简答的参考答案 */
  referenceAnswer?: string | null
  /** 题型 */
  type?: QuestionType
  /** 是否主观题（简答/论述/算法，由 AI 评分） */
  subjective?: boolean
  /** 主观题 AI 得分 0~100（>=60 视为答对） */
  score?: number | null
  /** 主观题 AI 判分评语 */
  feedback?: string | null
  explanation: string
  /** 本次作答后该知识点的掌握度 */
  mastery?: number
  /** 判分的题目 id */
  questionId?: number
  /** 本次作答前系统给到的帮助等级 */
  helpLevel?: HelpLevel
}

/* ==================== 出卷 / 试卷 ==================== */

export interface ExamPaperSummary {
  id: number
  title: string
  courseId?: number | null
  courseName?: string | null
  referenceTitle?: string | null
  questionCount?: number
  totalScore?: number
  durationMinutes?: number
  createdAt?: string
}

export interface ExamPaperQuestion {
  type?: QuestionType
  stem: string
  options?: { key: string; text: string }[]
  /** 参考答案：选择题为字母串，填空/简答为文本 */
  answer?: string
  explanation?: string
  score?: number
}

export interface ExamPaperSection {
  type?: QuestionType
  label?: string
  score?: number
  questions: ExamPaperQuestion[]
}

export interface ExamPaperDetail extends ExamPaperSummary {
  blueprint?: Record<string, unknown>
  paperJson?: { sections?: ExamPaperSection[] }
  /** 试卷正文 Markdown（不含答案） */
  content: string
  /** 参考答案与解析 Markdown */
  answerContent: string
}

/** 阅读器定位参数 */
export interface ReaderAnchor {
  page?: number
  timeMs?: number
}