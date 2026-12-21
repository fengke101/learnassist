import type { DocStatus, DocType, DocumentItem } from '@/types/models'

/** 文档类型 → 图标名 */
export function docIcon(type: DocType): string {
  switch (type) {
    case 'AUDIO':
      return 'microphone'
    case 'PPTX':
      return 'monitor'
    case 'IMAGE':
      return 'image'
    case 'MARKDOWN':
      return 'review'
    default:
      return 'docs'
  }
}

/** 文档类型 → 图标配色类名 */
export function docKind(type: DocType): string {
  switch (type) {
    case 'AUDIO':
      return 'audio'
    case 'PPTX':
      return 'ppt'
    case 'IMAGE':
      return 'img'
    case 'MARKDOWN':
      return 'md'
    default:
      return 'pdf'
  }
}

/** 状态 → 徽章文案 */
export function statusText(doc: DocumentItem): string {
  const map: Record<DocStatus, string> = {
    READY: '就绪',
    PARSING: '解析中',
    EMBEDDING: '向量化中',
    UPLOADING: '上传中',
    FAILED: '失败',
  }
  if (doc.progress != null && (doc.status === 'PARSING' || doc.status === 'EMBEDDING')) {
    return `${map[doc.status]} ${doc.progress}%`
  }
  return map[doc.status]
}

/** 状态 → 徽章样式修饰符 */
export function statusClass(doc: DocumentItem): string {
  if (doc.status === 'READY') return 'ok'
  if (doc.status === 'FAILED') return 'err'
  return 'doing'
}

/** 元信息：页数或时长 */
export function docMeta(doc: DocumentItem): string {
  if (doc.type === 'AUDIO') {
    if (doc.durationSec != null && doc.durationSec > 0) {
      return doc.durationSec < 60
        ? `${Math.round(doc.durationSec)} 秒`
        : `${Math.round(doc.durationSec / 60)} 分钟`
    }
    if (doc.chunkCount != null) return `${doc.chunkCount} 个知识点`
    return ''
  }
  if (doc.pageCount != null) return `${doc.pageCount} 页`
  if (doc.durationSec != null) return `${Math.round(doc.durationSec / 60)} 分钟`
  if (doc.chunkCount != null) return `${doc.chunkCount} 个知识块`
  return ''
}

/** 文档类型 → 中文名 */
export function docTypeLabel(type: DocType): string {
  const map: Record<DocType, string> = {
    PDF: 'PDF',
    PPTX: '幻灯片',
    DOCX: 'Word',
    IMAGE: '图片',
    AUDIO: '录音',
    MARKDOWN: '笔记',
  }
  return map[type] ?? type
}

/** 毫秒 → mm:ss 或 h:mm:ss */
export function formatDuration(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000))
  const h = Math.floor(total / 3600)
  const m = Math.floor((total % 3600) / 60)
  const s = total % 60
  const mm = String(m).padStart(2, '0')
  const ss = String(s).padStart(2, '0')
  return h > 0 ? `${h}:${mm}:${ss}` : `${mm}:${ss}`
}

/** 字节数 → 人类可读体积 */
export function formatSize(bytes?: number): string {
  if (!bytes || bytes <= 0) return ''
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1)} MB`
  return `${(bytes / 1024 / 1024 / 1024).toFixed(2)} GB`
}

/** 引用 → 展示锚点，例如 p.37 / 12:35 */
export function anchorToQuery(anchor: string): Record<string, string> {
  const a = anchor.trim()
  const page = a.match(/^p\.?(\d+)$/i)
  if (page) return { page: page[1]! }
  const time = a.match(/^(\d+):(\d{1,2})$/)
  if (time) return { t: String(Number(time[1]) * 60 + Number(time[2])) }
  const rawPage = a.match(/^(\d+)$/)
  if (rawPage) return { page: rawPage[1]! }
  return {}
}

/** token 行 */
export function formatUsage(msg: { tokenIn?: number; tokenOut?: number; costEstimate?: number }): string {
  if (msg.tokenIn == null && msg.tokenOut == null) return ''
  const total = (msg.tokenIn ?? 0) + (msg.tokenOut ?? 0)
  const cost = msg.costEstimate != null ? ` · 约 ${msg.costEstimate.toFixed(4)} 元` : ''
  return `${total.toLocaleString()} tokens${cost}`
}

/** 帮助等级 → 中文 */
/**
 * ISO 时间戳 → 本地短格式 "MM-DD HH:mm"（跨年补年份）。
 * 手机阅读等窄屏用它在头部一行放下；解析失败时原样返回，不吞信息。
 */
export function formatTime(iso?: string | null): string {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return String(iso)
  const p = (n: number) => String(n).padStart(2, '0')
  const md = `${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
  return d.getFullYear() === new Date().getFullYear() ? md : `${d.getFullYear()}-${md}`
}

export function helpLevelText(level?: string): string {
  const map: Record<string, string> = { L1: '直接解答', L2: '给你提示', L3: '引导思考' }
  return level ? (map[level] ?? '') : ''
}
